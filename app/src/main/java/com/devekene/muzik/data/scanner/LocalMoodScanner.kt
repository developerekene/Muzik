package com.devekene.muzik.data.scanner

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.MuzikMood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

data class MoodAnalysisResult(
    val trackId: Long,
    val mood: MuzikMood,
    val bpm: Int
)

data class AcousticFeatureVector(
    val rmsEnergy: Float,
    val zeroCrossingRate: Float,
    val bassRatio: Float,
    val estimatedBpm: Int
)

/**
 * 100% on-device local mood & BPM analyzer using Android MediaCodec acoustic analysis
 * and metadata classification — requires zero internet or backend services.
 */
class LocalMoodScanner(private val context: Context) {

    suspend fun analyzeTrackLocally(track: AudioTrack): MoodAnalysisResult = withContext(Dispatchers.IO) {
        val acoustic = runCatching { extractAcousticSnippet(Uri.parse(track.uriString), track.durationMs) }.getOrNull()
        classifyDeterministic(
            trackId = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            genre = track.genre,
            durationMs = track.durationMs,
            acoustic = acoustic
        )
    }

    /**
     * Decodes ~3 seconds from the middle of a local audio file via MediaCodec to measure
     * real RMS energy, brightness (ZCR), low-end bass ratio, and onset BPM estimate.
     */
    private fun extractAcousticSnippet(uri: Uri, durationMs: Long): AcousticFeatureVector? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    format = f
                    break
                }
            }
            if (audioTrackIdx < 0 || format == null) return null

            extractor.selectTrack(audioTrackIdx)
            val seekUs = if (durationMs > 20_000L) (durationMs * 350L) else 0L
            if (seekUs > 0L) {
                extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val maxSamples = sampleRate * 3
            val mono = FloatArray(maxSamples)
            var collected = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var loops = 0

            while (collected < maxSamples && loops < 140) {
                loops++
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(4_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val read = extractor.readSampleData(inBuf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 4_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val count = shortBuf.remaining()
                        var s = 0
                        while (s + channels - 1 < count && collected < maxSamples) {
                            var sum = 0f
                            for (c in 0 until channels) {
                                sum += shortBuf.get(s + c) / 32768f
                            }
                            mono[collected++] = sum / channels
                            s += channels
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }

            if (collected < sampleRate / 2) return null
            return computeAcousticFeatures(mono, collected, sampleRate)
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    companion object {
        fun computeAcousticFeatures(mono: FloatArray, count: Int, sampleRate: Int): AcousticFeatureVector {
            var sqSum = 0.0
            var zeroCrossings = 0
            var lowPass = 0f
            var bassSq = 0.0
            val lpAlpha = (2.0 * Math.PI * 180.0 / sampleRate).toFloat().coerceIn(0.01f, 0.4f)

            for (i in 0 until count) {
                val x = mono[i]
                sqSum += (x * x).toDouble()
                if (i > 0 && ((x >= 0f && mono[i - 1] < 0f) || (x < 0f && mono[i - 1] >= 0f))) {
                    zeroCrossings++
                }
                lowPass += lpAlpha * (x - lowPass)
                bassSq += (lowPass * lowPass).toDouble()
            }

            val rms = sqrt((sqSum / count.coerceAtLeast(1)).coerceAtLeast(1e-9)).toFloat().coerceIn(0f, 1f)
            val zcr = (zeroCrossings.toFloat() / count.coerceAtLeast(1)).coerceIn(0f, 1f)
            val bassRatio = sqrt((bassSq / sqSum.coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)).toFloat()

            val hop = (sampleRate / 40).coerceAtLeast(1)
            val envLen = count / hop
            val env = FloatArray(envLen)
            for (f in 0 until envLen) {
                var e = 0f
                val base = f * hop
                for (j in 0 until hop) e += abs(mono[base + j])
                env[f] = e / hop
            }
            var bestLag = 20
            var bestCorr = -1.0
            val minLag = 14
            val maxLag = minOf(38, envLen / 2)
            for (lag in minLag..maxLag) {
                var corr = 0.0
                for (i in 0 until envLen - lag) {
                    corr += (env[i] * env[i + lag]).toDouble()
                }
                if (corr > bestCorr) {
                    bestCorr = corr
                    bestLag = lag
                }
            }
            val bpm = ((60.0 / (bestLag * 0.025)).toInt()).coerceIn(64, 172)
            return AcousticFeatureVector(
                rmsEnergy = rms,
                zeroCrossingRate = zcr,
                bassRatio = bassRatio,
                estimatedBpm = bpm
            )
        }

        fun classifyDeterministic(
            trackId: Long,
            title: String,
            artist: String,
            album: String,
            genre: String,
            durationMs: Long = 180_000L,
            acoustic: AcousticFeatureVector? = null
        ): MoodAnalysisResult {
            val text = "$title $artist $album $genre".lowercase()

            val keywordMood: MuzikMood? = when {
                listOf("heartbreak", "broken", "ex ", "goodbye", "without you", "miss you", "hurt", "betray", "leave me", "cry", "tears", "breakup").any { it in text } ->
                    MuzikMood.HEARTBREAK
                listOf("alone", "lonely", "solitude", "empty", "nobody", "myself", "quiet", "echo", "hollow").any { it in text } ->
                    MuzikMood.ALONE
                listOf("sad", "blue", "melanchol", "sorrow", "pain", "rain", "grief", "faded", "grey", "gray", "slowed").any { it in text } ->
                    MuzikMood.SAD
                listOf("dance", "club", "party", "edm", "house", "techno", "disco", "rave", "remix", "floor", "dj", "electro").any { it in text } ->
                    MuzikMood.DANCE
                listOf("bounce", "bouncy", "afrobeat", "amapiano", "groove", "funk", "vibe", "shake", "lagos", "jam", "hip hop", "hip-hop").any { it in text } ->
                    MuzikMood.BOUNCY
                listOf("happy", "joy", "sunshine", "smile", "celebrat", "good day", "bright", "summer", "love", "golden", "bliss", "feel good", "pop").any { it in text } ->
                    MuzikMood.HAPPY
                listOf("workout", "gym", "hype", "beast", "run", "power", "rage", "trap", "drill", "metal", "rock", "fire", "lit").any { it in text } ->
                    MuzikMood.WORKOUT
                listOf("focus", "study", "classical", "piano", "instrumental", "orchestra", "ambient", "meditat", "zen", "reading").any { it in text } ->
                    MuzikMood.FOCUS
                listOf("midnight", "night", "3am", "2am", "moon", "dark", "neon", "drive", "velvet", "after hours", "nocturne").any { it in text } ->
                    MuzikMood.LATE_NIGHT
                listOf("chill", "lo-fi", "lofi", "acoustic", "soul", "jazz", "r&b", "rnb", "smooth", "breeze", "sunday", "coffee").any { it in text } ->
                    MuzikMood.CHILL
                else -> null
            }

            val mood = keywordMood ?: if (acoustic != null) {
                when {
                    acoustic.estimatedBpm >= 126 && acoustic.rmsEnergy > 0.22f -> MuzikMood.WORKOUT
                    acoustic.estimatedBpm >= 118 && acoustic.bassRatio > 0.42f -> MuzikMood.DANCE
                    acoustic.estimatedBpm in 98..122 && acoustic.bassRatio > 0.36f -> MuzikMood.BOUNCY
                    acoustic.rmsEnergy > 0.19f && acoustic.zeroCrossingRate > 0.08f -> MuzikMood.HAPPY
                    acoustic.rmsEnergy < 0.09f && acoustic.estimatedBpm < 88 -> MuzikMood.ALONE
                    acoustic.rmsEnergy < 0.12f && acoustic.zeroCrossingRate < 0.055f -> MuzikMood.SAD
                    acoustic.estimatedBpm in 78..104 && acoustic.bassRatio > 0.30f -> MuzikMood.LATE_NIGHT
                    acoustic.rmsEnergy < 0.14f -> MuzikMood.FOCUS
                    else -> MuzikMood.CHILL
                }
            } else {
                val buckets = listOf(
                    MuzikMood.BOUNCY,
                    MuzikMood.CHILL,
                    MuzikMood.HAPPY,
                    MuzikMood.LATE_NIGHT,
                    MuzikMood.DANCE,
                    MuzikMood.FOCUS,
                    MuzikMood.SAD,
                    MuzikMood.ALONE
                )
                val hash = abs((title.hashCode() * 31) + artist.hashCode() + (durationMs / 1000L).toInt())
                buckets[hash % buckets.size]
            }

            val bpm = acoustic?.estimatedBpm ?: run {
                val range = mood.targetBpmRange
                val span = (range.last - range.first).coerceAtLeast(1)
                range.first + (abs(title.hashCode()) % span)
            }

            return MoodAnalysisResult(trackId = trackId, mood = mood, bpm = bpm)
        }
    }
}
