package com.devekene.muzik.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.playback.AudioTrimmerEngine
import com.devekene.muzik.playback.TrimmedClipResult
import com.devekene.muzik.ui.components.TrackArtwork
import com.devekene.muzik.ui.components.formatDurationMs
import kotlinx.coroutines.launch

@Composable
fun AudioTrimmerScreen(
    track: AudioTrack?,
    onBack: () -> Unit,
    onExportComplete: (TrimmedClipResult, String, Boolean) -> Unit,
    onSendLoopToStudio: (String, ShortArray) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trimmer = remember(context) { AudioTrimmerEngine(context.applicationContext) }

    DisposableEffect(trimmer) {
        onDispose { trimmer.stopPreview() }
    }

    if (track == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Select a track to trim or sample", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onBack) { Text("Back") }
        }
        return
    }

    val totalMs = track.durationMs.coerceAtLeast(10_000L)
    var waveform by remember(track.id) { mutableStateOf<List<Float>>(emptyList()) }
    var isLoadingWave by remember(track.id) { mutableStateOf(true) }
    var range by remember(track.id) { mutableStateOf(0.10f..0.45f) }
    var fadeInMs by remember(track.id) { mutableFloatStateOf(300f) }
    var fadeOutMs by remember(track.id) { mutableFloatStateOf(500f) }
    var clipTitle by remember(track.id) { mutableStateOf("${track.title} Clip") }
    var isPreviewing by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(track.id) {
        isLoadingWave = true
        waveform = trimmer.extractWaveformPeaks(track.uriString, barCount = 80)
        isLoadingWave = false
    }

    val startMs = (range.start * totalMs).toLong()
    val endMs = (range.endInclusive * totalMs).toLong().coerceAtLeast(startMs + 1000L)
    val clipDurationMs = (endMs - startMs).coerceAtLeast(1000L)

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("audio_trimmer_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    trimmer.stopPreview()
                    onBack()
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Trim, Ringtone & Loop Sampler",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Cut hooks with smooth fades or sample into Generate Music",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TrackArtwork(
                        albumArtUri = track.effectiveAlbumArtUri,
                        contentDescription = track.title,
                        modifier = Modifier.size(52.dp),
                        cornerRadius = 12.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${track.artist} • ${formatDurationMs(totalMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Visual Waveform + Range Scrubber
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Start: ${formatDurationMs(startMs)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text("Clip: ${formatDurationMs(clipDurationMs)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("End: ${formatDurationMs(endMs)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }

                    if (isLoadingWave) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Extracting waveform…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        ) {
                            val w = size.width
                            val h = size.height
                            val startX = w * range.start
                            val endX = w * range.endInclusive
                            drawRoundRect(
                                color = highlightBg,
                                topLeft = Offset(startX, 0f),
                                size = Size((endX - startX).coerceAtLeast(4f), h),
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                            val count = waveform.size.coerceAtLeast(1)
                            val slotW = w / count
                            val barW = (slotW * 0.62f).coerceAtLeast(2f)
                            waveform.forEachIndexed { idx, amp ->
                                val frac = idx.toFloat() / count
                                val inRange = frac in range.start..range.endInclusive
                                val barH = (amp * h * 0.88f).coerceAtLeast(8f)
                                drawRoundRect(
                                    color = if (inRange) activeColor else inactiveColor,
                                    topLeft = Offset(idx * slotW + (slotW - barW) / 2f, (h - barH) / 2f),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                )
                            }
                        }
                    }

                    RangeSlider(
                        value = range,
                        onValueChange = { updated ->
                            if (updated.endInclusive - updated.start >= 0.03f) {
                                range = updated
                            }
                        },
                        valueRange = 0f..1f,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (isPreviewing) {
                                    trimmer.stopPreview()
                                    isPreviewing = false
                                } else {
                                    isPreviewing = true
                                    statusMessage = "Decoding audition preview…"
                                    scope.launch {
                                        runCatching {
                                            val (pcm, sr) = trimmer.decodeTrimmedSlice(
                                                track.uriString, startMs, endMs, fadeInMs.toInt(), fadeOutMs.toInt()
                                            )
                                            statusMessage = "Playing trimmed preview…"
                                            trimmer.previewSlice(pcm, sr)
                                        }.onFailure { err ->
                                            statusMessage = err.localizedMessage ?: "Preview failed"
                                        }
                                        isPreviewing = false
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("trimmer_preview_button")
                        ) {
                            Icon(
                                if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPreviewing) "Stop Preview" else "Preview Slice")
                        }
                    }
                }
            }
        }

        // Fade controls & title
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = clipTitle,
                        onValueChange = { clipTitle = it },
                        label = { Text("Export Clip Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Fade-In: ${fadeInMs.toInt()} ms", style = MaterialTheme.typography.labelMedium)
                    Slider(value = fadeInMs, onValueChange = { fadeInMs = it }, valueRange = 0f..3000f)

                    Text("Fade-Out: ${fadeOutMs.toInt()} ms", style = MaterialTheme.typography.labelMedium)
                    Slider(value = fadeOutMs, onValueChange = { fadeOutMs = it }, valueRange = 0f..3000f)
                }
            }
        }

        // Export & Sampler Actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Button(
                    onClick = {
                        isProcessing = true
                        statusMessage = "Exporting clip with fades…"
                        scope.launch {
                            runCatching {
                                val (pcm, sr) = trimmer.decodeTrimmedSlice(
                                    track.uriString, startMs, endMs, fadeInMs.toInt(), fadeOutMs.toInt()
                                )
                                val result = trimmer.exportTrimmedClip(clipTitle, pcm, sr, asRingtone = false)
                                statusMessage = "Saved clip to ${result.displayLocation}"
                                onExportComplete(result, clipTitle, false)
                            }.onFailure { err ->
                                statusMessage = err.localizedMessage ?: "Export failed"
                            }
                            isProcessing = false
                        }
                    },
                    enabled = !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trimmer_export_clip_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export Audio Clip to Library")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            isProcessing = true
                            statusMessage = "Exporting ringtone…"
                            scope.launch {
                                runCatching {
                                    val (pcm, sr) = trimmer.decodeTrimmedSlice(
                                        track.uriString, startMs, endMs, fadeInMs.toInt(), fadeOutMs.toInt()
                                    )
                                    val result = trimmer.exportTrimmedClip(clipTitle, pcm, sr, asRingtone = true)
                                    statusMessage = "Saved ringtone to ${result.displayLocation}"
                                    onExportComplete(result, clipTitle, true)
                                }.onFailure { err ->
                                    statusMessage = err.localizedMessage ?: "Ringtone export failed"
                                }
                                isProcessing = false
                            }
                        },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("trimmer_export_ringtone_button")
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Ringtone")
                    }

                    OutlinedButton(
                        onClick = {
                            isProcessing = true
                            statusMessage = "Preparing loop for Generate Music…"
                            scope.launch {
                                runCatching {
                                    val (pcm, sr) = trimmer.decodeTrimmedSlice(
                                        track.uriString, startMs, endMs, fadeInMs.toInt(), fadeOutMs.toInt()
                                    )
                                    val resampled = AudioTrimmerEngine.resampleTo22k(pcm, sr)
                                    onSendLoopToStudio(clipTitle.ifBlank { track.title }, resampled)
                                }.onFailure { err ->
                                    statusMessage = err.localizedMessage ?: "Loop sampling failed"
                                }
                                isProcessing = false
                            }
                        },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("trimmer_send_to_studio_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sample to Studio")
                    }
                }
            }
        }
    }
}
