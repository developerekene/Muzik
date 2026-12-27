package com.devekene.muzik.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.data.model.SmartPlaylistRule

@Composable
fun CreateSmartPlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (SmartPlaylistRule) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedMood by remember { mutableStateOf<MuzikMood?>(null) }
    var minBpmText by remember { mutableStateOf("") }
    var maxBpmText by remember { mutableStateOf("") }
    var losslessOnly by remember { mutableStateOf(false) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var neverPlayedOnly by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Smart Dynamic Playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    placeholder = { Text("e.g., Bouncy Gym Lossless") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_playlist_name_input")
                )

                Text("Filter by Mood (Optional)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedMood == null,
                            onClick = { selectedMood = null },
                            label = { Text("Any") }
                        )
                    }
                    items(MuzikMood.entries) { mood ->
                        FilterChip(
                            selected = selectedMood == mood,
                            onClick = { selectedMood = mood },
                            label = { Text(mood.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = minBpmText,
                        onValueChange = { minBpmText = it.filter(Char::isDigit).take(3) },
                        label = { Text("Min BPM") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxBpmText,
                        onValueChange = { maxBpmText = it.filter(Char::isDigit).take(3) },
                        label = { Text("Max BPM") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                RuleToggleRow("Lossless Hi-Fi Only", losslessOnly) { losslessOnly = it }
                RuleToggleRow("Favorites Only", favoritesOnly) { favoritesOnly = it }
                RuleToggleRow("Unplayed Tracks Only", neverPlayedOnly) { neverPlayedOnly = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalName = name.trim().ifBlank {
                        selectedMood?.let { "${it.label} Smart Mix" } ?: "My Smart Playlist"
                    }
                    val subtitle = buildList {
                        selectedMood?.let { add(it.label) }
                        val minB = minBpmText.toIntOrNull() ?: 0
                        val maxB = maxBpmText.toIntOrNull() ?: 0
                        if (minB > 0 || maxB > 0) add("${if (minB > 0) minB else 60}–${if (maxB > 0) maxB else 180} BPM")
                        if (losslessOnly) add("Lossless")
                        if (favoritesOnly) add("Favorites")
                        if (neverPlayedOnly) add("Never Played")
                    }.joinToString(" • ").ifBlank { "Auto-updating rule" }

                    onCreate(
                        SmartPlaylistRule(
                            name = finalName,
                            subtitle = subtitle,
                            moodFilter = selectedMood?.id,
                            minBpm = minBpmText.toIntOrNull() ?: 0,
                            maxBpm = maxBpmText.toIntOrNull() ?: 0,
                            losslessOnly = losslessOnly,
                            favoritesOnly = favoritesOnly,
                            neverPlayedOnly = neverPlayedOnly
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("smart_playlist_create_confirm")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun RuleToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
