package com.devekene.muzik.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SentimentDissatisfied
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.MoodScanProgress
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.ui.components.TrackArtwork
import com.devekene.muzik.ui.components.TrackRowItem

fun moodIcon(mood: MuzikMood): ImageVector = when (mood) {
    MuzikMood.HAPPY -> Icons.Rounded.SentimentVerySatisfied
    MuzikMood.SAD -> Icons.Rounded.SentimentDissatisfied
    MuzikMood.DANCE -> Icons.Rounded.GraphicEq
    MuzikMood.BOUNCY -> Icons.Rounded.MusicNote
    MuzikMood.ALONE -> Icons.Rounded.SelfImprovement
    MuzikMood.HEARTBREAK -> Icons.Rounded.HeartBroken
    MuzikMood.CHILL -> Icons.Rounded.Spa
    MuzikMood.WORKOUT -> Icons.Rounded.Bolt
    MuzikMood.FOCUS -> Icons.Rounded.Psychology
    MuzikMood.LATE_NIGHT -> Icons.Rounded.NightsStay
}

@Composable
fun MoodsScreen(
    allTracks: List<AudioTrack>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    scanProgress: MoodScanProgress,
    onBack: () -> Unit,
    onPlayRandomForMood: (MuzikMood) -> Unit,
    onPlayTrackInMood: (AudioTrack, List<AudioTrack>) -> Unit,
    onScanLocalMoods: () -> Unit,
    onRefineMoodsWithAi: () -> Unit,
    onReassignTrackMood: (AudioTrack, MuzikMood) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onOpenTrackMenu: (AudioTrack) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    BackHandler(onBack = onBack)

    var selectedMood by remember { mutableStateOf<MuzikMood?>(null) }

    val tracksByMood = remember(allTracks) {
        MuzikMood.entries.associateWith { mood ->
            allTracks.filter { it.resolvedMood == mood }
        }
    }

    val activeMoodTracks = remember(selectedMood, tracksByMood) {
        selectedMood?.let { tracksByMood[it].orEmpty() } ?: emptyList()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("moods_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("moods_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Moods",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap how you feel — Muzik spins a random match",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Scanner Hero Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val taggedCount = allTracks.count { it.resolvedMood != null }
                            Text(
                                text = "Local Mood & BPM Scanner",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "$taggedCount of ${allTracks.size} local songs mood-tagged",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AnimatedVisibility(visible = scanProgress.isScanning) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val fraction = if (scanProgress.totalCount > 0) {
                                scanProgress.scannedCount.toFloat() / scanProgress.totalCount.toFloat()
                            } else 0f
                            LinearProgressIndicator(
                                progress = { fraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                            Text(
                                text = scanProgress.statusMessage ?: "Analyzing audio energy & tempo…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (!scanProgress.isScanning && !scanProgress.statusMessage.isNullOrBlank()) {
                        Text(
                            text = scanProgress.statusMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onScanLocalMoods,
                            enabled = !scanProgress.isScanning && allTracks.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_local_moods_button")
                        ) {
                            if (scanProgress.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Scan Offline", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = onRefineMoodsWithAi,
                            enabled = !scanProgress.isScanning && allTracks.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_refine_moods_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Refine", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 2-Column Mood Grid (10 moods -> 5 rows)
        item {
            Text(
                text = "Pick Your Mood",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        val rows = MuzikMood.entries.chunked(2)
        items(rows) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { mood ->
                    val count = tracksByMood[mood]?.size ?: 0
                    val isSelected = selectedMood == mood
                    MoodTileCard(
                        mood = mood,
                        trackCount = count,
                        isSelected = isSelected,
                        onTapPlayRandom = {
                            selectedMood = mood
                            onPlayRandomForMood(mood)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // Selected mood expanded track deck
        selectedMood?.let { mood ->
            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${mood.label} Queue (${activeMoodTracks.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = mood.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { onPlayRandomForMood(mood) },
                        enabled = activeMoodTracks.isNotEmpty(),
                        modifier = Modifier.testTag("mood_shuffle_another_button")
                    ) {
                        Icon(Icons.Rounded.Casino, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Random Song")
                    }
                }
            }

            if (activeMoodTracks.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                moodIcon(mood),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No ${mood.label.lowercase()} songs tagged yet",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tap Scan Offline or AI Refine above, or edit any track's mood tag.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(activeMoodTracks, key = { "mood_${mood.id}_${it.id}" }) { track ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TrackRowItem(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            onClick = { onPlayTrackInMood(track, activeMoodTracks) },
                            onToggleFavorite = { onToggleFavorite(track) },
                            onMoreClick = { onOpenTrackMenu(track) }
                        )
                        // Quick mood reassignment chips when user wants to move a song
                        LazyRow(
                            contentPadding = PaddingValues(start = 68.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(MuzikMood.entries.take(6)) { altMood ->
                                FilterChip(
                                    selected = track.resolvedMood == altMood,
                                    onClick = { onReassignTrackMood(track, altMood) },
                                    label = { Text(altMood.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodTileCard(
    mood: MuzikMood,
    trackCount: Int,
    isSelected: Boolean,
    onTapPlayRandom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val startColor = Color(mood.accentHex)
    val endColor = Color(mood.secondaryHex)
    Box(
        modifier = modifier
            .height(126.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        startColor.copy(alpha = if (isSelected) 1f else 0.88f),
                        endColor.copy(alpha = if (isSelected) 0.96f else 0.78f)
                    )
                )
            )
            .clickable(onClick = onTapPlayRandom)
            .testTag("mood_card_${mood.id}")
            .padding(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = moodIcon(mood),
                        contentDescription = mood.label,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play random ${mood.label} song",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column {
                Text(
                    text = mood.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$trackCount ${if (trackCount == 1) "song" else "songs"} • Random play",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
