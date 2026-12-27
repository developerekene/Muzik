package com.devekene.muzik.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devekene.muzik.R
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.BluetoothSyncState
import com.devekene.muzik.data.model.PlayerState
import com.devekene.muzik.data.model.RepeatModeState
import com.devekene.muzik.data.model.SleepTimerState
import com.devekene.muzik.data.model.StemMixState
import com.devekene.muzik.data.model.VisualizerFrame
import com.devekene.muzik.data.model.VisualizerMode
import com.devekene.muzik.playback.LrcLine
import com.devekene.muzik.playback.LrcParser
import com.devekene.muzik.ui.components.AlbumAdaptivePalette
import com.devekene.muzik.ui.components.AlbumPaletteExtractor
import com.devekene.muzik.ui.components.ArtworkImage
import com.devekene.muzik.ui.components.AudioVisualizerCanvas
import com.devekene.muzik.ui.components.FormatQualityBadge
import com.devekene.muzik.ui.components.formatDuration

@Composable
fun NowPlayingScreen(
    playerState: PlayerState,
    bluetoothState: BluetoothSyncState,
    visualizerFrame: VisualizerFrame,
    visualizerMode: VisualizerMode,
    albumAdaptiveEnabled: Boolean,
    stemMixState: StemMixState,
    sleepTimerState: SleepTimerState,
    lrcLines: List<LrcLine>,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onCycleVisualizerMode: () -> Unit,
    onToggleKaraoke: () -> Unit,
    onOpenStemMixer: () -> Unit,
    onOpenSleepAndBookmarks: () -> Unit,
    onOpenLyricsEditor: () -> Unit,
    onOpenBluetoothSheet: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenQueue: () -> Unit,
    onShowDetails: (AudioTrack) -> Unit
) {
    BackHandler(onBack = onCollapse)

    val track = playerState.currentTrack ?: return
    val context = LocalContext.current
    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val fallbackSecondary = MaterialTheme.colorScheme.secondary

    var adaptedPalette by remember {
        mutableStateOf(AlbumAdaptivePalette(fallbackPrimary, fallbackSecondary))
    }

    LaunchedEffect(track.effectiveAlbumArtUri, albumAdaptiveEnabled) {
        adaptedPalette = if (albumAdaptiveEnabled) {
            AlbumPaletteExtractor.extract(
                context = context,
                albumArtUri = track.effectiveAlbumArtUri,
                fallbackAccent = fallbackPrimary,
                fallbackSecondary = fallbackSecondary
            )
        } else {
            AlbumAdaptivePalette(fallbackPrimary, fallbackSecondary)
        }
    }

    val accentColor by animateColorAsState(
        targetValue = adaptedPalette.accent,
        animationSpec = tween(550),
        label = "adaptive_accent"
    )
    val secondaryAccent by animateColorAsState(
        targetValue = adaptedPalette.secondary,
        animationSpec = tween(550),
        label = "adaptive_secondary"
    )

    val artScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1f else 0.94f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "art_scale"
    )

    var showLyricsMode by remember { mutableStateOf(false) }
    var singAlongLargeFont by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubProgress by remember { mutableFloatStateOf(0f) }

    val totalDuration = playerState.durationMs.coerceAtLeast(1L)
    val liveFraction = (playerState.positionMs.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    val sliderValue = if (isScrubbing) scrubProgress else liveFraction
    val displayPositionMs = if (isScrubbing) (scrubProgress * totalDuration).toLong() else playerState.positionMs

    val activeLyricIndex = remember(lrcLines, playerState.positionMs) {
        LrcParser.findActiveLineIndex(lrcLines, playerState.positionMs)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f),
                            secondaryAccent.copy(alpha = 0.08f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
            ) {
                // Top Header Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.testTag("now_playing_collapse")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Collapse player",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "OFFLINE PLAYBACK",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor
                        )
                        Text(
                            text = track.album,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onShowDetails(track) }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Track fidelity info")
                    }
                }

                // Mode Switcher Pills: Artwork + Visualizer vs Synced Lyrics
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showLyricsMode,
                        onClick = { showLyricsMode = false },
                        label = { Text(visualizerMode.label) },
                        modifier = Modifier.testTag("now_playing_visualizer_tab")
                    )
                    FilterChip(
                        selected = showLyricsMode,
                        onClick = { showLyricsMode = true },
                        leadingIcon = {
                            Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Lyrics") },
                        modifier = Modifier.testTag("now_playing_lyrics_tab")
                    )
                    if (!showLyricsMode) {
                        FilterChip(
                            selected = false,
                            onClick = onCycleVisualizerMode,
                            leadingIcon = {
                                Icon(Icons.Rounded.Equalizer, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Style") },
                            modifier = Modifier.testTag("cycle_visualizer_mode_button")
                        )
                    } else {
                        FilterChip(
                            selected = stemMixState.isKaraokeActive,
                            onClick = onToggleKaraoke,
                            leadingIcon = {
                                Icon(Icons.Rounded.MicOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Karaoke") },
                            modifier = Modifier.testTag("lyrics_karaoke_toggle")
                        )
                    }
                }

                // Center Stage: Artwork + Visualizer OR Synced Lyrics View
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    if (!showLyricsMode) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .fillMaxWidth(0.76f)
                                    .aspectRatio(1f)
                            ) {
                                if (visualizerMode != VisualizerMode.STUDIO_BARS) {
                                    AudioVisualizerCanvas(
                                        frame = visualizerFrame,
                                        mode = visualizerMode,
                                        isPlaying = playerState.isPlaying,
                                        primaryColor = accentColor,
                                        secondaryColor = secondaryAccent,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                ArtworkImage(
                                    artUri = track.effectiveAlbumArtUri,
                                    contentDescription = stringResource(R.string.cd_album_art),
                                    cornerRadius = if (visualizerMode == VisualizerMode.VINYL_GROOVE) 140.dp else 26.dp,
                                    modifier = Modifier
                                        .fillMaxSize(if (visualizerMode == VisualizerMode.STUDIO_BARS) 0.96f else 0.62f)
                                        .scale(artScale)
                                        .shadow(16.dp, RoundedCornerShape(if (visualizerMode == VisualizerMode.VINYL_GROOVE) 140.dp else 26.dp))
                                )
                            }

                            if (visualizerMode == VisualizerMode.STUDIO_BARS) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(onClick = onCycleVisualizerMode)
                                ) {
                                    AudioVisualizerCanvas(
                                        frame = visualizerFrame,
                                        mode = VisualizerMode.STUDIO_BARS,
                                        isPlaying = playerState.isPlaying,
                                        primaryColor = accentColor,
                                        secondaryColor = secondaryAccent
                                    )
                                }
                            }
                        }
                    } else {
                        SyncedLyricsPanel(
                            lines = lrcLines,
                            activeIndex = activeLyricIndex,
                            largeFont = singAlongLargeFont,
                            accentColor = accentColor,
                            onToggleLargeFont = { singAlongLargeFont = !singAlongLargeFont },
                            onSeekTo = onSeekTo,
                            onOpenEditor = onOpenLyricsEditor
                        )
                    }
                }

                // Track Metadata + Favorite + Quality Badge
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${track.artist} • ${track.genre}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onToggleFavorite(track) }) {
                            Icon(
                                imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_favorite),
                                tint = if (track.isFavorite) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FormatQualityBadge(
                            formatLabel = track.qualitySummary,
                            isLossless = track.isLossless
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.OfflinePin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("OFFLINE", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (playerState.playbackSpeed != 1f) {
                            Surface(
                                color = accentColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = String.format("%.2fx", playerState.playbackSpeed),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (sleepTimerState.isActive) {
                            Surface(
                                color = secondaryAccent.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (sleepTimerState.stopAtEndOfTrack) "End of track" else formatDuration(sleepTimerState.remainingMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Seek Scrubber
                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            isScrubbing = true
                            scrubProgress = it
                        },
                        onValueChangeFinished = {
                            isScrubbing = false
                            onSeekTo((scrubProgress * totalDuration).toLong())
                        },
                        enabled = playerState.durationMs > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("now_playing_slider")
                    )

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formatDuration(displayPositionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatDuration(playerState.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Primary Transport Controls
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier.testTag("now_playing_shuffle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = stringResource(R.string.cd_shuffle),
                                tint = if (playerState.shuffleEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onSkipPrevious,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("now_playing_previous")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = accentColor,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onTogglePlayPause)
                                .testTag("now_playing_play_pause")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(
                                        if (playerState.isPlaying) R.string.cd_pause else R.string.cd_play
                                    ),
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onSkipNext,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("now_playing_next")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.cd_next),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier.testTag("now_playing_repeat")
                        ) {
                            val icon = if (playerState.repeatMode == RepeatModeState.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = stringResource(R.string.cd_repeat),
                                tint = if (playerState.repeatMode != RepeatModeState.OFF) {
                                    accentColor
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Bottom Audio Output, Stems, Sleep/Bookmarks, EQ & Queue Bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val activeDevice = bluetoothState.activeDevice
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (activeDevice?.isBluetooth == true) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenBluetoothSheet)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = if (activeDevice?.isBluetooth == true) {
                                        Icons.Rounded.BluetoothConnected
                                    } else {
                                        Icons.Rounded.Speaker
                                    },
                                    contentDescription = stringResource(R.string.cd_bluetooth),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = activeDevice?.name ?: "Speaker",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onOpenStemMixer,
                                modifier = Modifier.testTag("now_playing_stems_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.cd_stems),
                                    tint = if (stemMixState.activePresetLabel != "Full Mix") accentColor else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = onOpenSleepAndBookmarks,
                                modifier = Modifier.testTag("now_playing_sleep_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Bedtime,
                                    contentDescription = stringResource(R.string.cd_sleep_timer),
                                    tint = if (sleepTimerState.isActive) accentColor else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(onClick = onOpenEqualizer) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = stringResource(R.string.cd_equalizer)
                                )
                            }
                            IconButton(onClick = onOpenQueue) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = stringResource(R.string.cd_queue)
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
private fun SyncedLyricsPanel(
    lines: List<LrcLine>,
    activeIndex: Int,
    largeFont: Boolean,
    accentColor: Color,
    onToggleLargeFont: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenEditor: () -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && activeIndex < lines.size) {
            listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxSize()
            .testTag("synced_lyrics_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (lines.isNotEmpty()) "Tap any line to jump" else "Synced Lyrics (LRC)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = largeFont,
                        onClick = onToggleLargeFont,
                        label = { Text(if (largeFont) "Big Font" else "Sing-Along") }
                    )
                    IconButton(
                        onClick = onOpenEditor,
                        modifier = Modifier.testTag("edit_lyrics_button")
                    ) {
                        Icon(Icons.Rounded.EditNote, contentDescription = "Import or edit LRC lyrics")
                    }
                }
            }

            if (lines.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Icon(
                        Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No lyrics linked to this track yet",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Import a local .lrc file or paste lyrics for live sing-along syncing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    FilledTonalButton(onClick = onOpenEditor) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import or Add Lyrics")
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(lines) { index, line ->
                        val isActive = index == activeIndex
                        Text(
                            text = line.text,
                            style = if (largeFont) {
                                if (isActive) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium
                            } else {
                                if (isActive) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
                            },
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            color = if (isActive) {
                                accentColor
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSeekTo(line.timestampMs) }
                                .padding(vertical = 4.dp, horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
