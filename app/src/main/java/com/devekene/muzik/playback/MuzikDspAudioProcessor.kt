package com.devekene.muzik.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.devekene.muzik.data.model.MasteringProfile
import com.devekene.muzik.data.model.StemMixState
import com.devekene.muzik.data.model.VisualizerFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

@OptIn(UnstableApi::class)
class MuzikDspAudioProcessor : BaseAudioProcessor() {

    private val _visualizerFrame = MutableStateFlow(VisualizerFrame())
    val visualizerFrame: StateFlow<VisualizerFrame> = _visualizerFrame.asStateFlow()

    @Volatile
    private var stemMix: StemMixState = StemMixState()

    @Volatile
    private var replayGainEnabled: Boolean = false

    @Volatile
    private var targetLufs: Float = -14f

    @Volatile
    private var masteringProfile: MasteringProfile = MasteringProfile.OFF

    // 1st-order crossover states (stereo)
    private var lpBassL = 0f
    private var lpBassR = 0f
    private var lpVocalHiL = 0f
    private var lpVocalHiR = 0f
    private var prevSampleL = 0f
    private var prevSampleR = 0f
    private var transientEnv = 0f
    private var rmsEnvelope = 0.08f
    private var agcGain = 1.0f

    // Mastering tone states
    private var masterLowL = 0f
    private var masterLowR = 0f
    private var masterPrevL = 0f
    private var masterPrevR = 0f

    // Visualizer smoothing state
    private val smoothedBands = FloatArray(24) { 0.04f }
    private var smoothedBeat = 0f
    private var lastFrameEmitMs = 0L

    fun updateStemMix(state: StemMixState) {
        stemMix = state
    }

    fun updateReplayGain(enabled: Boolean, targetLufsDb: Float) {
        replayGainEnabled = enabled
        targetLufs = targetLufsDb.coerceIn(-20f, -9f)
    }

    fun updateMasteringProfile(profile: MasteringProfile) {
        masteringProfile = profile
    }

    fun resetVisualizerToIdle() {
        smoothedBands.fill(0.03f)
        smoothedBeat = 0f
        _visualizerFrame.value = VisualizerFrame()
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        lpBassL = 0f
        lpBassR = 0f
        lpVocalHiL = 0f
        lpVocalHiR = 0f
        prevSampleL = 0f
        prevSampleR = 0f
        transientEnv = 0f
        masterLowL = 0f
        masterLowR = 0f
        masterPrevL = 0f
        masterPrevR = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val outputBuffer = replaceOutputBuffer(remaining)

        val totalShorts = remaining / 2
        val pcmIn = ShortArray(totalShorts)
        val shortView = inputBuffer.asShortBuffer()
        shortView.get(pcmIn)
        inputBuffer.position(inputBuffer.position() + remaining)

        val processed = processPcmBuffer(
            samples = pcmIn,
            channels = channels,
            sampleRate = sampleRate,
            emitVisualizer = true
        )

        val outShortView = outputBuffer.asShortBuffer()
        outShortView.put(processed)
        outputBuffer.position(0)
        outputBuffer.limit(remaining)
    }

    /**
     * Pure PCM16 DSP pipeline usable both in live ExoPlayer playback and unit tests.
     */
    fun processPcmBuffer(
        samples: ShortArray,
        channels: Int,
        sampleRate: Int,
        emitVisualizer: Boolean = false
    ): ShortArray {
        val out = ShortArray(samples.size)
        val frames = samples.size / channels.coerceAtLeast(1)
        if (frames <= 0) return out

        val mix = stemMix
        val vGain = mix.effectiveVocalsGain()
        val dGain = mix.effectiveDrumsGain()
        val bGain = mix.effectiveBassGain()
        val iGain = mix.effectiveInstrumentsGain()
        val stemsActive = abs(vGain - 1f) > 0.01f ||
            abs(dGain - 1f) > 0.01f ||
            abs(bGain - 1f) > 0.01f ||
            abs(iGain - 1f) > 0.01f

        val rgEnabled = replayGainEnabled
        val rgTarget = targetLufs
        val master = masteringProfile

        // Filter coefficients tuned to sample rate
        val bassAlpha = (1.0 - exp(-2.0 * PI * 210.0 / sampleRate)).toFloat().coerceIn(0.005f, 0.5f)
        val vocalHiAlpha = (1.0 - exp(-2.0 * PI * 3800.0 / sampleRate)).toFloat().coerceIn(0.05f, 0.85f)
        val masterLowAlpha = (1.0 - exp(-2.0 * PI * 140.0 / sampleRate)).toFloat().coerceIn(0.003f, 0.4f)

        val monoAnalysis = if (emitVisualizer) FloatArray(minOf(frames, 512)) else null
        var analysisCount = 0
        val analysisStride = if (frames > 512) frames / 512 else 1

        var blockSqSum = 0.0

        for (f in 0 until frames) {
            val baseIdx = f * channels
            var l = samples[baseIdx] / 32768f
            var r = if (channels > 1) samples[baseIdx + 1] / 32768f else l

            if (stemsActive) {
                // Crossover decomposition
                lpBassL += bassAlpha * (l - lpBassL)
                lpBassR += bassAlpha * (r - lpBassR)

                lpVocalHiL += vocalHiAlpha * (l - lpVocalHiL)
                lpVocalHiR += vocalHiAlpha * (r - lpVocalHiR)

                val bassL = lpBassL
                val bassR = lpBassR

                // Mid/Side separation on mid-high band (210Hz - 3.8kHz)
                val midBandL = lpVocalHiL - lpBassL
                val midBandR = lpVocalHiR - lpBassR
                val centerMid = (midBandL + midBandR) * 0.5f
                val sideMid = (midBandL - midBandR) * 0.5f

                // High frequency air/hats (>3.8kHz)
                val hiL = l - lpVocalHiL
                val hiR = r - lpVocalHiR

                // Transient energy for drum punch separation
                val diffEnergy = (abs(l - prevSampleL) + abs(r - prevSampleR)) * 0.5f
                transientEnv = transientEnv * 0.92f + diffEnergy * 0.08f
                val drumTransient = ((diffEnergy - transientEnv * 0.6f).coerceIn(0f, 1f) * 1.4f).coerceIn(0f, 1f)

                val vocalsL = centerMid * (1f - drumTransient * 0.45f)
                val vocalsR = centerMid * (1f - drumTransient * 0.45f)

                val drumsL = hiL * 0.72f + centerMid * drumTransient * 0.45f + bassL * drumTransient * 0.35f
                val drumsR = hiR * 0.72f + centerMid * drumTransient * 0.45f + bassR * drumTransient * 0.35f

                val instL = sideMid + hiL * 0.28f
                val instR = -sideMid + hiR * 0.28f

                val cleanBassL = bassL * (1f - drumTransient * 0.35f)
                val cleanBassR = bassR * (1f - drumTransient * 0.35f)

                l = vocalsL * vGain + drumsL * dGain + cleanBassL * bGain + instL * iGain
                r = vocalsR * vGain + drumsR * dGain + cleanBassR * bGain + instR * iGain
            }

            prevSampleL = l
            prevSampleR = r

            val mono = (l + r) * 0.5f
            blockSqSum += (mono * mono).toDouble()

            // ReplayGain LUFS Envelope AGC
            if (rgEnabled) {
                val absMono = abs(mono)
                rmsEnvelope = rmsEnvelope * 0.9992f + absMono * 0.0008f
                val targetLinear = 10.0.pow((rgTarget / 20.0)).toFloat()
                val desiredGain = (targetLinear / rmsEnvelope.coerceAtLeast(0.015f)).coerceIn(0.35f, 2.35f)
                agcGain = agcGain * 0.999f + desiredGain * 0.001f
                l *= agcGain
                r *= agcGain
            }

            // One-Tap Mastering Profile
            when (master) {
                MasteringProfile.OFF -> Unit
                MasteringProfile.STUDIO_REFERENCE -> {
                    val airL = l - masterPrevL
                    val airR = r - masterPrevR
                    l = tanh((l * 1.06f + airL * 0.14f).toDouble()).toFloat()
                    r = tanh((r * 1.06f + airR * 0.14f).toDouble()).toFloat()
                }
                MasteringProfile.WARM_ANALOG -> {
                    masterLowL += masterLowAlpha * (l - masterLowL)
                    masterLowR += masterLowAlpha * (r - masterLowR)
                    val warmL = l + masterLowL * 0.22f
                    val warmR = r + masterLowR * 0.22f
                    l = (tanh((warmL * 1.28f).toDouble()) * 0.94).toFloat()
                    r = (tanh((warmR * 1.28f).toDouble()) * 0.94).toFloat()
                }
                MasteringProfile.CLUB_PUNCH -> {
                    masterLowL += masterLowAlpha * (l - masterLowL)
                    masterLowR += masterLowAlpha * (r - masterLowR)
                    val airL = l - masterPrevL
                    val airR = r - masterPrevR
                    l = (tanh(((l + masterLowL * 0.36f + airL * 0.12f) * 1.18f).toDouble()) * 0.96).toFloat()
                    r = (tanh(((r + masterLowR * 0.36f + airR * 0.12f) * 1.18f).toDouble()) * 0.96).toFloat()
                }
            }
            masterPrevL = l
            masterPrevR = r

            // Soft safety ceiling if stems/AGC pushed above 0dBFS
            if (stemsActive || rgEnabled) {
                if (abs(l) > 0.92f) l = tanh(l.toDouble()).toFloat()
                if (abs(r) > 0.92f) r = tanh(r.toDouble()).toFloat()
            }

            out[baseIdx] = (l.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            if (channels > 1) {
                out[baseIdx + 1] = (r.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
            for (c in 2 until channels) {
                out[baseIdx + c] = samples[baseIdx + c]
            }

            if (monoAnalysis != null && f % analysisStride == 0 && analysisCount < monoAnalysis.size) {
                monoAnalysis[analysisCount++] = ((l + r) * 0.5f).coerceIn(-1f, 1f)
            }
        }

        if (emitVisualizer && monoAnalysis != null && analysisCount >= 32) {
            val now = System.currentTimeMillis()
            if (now - lastFrameEmitMs >= 32L) {
                lastFrameEmitMs = now
                val rms = sqrt((blockSqSum / frames.coerceAtLeast(1)).coerceAtLeast(1e-9))
                val lufs = (20.0 * log10(rms) - 0.691).toFloat().coerceIn(-48f, 0f)
                updateVisualizerFrame(monoAnalysis, analysisCount, sampleRate / analysisStride.coerceAtLeast(1), lufs)
            }
        }

        return out
    }

    private fun updateVisualizerFrame(
        mono: FloatArray,
        count: Int,
        effectiveRate: Int,
        estimatedLufs: Float
    ) {
        val n = count.coerceAtMost(256)
        // 24 logarithmic center frequencies from 55 Hz to 14 kHz
        val minFreq = 55.0
        val maxFreq = minOf(14000.0, effectiveRate * 0.45)
        val logMin = ln(minFreq)
        val logMax = ln(maxFreq.coerceAtLeast(minFreq + 10.0))

        var lowBandSum = 0f
        for (band in 0 until 24) {
            val frac = band / 23.0
            val freq = exp(logMin + frac * (logMax - logMin))
            // Lightweight Goertzel power estimate at target frequency
            val omega = 2.0 * PI * freq / effectiveRate.coerceAtLeast(4000)
            val coeff = 2.0 * cos(omega)
            var sPrev = 0.0
            var sPrev2 = 0.0
            for (i in 0 until n) {
                val s = mono[i] + coeff * sPrev - sPrev2
                sPrev2 = sPrev
                sPrev = s
            }
            val power = (sPrev2 * sPrev2 + sPrev * sPrev - coeff * sPrev * sPrev2).coerceAtLeast(0.0)
            val magnitude = (sqrt(power) / (n * 0.35)).toFloat()
            val scaled = (magnitude * (1.15f + band * 0.045f)).coerceIn(0.03f, 1f)
            smoothedBands[band] = smoothedBands[band] * 0.62f + scaled * 0.38f
            if (band < 5) lowBandSum += smoothedBands[band]
        }

        val rawBeat = (lowBandSum / 5f).coerceIn(0f, 1f)
        smoothedBeat = smoothedBeat * 0.55f + rawBeat * 0.45f

        val wave = List(32) { idx ->
            val pos = (idx * count) / 32
            mono[pos.coerceIn(0, count - 1)]
        }

        _visualizerFrame.value = VisualizerFrame(
            bands = smoothedBands.toList(),
            waveform = wave,
            beatEnergy = smoothedBeat,
            estimatedLufs = estimatedLufs
        )
    }
}
