package com.devekene.muzik.data.repository

import android.content.Context
import android.net.Uri
import com.devekene.muzik.data.local.BluetoothDeviceProfileEntity
import com.devekene.muzik.data.local.EqPresetEntity
import com.devekene.muzik.data.local.ListeningSessionEntity
import com.devekene.muzik.data.local.MuzikDao
import com.devekene.muzik.data.local.PlaylistEntity
import com.devekene.muzik.data.local.SettingsDataStore
import com.devekene.muzik.data.local.SmartPlaylistRuleEntity
import com.devekene.muzik.data.local.StudioDraftProjectEntity
import com.devekene.muzik.data.local.TrackBookmarkEntity
import com.devekene.muzik.data.local.TrackLyricsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupRestoreSummary(
    val playlistsCount: Int = 0,
    val eqPresetsCount: Int = 0,
    val bluetoothProfilesCount: Int = 0,
    val lyricsCount: Int = 0,
    val bookmarksCount: Int = 0,
    val listeningSessionsCount: Int = 0,
    val smartRulesCount: Int = 0,
    val draftsCount: Int = 0,
    val moodOverridesCount: Int = 0
)

class MuzikBackupManager(
    private val context: Context,
    private val dao: MuzikDao,
    private val settingsStore: SettingsDataStore
) {

    suspend fun buildBackupJson(): Pair<String, BackupRestoreSummary> = withContext(Dispatchers.IO) {
        val tracks = dao.getAllTracksSnapshot()
        val trackById = tracks.associateBy { it.id }
        val playlists = dao.getAllPlaylistsSnapshot()
        val crossRefs = dao.getAllPlaylistCrossRefsSnapshot()
        val eqPresets = dao.getAllEqPresetsSnapshot().filter { !it.isBuiltIn }
        val btProfiles = dao.getAllBluetoothProfilesSnapshot()
        val lyrics = dao.getAllLyricsSnapshot()
        val bookmarks = dao.getAllBookmarksSnapshot()
        val sessions = dao.getAllListeningSessionsSnapshot()
        val smartRules = dao.getAllSmartPlaylistRulesSnapshot()
        val drafts = dao.getAllStudioDraftsSnapshot()
        val prefs = settingsStore.preferencesFlow.first()

        val root = JSONObject().apply {
            put("app", "Muzik")
            put("schemaVersion", 3)
            put("exportedAt", System.currentTimeMillis())

            put("preferences", JSONObject().apply {
                put("tenBandEqEnabled", prefs.tenBandEqEnabled)
                put("tenBandGainsDb", JSONArray(prefs.tenBandGainsDb))
                put("activeAutoEqId", prefs.activeAutoEqId ?: "")
                put("minDurationFilterSec", prefs.minDurationFilterSec)
                put("excludedFolders", JSONArray(prefs.excludedFolders.toList()))
                put("replayGainEnabled", prefs.replayGainEnabled)
                put("targetLufs", prefs.targetLufs.toDouble())
                put("masteringProfile", prefs.masteringProfile.name)
                put("crossfadeDurationMs", prefs.crossfadeDurationMs)
            })

            val plArr = JSONArray()
            playlists.forEach { pl ->
                val refs = crossRefs.filter { it.playlistId == pl.id }.sortedBy { it.position }
                val trackRefsArr = JSONArray()
                refs.forEach { ref ->
                    val t = trackById[ref.trackId]
                    if (t != null) {
                        trackRefsArr.put(JSONObject().apply {
                            put("trackId", t.id)
                            put("title", t.title)
                            put("artist", t.artist)
                            put("uriString", t.uriString)
                        })
                    }
                }
                plArr.put(JSONObject().apply {
                    put("name", pl.name)
                    put("description", pl.description)
                    put("tracks", trackRefsArr)
                })
            }
            put("playlists", plArr)

            val eqArr = JSONArray()
            eqPresets.forEach { p ->
                eqArr.put(JSONObject().apply {
                    put("name", p.name)
                    put("bandLevelsCsv", p.bandLevelsCsv)
                    put("bassBoostStrength", p.bassBoostStrength)
                    put("virtualizerStrength", p.virtualizerStrength)
                })
            }
            put("customEqPresets", eqArr)

            val btArr = JSONArray()
            btProfiles.forEach { b ->
                btArr.put(JSONObject().apply {
                    put("deviceKey", b.deviceKey)
                    put("deviceName", b.deviceName)
                    put("eqPresetName", b.eqPresetName)
                    put("bassBoostStrength", b.bassBoostStrength)
                    put("virtualizerStrength", b.virtualizerStrength)
                    put("targetVolumePercent", b.targetVolumePercent)
                    put("autoResume", b.autoResume)
                })
            }
            put("bluetoothProfiles", btArr)

            val lyricsArr = JSONArray()
            lyrics.forEach { l ->
                val t = trackById[l.trackId]
                lyricsArr.put(JSONObject().apply {
                    put("trackId", l.trackId)
                    put("title", t?.title ?: "")
                    put("artist", t?.artist ?: "")
                    put("lrcContent", l.lrcContent)
                })
            }
            put("lyrics", lyricsArr)

            val bmArr = JSONArray()
            bookmarks.forEach { bm ->
                val t = trackById[bm.trackId]
                bmArr.put(JSONObject().apply {
                    put("trackId", bm.trackId)
                    put("title", t?.title ?: "")
                    put("artist", t?.artist ?: "")
                    put("positionMs", bm.positionMs)
                    put("label", bm.label)
                })
            }
            put("bookmarks", bmArr)

            val sessArr = JSONArray()
            sessions.take(500).forEach { s ->
                sessArr.put(JSONObject().apply {
                    put("trackId", s.trackId)
                    put("title", s.title)
                    put("artist", s.artist)
                    put("genre", s.genre)
                    put("isLossless", s.isLossless)
                    put("listenedMs", s.listenedMs)
                    put("timestamp", s.timestamp)
                })
            }
            put("listeningSessions", sessArr)

            val smartArr = JSONArray()
            smartRules.forEach { r ->
                smartArr.put(JSONObject().apply {
                    put("name", r.name)
                    put("subtitle", r.subtitle)
                    put("moodFilter", r.moodFilter ?: "")
                    put("minBpm", r.minBpm)
                    put("maxBpm", r.maxBpm)
                    put("losslessOnly", r.losslessOnly)
                    put("favoritesOnly", r.favoritesOnly)
                    put("neverPlayedOnly", r.neverPlayedOnly)
                    put("minDurationSec", r.minDurationSec)
                })
            }
            put("smartRules", smartArr)

            val moodArr = JSONArray()
            tracks.filter { it.moodTag.isNotBlank() || it.bpm > 0 || it.isFavorite }.forEach { t ->
                moodArr.put(JSONObject().apply {
                    put("trackId", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("moodTag", t.moodTag)
                    put("bpm", t.bpm)
                    put("isFavorite", t.isFavorite)
                })
            }
            put("trackMoodsAndFavorites", moodArr)

            val draftArr = JSONArray()
            drafts.forEach { d ->
                draftArr.put(JSONObject().apply {
                    put("title", d.title)
                    put("style", d.style)
                    put("bpm", d.bpm)
                    put("prompt", d.prompt)
                    put("payloadJson", d.payloadJson)
                    put("updatedAt", d.updatedAt)
                })
            }
            put("studioDrafts", draftArr)
        }

        val summary = BackupRestoreSummary(
            playlistsCount = playlists.size,
            eqPresetsCount = eqPresets.size,
            bluetoothProfilesCount = btProfiles.size,
            lyricsCount = lyrics.size,
            bookmarksCount = bookmarks.size,
            listeningSessionsCount = sessions.size,
            smartRulesCount = smartRules.size,
            draftsCount = drafts.size,
            moodOverridesCount = tracks.count { it.moodTag.isNotBlank() }
        )
        root.toString(2) to summary
    }

    suspend fun exportToUri(uri: Uri): BackupRestoreSummary = withContext(Dispatchers.IO) {
        val (json, summary) = buildBackupJson()
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: throw IllegalStateException("Could not open backup destination for writing.")
        summary
    }

    suspend fun importFromUri(uri: Uri): BackupRestoreSummary = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Could not open backup file for reading.")
        restoreFromJson(raw)
    }

    suspend fun restoreFromJson(rawJson: String): BackupRestoreSummary = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        if (root.optString("app") != "Muzik") {
            throw IllegalArgumentException("Selected file is not a valid Muzik backup archive.")
        }

        val localTracks = dao.getAllTracksSnapshot()
        fun resolveTrackId(id: Long, title: String, artist: String): Long? {
            if (localTracks.any { it.id == id }) return id
            return localTracks.firstOrNull {
                it.title.equals(title, ignoreCase = true) && it.artist.equals(artist, ignoreCase = true)
            }?.id
        }

        // Restore preferences
        root.optJSONObject("preferences")?.let { p ->
            val gainsArr = p.optJSONArray("tenBandGainsDb")
            val gains = if (gainsArr != null && gainsArr.length() == 10) {
                List(10) { idx -> gainsArr.optDouble(idx, 0.0).toFloat() }
            } else List(10) { 0f }
            settingsStore.setTenBandEq(
                enabled = p.optBoolean("tenBandEqEnabled", false),
                bandGainsDb = gains,
                activeAutoEqId = p.optString("activeAutoEqId").takeIf { it.isNotBlank() }
            )
            settingsStore.setMinDurationFilterSec(p.optInt("minDurationFilterSec", 0))
            val exArr = p.optJSONArray("excludedFolders")
            if (exArr != null) {
                val excluded = buildSet {
                    for (i in 0 until exArr.length()) {
                        val f = exArr.optString(i)
                        if (f.isNotBlank()) add(f)
                    }
                }
                settingsStore.setExcludedFolders(excluded)
            }
            settingsStore.setReplayGain(
                enabled = p.optBoolean("replayGainEnabled", true),
                targetLufs = p.optDouble("targetLufs", -14.0).toFloat()
            )
            settingsStore.setCrossfadeDurationMs(p.optInt("crossfadeDurationMs", 2000))
        }

        var playlistsRestored = 0
        root.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val plId = dao.insertPlaylist(
                    PlaylistEntity(name = name, description = obj.optString("description"))
                )
                val tArr = obj.optJSONArray("tracks")
                if (tArr != null) {
                    for (j in 0 until tArr.length()) {
                        val tObj = tArr.optJSONObject(j) ?: continue
                        val resolved = resolveTrackId(
                            tObj.optLong("trackId", -1L),
                            tObj.optString("title"),
                            tObj.optString("artist")
                        )
                        if (resolved != null) {
                            dao.addTrackToPlaylistAtEnd(plId, resolved)
                        }
                    }
                }
                playlistsRestored++
            }
        }

        var eqRestored = 0
        root.optJSONArray("customEqPresets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                dao.insertEqPreset(
                    EqPresetEntity(
                        name = name,
                        bandLevelsCsv = obj.optString("bandLevelsCsv", "0,0,0,0,0"),
                        bassBoostStrength = obj.optInt("bassBoostStrength", 0),
                        virtualizerStrength = obj.optInt("virtualizerStrength", 0),
                        isBuiltIn = false
                    )
                )
                eqRestored++
            }
        }

        var btRestored = 0
        root.optJSONArray("bluetoothProfiles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("deviceKey").trim()
                if (key.isBlank()) continue
                dao.upsertBluetoothProfile(
                    BluetoothDeviceProfileEntity(
                        deviceKey = key,
                        deviceName = obj.optString("deviceName", key),
                        eqPresetName = obj.optString("eqPresetName", "Acoustic Clarity"),
                        bassBoostStrength = obj.optInt("bassBoostStrength", 200),
                        virtualizerStrength = obj.optInt("virtualizerStrength", 180),
                        targetVolumePercent = obj.optInt("targetVolumePercent", 65),
                        autoResume = obj.optBoolean("autoResume", true)
                    )
                )
                btRestored++
            }
        }

        var lyricsRestored = 0
        root.optJSONArray("lyrics")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val content = obj.optString("lrcContent")
                val resolved = resolveTrackId(
                    obj.optLong("trackId", -1L),
                    obj.optString("title"),
                    obj.optString("artist")
                )
                if (resolved != null && content.isNotBlank()) {
                    dao.upsertTrackLyrics(TrackLyricsEntity(trackId = resolved, lrcContent = content))
                    lyricsRestored++
                }
            }
        }

        var bookmarksRestored = 0
        root.optJSONArray("bookmarks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val resolved = resolveTrackId(
                    obj.optLong("trackId", -1L),
                    obj.optString("title"),
                    obj.optString("artist")
                )
                if (resolved != null) {
                    dao.insertBookmark(
                        TrackBookmarkEntity(
                            trackId = resolved,
                            positionMs = obj.optLong("positionMs", 0L),
                            label = obj.optString("label", "Bookmark")
                        )
                    )
                    bookmarksRestored++
                }
            }
        }

        var sessionsRestored = 0
        root.optJSONArray("listeningSessions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                dao.insertListeningSession(
                    ListeningSessionEntity(
                        trackId = obj.optLong("trackId", 0L),
                        title = obj.optString("title", "Track"),
                        artist = obj.optString("artist", "Artist"),
                        genre = obj.optString("genre", "General"),
                        isLossless = obj.optBoolean("isLossless", false),
                        listenedMs = obj.optLong("listenedMs", 0L),
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                    )
                )
                sessionsRestored++
            }
        }

        var smartRestored = 0
        root.optJSONArray("smartRules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                dao.insertSmartPlaylistRule(
                    SmartPlaylistRuleEntity(
                        name = name,
                        subtitle = obj.optString("subtitle"),
                        moodFilter = obj.optString("moodFilter").takeIf { it.isNotBlank() },
                        minBpm = obj.optInt("minBpm", 0),
                        maxBpm = obj.optInt("maxBpm", 0),
                        losslessOnly = obj.optBoolean("losslessOnly", false),
                        favoritesOnly = obj.optBoolean("favoritesOnly", false),
                        neverPlayedOnly = obj.optBoolean("neverPlayedOnly", false),
                        minDurationSec = obj.optInt("minDurationSec", 0)
                    )
                )
                smartRestored++
            }
        }

        var moodsRestored = 0
        root.optJSONArray("trackMoodsAndFavorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val resolved = resolveTrackId(
                    obj.optLong("trackId", -1L),
                    obj.optString("title"),
                    obj.optString("artist")
                )
                if (resolved != null) {
                    val mood = obj.optString("moodTag")
                    val bpm = obj.optInt("bpm", 0)
                    if (mood.isNotBlank() || bpm > 0) {
                        dao.updateTrackMoodAndBpm(resolved, mood, bpm)
                        moodsRestored++
                    }
                    if (obj.optBoolean("isFavorite", false)) {
                        dao.setFavorite(resolved, true)
                    }
                }
            }
        }

        var draftsRestored = 0
        root.optJSONArray("studioDrafts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val payload = obj.optString("payloadJson")
                if (title.isBlank() || payload.isBlank()) continue
                dao.upsertStudioDraft(
                    StudioDraftProjectEntity(
                        title = title,
                        style = obj.optString("style", "Afrobeats"),
                        bpm = obj.optInt("bpm", 110),
                        prompt = obj.optString("prompt"),
                        payloadJson = payload,
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
                draftsRestored++
            }
        }

        BackupRestoreSummary(
            playlistsCount = playlistsRestored,
            eqPresetsCount = eqRestored,
            bluetoothProfilesCount = btRestored,
            lyricsCount = lyricsRestored,
            bookmarksCount = bookmarksRestored,
            listeningSessionsCount = sessionsRestored,
            smartRulesCount = smartRestored,
            draftsCount = draftsRestored,
            moodOverridesCount = moodsRestored
        )
    }
}
