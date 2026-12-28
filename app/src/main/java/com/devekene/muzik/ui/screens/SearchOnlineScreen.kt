package com.devekene.muzik.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.online.OnlineTrackResult
import com.devekene.muzik.ui.components.TrackRowItem
import com.devekene.muzik.ui.components.formatDurationMs
import com.devekene.muzik.ui.viewmodel.SearchOnlineMode
import com.devekene.muzik.ui.viewmodel.SearchOnlineViewModel

private val QUICK_SEARCH_CHIPS = listOf(
    "Afrobeats",
    "Lo-Fi Chill",
    "Acoustic Guitar",
    "Amapiano",
    "Jazz Piano",
    "Workout Beats"
)

@Composable
fun SearchOnlineScreen(
    currentTrackId: Long?,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    searchOnlineViewModel: SearchOnlineViewModel,
    onPauseMainPlayer: () -> Unit,
    onPlayDownloadedTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onOpenTrackMenu: (AudioTrack) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val state by searchOnlineViewModel.uiState.collectAsStateWithLifecycle()
    val downloadedTracks by searchOnlineViewModel.downloadedLibraryTracks.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboardManager.current

    DisposableEffect(searchOnlineViewModel) {
        onDispose { searchOnlineViewModel.stopPreview() }
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomContentPadding + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("search_online_screen")
    ) {
        // Editorial Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TravelExplore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Search Online",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Search any song or paste a link to save as MP3 on your device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Mode Switcher: Search Song Name vs Paste External URL
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SearchOnlineMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { searchOnlineViewModel.selectMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = SearchOnlineMode.entries.size),
                        icon = {
                            Icon(
                                imageVector = if (mode == SearchOnlineMode.SEARCH_NAME) Icons.Rounded.Search else Icons.Rounded.Link,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("search_online_mode_${mode.name.lowercase()}")
                    ) {
                        Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Search Song Name Input OR Paste URL Card
        if (state.mode == SearchOnlineMode.SEARCH_NAME) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = searchOnlineViewModel::updateSearchQuery,
                            label = { Text("Song name, artist, or paste URL") },
                            placeholder = { Text("e.g. Afrobeats, Sunset Jazz, or https://…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchOnlineViewModel.updateSearchQuery("") }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                keyboard?.hide()
                                searchOnlineViewModel.searchSongs()
                            }),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_online_query_input")
                        )

                        Button(
                            onClick = {
                                keyboard?.hide()
                                searchOnlineViewModel.searchSongs()
                            },
                            enabled = !state.isSearching && state.searchQuery.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("search_online_submit_button")
                        ) {
                            if (state.isSearching) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Searching Online…")
                            } else {
                                Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Search Songs Online")
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(QUICK_SEARCH_CHIPS) { chip ->
                                AssistChip(
                                    onClick = {
                                        keyboard?.hide()
                                        searchOnlineViewModel.searchSongs(chip)
                                    },
                                    label = { Text(chip) }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Download from External URL",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Paste a direct MP3/audio link or music webpage URL to save it to Music/Muzik Downloads as MP3.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = state.urlInput,
                            onValueChange = searchOnlineViewModel::updateUrlInput,
                            label = { Text("Song or MP3 URL") },
                            placeholder = { Text("https://example.com/song.mp3") },
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                            trailingIcon = {
                                if (state.urlInput.isNotEmpty()) {
                                    IconButton(onClick = { searchOnlineViewModel.updateUrlInput("") }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear URL")
                                    }
                                } else {
                                    IconButton(onClick = {
                                        val pasted = clipboard.getText()?.text?.trim()
                                        if (!pasted.isNullOrBlank()) {
                                            searchOnlineViewModel.updateUrlInput(pasted)
                                        }
                                    }) {
                                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste URL from clipboard")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_online_url_input")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = state.customTitle,
                                onValueChange = searchOnlineViewModel::updateCustomTitle,
                                label = { Text("Title (optional)") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = state.customArtist,
                                onValueChange = searchOnlineViewModel::updateCustomArtist,
                                label = { Text("Artist (optional)") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        AnimatedVisibility(visible = state.isDownloadingUrl) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { state.urlDownloadProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                )
                                Text(
                                    text = "Saving MP3… ${(state.urlDownloadProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Button(
                            onClick = {
                                keyboard?.hide()
                                searchOnlineViewModel.downloadFromPastedUrl { saved ->
                                    onStatusMessage("Saved \"${saved.title}\" as MP3 to your library")
                                }
                            },
                            enabled = !state.isDownloadingUrl && state.urlInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("search_online_download_url_button")
                        ) {
                            if (state.isDownloadingUrl) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Downloading MP3…")
                            } else {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Download MP3 to Device")
                            }
                        }
                    }
                }
            }
        }

        // Status / Error Feedback
        state.errorMessage?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        state.statusMessage?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // Online Search Results
        if (state.results.isNotEmpty()) {
            item {
                Text(
                    text = "ONLINE RESULTS (${state.results.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(state.results, key = { it.id }) { track ->
                val progress = state.downloadProgressById[track.id]
                val savedLocalTrack = state.downloadedTracksById[track.id]
                val isPreviewing = state.previewingTrackId == track.id

                OnlineTrackResultCard(
                    track = track,
                    downloadProgress = progress,
                    isPreviewing = isPreviewing,
                    isPreviewLoading = isPreviewing && state.isPreviewLoading,
                    savedTrack = savedLocalTrack,
                    onTogglePreview = {
                        searchOnlineViewModel.togglePreview(track, onPauseMainPlayer)
                    },
                    onDownloadMp3 = {
                        searchOnlineViewModel.downloadSearchResult(track) { saved ->
                            onStatusMessage("Saved \"${saved.title}\" as MP3 to Music/Muzik Downloads")
                        }
                    },
                    onPlayOffline = { local ->
                        searchOnlineViewModel.stopPreview()
                        onPlayDownloadedTrack(local, listOf(local) + downloadedTracks.filter { it.id != local.id })
                    }
                )
            }
        }

        // Already Downloaded MP3s Section
        if (downloadedTracks.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "SAVED MP3 DOWNLOADS (${downloadedTracks.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(downloadedTracks, key = { "dl_${it.id}" }) { localTrack ->
                TrackRowItem(
                    track = localTrack,
                    isCurrent = localTrack.id == currentTrackId,
                    isPlaying = isPlaying,
                    onClick = {
                        searchOnlineViewModel.stopPreview()
                        onPlayDownloadedTrack(localTrack, downloadedTracks)
                    },
                    onToggleFavorite = { onToggleFavorite(localTrack) },
                    onMoreClick = { onOpenTrackMenu(localTrack) }
                )
            }
        }
    }
}

@Composable
private fun OnlineTrackResultCard(
    track: OnlineTrackResult,
    downloadProgress: Float?,
    isPreviewing: Boolean,
    isPreviewLoading: Boolean,
    savedTrack: AudioTrack?,
    onTogglePreview: () -> Unit,
    onDownloadMp3: () -> Unit,
    onPlayOffline: (AudioTrack) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("online_result_${track.id}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    if (!track.artworkUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = track.artworkUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (track.isFullLength) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = track.sourceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (track.isFullLength) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (track.durationMs > 0L) {
                            Text(
                                text = formatDurationMs(track.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onTogglePreview,
                    modifier = Modifier.testTag("online_preview_${track.id}")
                ) {
                    if (isPreviewLoading) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPreviewing) "Stop preview" else "Preview song",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (savedTrack != null) {
                    FilledTonalButton(
                        onClick = { onPlayOffline(savedTrack) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play")
                    }
                } else {
                    IconButton(
                        onClick = onDownloadMp3,
                        enabled = downloadProgress == null,
                        modifier = Modifier.testTag("online_download_${track.id}")
                    ) {
                        if (downloadProgress != null) {
                            CircularProgressIndicator(
                                progress = { downloadProgress.coerceIn(0.05f, 1f) },
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download MP3",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (downloadProgress != null) {
                LinearProgressIndicator(
                    progress = { downloadProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
            }
        }
    }
}
