package com.devekene.muzik.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.devekene.muzik.ai.CleanedTrackTags
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.MuzikMood
import kotlinx.coroutines.launch

@Composable
fun TagEditorDialog(
    track: AudioTrack,
    onDismiss: () -> Unit,
    onPickCustomArt: suspend (Uri) -> String?,
    onAiCleanTags: suspend (AudioTrack) -> Result<CleanedTrackTags>,
    onSave: (
        title: String,
        artist: String,
        album: String,
        genre: String,
        moodTag: String,
        bpm: Int,
        year: Int,
        trackNumber: Int,
        customArtUri: String?
    ) -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var genre by remember(track.id) { mutableStateOf(track.genre) }
    var moodTag by remember(track.id) { mutableStateOf(track.moodTag.ifBlank { MuzikMood.CHILL.id }) }
    var bpmText by remember(track.id) { mutableStateOf(if (track.bpm > 0) track.bpm.toString() else "") }
    var yearText by remember(track.id) { mutableStateOf(if (track.trackYear > 0) track.trackYear.toString() else "") }
    var trackNumText by remember(track.id) { mutableStateOf(if (track.trackNumber > 0) track.trackNumber.toString() else "") }
    var customArtUri by remember(track.id) { mutableStateOf(track.effectiveAlbumArtUri) }
    var isCleaning by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker for custom cover art
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val persisted = onPickCustomArt(uri)
                if (persisted != null) {
                    customArtUri = persisted
                    statusText = "Custom cover art attached"
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Tag & Cover Art Studio", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TrackArtwork(
                        albumArtUri = customArtUri,
                        contentDescription = title,
                        modifier = Modifier.size(68.dp),
                        cornerRadius = 14.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tag_editor_pick_art_button")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Change Cover Art")
                        }
                        FilledTonalButton(
                            onClick = {
                                isCleaning = true
                                statusText = null
                                scope.launch {
                                    val result = onAiCleanTags(track)
                                    isCleaning = false
                                    result.onSuccess { cleaned ->
                                        title = cleaned.title
                                        artist = cleaned.artist
                                        album = cleaned.album
                                        genre = cleaned.genre
                                        moodTag = cleaned.mood.id
                                        if (cleaned.year > 0) yearText = cleaned.year.toString()
                                        statusText = "AI cleaned metadata & mood!"
                                    }.onFailure { err ->
                                        statusText = err.localizedMessage ?: "AI cleanup unavailable offline"
                                    }
                                }
                            },
                            enabled = !isCleaning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tag_editor_ai_clean_button")
                        ) {
                            if (isCleaning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isCleaning) "Cleaning…" else "AI Clean Tags")
                        }
                    }
                }

                statusText?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Track Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tag_editor_title_input")
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text("Album") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = bpmText,
                        onValueChange = { bpmText = it.filter(Char::isDigit).take(3) },
                        label = { Text("BPM") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = trackNumText,
                        onValueChange = { trackNumText = it.filter(Char::isDigit).take(3) },
                        label = { Text("Track #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "Assigned Mood",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MuzikMood.entries) { mood ->
                        FilterChip(
                            selected = moodTag.equals(mood.id, ignoreCase = true),
                            onClick = { moodTag = mood.id },
                            label = { Text(mood.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        title,
                        artist,
                        album,
                        genre,
                        moodTag,
                        bpmText.toIntOrNull() ?: 0,
                        yearText.toIntOrNull() ?: 0,
                        trackNumText.toIntOrNull() ?: 0,
                        customArtUri
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("tag_editor_save_button")
            ) {
                Text("Save Tags")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        shape = RoundedCornerShape(24.dp)
    )
}
