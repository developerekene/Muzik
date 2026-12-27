package com.devekene.muzik.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.playback.DjDeckState
import com.devekene.muzik.playback.PartyDjController
import com.devekene.muzik.ui.components.TrackArtwork
import com.devekene.muzik.ui.components.formatDurationMs

@Composable
fun PartyDjScreen(
    allTracks: List<AudioTrack>,
    onPauseMainPlayer: () -> Unit,
    onBack: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val djController = remember(context) { PartyDjController(context.applicationContext) }
    val state by djController.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        onPauseMainPlayer()
    }
    LaunchedEffect(allTracks) {
        djController.updateTrackPool(allTracks)
        if (state.deckA.track == null && allTracks.isNotEmpty()) {
            djController.loadTrack(deckA = true, track = allTracks.first(), autoPlay = false)
            if (allTracks.size > 1) {
                djController.loadTrack(deckA = false, track = allTracks[1], autoPlay = false)
            }
        }
    }
    DisposableEffect(djController) {
        onDispose { djController.release() }
    }

    var pickerForDeckA by remember { mutableStateOf<Boolean?>(null) }

    val infiniteTransition = rememberInfiniteTransition(label = "dj_vinyl")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("party_dj_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dual-Deck Party Auto-DJ",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Auto-Mix & Crossfader Console
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Auto-Mix Beat Transitions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Auto-cues BPM-matched tracks & fades smoothly", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(
                            checked = state.autoMixEnabled,
                            onCheckedChange = { djController.toggleAutoMix(it) },
                            modifier = Modifier.testTag("party_dj_automix_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("DECK A ${(100 - (state.crossfader * 100).toInt())}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("CROSSFADER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("DECK B ${(state.crossfader * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }

                    Slider(
                        value = state.crossfader,
                        onValueChange = { djController.setCrossfader(it) },
                        valueRange = 0f..1f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("party_dj_crossfader")
                    )

                    Button(
                        onClick = { djController.triggerManualTransition() },
                        enabled = !state.isTransitioning && allTracks.size >= 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("party_dj_transition_button")
                    ) {
                        Icon(Icons.Rounded.CompareArrows, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.isTransitioning) "Beat-Matching Fade…" else "Auto-Fade to Next Deck")
                    }
                }
            }
        }

        // Deck A Card
        item {
            DjDeckCard(
                deckLabel = "DECK A",
                deck = state.deckA,
                spinAngle = if (state.deckA.isPlaying) spinAngle else 0f,
                onPickTrack = { pickerForDeckA = true },
                onTogglePlay = { djController.togglePlay(true) },
                onCue = { djController.cueStart(true) },
                onSync = { djController.syncBpm(syncDeckBToA = false) },
                onSpeedChange = { djController.setDeckSpeed(true, it) },
                onSeek = { djController.seekTo(true, it) }
            )
        }

        // Deck B Card
        item {
            DjDeckCard(
                deckLabel = "DECK B",
                deck = state.deckB,
                spinAngle = if (state.deckB.isPlaying) spinAngle else 0f,
                onPickTrack = { pickerForDeckA = false },
                onTogglePlay = { djController.togglePlay(false) },
                onCue = { djController.cueStart(false) },
                onSync = { djController.syncBpm(syncDeckBToA = true) },
                onSpeedChange = { djController.setDeckSpeed(false, it) },
                onSeek = { djController.seekTo(false, it) }
            )
        }
    }

    pickerForDeckA?.let { isDeckA ->
        AlertDialog(
            onDismissRequest = { pickerForDeckA = null },
            title = { Text("Load Track into ${if (isDeckA) "Deck A" else "Deck B"}", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(allTracks, key = { "dj_pick_${it.id}" }) { t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    djController.loadTrack(deckA = isDeckA, track = t, autoPlay = false)
                                    pickerForDeckA = null
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TrackArtwork(
                                albumArtUri = t.effectiveAlbumArtUri,
                                contentDescription = t.title,
                                modifier = Modifier.size(40.dp),
                                cornerRadius = 8.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${t.artist} • ${if (t.bpm > 0) "${t.bpm} BPM" else t.formatLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickerForDeckA = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun DjDeckCard(
    deckLabel: String,
    deck: DjDeckState,
    spinAngle: Float,
    onPickTrack: () -> Unit,
    onTogglePlay: () -> Unit,
    onCue: () -> Unit,
    onSync: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSeek: (Long) -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .rotate(spinAngle)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (deck.track?.effectiveAlbumArtUri != null) {
                        TrackArtwork(
                            albumArtUri = deck.track.effectiveAlbumArtUri,
                            contentDescription = deck.track.title,
                            modifier = Modifier.size(58.dp),
                            cornerRadius = 29.dp
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Album,
                            contentDescription = deckLabel,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(deckLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold)
                        Text("• ${deck.effectiveBpm} BPM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = deck.track?.title ?: "No track loaded",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = deck.track?.artist ?: "Tap Load to pick from offline library",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(onClick = onPickTrack) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Load")
                }
            }

            val dur = deck.durationMs.coerceAtLeast(1L)
            Slider(
                value = (deck.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac -> onSeek((frac * dur).toLong()) },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatDurationMs(deck.positionMs), style = MaterialTheme.typography.labelSmall)
                Text("Tempo ${String.format("%.2fx", deck.speed)}", style = MaterialTheme.typography.labelSmall)
                Text(formatDurationMs(deck.durationMs), style = MaterialTheme.typography.labelSmall)
            }

            Slider(
                value = deck.speed,
                onValueChange = onSpeedChange,
                valueRange = 0.85f..1.20f,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onTogglePlay,
                    enabled = deck.track != null,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(if (deck.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (deck.isPlaying) "Pause" else "Play")
                }
                FilledTonalButton(onClick = onCue, enabled = deck.track != null) {
                    Icon(Icons.Rounded.Replay, contentDescription = "Cue", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cue")
                }
                FilledTonalButton(onClick = onSync, enabled = deck.track != null) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Sync BPM", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sync")
                }
            }
        }
    }
}
