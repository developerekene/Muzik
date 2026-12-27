package com.devekene.muzik.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.devekene.muzik.data.model.MasteringProfile
import com.devekene.muzik.data.model.ThemeMode
import com.devekene.muzik.data.model.VisualizerMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "muzik_settings")

data class UserAudioPreferences(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val useDynamicColor: Boolean = false,
    val eqEnabled: Boolean = true,
    val activeEqPresetName: String = "Studio Flat",
    val customBandLevelsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val crossfadeDurationMs: Int = 2000,
    val gaplessPlayback: Boolean = true,
    val bluetoothAutoResume: Boolean = true,
    val bluetoothAutoEq: Boolean = true,
    val bluetoothEqPresetName: String = "Acoustic Clarity",
    val lastPlayedTrackId: Long? = null,
    val replayGainEnabled: Boolean = true,
    val targetLufs: Float = -14f,
    val masteringProfile: MasteringProfile = MasteringProfile.OFF,
    val visualizerMode: VisualizerMode = VisualizerMode.STUDIO_BARS,
    val albumAdaptiveTheme: Boolean = true,
    val tenBandEqEnabled: Boolean = false,
    val tenBandGainsDb: List<Float> = List(10) { 0f },
    val activeAutoEqId: String? = null,
    val minDurationFilterSec: Int = 0,
    val excludedFolders: Set<String> = emptySet()
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val ACTIVE_EQ_PRESET = stringPreferencesKey("active_eq_preset")
        val BAND_LEVELS_CSV = stringPreferencesKey("band_levels_csv")
        val BASS_BOOST = intPreferencesKey("bass_boost")
        val VIRTUALIZER = intPreferencesKey("virtualizer")
        val CROSSFADE_MS = intPreferencesKey("crossfade_ms")
        val GAPLESS = booleanPreferencesKey("gapless")
        val BT_AUTO_RESUME = booleanPreferencesKey("bt_auto_resume")
        val BT_AUTO_EQ = booleanPreferencesKey("bt_auto_eq")
        val BT_EQ_PRESET = stringPreferencesKey("bt_eq_preset")
        val LAST_PLAYED_ID = longPreferencesKey("last_played_id")
        val REPLAY_GAIN_ENABLED = booleanPreferencesKey("replay_gain_enabled")
        val TARGET_LUFS = floatPreferencesKey("target_lufs")
        val MASTERING_PROFILE = stringPreferencesKey("mastering_profile")
        val VISUALIZER_MODE = stringPreferencesKey("visualizer_mode")
        val ALBUM_ADAPTIVE_THEME = booleanPreferencesKey("album_adaptive_theme")
        val TEN_BAND_ENABLED = booleanPreferencesKey("ten_band_enabled")
        val TEN_BAND_GAINS_CSV = stringPreferencesKey("ten_band_gains_csv")
        val ACTIVE_AUTO_EQ_ID = stringPreferencesKey("active_auto_eq_id")
        val MIN_DURATION_FILTER_SEC = intPreferencesKey("min_duration_filter_sec")
        val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
    }

    val preferencesFlow: Flow<UserAudioPreferences> = context.settingsDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name
        val themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.LIGHT)
        val levelsCsv = prefs[Keys.BAND_LEVELS_CSV] ?: "0,0,0,0,0"
        val levels = levelsCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
            .ifEmpty { listOf(0, 0, 0, 0, 0) }
        val tenBandCsv = prefs[Keys.TEN_BAND_GAINS_CSV] ?: "0,0,0,0,0,0,0,0,0,0"
        val tenBand = tenBandCsv.split(",").mapNotNull { it.trim().toFloatOrNull() }
            .let { parsed -> if (parsed.size == 10) parsed else List(10) { 0f } }
        val mastering = runCatching {
            MasteringProfile.valueOf(prefs[Keys.MASTERING_PROFILE] ?: MasteringProfile.OFF.name)
        }.getOrDefault(MasteringProfile.OFF)
        val vizMode = runCatching {
            VisualizerMode.valueOf(prefs[Keys.VISUALIZER_MODE] ?: VisualizerMode.STUDIO_BARS.name)
        }.getOrDefault(VisualizerMode.STUDIO_BARS)

        UserAudioPreferences(
            themeMode = themeMode,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            activeEqPresetName = prefs[Keys.ACTIVE_EQ_PRESET] ?: "Studio Flat",
            customBandLevelsMb = levels,
            bassBoostStrength = prefs[Keys.BASS_BOOST] ?: 0,
            virtualizerStrength = prefs[Keys.VIRTUALIZER] ?: 0,
            crossfadeDurationMs = prefs[Keys.CROSSFADE_MS] ?: 2000,
            gaplessPlayback = prefs[Keys.GAPLESS] ?: true,
            bluetoothAutoResume = prefs[Keys.BT_AUTO_RESUME] ?: true,
            bluetoothAutoEq = prefs[Keys.BT_AUTO_EQ] ?: true,
            bluetoothEqPresetName = prefs[Keys.BT_EQ_PRESET] ?: "Acoustic Clarity",
            lastPlayedTrackId = prefs[Keys.LAST_PLAYED_ID],
            replayGainEnabled = prefs[Keys.REPLAY_GAIN_ENABLED] ?: true,
            targetLufs = prefs[Keys.TARGET_LUFS] ?: -14f,
            masteringProfile = mastering,
            visualizerMode = vizMode,
            albumAdaptiveTheme = prefs[Keys.ALBUM_ADAPTIVE_THEME] ?: true,
            tenBandEqEnabled = prefs[Keys.TEN_BAND_ENABLED] ?: false,
            tenBandGainsDb = tenBand,
            activeAutoEqId = prefs[Keys.ACTIVE_AUTO_EQ_ID]?.takeIf { it.isNotBlank() },
            minDurationFilterSec = prefs[Keys.MIN_DURATION_FILTER_SEC] ?: 0,
            excludedFolders = prefs[Keys.EXCLUDED_FOLDERS] ?: emptySet()
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setEqSettings(
        enabled: Boolean,
        presetName: String,
        bandLevelsMb: List<Int>,
        bassBoost: Int,
        virtualizer: Int
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = enabled
            prefs[Keys.ACTIVE_EQ_PRESET] = presetName
            prefs[Keys.BAND_LEVELS_CSV] = bandLevelsMb.joinToString(",")
            prefs[Keys.BASS_BOOST] = bassBoost
            prefs[Keys.VIRTUALIZER] = virtualizer
        }
    }

    suspend fun setTenBandEq(enabled: Boolean, bandGainsDb: List<Float>, activeAutoEqId: String?) {
        val safe = if (bandGainsDb.size == 10) bandGainsDb else List(10) { 0f }
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TEN_BAND_ENABLED] = enabled
            prefs[Keys.TEN_BAND_GAINS_CSV] = safe.joinToString(",") { String.format("%.2f", it) }
            if (activeAutoEqId.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_AUTO_EQ_ID)
            } else {
                prefs[Keys.ACTIVE_AUTO_EQ_ID] = activeAutoEqId
            }
        }
    }

    suspend fun setMinDurationFilterSec(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.MIN_DURATION_FILTER_SEC] = seconds.coerceIn(0, 600) }
    }

    suspend fun setExcludedFolders(folders: Set<String>) {
        context.settingsDataStore.edit { it[Keys.EXCLUDED_FOLDERS] = folders }
    }

    suspend fun setCrossfadeDurationMs(durationMs: Int) {
        context.settingsDataStore.edit { it[Keys.CROSSFADE_MS] = durationMs }
    }

    suspend fun setGaplessPlayback(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.GAPLESS] = enabled }
    }

    suspend fun setBluetoothAutoResume(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BT_AUTO_RESUME] = enabled }
    }

    suspend fun setBluetoothAutoEq(enabled: Boolean, presetName: String) {
        context.settingsDataStore.edit {
            it[Keys.BT_AUTO_EQ] = enabled
            it[Keys.BT_EQ_PRESET] = presetName
        }
    }

    suspend fun setLastPlayedTrackId(trackId: Long) {
        context.settingsDataStore.edit { it[Keys.LAST_PLAYED_ID] = trackId }
    }

    suspend fun setReplayGain(enabled: Boolean, targetLufs: Float) {
        context.settingsDataStore.edit {
            it[Keys.REPLAY_GAIN_ENABLED] = enabled
            it[Keys.TARGET_LUFS] = targetLufs.coerceIn(-20f, -9f)
        }
    }

    suspend fun setMasteringProfile(profile: MasteringProfile) {
        context.settingsDataStore.edit { it[Keys.MASTERING_PROFILE] = profile.name }
    }

    suspend fun setVisualizerMode(mode: VisualizerMode) {
        context.settingsDataStore.edit { it[Keys.VISUALIZER_MODE] = mode.name }
    }

    suspend fun setAlbumAdaptiveTheme(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.ALBUM_ADAPTIVE_THEME] = enabled }
    }
}
