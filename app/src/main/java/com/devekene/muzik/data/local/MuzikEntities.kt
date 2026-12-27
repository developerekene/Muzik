package com.devekene.muzik.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.BluetoothDeviceProfile
import com.devekene.muzik.data.model.EqPreset
import com.devekene.muzik.data.model.SmartPlaylistRule
import com.devekene.muzik.data.model.StudioDraftProject
import com.devekene.muzik.data.model.TrackBookmark

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: Long,
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val durationMs: Long,
    val albumArtUri: String?,
    val mimeType: String,
    val formatLabel: String,
    val sampleRateHz: Int,
    val bitrateKbps: Int,
    val isLossless: Boolean,
    val isOfflineAvailable: Boolean,
    val isFavorite: Boolean = false,
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0,
    val dateAdded: Long = System.currentTimeMillis(),
    val resumePositionMs: Long = 0L,
    val rememberPosition: Boolean = false,
    val moodTag: String = "",
    val bpm: Int = 0,
    val folderPath: String = "Local Music",
    val fileSizeBytes: Long = 0L,
    val customAlbumArtUri: String? = null,
    val trackYear: Int = 0,
    val trackNumber: Int = 0
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("trackId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: Long,
    val position: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "eq_presets")
data class EqPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val bandLevelsCsv: String,
    val bassBoostStrength: Int,
    val virtualizerStrength: Int,
    val isBuiltIn: Boolean
)

@Entity(tableName = "bluetooth_device_profiles")
data class BluetoothDeviceProfileEntity(
    @PrimaryKey val deviceKey: String,
    val deviceName: String,
    val eqPresetName: String,
    val bassBoostStrength: Int,
    val virtualizerStrength: Int,
    val targetVolumePercent: Int,
    val autoResume: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "track_lyrics")
data class TrackLyricsEntity(
    @PrimaryKey val trackId: Long,
    val lrcContent: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "track_bookmarks",
    indices = [Index("trackId")]
)
data class TrackBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val positionMs: Long,
    val label: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "listening_sessions",
    indices = [Index("timestamp")]
)
data class ListeningSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val title: String,
    val artist: String,
    val genre: String,
    val isLossless: Boolean,
    val listenedMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "smart_playlist_rules")
data class SmartPlaylistRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val subtitle: String = "",
    val moodFilter: String? = null,
    val minBpm: Int = 0,
    val maxBpm: Int = 0,
    val losslessOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    val neverPlayedOnly: Boolean = false,
    val minDurationSec: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "studio_draft_projects")
data class StudioDraftProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val style: String,
    val bpm: Int,
    val prompt: String,
    val payloadJson: String,
    val voiceFilePath: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

fun TrackEntity.toDomain(): AudioTrack = AudioTrack(
    id = id,
    uriString = uriString,
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    durationMs = durationMs,
    albumArtUri = albumArtUri,
    mimeType = mimeType,
    formatLabel = formatLabel,
    sampleRateHz = sampleRateHz,
    bitrateKbps = bitrateKbps,
    isLossless = isLossless,
    isOfflineAvailable = isOfflineAvailable,
    isFavorite = isFavorite,
    lastPlayedAt = lastPlayedAt,
    playCount = playCount,
    dateAdded = dateAdded,
    resumePositionMs = resumePositionMs,
    rememberPosition = rememberPosition,
    moodTag = moodTag,
    bpm = bpm,
    folderPath = folderPath,
    fileSizeBytes = fileSizeBytes,
    customAlbumArtUri = customAlbumArtUri,
    trackYear = trackYear,
    trackNumber = trackNumber
)

fun AudioTrack.toEntity(): TrackEntity = TrackEntity(
    id = id,
    uriString = uriString,
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    durationMs = durationMs,
    albumArtUri = albumArtUri,
    mimeType = mimeType,
    formatLabel = formatLabel,
    sampleRateHz = sampleRateHz,
    bitrateKbps = bitrateKbps,
    isLossless = isLossless,
    isOfflineAvailable = isOfflineAvailable,
    isFavorite = isFavorite,
    lastPlayedAt = lastPlayedAt,
    playCount = playCount,
    dateAdded = dateAdded,
    resumePositionMs = resumePositionMs,
    rememberPosition = rememberPosition,
    moodTag = moodTag,
    bpm = bpm,
    folderPath = folderPath,
    fileSizeBytes = fileSizeBytes,
    customAlbumArtUri = customAlbumArtUri,
    trackYear = trackYear,
    trackNumber = trackNumber
)

fun EqPresetEntity.toDomain(): EqPreset = EqPreset(
    id = id,
    name = name,
    bandLevelsMb = bandLevelsCsv.split(",").mapNotNull { it.trim().toIntOrNull() },
    bassBoostStrength = bassBoostStrength,
    virtualizerStrength = virtualizerStrength,
    isBuiltIn = isBuiltIn
)

fun BluetoothDeviceProfileEntity.toDomain(): BluetoothDeviceProfile = BluetoothDeviceProfile(
    deviceKey = deviceKey,
    deviceName = deviceName,
    eqPresetName = eqPresetName,
    bassBoostStrength = bassBoostStrength,
    virtualizerStrength = virtualizerStrength,
    targetVolumePercent = targetVolumePercent,
    autoResume = autoResume,
    updatedAt = updatedAt
)

fun BluetoothDeviceProfile.toEntity(): BluetoothDeviceProfileEntity = BluetoothDeviceProfileEntity(
    deviceKey = deviceKey,
    deviceName = deviceName,
    eqPresetName = eqPresetName,
    bassBoostStrength = bassBoostStrength,
    virtualizerStrength = virtualizerStrength,
    targetVolumePercent = targetVolumePercent,
    autoResume = autoResume,
    updatedAt = updatedAt
)

fun TrackBookmarkEntity.toDomain(): TrackBookmark = TrackBookmark(
    id = id,
    trackId = trackId,
    positionMs = positionMs,
    label = label,
    createdAt = createdAt
)

fun SmartPlaylistRuleEntity.toDomain(): SmartPlaylistRule = SmartPlaylistRule(
    id = id,
    name = name,
    subtitle = subtitle,
    moodFilter = moodFilter,
    minBpm = minBpm,
    maxBpm = maxBpm,
    losslessOnly = losslessOnly,
    favoritesOnly = favoritesOnly,
    neverPlayedOnly = neverPlayedOnly,
    minDurationSec = minDurationSec,
    isBuiltIn = false
)

fun SmartPlaylistRule.toEntity(): SmartPlaylistRuleEntity = SmartPlaylistRuleEntity(
    id = id,
    name = name,
    subtitle = subtitle,
    moodFilter = moodFilter,
    minBpm = minBpm,
    maxBpm = maxBpm,
    losslessOnly = losslessOnly,
    favoritesOnly = favoritesOnly,
    neverPlayedOnly = neverPlayedOnly,
    minDurationSec = minDurationSec
)

fun StudioDraftProjectEntity.toDomain(): StudioDraftProject = StudioDraftProject(
    id = id,
    title = title,
    style = style,
    bpm = bpm,
    prompt = prompt,
    payloadJson = payloadJson,
    voiceFilePath = voiceFilePath,
    updatedAt = updatedAt
)
