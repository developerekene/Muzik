package com.devekene.muzik.data.model

import androidx.compose.runtime.Immutable

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System")
}

enum class RepeatModeState {
    OFF,
    ALL,
    ONE
}

enum class LibraryTab(val label: String) {
    TRACKS("Tracks"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    GENRES("Genres"),
    HIFI("Hi-Fi")
}

enum class AudioOutputType(val label: String) {
    SPEAKER("Device Speaker"),
    WIRED("Wired Audio"),
    USB_DAC("USB Hi-Fi DAC"),
    BLUETOOTH_A2DP("Bluetooth Audio"),
    BLUETOOTH_LE("Bluetooth LE Audio")
}

enum class MasteringProfile(val label: String, val subtitle: String) {
    OFF("Off", "Transparent direct playback"),
    STUDIO_REFERENCE("Studio Reference", "Balanced dynamics & crisp air shelf"),
    WARM_ANALOG("Warm Analog", "2nd-order tape warmth & smooth highs"),
    CLUB_PUNCH("Club Punch", "Punchy low-end & energetic limiter")
}

enum class VisualizerMode(val label: String) {
    STUDIO_BARS("Studio Bars"),
    RADIAL_PULSE("Radial Pulse"),
    VINYL_GROOVE("Vinyl Groove")
}

enum class MuzikMood(
    val id: String,
    val label: String,
    val tagline: String,
    val accentHex: Long,
    val secondaryHex: Long,
    val targetBpmRange: IntRange
) {
    HAPPY(
        id = "happy",
        label = "Happy",
        tagline = "Bright, sunlit feel-good energy",
        accentHex = 0xFFF59E0B,
        secondaryHex = 0xFFFB7185,
        targetBpmRange = 104..128
    ),
    SAD(
        id = "sad",
        label = "Sad",
        tagline = "Reflective melodies for quiet hours",
        accentHex = 0xFF3B82F6,
        secondaryHex = 0xFF6366F1,
        targetBpmRange = 64..92
    ),
    DANCE(
        id = "dance",
        label = "Dance",
        tagline = "Four-on-the-floor club & party grooves",
        accentHex = 0xFFEC4899,
        secondaryHex = 0xFF8B5CF6,
        targetBpmRange = 118..142
    ),
    BOUNCY(
        id = "bouncy",
        label = "Bouncy",
        tagline = "Afrobeats, bounce & infectious rhythm",
        accentHex = 0xFF10B981,
        secondaryHex = 0xFF06B6D4,
        targetBpmRange = 98..122
    ),
    ALONE(
        id = "alone",
        label = "Alone",
        tagline = "Solitary headphones & introspective space",
        accentHex = 0xFF475569,
        secondaryHex = 0xFF64748B,
        targetBpmRange = 68..96
    ),
    HEARTBREAK(
        id = "heartbreak",
        label = "Heartbreak",
        tagline = "Raw emotional anthems & slow burns",
        accentHex = 0xFFE11D48,
        secondaryHex = 0xFF9F1239,
        targetBpmRange = 66..95
    ),
    CHILL(
        id = "chill",
        label = "Chill",
        tagline = "Laid-back lo-fi, acoustic & smooth soul",
        accentHex = 0xFF14B8A6,
        secondaryHex = 0xFF0EA5E9,
        targetBpmRange = 75..102
    ),
    WORKOUT(
        id = "workout",
        label = "Hype",
        tagline = "High-voltage adrenaline & gym power",
        accentHex = 0xFFEA580C,
        secondaryHex = 0xFFDC2626,
        targetBpmRange = 124..165
    ),
    FOCUS(
        id = "focus",
        label = "Focus",
        tagline = "Steady flow for deep work & study",
        accentHex = 0xFF059669,
        secondaryHex = 0xFF0D9488,
        targetBpmRange = 80..112
    ),
    LATE_NIGHT(
        id = "late_night",
        label = "Late Night",
        tagline = "Velvet midnight drives & moody synths",
        accentHex = 0xFF7C3AED,
        secondaryHex = 0xFF312E81,
        targetBpmRange = 78..108
    );

    companion object {
        fun fromTag(raw: String?): MuzikMood? {
            if (raw.isNullOrBlank()) return null
            val norm = raw.trim().lowercase().replace(" ", "_").replace("-", "_")
            return entries.firstOrNull {
                it.id == norm || it.label.lowercase() == raw.trim().lowercase() || it.name.lowercase() == norm
            }
        }
    }
}

@Immutable
data class StemMixState(
    val vocalsGain: Float = 1f,
    val drumsGain: Float = 1f,
    val bassGain: Float = 1f,
    val instrumentsGain: Float = 1f,
    val vocalsMuted: Boolean = false,
    val drumsMuted: Boolean = false,
    val bassMuted: Boolean = false,
    val instrumentsMuted: Boolean = false,
    val soloStem: String? = null,
    val activePresetLabel: String = "Full Mix"
) {
    val isKaraokeActive: Boolean
        get() = vocalsMuted || vocalsGain <= 0.12f

    fun effectiveVocalsGain(): Float {
        if (soloStem != null) return if (soloStem == "vocals") vocalsGain else 0f
        return if (vocalsMuted) 0f else vocalsGain
    }

    fun effectiveDrumsGain(): Float {
        if (soloStem != null) return if (soloStem == "drums") drumsGain else 0f
        return if (drumsMuted) 0f else drumsGain
    }

    fun effectiveBassGain(): Float {
        if (soloStem != null) return if (soloStem == "bass") bassGain else 0f
        return if (bassMuted) 0f else bassGain
    }

    fun effectiveInstrumentsGain(): Float {
        if (soloStem != null) return if (soloStem == "instruments") instrumentsGain else 0f
        return if (instrumentsMuted) 0f else instrumentsGain
    }
}

@Immutable
data class VisualizerFrame(
    val bands: List<Float> = List(24) { 0.04f },
    val waveform: List<Float> = List(32) { 0f },
    val beatEnergy: Float = 0f,
    val estimatedLufs: Float = -14f
)

@Immutable
data class BluetoothDeviceProfile(
    val deviceKey: String,
    val deviceName: String,
    val eqPresetName: String = "Acoustic Clarity",
    val bassBoostStrength: Int = 200,
    val virtualizerStrength: Int = 180,
    val targetVolumePercent: Int = 65,
    val autoResume: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
data class TrackBookmark(
    val id: Long,
    val trackId: Long,
    val positionMs: Long,
    val label: String,
    val createdAt: Long
)

@Immutable
data class SleepTimerState(
    val isActive: Boolean = false,
    val remainingMs: Long = 0L,
    val totalMs: Long = 0L,
    val stopAtEndOfTrack: Boolean = false,
    val isFadingOut: Boolean = false
)

@Immutable
data class StatBucket(
    val label: String,
    val totalMs: Long,
    val playCount: Int
)

@Immutable
data class ListeningStatsSummary(
    val monthLabel: String = "",
    val totalListeningMs: Long = 0L,
    val totalSessions: Int = 0,
    val losslessPercent: Int = 0,
    val streakDays: Int = 0,
    val topArtists: List<StatBucket> = emptyList(),
    val topGenres: List<StatBucket> = emptyList(),
    val topTracks: List<StatBucket> = emptyList()
)

@Immutable
data class HeadphoneAutoEqProfile(
    val id: String,
    val name: String,
    val brand: String,
    val subtitle: String,
    val matchKeywords: List<String>,
    val tenBandGainsDb: List<Float>, // 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k
    val bassBoostStrength: Int,
    val virtualizerStrength: Int
)

@Immutable
data class TenBandEqState(
    val isTenBandEnabled: Boolean = false,
    val bandGainsDb: List<Float> = List(10) { 0f },
    val activeAutoEqId: String? = null
) {
    companion object {
        val FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    }
}

@Immutable
data class SmartPlaylistRule(
    val id: Long = 0L,
    val name: String,
    val subtitle: String = "",
    val moodFilter: String? = null,
    val minBpm: Int = 0,
    val maxBpm: Int = 0,
    val losslessOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    val neverPlayedOnly: Boolean = false,
    val minDurationSec: Int = 0,
    val isBuiltIn: Boolean = false
)

@Immutable
data class SmartPlaylistSummary(
    val rule: SmartPlaylistRule,
    val tracks: List<AudioTrack>
)

@Immutable
data class FolderSummary(
    val folderPath: String,
    val trackCount: Int,
    val isExcluded: Boolean
)

@Immutable
data class DuplicateTrackGroup(
    val key: String,
    val displayTitle: String,
    val bestTrack: AudioTrack,
    val duplicateTracks: List<AudioTrack>
)

@Immutable
data class MoodScanProgress(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val statusMessage: String? = null
)

@Immutable
data class StudioDraftProject(
    val id: Long = 0L,
    val title: String,
    val style: String,
    val bpm: Int,
    val prompt: String,
    val payloadJson: String,
    val voiceFilePath: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
data class AudioTrack(
    val id: Long,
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
    val isFavorite: Boolean,
    val lastPlayedAt: Long?,
    val playCount: Int,
    val dateAdded: Long,
    val resumePositionMs: Long = 0L,
    val rememberPosition: Boolean = false,
    val moodTag: String = "",
    val bpm: Int = 0,
    val folderPath: String = "Local Music",
    val fileSizeBytes: Long = 0L,
    val customAlbumArtUri: String? = null,
    val trackYear: Int = 0,
    val trackNumber: Int = 0
) {
    val effectiveAlbumArtUri: String?
        get() = customAlbumArtUri?.takeIf { it.isNotBlank() } ?: albumArtUri

    val resolvedMood: MuzikMood?
        get() = MuzikMood.fromTag(moodTag)

    val qualitySummary: String
        get() = buildString {
            append(formatLabel)
            if (sampleRateHz > 0) {
                val khz = sampleRateHz / 1000.0
                val formattedKhz = if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format("%.1f kHz", khz)
                append(" • $formattedKhz")
            }
            if (bitrateKbps > 0 && !isLossless) {
                append(" • $bitrateKbps kbps")
            } else if (isLossless) {
                append(" • Lossless")
            }
            if (bpm > 0) {
                append(" • $bpm BPM")
            }
        }
}

@Immutable
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val description: String,
    val trackCount: Int,
    val coverArtUri: String?,
    val createdAt: Long
)

@Immutable
data class CategoryGroup(
    val name: String,
    val subtitle: String,
    val trackCount: Int,
    val coverArtUri: String?,
    val hasLossless: Boolean
)

@Immutable
data class EqBandUi(
    val index: Int,
    val centerFreqHz: Int,
    val label: String,
    val levelMb: Int
)

@Immutable
data class EqPreset(
    val id: Long,
    val name: String,
    val bandLevelsMb: List<Int>,
    val bassBoostStrength: Int,
    val virtualizerStrength: Int,
    val isBuiltIn: Boolean
)

@Immutable
data class AudioOutputDevice(
    val id: Int,
    val name: String,
    val type: AudioOutputType,
    val isBluetooth: Boolean,
    val supportedSampleRates: List<Int>,
    val isActive: Boolean
)

@Immutable
data class BluetoothSyncState(
    val activeDevice: AudioOutputDevice? = null,
    val connectedDevices: List<AudioOutputDevice> = emptyList(),
    val isBluetoothConnected: Boolean = false,
    val hasBluetoothConnectPermission: Boolean = false,
    val autoResumeOnConnect: Boolean = true,
    val autoEqOnBluetooth: Boolean = true,
    val bluetoothEqPresetName: String = "Acoustic Clarity",
    val lastSyncEventMessage: String? = null
)

@Immutable
data class EqualizerState(
    val isEnabled: Boolean = true,
    val isHardwareAttached: Boolean = false,
    val activePresetName: String = "Studio Flat",
    val minBandLevelMb: Int = -1500,
    val maxBandLevelMb: Int = 1500,
    val bands: List<EqBandUi> = defaultFiveBands(),
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val presets: List<EqPreset> = emptyList()
) {
    companion object {
        fun defaultFiveBands(): List<EqBandUi> = listOf(
            EqBandUi(0, 60, "60Hz", 0),
            EqBandUi(1, 230, "230Hz", 0),
            EqBandUi(2, 910, "910Hz", 0),
            EqBandUi(3, 3600, "3.6kHz", 0),
            EqBandUi(4, 14000, "14kHz", 0)
        )
    }
}

@Immutable
data class PlayerState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val crossfadeDurationMs: Int = 2000,
    val gaplessPlayback: Boolean = true
)
