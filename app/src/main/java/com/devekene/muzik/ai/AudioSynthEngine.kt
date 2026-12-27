package com.devekene.muzik.ai

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.compose.runtime.Immutable
import com.devekene.muzik.data.model.AudioTrack as MuzikAudioTrack
import com.devekene.muzik.data.model.MasteringProfile
import com.devekene.muzik.data.repository.MuzikRepository
import com.devekene.muzik.playback.LrcParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

private const val TAG = "AudioSynthEngine"
const val STUDIO_MIX_SAMPLE_RATE = 44100

enum class StudioSoundPad(
    val id: String,
    val label: String,
    val description: String,
    val previewMidi: Int
) {
    WARM_RHODES("rhodes", "Warm Rhodes", "Soulful electric piano chords", 60),
    SUB_808("sub808", "808 Sub Bass", "Deep punchy low-end bass", 36),
    LOFI_KIT("drums", "Studio Drums", "Kick, crisp snare & hi-hat groove", 48),
    ANALOG_LEAD("lead", "Analog Synth", "Warm expressive synth melody", 67),
    ACOUSTIC_PLUCK("pluck", "Pluck Strings", "Bright rhythmic harmonic pluck", 64),
    AMBIENT_PAD("pad", "Ambient Pad", "Lush atmospheric stereo bed", 57)
}

enum class StudioExportFormat(val label: String, val extension: String, val mimeType: String) {
    WAV("WAV Lossless", "wav", "audio/wav"),
    M4A("M4A (AAC)", "m4a", "audio/mp4"),
    STEMS("4 Stems (WAV)", "wav", "audio/wav")
}

@Immutable
data class StudioMixSettings(
    val voiceGain: Float = 1.0f,
    val chordsGain: Float = 1.0f,
    val bassGain: Float = 1.0f,
    val drumsGain: Float = 1.0f,
    val voiceMuted: Boolean = false,
    val chordsMuted: Boolean = false,
    val bassMuted: Boolean = false,
    val drumsMuted: Boolean = false,
    val soloTrack: String? = null,
    val vocalReverb: Float = 0.28f,
    val vocalPitchWarmth: Float = 0.35f,
    val masteringProfile: MasteringProfile = MasteringProfile.STUDIO_REFERENCE
) {
    fun effectiveGain(trackKey: String): Float {
        if (soloTrack != null) {
            return if (soloTrack == trackKey) rawGain(trackKey) else 0f
        }
        return if (isMuted(trackKey)) 0f else rawGain(trackKey)
    }

    private fun rawGain(trackKey: String): Float = when (trackKey) {
        "voice" -> voiceGain
        "chords" -> chordsGain
        "bass" -> bassGain
        "drums" -> drumsGain
        else -> 1f
    }

    private fun isMuted(trackKey: String): Boolean = when (trackKey) {
        "voice" -> voiceMuted
        "chords" -> chordsMuted
        "bass" -> bassMuted
        "drums" -> drumsMuted
        else -> false
    }
}

class StudioStemTracks(
    val totalSamples: Int,
    val voice: DoubleArray,
    val chords: DoubleArray,
    val bass: DoubleArray,
    val drums: DoubleArray,
    val hasVoice: Boolean
)

data class ExportedAudioResult(
    val displayLocation: String,
    val contentUri: Uri,
    val libraryTrack: MuzikAudioTrack,
    val exportedStemCount: Int = 0
)

fun midiToFrequencyHz(midiNote: Int): Double {
    return 440.0 * 2.0.pow((midiNote - 69) / 12.0)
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

class AudioSynthEngine {

    private val previewScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var previewJob: Job? = null
    private var activeTrack: AudioTrack? = null

    private val _isMixPlaying = MutableStateFlow(false)
    val isMixPlaying: StateFlow<Boolean> = _isMixPlaying.asStateFlow()

    fun playPadPreview(pad: StudioSoundPad) {
        stopPlayback()
        previewJob = previewScope.launch {
            val durationSamples = (STUDIO_MIX_SAMPLE_RATE * 0.85).toInt()
            val mix = DoubleArray(durationSamples)
            val freq = midiToFrequencyHz(pad.previewMidi)
            val rng = Random(pad.ordinal + 42)

            for (i in 0 until durationSamples) {
                val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                val sample = when (pad) {
                    StudioSoundPad.WARM_RHODES -> {
                        val env = exp(-t * 3.2) * (1.0 - exp(-t * 90.0))
                        val f2 = midiToFrequencyHz(pad.previewMidi + 4)
                        val f3 = midiToFrequencyHz(pad.previewMidi + 7)
                        (sin(2 * PI * freq * t) + 0.55 * sin(2 * PI * f2 * t) + 0.45 * sin(2 * PI * f3 * t) +
                            0.25 * sin(2 * PI * freq * 2.0 * t) * exp(-t * 8.0)) * env * 0.42
                    }
                    StudioSoundPad.SUB_808 -> {
                        val pitchSweep = 1.0 + 1.8 * exp(-t * 28.0)
                        val env = exp(-t * 3.8) * (1.0 - exp(-t * 140.0))
                        tanh(sin(2 * PI * freq * pitchSweep * t) * 1.45) * env * 0.72
                    }
                    StudioSoundPad.LOFI_KIT -> {
                        val kickEnv = exp(-t * 14.0)
                        val kickFreq = 46.0 + 95.0 * exp(-t * 34.0)
                        val kick = sin(2 * PI * kickFreq * t) * kickEnv
                        val snareT = t - 0.35
                        val snare = if (snareT >= 0.0) {
                            (rng.nextDouble(-1.0, 1.0) * 0.65 + sin(2 * PI * 195.0 * snareT) * 0.35) * exp(-snareT * 18.0)
                        } else 0.0
                        (kick * 0.75 + snare * 0.65)
                    }
                    StudioSoundPad.ANALOG_LEAD -> {
                        val env = exp(-t * 2.4) * (1.0 - exp(-t * 60.0))
                        val s1 = sin(2 * PI * freq * t) + 0.38 * sin(2 * PI * freq * 2.0 * t) + 0.18 * sin(2 * PI * freq * 3.0 * t)
                        val s2 = sin(2 * PI * (freq * 1.004) * t)
                        (s1 + s2 * 0.5) * env * 0.36
                    }
                    StudioSoundPad.ACOUSTIC_PLUCK -> {
                        val env = exp(-t * 5.2) * (1.0 - exp(-t * 180.0))
                        (sin(2 * PI * freq * t) + 0.48 * sin(2 * PI * freq * 2.0 * t) * exp(-t * 9.0) +
                            0.22 * sin(2 * PI * freq * 3.0 * t) * exp(-t * 14.0)) * env * 0.48
                    }
                    StudioSoundPad.AMBIENT_PAD -> {
                        val env = (1.0 - exp(-t * 4.5)) * exp(-t * 1.3)
                        val f3 = midiToFrequencyHz(pad.previewMidi + 7)
                        val f5 = midiToFrequencyHz(pad.previewMidi + 12)
                        (sin(2 * PI * freq * t) + 0.7 * sin(2 * PI * f3 * t) + 0.55 * sin(2 * PI * f5 * t)) * env * 0.35
                    }
                }
                mix[i] = sample
            }

            val pcm16 = ShortArray(durationSamples) { idx ->
                (tanh(mix[idx]) * Short.MAX_VALUE * 0.9).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            playPcmBuffer(pcm16, STUDIO_MIX_SAMPLE_RATE, trackState = false)
        }
    }

    fun synthesizeStemTracks(
        blueprint: AiSongBlueprint,
        selectedPads: Set<StudioSoundPad>,
        voicePcm22k: ShortArray?,
        sampledLoopPcm22k: ShortArray? = null,
        chordSteps: List<Int>? = null
    ): StudioStemTracks {
        val activePads = selectedPads.ifEmpty {
            setOf(StudioSoundPad.WARM_RHODES, StudioSoundPad.LOFI_KIT)
        }

        val bpm = blueprint.bpm.coerceIn(65, 160)
        val secondsPerBeat = 60.0 / bpm
        val stepDurationSec = secondsPerBeat / 4.0
        val totalBeats = 32
        val totalSteps = totalBeats * 4
        val baseInstrumentalSamples = (totalSteps * stepDurationSec * STUDIO_MIX_SAMPLE_RATE).toInt()
        val upsampledVoice = voicePcm22k?.let { upsample22kTo44k(it) }
        val upsampledLoop = sampledLoopPcm22k?.takeIf { it.isNotEmpty() }?.let { upsample22kTo44k(it) }
        val totalSamples = maxOf(baseInstrumentalSamples, upsampledVoice?.size ?: 0)

        val voiceBuf = DoubleArray(totalSamples)
        val chordsBuf = DoubleArray(totalSamples)
        val bassBuf = DoubleArray(totalSamples)
        val drumsBuf = DoubleArray(totalSamples)

        val samplesPerStep = (stepDurationSec * STUDIO_MIX_SAMPLE_RATE).toInt().coerceAtLeast(1)
        val samplesPerChord = samplesPerStep * 16
        val rng = Random(blueprint.title.hashCode())

        val useChords = activePads.contains(StudioSoundPad.WARM_RHODES) ||
            activePads.contains(StudioSoundPad.AMBIENT_PAD) ||
            activePads.contains(StudioSoundPad.ACOUSTIC_PLUCK)
        val useBass = activePads.contains(StudioSoundPad.SUB_808) || activePads.contains(StudioSoundPad.LOFI_KIT)
        val useDrums = activePads.contains(StudioSoundPad.LOFI_KIT) || activePads.contains(StudioSoundPad.SUB_808)
        val useLead = activePads.contains(StudioSoundPad.ANALOG_LEAD) ||
            activePads.contains(StudioSoundPad.ACOUSTIC_PLUCK) ||
            activePads.contains(StudioSoundPad.WARM_RHODES)

        val chords = blueprint.chordMidiNotes.ifEmpty { listOf(48, 53, 55, 51) }
        val melody = blueprint.melodyMidiNotes.ifEmpty { List(16) { 0 } }

        // 1. Chords layer
        if (useChords) {
            val isAmbient = activePads.contains(StudioSoundPad.AMBIENT_PAD)
            var cursor = 0
            var chordIndex = 0
            while (cursor < totalSamples) {
                val rootMidi = chords[chordIndex % chords.size]
                val triad = listOf(
                    midiToFrequencyHz(rootMidi + 12),
                    midiToFrequencyHz(rootMidi + 15),
                    midiToFrequencyHz(rootMidi + 19),
                    midiToFrequencyHz(rootMidi + 22)
                )
                val len = minOf(samplesPerChord, totalSamples - cursor)
                for (i in 0 until len) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val attack = if (isAmbient) 1.0 - exp(-t * 5.0) else 1.0 - exp(-t * 65.0)
                    val decay = if (isAmbient) exp(-t * 0.55) else exp(-t * 1.35)
                    val env = attack * decay
                    var v = 0.0
                    for (f in triad) {
                        v += sin(2 * PI * f * t)
                    }
                    chordsBuf[cursor + i] += v * env * 0.11
                }
                cursor += samplesPerChord
                chordIndex++
            }
        }

        // 2. Drums + Bass + Lead Melody
        for (step in 0 until totalSteps) {
            val stepStart = step * samplesPerStep
            if (stepStart >= totalSamples) break
            val patternIdx = step % 16
            val chordIdx = (step / 16) % chords.size
            val rootBassMidi = (chords[chordIdx] - 12).coerceIn(28, 48)

            if (useDrums && blueprint.kickSteps[patternIdx] == 1) {
                val kickLen = minOf((STUDIO_MIX_SAMPLE_RATE * 0.42).toInt(), totalSamples - stepStart)
                val bassFreq = midiToFrequencyHz(rootBassMidi)
                for (i in 0 until kickLen) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val kickEnv = exp(-t * 11.5) * (1.0 - exp(-t * 180.0))
                    val sweepFreq = 45.0 + 95.0 * exp(-t * 36.0)
                    drumsBuf[stepStart + i] += sin(2 * PI * sweepFreq * t) * kickEnv * 0.42
                    if (useBass) {
                        bassBuf[stepStart + i] += sin(2 * PI * bassFreq * t) * exp(-t * 4.5) * 0.28
                    }
                }
            } else if (useBass && patternIdx == 0) {
                val bassLen = minOf(samplesPerStep * 4, totalSamples - stepStart)
                val bassFreq = midiToFrequencyHz(rootBassMidi)
                for (i in 0 until bassLen) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val env = exp(-t * 3.8) * (1.0 - exp(-t * 120.0))
                    bassBuf[stepStart + i] += sin(2 * PI * bassFreq * t) * env * 0.30
                }
            }

            if (useDrums && blueprint.snareSteps[patternIdx] == 1) {
                val snareLen = minOf((STUDIO_MIX_SAMPLE_RATE * 0.22).toInt(), totalSamples - stepStart)
                for (i in 0 until snareLen) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val env = exp(-t * 20.0)
                    val noise = rng.nextDouble(-1.0, 1.0)
                    val body = sin(2 * PI * 185.0 * t) * exp(-t * 28.0)
                    drumsBuf[stepStart + i] += (noise * 0.55 + body * 0.45) * env * 0.26
                }
            }

            if (useDrums && blueprint.hiHatSteps[patternIdx] == 1) {
                val hatLen = minOf((STUDIO_MIX_SAMPLE_RATE * 0.075).toInt(), totalSamples - stepStart)
                var prev = 0.0
                for (i in 0 until hatLen) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val env = exp(-t * 52.0)
                    val white = rng.nextDouble(-1.0, 1.0)
                    val highPassed = white - prev
                    prev = white * 0.85
                    drumsBuf[stepStart + i] += highPassed * env * 0.14
                }
            }

            val note = melody[patternIdx]
            if (useLead && note > 0) {
                val noteLen = minOf((samplesPerStep * 1.7).toInt(), totalSamples - stepStart)
                val f = midiToFrequencyHz(note)
                val isPluck = activePads.contains(StudioSoundPad.ACOUSTIC_PLUCK)
                for (i in 0 until noteLen) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val attack = 1.0 - exp(-t * 95.0)
                    val decay = if (isPluck) exp(-t * 7.5) else exp(-t * 4.2)
                    val tone = sin(2 * PI * f * t) +
                        0.32 * sin(2 * PI * f * 2.0 * t) * exp(-t * 6.0) +
                        0.12 * sin(2 * PI * f * 3.0 * t) * exp(-t * 10.0)
                    chordsBuf[stepStart + i] += tone * attack * decay * 0.22
                }
            }
            // Optional 16-step interactive chord stab triggers
            if (useChords && chordSteps != null && chordSteps.size == 16 && chordSteps[patternIdx] == 1) {
                val stabLen = minOf((samplesPerStep * 1.4).toInt(), totalSamples - stepStart)
                val rootMidi = chords[chordIdx]
                val f1 = midiToFrequencyHz(rootMidi + 12)
                val f2 = midiToFrequencyHz(rootMidi + 19)
                for (i in 0 until stabLen) {
                    val t = i.toDouble() / STUDIO_MIX_SAMPLE_RATE
                    val env = (1.0 - exp(-t * 110.0)) * exp(-t * 6.5)
                    chordsBuf[stepStart + i] += (sin(2 * PI * f1 * t) + 0.65 * sin(2 * PI * f2 * t)) * env * 0.14
                }
            }
        }

        // 2b. Optional Sampled Audio Loop Layer (from Audio Trimmer)
        if (upsampledLoop != null && upsampledLoop.isNotEmpty()) {
            val peak = upsampledLoop.maxOfOrNull { abs(it.toInt()) }?.coerceAtLeast(1) ?: 1
            val norm = (0.38 * Short.MAX_VALUE / peak.toDouble()).coerceAtMost(1.8)
            val loopLen = upsampledLoop.size
            for (i in 0 until totalSamples) {
                val sample = (upsampledLoop[i % loopLen].toDouble() / Short.MAX_VALUE) * norm
                chordsBuf[i] += sample
            }
        }

        // 3. Normalized Voice stem
        val hasVoice = upsampledVoice != null && upsampledVoice.isNotEmpty()
        if (hasVoice && upsampledVoice != null) {
            val peak = upsampledVoice.maxOfOrNull { abs(it.toInt()) }?.coerceAtLeast(1) ?: 1
            val norm = (0.76 * Short.MAX_VALUE / peak.toDouble()).coerceAtMost(2.5)
            for (i in upsampledVoice.indices) {
                voiceBuf[i] = (upsampledVoice[i].toDouble() / Short.MAX_VALUE) * norm
            }
        }

        return StudioStemTracks(
            totalSamples = totalSamples,
            voice = voiceBuf,
            chords = chordsBuf,
            bass = bassBuf,
            drums = drumsBuf,
            hasVoice = hasVoice
        )
    }

    fun renderStemsToPcm16(
        stems: StudioStemTracks,
        settings: StudioMixSettings = StudioMixSettings()
    ): ShortArray {
        val total = stems.totalSamples
        val mix = DoubleArray(total)

        val vGain = settings.effectiveGain("voice").toDouble()
        val cGain = settings.effectiveGain("chords").toDouble()
        val bGain = settings.effectiveGain("bass").toDouble()
        val dGain = settings.effectiveGain("drums").toDouble()

        val reverbAmt = settings.vocalReverb.coerceIn(0f, 1f).toDouble()
        val warmthAmt = settings.vocalPitchWarmth.coerceIn(0f, 1f).toDouble()

        // Multi-tap room reverb delays for vocal polish
        val tap1 = (STUDIO_MIX_SAMPLE_RATE * 0.043).toInt()
        val tap2 = (STUDIO_MIX_SAMPLE_RATE * 0.091).toInt()
        val tap3 = (STUDIO_MIX_SAMPLE_RATE * 0.157).toInt()
        val tap4 = (STUDIO_MIX_SAMPLE_RATE * 0.223).toInt()

        var prevVoice = 0.0
        var voiceLp = 0.0
        var masterLow = 0.0
        var masterPrev = 0.0
        val duckFactor = if (stems.hasVoice && vGain > 0.05) 0.82 else 1.0

        for (i in 0 until total) {
            val inst = (stems.chords[i] * cGain + stems.bass[i] * bGain + stems.drums[i] * dGain) * duckFactor
            var vocal = 0.0
            if (stems.hasVoice && vGain > 0.001) {
                val dry = stems.voice[i]
                // Pitch polish / harmonic warmth + subtle high presence
                voiceLp = voiceLp * 0.92 + dry * 0.08
                val presence = dry - prevVoice
                prevVoice = dry
                val polished = dry + (tanh(dry * 1.6) * 0.24 + voiceLp * 0.18 + presence * 0.12) * warmthAmt

                // 4-tap algorithmic vocal reverb
                val rev = if (reverbAmt > 0.01) {
                    val r1 = if (i >= tap1) stems.voice[i - tap1] * 0.42 else 0.0
                    val r2 = if (i >= tap2) stems.voice[i - tap2] * 0.30 else 0.0
                    val r3 = if (i >= tap3) stems.voice[i - tap3] * 0.20 else 0.0
                    val r4 = if (i >= tap4) stems.voice[i - tap4] * 0.12 else 0.0
                    (r1 + r2 + r3 + r4) * reverbAmt
                } else 0.0

                vocal = (polished + rev) * vGain
            }

            var sample = inst + vocal

            // Mastering stage
            sample = when (settings.masteringProfile) {
                MasteringProfile.OFF -> sample
                MasteringProfile.STUDIO_REFERENCE -> {
                    val air = sample - masterPrev
                    tanh((sample * 1.08 + air * 0.12))
                }
                MasteringProfile.WARM_ANALOG -> {
                    masterLow = masterLow * 0.96 + sample * 0.04
                    tanh((sample + masterLow * 0.22) * 1.28) * 0.94
                }
                MasteringProfile.CLUB_PUNCH -> {
                    masterLow = masterLow * 0.96 + sample * 0.04
                    val air = sample - masterPrev
                    tanh((sample + masterLow * 0.36 + air * 0.10) * 1.22) * 0.96
                }
            }
            masterPrev = sample
            mix[i] = sample
        }

        return ShortArray(total) { i ->
            val limited = tanh(mix[i] * 1.12)
            (limited * Short.MAX_VALUE * 0.92).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    fun renderMixPcm16(
        blueprint: AiSongBlueprint,
        selectedPads: Set<StudioSoundPad>,
        voicePcm22k: ShortArray?,
        mixSettings: StudioMixSettings = StudioMixSettings()
    ): ShortArray {
        val stems = synthesizeStemTracks(blueprint, selectedPads, voicePcm22k)
        return renderStemsToPcm16(stems, mixSettings)
    }

    suspend fun writePcm16ToWav(pcm16: ShortArray, outputFile: File): Long = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        val pcmBytes = shortsToLittleEndianBytes(pcm16)
        val header = buildWavHeader(
            pcmDataSizeBytes = pcmBytes.size,
            sampleRate = STUDIO_MIX_SAMPLE_RATE,
            channels = 1,
            bitsPerSample = 16
        )
        FileOutputStream(outputFile).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
        (pcm16.size * 1000L) / STUDIO_MIX_SAMPLE_RATE
    }

    suspend fun synthesizeMixToWav(
        blueprint: AiSongBlueprint,
        selectedPads: Set<StudioSoundPad>,
        voicePcm22k: ShortArray?,
        outputFile: File,
        mixSettings: StudioMixSettings = StudioMixSettings(),
        sampledLoopPcm22k: ShortArray? = null,
        chordSteps: List<Int>? = null
    ): Pair<StudioStemTracks, Long> = withContext(Dispatchers.IO) {
        val stems = synthesizeStemTracks(
            blueprint = blueprint,
            selectedPads = selectedPads,
            voicePcm22k = voicePcm22k,
            sampledLoopPcm22k = sampledLoopPcm22k,
            chordSteps = chordSteps
        )
        val pcm16 = renderStemsToPcm16(stems, mixSettings)
        val durationMs = writePcm16ToWav(pcm16, outputFile)
        stems to durationMs
    }

    suspend fun remixStemsToWav(
        stems: StudioStemTracks,
        mixSettings: StudioMixSettings,
        outputFile: File
    ): Long = withContext(Dispatchers.IO) {
        val pcm16 = renderStemsToPcm16(stems, mixSettings)
        writePcm16ToWav(pcm16, outputFile)
    }

    fun togglePlayMixWav(wavFile: File) {
        if (_isMixPlaying.value) {
            stopPlayback()
            return
        }
        if (!wavFile.exists()) return
        stopPlayback()
        previewJob = previewScope.launch {
            val allBytes = runCatching { wavFile.readBytes() }.getOrNull() ?: return@launch
            if (allBytes.size <= 44) return@launch
            val pcmBytes = allBytes.copyOfRange(44, allBytes.size)
            val shorts = ShortArray(pcmBytes.size / 2) { idx ->
                val lo = pcmBytes[idx * 2].toInt() and 0xff
                val hi = pcmBytes[idx * 2 + 1].toInt() shl 8
                (hi or lo).toShort()
            }
            playPcmBuffer(shorts, STUDIO_MIX_SAMPLE_RATE, trackState = true)
        }
    }

    private suspend fun playPcmBuffer(samples: ShortArray, sampleRate: Int, trackState: Boolean) {
        val pcmBytes = shortsToLittleEndianBytes(samples)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcmBytes.size.coerceAtLeast(4096))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack init failed", e)
            if (trackState) _isMixPlaying.value = false
            return
        }

        activeTrack = track
        if (trackState) _isMixPlaying.value = true
        try {
            track.write(pcmBytes, 0, pcmBytes.size)
            track.play()
            val durationMs = (samples.size * 1000L) / sampleRate
            val startTime = System.currentTimeMillis()
            while (previewScope.isActive && System.currentTimeMillis() - startTime < durationMs + 150L) {
                delay(100L)
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
            if (activeTrack === track) activeTrack = null
            if (trackState) _isMixPlaying.value = false
        }
    }

    fun stopPlayback() {
        previewJob?.cancel()
        previewJob = null
        runCatching { activeTrack?.stop() }
        runCatching { activeTrack?.release() }
        activeTrack = null
        _isMixPlaying.value = false
    }

    /**
     * Hardware/OS AAC encoding to .m4a via MediaCodec + MediaMuxer.
     */
    private fun encodePcm16ToM4a(pcm16: ShortArray, sampleRate: Int, outFile: File): Boolean {
        return runCatching {
            val pcmBytes = shortsToLittleEndianBytes(pcm16)
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            var muxerStarted = false
            val bufferInfo = MediaCodec.BufferInfo()
            var inputOffset = 0
            var inputDone = false
            var outputDone = false
            var totalSamplesFed = 0L

            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            inBuf?.clear()
                            val remaining = pcmBytes.size - inputOffset
                            if (remaining <= 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    (totalSamplesFed * 1_000_000L) / sampleRate,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val chunk = minOf(remaining, inBuf?.capacity() ?: 4096)
                                inBuf?.put(pcmBytes, inputOffset, chunk)
                                val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                                codec.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                                inputOffset += chunk
                                totalSamplesFed += chunk / 2
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                            ) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
                if (muxerStarted) runCatching { muxer.stop() }
                runCatching { muxer.release() }
            }
            outFile.exists() && outFile.length() > 1024L
        }.getOrElse {
            Log.w(TAG, "M4A encode unavailable, falling back to WAV", it)
            false
        }
    }

    suspend fun exportAndDownloadTrack(
        context: Context,
        repository: MuzikRepository,
        sourceWavFile: File,
        stems: StudioStemTracks?,
        mixSettings: StudioMixSettings,
        exportFormat: StudioExportFormat,
        blueprint: AiSongBlueprint,
        durationMs: Long
    ): ExportedAudioResult = withContext(Dispatchers.IO) {
        val safeName = blueprint.title
            .replace(Regex("[^A-Za-z0-9_\\- ]"), "")
            .trim()
            .ifBlank { "Muzik_Generated_Track" }
            .replace(' ', '_')
        val ts = System.currentTimeMillis()

        // If M4A requested, transcode rendered PCM16 into temp M4A first
        var fileToExport = sourceWavFile
        var actualExt = "wav"
        var actualMime = "audio/wav"
        var actualFormatLabel = "WAV"

        if (exportFormat == StudioExportFormat.M4A) {
            val pcm16 = if (stems != null) {
                renderStemsToPcm16(stems, mixSettings)
            } else {
                val raw = sourceWavFile.readBytes()
                val body = if (raw.size > 44) raw.copyOfRange(44, raw.size) else raw
                ShortArray(body.size / 2) { idx ->
                    val lo = body[idx * 2].toInt() and 0xff
                    val hi = body[idx * 2 + 1].toInt() shl 8
                    (hi or lo).toShort()
                }
            }
            val m4aTemp = File(context.cacheDir, "${safeName}_$ts.m4a")
            if (encodePcm16ToM4a(pcm16, STUDIO_MIX_SAMPLE_RATE, m4aTemp)) {
                fileToExport = m4aTemp
                actualExt = "m4a"
                actualMime = "audio/mp4"
                actualFormatLabel = "M4A"
            }
        }

        val fileName = "${safeName}_$ts.$actualExt"
        val (savedUri, displayLocation) = saveFileToMusicStore(
            context = context,
            sourceFile = fileToExport,
            fileName = fileName,
            mimeType = actualMime,
            title = blueprint.title,
            album = "Generate Music Creations",
            subFolder = "Muzik Studio",
            durationMs = durationMs
        )

        var stemsExported = 0
        if (exportFormat == StudioExportFormat.STEMS && stems != null) {
            val stemEntries = buildList {
                if (stems.hasVoice) add("Vocals" to stems.voice)
                add("Chords_Melody" to stems.chords)
                add("Bass" to stems.bass)
                add("Drums" to stems.drums)
            }
            stemEntries.forEach { (stemName, data) ->
                val pcm = ShortArray(data.size) { idx ->
                    (tanh(data[idx] * 1.1) * Short.MAX_VALUE * 0.92).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }
                val tempStem = File(context.cacheDir, "${safeName}_${stemName}_$ts.wav")
                writePcm16ToWav(pcm, tempStem)
                saveFileToMusicStore(
                    context = context,
                    sourceFile = tempStem,
                    fileName = "${safeName}_${stemName}_$ts.wav",
                    mimeType = "audio/wav",
                    title = "${blueprint.title} ($stemName)",
                    album = "Muzik Stems",
                    subFolder = "Muzik Studio/Stems",
                    durationMs = durationMs
                )
                tempStem.delete()
                stemsExported++
            }
        }

        val syncedLrc = LrcParser.buildSyncedLrcFromPlainLyrics(blueprint.lyrics, durationMs)
        val libraryTrack = repository.addAiGeneratedTrack(
            uriString = savedUri.toString(),
            title = blueprint.title,
            genre = blueprint.style,
            durationMs = durationMs,
            formatLabel = actualFormatLabel,
            mimeType = actualMime,
            lrcLyrics = syncedLrc.ifBlank { null }
        )

        ExportedAudioResult(
            displayLocation = if (stemsExported > 0) {
                "$displayLocation + $stemsExported stem WAVs"
            } else {
                displayLocation
            },
            contentUri = savedUri,
            libraryTrack = libraryTrack,
            exportedStemCount = stemsExported
        )
    }

    private fun saveFileToMusicStore(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        title: String,
        album: String,
        subFolder: String,
        durationMs: Long
    ): Pair<Uri, String> {
        var savedUri: Uri? = null
        var displayLocation = "Music/$subFolder/$fileName"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, "Muzik Studio")
                put(MediaStore.Audio.Media.ALBUM, album)
                put(MediaStore.Audio.Media.DURATION, durationMs)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$subFolder")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val insertedUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (insertedUri != null) {
                resolver.openOutputStream(insertedUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(insertedUri, values, null, null)
                savedUri = insertedUri
            }
        }

        if (savedUri == null) {
            val fallbackDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
                subFolder
            ).apply { mkdirs() }
            val destFile = File(fallbackDir, fileName)
            sourceFile.copyTo(destFile, overwrite = true)
            savedUri = Uri.fromFile(destFile)
            displayLocation = destFile.name
        }

        return savedUri to displayLocation
    }

    private fun upsample22kTo44k(input: ShortArray): ShortArray {
        if (input.isEmpty()) return ShortArray(0)
        val out = ShortArray(input.size * 2)
        for (i in input.indices) {
            val curr = input[i].toInt()
            val next = if (i + 1 < input.size) input[i + 1].toInt() else curr
            out[i * 2] = curr.toShort()
            out[i * 2 + 1] = ((curr + next) / 2).toShort()
        }
        return out
    }

    fun release() {
        stopPlayback()
        previewScope.cancel()
    }
}
