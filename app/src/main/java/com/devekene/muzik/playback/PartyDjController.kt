package com.devekene.muzik.playback

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import com.devekene.muzik.data.model.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class DjDeckState(
    val track: AudioTrack? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val effectiveBpm: Int = 110
)

@Immutable
data class PartyDjUiState(
    val deckA: DjDeckState = DjDeckState(),
    val deckB: DjDeckState = DjDeckState(),
    val crossfader: Float = 0.0f, // 0.0 = 100% Deck A, 1.0 = 100% Deck B
    val autoMixEnabled: Boolean = false,
    val isTransitioning: Boolean = false,
    val statusMessage: String = "Load two tracks or enable Auto-Mix to spin seamlessly"
)

class PartyDjController(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val audioAttrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private val playerA: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(audioAttrs, false)
        .build()

    private val playerB: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(audioAttrs, false)
        .build()

    private val _state = MutableStateFlow(PartyDjUiState())
    val state: StateFlow<PartyDjUiState> = _state.asStateFlow()

    private var trackPool: List<AudioTrack> = emptyList()
    private var transitionJob: Job? = null

    init {
        applyCrossfaderVolumes(0f)
        scope.launch {
            while (isActive) {
                val cur = _state.value
                val posA = playerA.currentPosition.coerceAtLeast(0L)
                val durA = playerA.duration.takeIf { it > 0L } ?: cur.deckA.track?.durationMs ?: 0L
                val posB = playerB.currentPosition.coerceAtLeast(0L)
                val durB = playerB.duration.takeIf { it > 0L } ?: cur.deckB.track?.durationMs ?: 0L

                _state.update {
                    it.copy(
                        deckA = it.deckA.copy(
                            isPlaying = playerA.isPlaying,
                            positionMs = posA,
                            durationMs = durA
                        ),
                        deckB = it.deckB.copy(
                            isPlaying = playerB.isPlaying,
                            positionMs = posB,
                            durationMs = durB
                        )
                    )
                }

                // Auto-Mix trigger: 8 seconds before the active deck finishes, beat-match & sweep crossfader
                if (cur.autoMixEnabled && !cur.isTransitioning) {
                    val activeIsA = cur.crossfader < 0.5f
                    if (activeIsA && playerA.isPlaying && durA > 14_000L && durA - posA <= 8_000L) {
                        triggerAutoMixTransition(fromDeckA = true)
                    } else if (!activeIsA && playerB.isPlaying && durB > 14_000L && durB - posB <= 8_000L) {
                        triggerAutoMixTransition(fromDeckA = false)
                    }
                }
                delay(250L)
            }
        }
    }

    fun updateTrackPool(tracks: List<AudioTrack>) {
        trackPool = tracks
    }

    fun loadTrack(deckA: Boolean, track: AudioTrack, autoPlay: Boolean = false) {
        val player = if (deckA) playerA else playerB
        player.setMediaItem(MediaItem.fromUri(Uri.parse(track.uriString)))
        player.playbackParameters = PlaybackParameters(1.0f, 1.0f)
        player.prepare()
        if (autoPlay) player.play()

        val baseBpm = track.bpm.takeIf { it > 0 } ?: 110
        _state.update {
            if (deckA) {
                it.copy(
                    deckA = DjDeckState(track = track, isPlaying = autoPlay, durationMs = track.durationMs, speed = 1f, effectiveBpm = baseBpm),
                    statusMessage = "Loaded \"${track.title}\" on Deck A ($baseBpm BPM)"
                )
            } else {
                it.copy(
                    deckB = DjDeckState(track = track, isPlaying = autoPlay, durationMs = track.durationMs, speed = 1f, effectiveBpm = baseBpm),
                    statusMessage = "Loaded \"${track.title}\" on Deck B ($baseBpm BPM)"
                )
            }
        }
        applyCrossfaderVolumes(_state.value.crossfader)
    }

    fun togglePlay(deckA: Boolean) {
        val player = if (deckA) playerA else playerB
        if (player.mediaItemCount == 0) return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun cueStart(deckA: Boolean) {
        val player = if (deckA) playerA else playerB
        player.seekTo(0L)
    }

    fun seekTo(deckA: Boolean, positionMs: Long) {
        val player = if (deckA) playerA else playerB
        player.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun setDeckSpeed(deckA: Boolean, speed: Float) {
        val clamped = speed.coerceIn(0.80f, 1.25f)
        val player = if (deckA) playerA else playerB
        player.playbackParameters = PlaybackParameters(clamped, 1.0f)
        _state.update {
            if (deckA) {
                val baseBpm = it.deckA.track?.bpm?.takeIf { b -> b > 0 } ?: 110
                it.copy(deckA = it.deckA.copy(speed = clamped, effectiveBpm = (baseBpm * clamped).toInt()))
            } else {
                val baseBpm = it.deckB.track?.bpm?.takeIf { b -> b > 0 } ?: 110
                it.copy(deckB = it.deckB.copy(speed = clamped, effectiveBpm = (baseBpm * clamped).toInt()))
            }
        }
    }

    fun syncBpm(syncDeckBToA: Boolean) {
        val cur = _state.value
        val bpmA = cur.deckA.effectiveBpm.coerceAtLeast(60)
        val bpmB = cur.deckB.effectiveBpm.coerceAtLeast(60)
        if (syncDeckBToA) {
            val rawB = cur.deckB.track?.bpm?.takeIf { it > 0 } ?: 110
            val ratio = (bpmA.toFloat() / rawB.toFloat()).coerceIn(0.82f, 1.22f)
            setDeckSpeed(deckA = false, speed = ratio)
            _state.update { it.copy(statusMessage = "Synced Deck B to Deck A ($bpmA BPM)") }
        } else {
            val rawA = cur.deckA.track?.bpm?.takeIf { it > 0 } ?: 110
            val ratio = (bpmB.toFloat() / rawA.toFloat()).coerceIn(0.82f, 1.22f)
            setDeckSpeed(deckA = true, speed = ratio)
            _state.update { it.copy(statusMessage = "Synced Deck A to Deck B ($bpmB BPM)") }
        }
    }

    fun setCrossfader(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        applyCrossfaderVolumes(clamped)
        _state.update { it.copy(crossfader = clamped) }
    }

    fun toggleAutoMix(enabled: Boolean) {
        _state.update {
            it.copy(
                autoMixEnabled = enabled,
                statusMessage = if (enabled) {
                    "Auto-Mix active — Muzik will beat-match & fade between decks automatically"
                } else {
                    "Manual Dual-Deck DJ control active"
                }
            )
        }
    }

    fun triggerManualTransition() {
        val fromA = _state.value.crossfader < 0.5f
        triggerAutoMixTransition(fromDeckA = fromA)
    }

    private fun triggerAutoMixTransition(fromDeckA: Boolean) {
        val cur = _state.value
        val incomingTrack = if (fromDeckA) cur.deckB.track else cur.deckA.track
        if (incomingTrack == null) {
            val next = pickNextCompatibleTrack(if (fromDeckA) cur.deckA.track else cur.deckB.track)
            if (next != null) {
                loadTrack(deckA = !fromDeckA, track = next, autoPlay = false)
            } else {
                return
            }
        }

        // Beat-match incoming deck to outgoing deck
        syncBpm(syncDeckBToA = fromDeckA)
        val incomingPlayer = if (fromDeckA) playerB else playerA
        val outgoingPlayer = if (fromDeckA) playerA else playerB
        if (!incomingPlayer.isPlaying) {
            incomingPlayer.seekTo(0L)
            incomingPlayer.play()
        }

        transitionJob?.cancel()
        transitionJob = scope.launch {
            _state.update {
                it.copy(
                    isTransitioning = true,
                    statusMessage = if (fromDeckA) "Beat-matched fade: Deck A -> Deck B" else "Beat-matched fade: Deck B -> Deck A"
                )
            }
            val startFade = _state.value.crossfader
            val targetFade = if (fromDeckA) 1f else 0f
            val steps = 36
            for (s in 1..steps) {
                val frac = s.toFloat() / steps
                val pos = startFade + (targetFade - startFade) * frac
                applyCrossfaderVolumes(pos)
                _state.update { it.copy(crossfader = pos) }
                delay(150L)
            }
            outgoingPlayer.pause()

            // Pre-cue next BPM-compatible track on the freshly freed deck
            val activeTrack = if (fromDeckA) _state.value.deckB.track else _state.value.deckA.track
            val nextTrack = pickNextCompatibleTrack(activeTrack)
            if (nextTrack != null) {
                loadTrack(deckA = fromDeckA, track = nextTrack, autoPlay = false)
            }
            _state.update { it.copy(isTransitioning = false) }
        }
    }

    private fun pickNextCompatibleTrack(current: AudioTrack?): AudioTrack? {
        val candidates = trackPool.filter { it.id != current?.id }
        if (candidates.isEmpty()) return null
        val targetBpm = current?.bpm?.takeIf { it > 0 } ?: return candidates.random()
        return candidates.sortedBy { candidate ->
            val cBpm = candidate.bpm.takeIf { it > 0 } ?: targetBpm
            val bpmDiff = kotlin.math.abs(cBpm - targetBpm)
            val moodBonus = if (candidate.moodTag == current.moodTag) -12 else 0
            bpmDiff + moodBonus
        }.take(4).random()
    }

    private fun applyCrossfaderVolumes(pos: Float) {
        val clamped = pos.coerceIn(0f, 1f)
        // Equal-power crossfade law (cos/sin) prevents mid-fade volume dip
        val volA = cos(clamped * PI * 0.5).toFloat().coerceIn(0f, 1f)
        val volB = sin(clamped * PI * 0.5).toFloat().coerceIn(0f, 1f)
        playerA.volume = volA
        playerB.volume = volB
    }

    fun release() {
        transitionJob?.cancel()
        scope.cancel()
        runCatching { playerA.release() }
        runCatching { playerB.release() }
    }
}
