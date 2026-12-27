package com.devekene.muzik.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devekene.muzik.ai.AiDjMixPlan
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.SleepTimerState
import com.devekene.muzik.data.model.StemMixState
import com.devekene.muzik.data.model.TrackBookmark
import com.devekene.muzik.ui.viewmodel.SmartDjUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StemMixerBottomSheet(
    stemState: StemMixState,
    onGainChange: (String, Float) -> Unit,
    onToggleMute: (String) -> Unit,
    onToggleSolo: (String) -> Unit,
    onApplyPreset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("stem_mixer_sheet")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Real-Time Audio Stem Splitter", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Isolate or blend Vocals, Drums, Bass & Instruments live during playback",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val presets = listOf("Full Mix", "Karaoke", "Vocals Only", "Bass & Drums", "Instrumental")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    FilterChip(
                        selected = stemState.activePresetLabel == preset,
                        onClick = { onApplyPreset(preset) },
                        label = { Text(preset) },
                        modifier = Modifier.testTag("stem_preset_${preset.lowercase().replace(" ", "_")}")
                    )
                }
            }

            StemSliderControl(
                title = "Vocals",
                gain = stemState.vocalsGain,
                muted = stemState.vocalsMuted,
                solo = stemState.soloStem == "vocals",
                onGainChange = { onGainChange("vocals", it) },
                onToggleMute = { onToggleMute("vocals") },
                onToggleSolo = { onToggleSolo("vocals") }
            )
            StemSliderControl(
                title = "Drums & Percussion",
                gain = stemState.drumsGain,
                muted = stemState.drumsMuted,
                solo = stemState.soloStem == "drums",
                onGainChange = { onGainChange("drums", it) },
                onToggleMute = { onToggleMute("drums") },
                onToggleSolo = { onToggleSolo("drums") }
            )
            StemSliderControl(
                title = "Bass & Sub",
                gain = stemState.bassGain,
                muted = stemState.bassMuted,
                solo = stemState.soloStem == "bass",
                onGainChange = { onGainChange("bass", it) },
                onToggleMute = { onToggleMute("bass") },
                onToggleSolo = { onToggleSolo("bass") }
            )
            StemSliderControl(
                title = "Instruments & Harmony",
                gain = stemState.instrumentsGain,
                muted = stemState.instrumentsMuted,
                solo = stemState.soloStem == "instruments",
                onGainChange = { onGainChange("instruments", it) },
                onToggleMute = { onToggleMute("instruments") },
                onToggleSolo = { onToggleSolo("instruments") }
            )
        }
    }
}

@Composable
private fun StemSliderControl(
    title: String,
    gain: Float,
    muted: Boolean,
    solo: Boolean,
    onGainChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "$title • ${(gain * 100).roundToInt()}%",
                style = MaterialTheme.typography.titleSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (muted) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleMute)
                ) {
                    Text(
                        text = "Mute",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (muted) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (solo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleSolo)
                ) {
                    Text(
                        text = "Solo",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (solo) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
        Slider(
            value = gain,
            onValueChange = onGainChange,
            valueRange = 0f..1.5f
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerAndBookmarksSheet(
    currentTrack: AudioTrack?,
    currentPositionMs: Long,
    sleepTimerState: SleepTimerState,
    playbackSpeed: Float,
    playbackPitch: Float,
    bookmarks: List<TrackBookmark>,
    onStartSleepTimer: (Int, Boolean) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onSpeedPitchChange: (Float, Float) -> Unit,
    onToggleRememberPosition: (Boolean) -> Unit,
    onAddBookmark: (String) -> Unit,
    onSeekToBookmark: (Long) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bookmarkLabel by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("sleep_timer_bookmarks_sheet")
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Sleep Timer, Speed & Bookmarks", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Gentle 10s fade-out timer, pitch/speed control & audiobook markers",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Sleep timer controls
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sleep Timer", style = MaterialTheme.typography.titleMedium)
                            if (sleepTimerState.isActive) {
                                TextButton(onClick = onCancelSleepTimer) {
                                    Text("Cancel")
                                }
                            }
                        }

                        if (sleepTimerState.isActive) {
                            Text(
                                text = when {
                                    sleepTimerState.stopAtEndOfTrack -> "Stopping gently at end of current track"
                                    sleepTimerState.isFadingOut -> "Fading out volume gently…"
                                    else -> "Remaining: ${formatDuration(sleepTimerState.remainingMs)} (10s fade-out)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(15, 30, 45, 60).forEach { mins ->
                                FilterChip(
                                    selected = sleepTimerState.isActive && !sleepTimerState.stopAtEndOfTrack &&
                                        sleepTimerState.totalMs == mins * 60_000L,
                                    onClick = { onStartSleepTimer(mins, false) },
                                    label = { Text("${mins}m") }
                                )
                            }
                            FilterChip(
                                selected = sleepTimerState.isActive && sleepTimerState.stopAtEndOfTrack,
                                onClick = { onStartSleepTimer(0, true) },
                                label = { Text("End of Track") }
                            )
                        }
                    }
                }
            }

            // Speed & Pitch controls
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text("Playback Speed & Pitch", style = MaterialTheme.typography.titleMedium)
                            }
                            TextButton(onClick = { onSpeedPitchChange(1.0f, 1.0f) }) {
                                Text("Reset 1.0x")
                            }
                        }

                        Text(
                            text = "Speed: ${String.format("%.2fx", playbackSpeed)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = playbackSpeed,
                            onValueChange = { onSpeedPitchChange(it, playbackPitch) },
                            valueRange = 0.5f..2.0f
                        )

                        Text(
                            text = "Pitch: ${String.format("%.2fx", playbackPitch)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = playbackPitch,
                            onValueChange = { onSpeedPitchChange(playbackSpeed, it) },
                            valueRange = 0.75f..1.25f
                        )
                    }
                }
            }

            // Smart Resume & Bookmarks
            if (currentTrack != null) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Remember Playback Position", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Auto-resume long podcasts, mixes & audiobooks where you left off",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = currentTrack.rememberPosition,
                            onCheckedChange = onToggleRememberPosition
                        )
                    }
                }

                item {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Track Bookmarks", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = bookmarkLabel,
                            onValueChange = { bookmarkLabel = it },
                            placeholder = { Text("Note at ${formatDuration(currentPositionMs)}") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                onAddBookmark(bookmarkLabel.ifBlank { "Marker ${formatDuration(currentPositionMs)}" })
                                bookmarkLabel = ""
                            },
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("add_bookmark_button")
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save bookmark")
                        }
                    }
                }

                items(bookmarks, key = { it.id }) { bm ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSeekToBookmark(bm.positionMs) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bm.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Jump to ${formatDuration(bm.positionMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bookmark")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmartDjBottomSheet(
    djState: SmartDjUiState,
    onGenerateMix: (String, String) -> Unit,
    onPlayMix: (AiDjMixPlan) -> Unit,
    onSaveMixAsPlaylist: (AiDjMixPlan) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val moods = listOf("Deep Focus", "Morning Workout", "Late Night Chill", "Road Trip", "Afro Groove", "Acoustic Unwind")
    var selectedMood by remember { mutableStateOf(moods.first()) }
    var customNote by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("smart_dj_sheet")
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("AI Smart DJ Mixes", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Curate seamless mixes from your own offline library",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    moods.forEach { mood ->
                        FilterChip(
                            selected = selectedMood == mood,
                            onClick = { selectedMood = mood },
                            label = { Text(mood) }
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = customNote,
                    onValueChange = { customNote = it },
                    label = { Text("Optional vibe or activity prompt") },
                    placeholder = { Text("e.g. Build energy slowly, favor lossless tracks") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Button(
                    onClick = { onGenerateMix(selectedMood, customNote) },
                    enabled = !djState.isLoading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_dj_mix_button")
                ) {
                    if (djState.isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Curating Offline Mix…")
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Curate Smart DJ Mix")
                    }
                }
            }

            djState.errorMessage?.let { err ->
                item {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            djState.plan?.let { plan ->
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = plan.mixTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${plan.subtitle} • EQ: ${plan.recommendedEqPreset} • Crossfade: ${plan.recommendedCrossfadeMs / 1000f}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = plan.djNotes,
                                style = MaterialTheme.typography.bodySmall
                            )
                            plan.orderedTracks.take(6).forEachIndexed { idx, track ->
                                Text(
                                    text = "${idx + 1}. ${track.title} — ${track.artist}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (plan.orderedTracks.size > 6) {
                                Text(
                                    text = "+ ${plan.orderedTracks.size - 6} more tracks",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = { onPlayMix(plan) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("play_dj_mix_button")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Play Mix")
                                }
                                OutlinedButton(
                                    onClick = { onSaveMixAsPlaylist(plan) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("save_dj_mix_button")
                                ) {
                                    Icon(Icons.Rounded.PlaylistAdd, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Save Playlist")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsEditorDialog(
    trackTitle: String,
    initialLrc: String,
    onImportLrcFile: () -> Unit,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var content by remember(initialLrc) { mutableStateOf(initialLrc) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Synced Lyrics (.lrc)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Import a .lrc file or paste time-stamped lyrics for \"$trackTitle\" (e.g. [00:12.40] Line text).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onImportLrcFile,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import .lrc or .txt File")
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("LRC or plain lyrics") },
                    minLines = 5,
                    maxLines = 9,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(content)
                    onDismiss()
                },
                modifier = Modifier.testTag("save_lyrics_button")
            ) {
                Text("Save Lyrics")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
