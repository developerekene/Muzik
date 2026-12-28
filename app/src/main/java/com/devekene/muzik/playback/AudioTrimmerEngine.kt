package com.devekene.muzik.playback

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

data class TrimmedClipResult(
    val uriString: String,
    val displayLocation: String,
    val durationMs: Long,
    val sampleRateHz: Int,
    val monoPcm22k: ShortArray
)

class AudioTrimmerEngine(private val context: Context) {

    @Volatile
    private var previewTrack: AudioTrack? = null

    /**
     * Extracts 80 normalized waveform peaks across a local audio file for visual trimming.
     */
    suspend fun extractWaveformPeaks(uriString: String, barCount: Int = 80): List<Float> =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, Uri.parse(uriString), null)
                var trackIdx = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                        trackIdx = i
                        format = f
                        break
                    }
                }
                if (trackIdx < 0 || format == null) return@withContext fallbackWaveform(barCount)

                val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1_000_000L)
                } else 60_000_000L

                extractor.selectTrack(trackIdx)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext fallbackWaveform(barCount)
                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                val peaks = FloatArray(barCount) { 0.08f }
                val stepUs = (durationUs / barCount).coerceAtLeast(50_000L)
                val info = MediaCodec.BufferInfo()

                for (bar in 0 until barCount) {
                    val targetUs = bar * stepUs
                    extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()
                    var barPeak = 0.08f
                    var framesRead = 0
                    var attempts = 0
                    while (framesRead < 2 && attempts < 14) {
                        attempts++
                        val inIdx = codec.dequeueInputBuffer(3_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val read = extractor.readSampleData(inBuf, 0)
                                if (read > 0) {
                                    codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                                    extractor.advance()
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                }
                            }
                        }
                        val outIdx = codec.dequeueOutputBuffer(info, 3_000L)
                        if (outIdx >= 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val sb = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val count = sb.remaining()
                                val stride = (count / 64).coerceAtLeast(1)
                                var idx = 0
                                while (idx < count) {
                                    val amp = abs(sb.get(idx).toInt()) / 32768f
                                    if (amp > barPeak) barPeak = amp
                                    idx += stride
                                }
                                framesRead++
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                    }
                    peaks[bar] = barPeak.coerceIn(0.08f, 1f)
                }

                val maxPeak = peaks.maxOrNull()?.coerceAtLeast(0.15f) ?: 1f
                peaks.map { (it / maxPeak).coerceIn(0.1f, 1f) }
            } catch (_: Exception) {
                fallbackWaveform(barCount)
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
            }
        }

    /**
     * Decodes [startMs, endMs] from a local audio file, applies smooth cosine fade-in / fade-out,
     * and returns mono PCM16 + sample rate.
     */
    suspend fun decodeTrimmedSlice(
        uriString: String,
        startMs: Long,
        endMs: Long,
        fadeInMs: Int = 350,
        fadeOutMs: Int = 500
    ): Pair<ShortArray, Int> = withContext(Dispatchers.IO) {
        val safeStartUs = startMs.coerceAtLeast(0L) * 1000L
        val safeEndUs = endMs.coerceAtLeast(startMs + 1000L) * 1000L
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, Uri.parse(uriString), null)
            var trackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIdx = i
                    format = f
                    break
                }
            }
            if (trackIdx < 0 || format == null) {
                throw IllegalStateException("No decodable audio track found.")
            }

            extractor.selectTrack(trackIdx)
            extractor.seekTo(safeStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val outBytes = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val maxSamples = sampleRate * 45 // cap clip length to 45s for crisp performance

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val read = extractor.readSampleData(inBuf, 0)
                            val sampleTime = extractor.sampleTime
                            if (read < 0 || sampleTime > safeEndUs + 250_000L) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && info.presentationTimeUs >= safeStartUs && info.presentationTimeUs <= safeEndUs) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val sb = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val count = sb.remaining()
                        var i = 0
                        while (i + channels - 1 < count && outBytes.size() / 2 < maxSamples) {
                            var sum = 0
                            for (c in 0 until channels) sum += sb.get(i + c).toInt()
                            val mono = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            outBytes.write(mono and 0xFF)
                            outBytes.write((mono shr 8) and 0xFF)
                            i += channels
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                        info.presentationTimeUs > safeEndUs ||
                        outBytes.size() / 2 >= maxSamples
                    ) {
                        outputDone = true
                    }
                }
            }

            val rawBytes = outBytes.toByteArray()
            val sampleCount = rawBytes.size / 2
            val pcm = ShortArray(sampleCount) { idx ->
                val lo = rawBytes[idx * 2].toInt() and 0xFF
                val hi = rawBytes[idx * 2 + 1].toInt()
                ((hi shl 8) or lo).toShort()
            }

            applyFadesInPlace(pcm, sampleRate, fadeInMs, fadeOutMs)
            pcm to sampleRate
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    suspend fun previewSlice(pcm: ShortArray, sampleRate: Int) = withContext(Dispatchers.IO) {
        stopPreview()
        if (pcm.isEmpty()) return@withContext
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        previewTrack = track
        runCatching {
            track.play()
            var offset = 0
            val chunk = 4096
            while (offset < pcm.size && previewTrack === track) {
                val len = minOf(chunk, pcm.size - offset)
                track.write(pcm, offset, len)
                offset += len
            }
            track.stop()
            track.release()
        }
        if (previewTrack === track) previewTrack = null
    }

    fun stopPreview() {
        val t = previewTrack
        previewTrack = null
        runCatching {
            t?.pause()
            t?.flush()
            t?.stop()
            t?.release()
        }
    }

    suspend fun exportTrimmedClip(
        title: String,
        pcm: ShortArray,
        sampleRate: Int,
        asRingtone: Boolean
    ): TrimmedClipResult = withContext(Dispatchers.IO) {
        val safeName = title.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim().ifBlank { "Muzik_Clip" }
        val fileName = "${safeName}_${System.currentTimeMillis() % 10000}.wav"
        val pcmBytes = shortsToLittleEndianBytes(pcm)
        val header = buildWavHeader(pcmBytes.size, sampleRate, channels = 1)
        val durationMs = (pcm.size.toLong() * 1000L / sampleRate.coerceAtLeast(8000)).coerceAtLeast(1000L)

        val relativeDir = if (asRingtone) {
            "${Environment.DIRECTORY_RINGTONES}/Muzik"
        } else {
            "${Environment.DIRECTORY_MUSIC}/Muzik Clips"
        }

        val uriString: String
        val displayLoc: String

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, "Muzik Trimmer")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativeDir)
                put(MediaStore.Audio.Media.IS_RINGTONE, if (asRingtone) 1 else 0)
                put(MediaStore.Audio.Media.IS_MUSIC, if (asRingtone) 0 else 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(header)
                    out.write(pcmBytes)
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                uriString = uri.toString()
                displayLoc = "$relativeDir/$fileName"
            } else {
                val fallback = writeInternalFallback(fileName, header, pcmBytes)
                uriString = Uri.fromFile(fallback).toString()
                displayLoc = fallback.name
            }
        } else {
            val fallback = writeInternalFallback(fileName, header, pcmBytes)
            uriString = Uri.fromFile(fallback).toString()
            displayLoc = fallback.name
        }

        TrimmedClipResult(
            uriString = uriString,
            displayLocation = displayLoc,
            durationMs = durationMs,
            sampleRateHz = sampleRate,
            monoPcm22k = resampleTo22k(pcm, sampleRate)
        )
    }

    private fun writeInternalFallback(fileName: String, header: ByteArray, pcmBytes: ByteArray): File {
        val dir = File(context.filesDir, "trimmed_clips").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
        return file
    }

    companion object {
        fun applyFadesInPlace(pcm: ShortArray, sampleRate: Int, fadeInMs: Int, fadeOutMs: Int) {
            if (pcm.isEmpty()) return
            val fadeInSamples = ((fadeInMs.coerceAtLeast(0) / 1000.0) * sampleRate).toInt().coerceAtMost(pcm.size / 2)
            val fadeOutSamples = ((fadeOutMs.coerceAtLeast(0) / 1000.0) * sampleRate).toInt().coerceAtMost(pcm.size / 2)

            for (i in 0 until fadeInSamples) {
                val frac = i.toDouble() / fadeInSamples.coerceAtLeast(1)
                val gain = 0.5 * (1.0 - cos(PI * frac))
                pcm[i] = (pcm[i] * gain).toInt().toShort()
            }
            for (i in 0 until fadeOutSamples) {
                val idx = pcm.size - 1 - i
                val frac = i.toDouble() / fadeOutSamples.coerceAtLeast(1)
                val gain = 0.5 * (1.0 - cos(PI * frac))
                pcm[idx] = (pcm[idx] * gain).toInt().toShort()
            }
        }

        fun resampleTo22k(pcm: ShortArray, sourceRate: Int): ShortArray {
            if (pcm.isEmpty()) return pcm
            val targetRate = 22050
            if (sourceRate == targetRate) return pcm
            val ratio = sourceRate.toDouble() / targetRate
            val outLen = (pcm.size / ratio).toInt().coerceAtLeast(1)
            return ShortArray(outLen) { i ->
                val srcPos = (i * ratio).toInt().coerceIn(0, pcm.lastIndex)
                pcm[srcPos]
            }
        }

        fun buildWavHeader(
            pcmDataSizeBytes: Int,
            sampleRate: Int,
            channels: Int = 1,
            bitsPerSample: Int = 16
        ): ByteArray {
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val blockAlign = channels * (bitsPerSample / 8)
            val totalDataLen = pcmDataSizeBytes + 36
            return byteArrayOf(
                'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
                (totalDataLen and 0xff).toByte(),
                ((totalDataLen shr 8) and 0xff).toByte(),
                ((totalDataLen shr 16) and 0xff).toByte(),
                ((totalDataLen shr 24) and 0xff).toByte(),
                'W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(),
                'f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte(),
                16, 0, 0, 0,
                1, 0,
                channels.toByte(), 0,
                (sampleRate and 0xff).toByte(),
                ((sampleRate shr 8) and 0xff).toByte(),
                ((sampleRate shr 16) and 0xff).toByte(),
                ((sampleRate shr 24) and 0xff).toByte(),
                (byteRate and 0xff).toByte(),
                ((byteRate shr 8) and 0xff).toByte(),
                ((byteRate shr 16) and 0xff).toByte(),
                ((byteRate shr 24) and 0xff).toByte(),
                blockAlign.toByte(), 0,
                bitsPerSample.toByte(), 0,
                'd'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(),
                (pcmDataSizeBytes and 0xff).toByte(),
                ((pcmDataSizeBytes shr 8) and 0xff).toByte(),
                ((pcmDataSizeBytes shr 16) and 0xff).toByte(),
                ((pcmDataSizeBytes shr 24) and 0xff).toByte()
            )
        }

        fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
            val bytes = ByteArray(samples.size * 2)
            for (i in samples.indices) {
                val v = samples[i].toInt()
                bytes[i * 2] = (v and 0xff).toByte()
                bytes[i * 2 + 1] = ((v shr 8) and 0xff).toByte()
            }
            return bytes
        }

        private fun fallbackWaveform(barCount: Int): List<Float> =
            List(barCount) { idx ->
                val v = 0.35f + 0.45f * abs(kotlin.math.sin(idx * 0.37)).toFloat()
                v.coerceIn(0.12f, 0.95f)
            }
    }
}
