package com.devekene.muzik.data.repository

import android.net.Uri
import com.devekene.muzik.data.local.EqPresetEntity
import com.devekene.muzik.data.local.ListeningSessionEntity
import com.devekene.muzik.data.local.MuzikDao
import com.devekene.muzik.data.local.PlaylistEntity
import com.devekene.muzik.data.local.SettingsDataStore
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
import com.devekene.muzik.data.model.StatBucket
import com.devekene.muzik.data.model.ThemeMode
import com.devekene.muzik.data.model.TrackBookmark
import com.devekene.muzik.data.model.VisualizerMode
import com.devekene.muzik.data.scanner.LocalAudioScanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MuzikRepository(
    private val dao: MuzikDao,
    private val scanner: LocalAudioScanner,
    private val settingsStore: SettingsDataStore
) {
    val allTracks: Flow<List<AudioTrack>> = dao.observeAllTracks()
        .map { list -> list.map { it.toDomain() } }

    val recentlyPlayed: Flow<List<AudioTrack>> = dao.observeRecentlyPlayed()
        .map { list -> list.map { it.toDomain() } }

    val favoriteTracks: Flow<List<AudioTrack>> = dao.observeFavoriteTracks()
        .map { list -> list.map { it.toDomain() } }

    val losslessTracks: Flow<List<AudioTrack>> = dao.observeLosslessTracks()
        .map { list -> list.map { it.toDomain() } }

    val eqPresets: Flow<List<EqPreset>> = dao.observeEqPresets()
        .map { list -> list.map { it.toDomain() } }

    val userPreferences: Flow<UserAudioPreferences> = settingsStore.preferencesFlow

    val bluetoothProfiles: Flow<List<BluetoothDeviceProfile>> = dao.observeBluetoothProfiles()
        .map { list -> list.map { it.toDomain() } }

    val listeningStats: Flow<ListeningStatsSummary> = dao.observeAllListeningSessions()
        .map { sessions -> computeListeningStats(sessions) }

    val playlists: Flow<List<PlaylistSummary>> = combine(
        dao.observePlaylists(),
        dao.observeAllPlaylistCrossRefs(),
        dao.observeAllTracks()
    ) { playlistEntities, crossRefs, tracks ->
        val trackArtById = tracks.associate { it.id to it.albumArtUri }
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
                    rememberPosition = prev.rememberPosition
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
                    rememberPosition = prev.rememberPosition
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

    suspend fun addAiGeneratedTrack(
        uriString: String,
        title: String,
        genre: String,
        durationMs: Long,
        formatLabel: String = "WAV",
        mimeType: String = "audio/wav",
        lrcLyrics: String? = null
    ): AudioTrack {
        val id = -(kotlin.math.abs(uriString.hashCode().toLong()) + 10_000L)
        val isLossless = formatLabel.equals("WAV", ignoreCase = true) || formatLabel.equals("FLAC", ignoreCase = true)
        val entity = TrackEntity(
            id = id,
            uriString = uriString,
            title = title.trim().ifBlank { "Generated Music Track" },
            artist = "Muzik Studio",
            album = "Generate Music Creations",
            genre = genre.trim().ifBlank { "Original" },
            durationMs = durationMs.coerceAtLeast(1000L),
            albumArtUri = null,
            mimeType = mimeType,
            formatLabel = formatLabel,
            sampleRateHz = 44100,
            bitrateKbps = if (isLossless) 705 else 192,
            isLossless = isLossless,
            isOfflineAvailable = true,
            dateAdded = System.currentTimeMillis()
        )
        dao.upsertTrack(entity)
        if (!lrcLyrics.isNullOrBlank()) {
            dao.upsertTrackLyrics(TrackLyricsEntity(trackId = id, lrcContent = lrcLyrics))
        }
        return entity.toDomain()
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

    suspend fun setThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)
    suspend fun setUseDynamicColor(enabled: Boolean) = settingsStore.setUseDynamicColor(enabled)

    suspend fun saveEqSettings(
        enabled: Boolean,
        presetName: String,
        bandLevelsMb: List<Int>,
        bassBoost: Int,
        virtualizer: Int
    ) = settingsStore.setEqSettings(enabled, presetName, bandLevelsMb, bassBoost, virtualizer)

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
