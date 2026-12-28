package com.devekene.muzik.data.repository

import android.content.Context
import android.net.Uri
import com.devekene.muzik.data.local.EqPresetEntity
import com.devekene.muzik.data.local.ListeningSessionEntity
import com.devekene.muzik.data.local.MuzikDao
import com.devekene.muzik.data.local.PlaylistEntity
import com.devekene.muzik.data.local.SettingsDataStore
import com.devekene.muzik.data.local.StudioDraftProjectEntity
import com.devekene.muzik.data.local.TrackBookmarkEntity
import com.devekene.muzik.data.local.TrackEntity
import com.devekene.muzik.data.local.TrackLyricsEntity
import com.devekene.muzik.data.local.UserAudioPreferences
import com.devekene.muzik.data.local.toDomain
import com.devekene.muzik.data.local.toEntity
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.BluetoothDeviceProfile
import com.devekene.muzik.data.model.EqPreset
import com.devekene.muzik.data.model.ListeningStatsSummary
import com.devekene.muzik.data.model.MasteringProfile
import com.devekene.muzik.data.model.PlaylistSummary
import com.devekene.muzik.data.model.SmartPlaylistRule
import com.devekene.muzik.data.model.SmartPlaylistSummary
import com.devekene.muzik.data.model.StatBucket
import com.devekene.muzik.data.model.StudioDraftProject
import com.devekene.muzik.data.model.ThemeMode
import com.devekene.muzik.data.model.TrackBookmark
import com.devekene.muzik.data.model.VisualizerMode
import com.devekene.muzik.data.scanner.LocalAudioScanner
import com.devekene.muzik.data.scanner.LocalMoodScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MuzikRepository(
    private val dao: MuzikDao,
    private val scanner: LocalAudioScanner,
    private val settingsStore: SettingsDataStore
) {
    val userPreferences: Flow<UserAudioPreferences> = settingsStore.preferencesFlow

    val rawAllTracks: Flow<List<AudioTrack>> = dao.observeAllTracks()
        .map { list -> list.map { it.toDomain() } }

    val allTracks: Flow<List<AudioTrack>> = combine(rawAllTracks, userPreferences) { tracks, prefs ->
        val minMs = prefs.minDurationFilterSec * 1000L
        val excluded = prefs.excludedFolders
        tracks.filter { t ->
            t.durationMs >= minMs && t.folderPath !in excluded
        }
    }

    val recentlyPlayed: Flow<List<AudioTrack>> = combine(
        dao.observeRecentlyPlayed().map { list -> list.map { it.toDomain() } },
        userPreferences
    ) { tracks, prefs ->
        val minMs = prefs.minDurationFilterSec * 1000L
        tracks.filter { it.durationMs >= minMs && it.folderPath !in prefs.excludedFolders }
    }

    val favoriteTracks: Flow<List<AudioTrack>> = combine(
        dao.observeFavoriteTracks().map { list -> list.map { it.toDomain() } },
        userPreferences
    ) { tracks, prefs ->
        val minMs = prefs.minDurationFilterSec * 1000L
        tracks.filter { it.durationMs >= minMs && it.folderPath !in prefs.excludedFolders }
    }

    val losslessTracks: Flow<List<AudioTrack>> = combine(
        dao.observeLosslessTracks().map { list -> list.map { it.toDomain() } },
        userPreferences
    ) { tracks, prefs ->
        val minMs = prefs.minDurationFilterSec * 1000L
        tracks.filter { it.durationMs >= minMs && it.folderPath !in prefs.excludedFolders }
    }

    val eqPresets: Flow<List<EqPreset>> = dao.observeEqPresets()
        .map { list -> list.map { it.toDomain() } }

    val bluetoothProfiles: Flow<List<BluetoothDeviceProfile>> = dao.observeBluetoothProfiles()
        .map { list -> list.map { it.toDomain() } }

    val listeningStats: Flow<ListeningStatsSummary> = dao.observeAllListeningSessions()
        .map { sessions -> computeListeningStats(sessions) }

    val customSmartRules: Flow<List<SmartPlaylistRule>> = dao.observeSmartPlaylistRules()
        .map { list -> list.map { it.toDomain() } }

    val smartPlaylists: Flow<List<SmartPlaylistSummary>> = combine(customSmartRules, allTracks) { rules, tracks ->
        SmartPlaylistEngine.buildSmartSummaries(rules, tracks)
    }

    val studioDrafts: Flow<List<StudioDraftProject>> = dao.observeStudioDrafts()
        .map { list -> list.map { it.toDomain() } }

    val playlists: Flow<List<PlaylistSummary>> = combine(
        dao.observePlaylists(),
        dao.observeAllPlaylistCrossRefs(),
        dao.observeAllTracks()
    ) { playlistEntities, crossRefs, tracks ->
        val trackArtById = tracks.associate { it.id to (it.customAlbumArtUri ?: it.albumArtUri) }
        playlistEntities.map { pl ->
            val refsForPlaylist = crossRefs.filter { it.playlistId == pl.id }.sortedBy { it.position }
            val coverArt = refsForPlaylist.firstNotNullOfOrNull { trackArtById[it.trackId] }
            PlaylistSummary(
                id = pl.id,
                name = pl.name,
                description = pl.description,
                trackCount = refsForPlaylist.size,
                coverArtUri = coverArt,
                createdAt = pl.createdAt
            )
        }
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<AudioTrack>> =
        dao.observeTracksForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }

    fun observeLyricsForTrack(trackId: Long): Flow<String?> =
        dao.observeLyricsForTrack(trackId).map { it?.lrcContent }

    fun observeBookmarksForTrack(trackId: Long): Flow<List<TrackBookmark>> =
        dao.observeBookmarksForTrack(trackId).map { list -> list.map { it.toDomain() } }

    suspend fun scanDeviceLibrary(): Int {
        val existingById = dao.getAllTracksSnapshot().associateBy { it.id }
        val scanned = scanner.scanDeviceMediaStore()
        val merged = scanned.map { fresh ->
            val prev = existingById[fresh.id]
            if (prev != null) {
                fresh.copy(
                    isFavorite = prev.isFavorite,
                    lastPlayedAt = prev.lastPlayedAt,
                    playCount = prev.playCount,
                    resumePositionMs = prev.resumePositionMs,
                    rememberPosition = prev.rememberPosition,
                    moodTag = prev.moodTag.ifBlank { fresh.moodTag },
                    bpm = if (prev.bpm > 0) prev.bpm else fresh.bpm,
                    customAlbumArtUri = prev.customAlbumArtUri,
                    title = prev.title.ifBlank { fresh.title },
                    artist = prev.artist.ifBlank { fresh.artist },
                    album = prev.album.ifBlank { fresh.album },
                    genre = prev.genre.ifBlank { fresh.genre },
                    trackYear = if (prev.trackYear > 0) prev.trackYear else fresh.trackYear,
                    trackNumber = if (prev.trackNumber > 0) prev.trackNumber else fresh.trackNumber
                )
            } else {
                fresh.copy(rememberPosition = fresh.durationMs >= 10 * 60 * 1000L)
            }
        }
        if (merged.isNotEmpty()) {
            dao.upsertTracks(merged)
        }
        return merged.size
    }

    suspend fun importDocumentUris(uris: List<Uri>): List<AudioTrack> {
        val existingById = dao.getAllTracksSnapshot().associateBy { it.id }
        val imported = uris.mapNotNull { uri ->
            val entity = scanner.extractFromDocumentUri(uri) ?: return@mapNotNull null
            val prev = existingById[entity.id]
            if (prev != null) {
                entity.copy(
                    isFavorite = prev.isFavorite,
                    lastPlayedAt = prev.lastPlayedAt,
                    playCount = prev.playCount,
                    resumePositionMs = prev.resumePositionMs,
                    rememberPosition = prev.rememberPosition,
                    moodTag = prev.moodTag.ifBlank { entity.moodTag },
                    bpm = if (prev.bpm > 0) prev.bpm else entity.bpm,
                    customAlbumArtUri = prev.customAlbumArtUri
                )
            } else {
                entity.copy(rememberPosition = entity.durationMs >= 10 * 60 * 1000L)
            }
        }
        if (imported.isNotEmpty()) {
            dao.upsertTracks(imported)
        }
        return imported.map { it.toDomain() }
    }

    suspend fun addLocalAudioTrack(
        uriString: String,
        title: String,
        artist: String = "Unknown Artist",
        album: String = "Muzik Downloads",
        genre: String = "Downloaded",
        durationMs: Long = 180_000L,
        albumArtUri: String? = null,
        formatLabel: String = "MP3",
        mimeType: String = "audio/mpeg",
        bitrateKbps: Int = 192,
        fileSizeBytes: Long = 0L,
        lrcLyrics: String? = null,
        bpm: Int = 0,
        folderPath: String = "Music/Muzik Downloads"
    ): AudioTrack {
        val id = -(kotlin.math.abs(uriString.hashCode().toLong()) + 10_000L)
        val isLossless = formatLabel.equals("WAV", ignoreCase = true) || formatLabel.equals("FLAC", ignoreCase = true)
        val cleanTitle = title.trim().ifBlank { "Downloaded Track" }
        val cleanArtist = artist.trim().ifBlank { "Unknown Artist" }
        val cleanAlbum = album.trim().ifBlank { "Muzik Downloads" }
        val cleanGenre = genre.trim().ifBlank { "Downloaded" }
        val mood = LocalMoodScanner.classifyDeterministic(
            trackId = id,
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            genre = cleanGenre,
            durationMs = durationMs
        )
        val entity = TrackEntity(
            id = id,
            uriString = uriString,
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            genre = cleanGenre,
            durationMs = durationMs.coerceAtLeast(1000L),
            albumArtUri = albumArtUri,
            mimeType = mimeType,
            formatLabel = formatLabel,
            sampleRateHz = 44100,
            bitrateKbps = if (bitrateKbps > 0) bitrateKbps else if (isLossless) 705 else 192,
            isLossless = isLossless,
            isOfflineAvailable = true,
            dateAdded = System.currentTimeMillis(),
            moodTag = mood.mood.id,
            bpm = if (bpm > 0) bpm else mood.bpm,
            folderPath = folderPath,
            fileSizeBytes = fileSizeBytes.coerceAtLeast(0L)
        )
        dao.upsertTrack(entity)
        if (!lrcLyrics.isNullOrBlank()) {
            dao.upsertTrackLyrics(TrackLyricsEntity(trackId = id, lrcContent = lrcLyrics))
        }
        return entity.toDomain()
    }

    suspend fun updateTrackMoodAndBpm(trackId: Long, moodTag: String, bpm: Int) {
        dao.updateTrackMoodAndBpm(trackId, moodTag, bpm.coerceIn(0, 220))
    }

    suspend fun updateTrackMetadata(
        trackId: Long,
        title: String,
        artist: String,
        album: String,
        genre: String,
        moodTag: String,
        bpm: Int,
        trackYear: Int,
        trackNumber: Int,
        customAlbumArtUri: String?
    ) {
        dao.updateTrackMetadata(
            trackId = trackId,
            title = title.trim().ifBlank { "Untitled Track" },
            artist = artist.trim().ifBlank { "Unknown Artist" },
            album = album.trim().ifBlank { "Singles & Local" },
            genre = genre.trim().ifBlank { "General" },
            moodTag = moodTag.trim(),
            bpm = bpm.coerceIn(0, 220),
            trackYear = trackYear.coerceIn(0, 2100),
            trackNumber = trackNumber.coerceIn(0, 999),
            customAlbumArtUri = customAlbumArtUri?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun copyCustomAlbumArtToInternal(context: Context, trackId: Long, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val artDir = File(context.filesDir, "custom_art").apply { mkdirs() }
                val dest = File(artDir, "track_${trackId}_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext null
                Uri.fromFile(dest).toString()
            }.getOrNull()
        }

    suspend fun toggleFavorite(trackId: Long, newFavorite: Boolean) {
        dao.setFavorite(trackId, newFavorite)
    }

    suspend fun recordTrackPlayed(trackId: Long) {
        dao.markPlayed(trackId, System.currentTimeMillis())
        settingsStore.setLastPlayedTrackId(trackId)
    }

    suspend fun updateResumePosition(trackId: Long, positionMs: Long) {
        dao.updateResumePosition(trackId, positionMs.coerceAtLeast(0L))
    }

    suspend fun setRememberPosition(trackId: Long, remember: Boolean) {
        dao.setRememberPosition(trackId, remember)
    }

    suspend fun deleteTrack(trackId: Long) {
        dao.deleteTrack(trackId)
    }

    suspend fun deleteTracks(trackIds: List<Long>) {
        trackIds.forEach { dao.deleteTrack(it) }
    }

    suspend fun createPlaylist(name: String, description: String = ""): Long {
        return dao.insertPlaylist(
            PlaylistEntity(name = name.trim(), description = description.trim())
        )
    }

    suspend fun createPlaylistWithTracks(name: String, description: String, trackIds: List<Long>): Long {
        val id = createPlaylist(name, description)
        trackIds.forEach { tid ->
            dao.addTrackToPlaylistAtEnd(id, tid)
        }
        return id
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        dao.addTrackToPlaylistAtEnd(playlistId, trackId)
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        dao.removeTrackFromPlaylist(playlistId, trackId)
    }

    suspend fun saveSmartPlaylistRule(rule: SmartPlaylistRule): Long {
        return dao.insertSmartPlaylistRule(rule.toEntity())
    }

    suspend fun deleteSmartPlaylistRule(ruleId: Long) {
        dao.deleteSmartPlaylistRule(ruleId)
    }

    suspend fun saveStudioDraft(
        id: Long = 0L,
        title: String,
        style: String,
        bpm: Int,
        prompt: String,
        payloadJson: String,
        voiceFilePath: String? = null
    ): Long {
        return dao.upsertStudioDraft(
            StudioDraftProjectEntity(
                id = id,
                title = title.trim().ifBlank { "Untitled Draft" },
                style = style,
                bpm = bpm,
                prompt = prompt,
                payloadJson = payloadJson,
                voiceFilePath = voiceFilePath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteStudioDraft(draftId: Long) {
        dao.deleteStudioDraft(draftId)
    }

    suspend fun saveCustomEqPreset(
        name: String,
        bandLevelsMb: List<Int>,
        bassBoostStrength: Int,
        virtualizerStrength: Int
    ) {
        dao.insertEqPreset(
            EqPresetEntity(
                name = name.trim(),
                bandLevelsCsv = bandLevelsMb.joinToString(","),
                bassBoostStrength = bassBoostStrength,
                virtualizerStrength = virtualizerStrength,
                isBuiltIn = false
            )
        )
    }

    suspend fun deleteCustomEqPreset(presetId: Long) {
        dao.deleteCustomEqPreset(presetId)
    }

    // Per-device Bluetooth profiles
    suspend fun getBluetoothProfile(deviceKey: String): BluetoothDeviceProfile? =
        dao.getBluetoothProfile(deviceKey)?.toDomain()

    suspend fun saveBluetoothProfile(profile: BluetoothDeviceProfile) {
        dao.upsertBluetoothProfile(profile.toEntity())
    }

    suspend fun deleteBluetoothProfile(deviceKey: String) {
        dao.deleteBluetoothProfile(deviceKey)
    }

    // Lyrics
    suspend fun saveTrackLyrics(trackId: Long, lrcContent: String) {
        dao.upsertTrackLyrics(TrackLyricsEntity(trackId = trackId, lrcContent = lrcContent))
    }

    suspend fun deleteTrackLyrics(trackId: Long) {
        dao.deleteTrackLyrics(trackId)
    }

    // Bookmarks
    suspend fun addBookmark(trackId: Long, positionMs: Long, label: String): Long {
        return dao.insertBookmark(
            TrackBookmarkEntity(
                trackId = trackId,
                positionMs = positionMs.coerceAtLeast(0L),
                label = label.trim().ifBlank { "Bookmark" }
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        dao.deleteBookmark(bookmarkId)
    }

    // Listening stats
    suspend fun recordListeningSession(track: AudioTrack, listenedMs: Long) {
        if (listenedMs < 3000L) return
        dao.insertListeningSession(
            ListeningSessionEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                genre = track.genre,
                isLossless = track.isLossless,
                listenedMs = listenedMs,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    // Backup & Restore
    suspend fun exportBackupToUri(context: Context, uri: Uri): BackupRestoreSummary {
        return MuzikBackupManager(context, dao, settingsStore).exportToUri(uri)
    }

    suspend fun importBackupFromUri(context: Context, uri: Uri): BackupRestoreSummary {
        return MuzikBackupManager(context, dao, settingsStore).importFromUri(uri)
    }

    suspend fun getBackupStatsPreview(context: Context): BackupRestoreSummary {
        return MuzikBackupManager(context, dao, settingsStore).buildBackupJson().second
    }

    // Preferences
    suspend fun setThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)
    suspend fun setUseDynamicColor(enabled: Boolean) = settingsStore.setUseDynamicColor(enabled)

    suspend fun saveEqSettings(
        enabled: Boolean,
        presetName: String,
        bandLevelsMb: List<Int>,
        bassBoost: Int,
        virtualizer: Int
    ) = settingsStore.setEqSettings(enabled, presetName, bandLevelsMb, bassBoost, virtualizer)

    suspend fun setTenBandEq(enabled: Boolean, bandGainsDb: List<Float>, activeAutoEqId: String?) =
        settingsStore.setTenBandEq(enabled, bandGainsDb, activeAutoEqId)

    suspend fun setMinDurationFilterSec(seconds: Int) = settingsStore.setMinDurationFilterSec(seconds)

    suspend fun toggleExcludedFolder(folderPath: String) {
        val current = userPreferences.first().excludedFolders
        val updated = if (folderPath in current) current - folderPath else current + folderPath
        settingsStore.setExcludedFolders(updated)
    }

    suspend fun setCrossfadeDurationMs(durationMs: Int) = settingsStore.setCrossfadeDurationMs(durationMs)
    suspend fun setGaplessPlayback(enabled: Boolean) = settingsStore.setGaplessPlayback(enabled)
    suspend fun setBluetoothAutoResume(enabled: Boolean) = settingsStore.setBluetoothAutoResume(enabled)
    suspend fun setBluetoothAutoEq(enabled: Boolean, presetName: String) =
        settingsStore.setBluetoothAutoEq(enabled, presetName)

    suspend fun setReplayGain(enabled: Boolean, targetLufs: Float) =
        settingsStore.setReplayGain(enabled, targetLufs)

    suspend fun setMasteringProfile(profile: MasteringProfile) =
        settingsStore.setMasteringProfile(profile)

    suspend fun setVisualizerMode(mode: VisualizerMode) =
        settingsStore.setVisualizerMode(mode)

    suspend fun setAlbumAdaptiveTheme(enabled: Boolean) =
        settingsStore.setAlbumAdaptiveTheme(enabled)

    companion object {
        fun computeListeningStats(sessions: List<ListeningSessionEntity>): ListeningStatsSummary {
            val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
            val monthLabel = monthFmt.format(Date())
            if (sessions.isEmpty()) {
                return ListeningStatsSummary(monthLabel = monthLabel)
            }

            val totalMs = sessions.sumOf { it.listenedMs }
            val losslessMs = sessions.filter { it.isLossless }.sumOf { it.listenedMs }
            val losslessPct = if (totalMs > 0L) ((losslessMs * 100L) / totalMs).toInt() else 0

            val topArtists = sessions.groupBy { it.artist }
                .map { (artist, list) ->
                    StatBucket(artist, list.sumOf { it.listenedMs }, list.size)
                }
                .sortedByDescending { it.totalMs }
                .take(5)

            val topGenres = sessions.groupBy { it.genre }
                .map { (genre, list) ->
                    StatBucket(genre, list.sumOf { it.listenedMs }, list.size)
                }
                .sortedByDescending { it.totalMs }
                .take(5)

            val topTracks = sessions.groupBy { "${it.title} — ${it.artist}" }
                .map { (label, list) ->
                    StatBucket(label, list.sumOf { it.listenedMs }, list.size)
                }
                .sortedByDescending { it.totalMs }
                .take(5)

            val uniqueDays = sessions.map { session ->
                val cal = Calendar.getInstance().apply { timeInMillis = session.timestamp }
                cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
            }.distinct().sortedDescending()

            var streak = 0
            val todayCal = Calendar.getInstance()
            var expectedDay = todayCal.get(Calendar.YEAR) * 1000 + todayCal.get(Calendar.DAY_OF_YEAR)
            for (day in uniqueDays) {
                if (day == expectedDay || (streak == 0 && day == expectedDay - 1)) {
                    streak++
                    expectedDay = day - 1
                } else if (day < expectedDay) {
                    break
                }
            }

            return ListeningStatsSummary(
                monthLabel = monthLabel,
                totalListeningMs = totalMs,
                totalSessions = sessions.size,
                losslessPercent = losslessPct.coerceIn(0, 100),
                streakDays = streak,
                topArtists = topArtists,
                topGenres = topGenres,
                topTracks = topTracks
            )
        }
    }
}
