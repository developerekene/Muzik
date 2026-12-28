package com.devekene.muzik.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.devekene.muzik.data.repository.BackupRestoreSummary
import kotlinx.coroutines.launch

@Composable
fun BackupRestoreScreen(
    onLoadPreview: suspend () -> BackupRestoreSummary,
    onExportToUri: suspend (Uri) -> Result<BackupRestoreSummary>,
    onImportFromUri: suspend (Uri) -> Result<BackupRestoreSummary>,
    onBack: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf(BackupRestoreSummary()) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        preview = runCatching { onLoadPreview() }.getOrDefault(BackupRestoreSummary())
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            isBusy = true
            statusMessage = null
            scope.launch {
                val res = onExportToUri(uri)
                isBusy = false
                res.onSuccess { s ->
                    preview = s
                    statusMessage = "Backup exported: ${s.playlistsCount} playlists, ${s.bluetoothProfilesCount} BT profiles, ${s.lyricsCount} lyrics, ${s.listeningSessionsCount} replay logs."
                }.onFailure { err ->
                    statusMessage = err.localizedMessage ?: "Export failed."
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isBusy = true
            statusMessage = null
            scope.launch {
                val res = onImportFromUri(uri)
                isBusy = false
                res.onSuccess { s ->
                    preview = runCatching { onLoadPreview() }.getOrDefault(s)
                    statusMessage = "Restore complete: ${s.playlistsCount} playlists, ${s.eqPresetsCount} EQ presets, ${s.bluetoothProfilesCount} BT profiles, ${s.lyricsCount} lyrics, ${s.moodOverridesCount} mood tags."
                }.onFailure { err ->
                    statusMessage = err.localizedMessage ?: "Restore failed."
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("backup_restore_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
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
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Portable offline archive — save locally or to Drive",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Included in Your Muzik Archive", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ArchiveStatRow("Custom Playlists", "${preview.playlistsCount}")
                    ArchiveStatRow("Mood & BPM Tags", "${preview.moodOverridesCount}")
                    ArchiveStatRow("Smart Dynamic Rules", "${preview.smartRulesCount}")
                    ArchiveStatRow("Custom EQ Presets & 10-Band Curve", "${preview.eqPresetsCount}")
                    ArchiveStatRow("Bluetooth Device Profiles", "${preview.bluetoothProfilesCount}")
                    ArchiveStatRow("Synced LRC Lyrics", "${preview.lyricsCount}")
                    ArchiveStatRow("Track Bookmarks", "${preview.bookmarksCount}")
                    ArchiveStatRow("Muzik Replay History Logs", "${preview.listeningSessionsCount}")
                    if (preview.draftsCount > 0) {
                        ArchiveStatRow("Archived Legacy Projects", "${preview.draftsCount}")
                    }
                }
            }
        }

        statusMessage?.let { msg ->
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { exportLauncher.launch("muzik-backup-v3.json") },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_export_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Rounded.Backup, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Export Portable Backup (.json)")
                }

                FilledTonalButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_import_button")
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Restore from Backup File")
                }
            }
        }
    }
}

@Composable
private fun ArchiveStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}
