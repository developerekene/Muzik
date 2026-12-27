package com.devekene.muzik

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.devekene.muzik.ai.AiSongBlueprint
import com.devekene.muzik.ai.AudioSynthEngine
import com.devekene.muzik.ai.StudioSoundPad
import com.devekene.muzik.ai.buildWavHeader
import com.devekene.muzik.ai.midiToFrequencyHz
import com.devekene.muzik.data.local.MuzikDatabase
import com.devekene.muzik.data.local.SmartPlaylistRuleEntity
import com.devekene.muzik.data.local.StudioDraftProjectEntity
import com.devekene.muzik.data.local.TrackEntity
import com.devekene.muzik.data.model.EqPreset
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.playback.EqualizerManager
import com.devekene.muzik.playback.LrcParser
import com.devekene.muzik.widget.MuzikWidgetUpdater
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app identity and upgraded version metadata match release target`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Muzik", context.getString(R.string.app_name))
        assertEquals("com.devekene.muzik", BuildConfig.APPLICATION_ID)
        assertEquals(5, BuildConfig.VERSION_CODE)
        assertEquals("3.0.1", BuildConfig.VERSION_NAME)
    }

    @Test
    fun `strings include Generate Music tab and About Developer label`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Generate Music", context.getString(R.string.nav_studio))
        assertEquals("About Developer", context.getString(R.string.about_developer))
    }

    @Test
    fun `room database migrates cleanly from v1 through v2 to v3 and persists v3 tables`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "muzik_migration_test.db"
        context.deleteDatabase(dbName)

        // Create a real v1 SQLite schema matching Muzik v1 on existing user devices
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            sqlite.version = 1
            sqlite.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `tracks` (
                    `id` INTEGER NOT NULL, `uriString` TEXT NOT NULL, `title` TEXT NOT NULL,
                    `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `genre` TEXT NOT NULL,
                    `durationMs` INTEGER NOT NULL, `albumArtUri` TEXT, `mimeType` TEXT NOT NULL,
                    `formatLabel` TEXT NOT NULL, `sampleRateHz` INTEGER NOT NULL,
                    `bitrateKbps` INTEGER NOT NULL, `isLossless` INTEGER NOT NULL,
                    `isOfflineAvailable` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL,
                    `lastPlayedAt` INTEGER, `playCount` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            sqlite.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `playlists` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL,
                    `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sqlite.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `playlist_tracks` (
                    `playlistId` INTEGER NOT NULL, `trackId` INTEGER NOT NULL,
                    `position` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`playlistId`, `trackId`),
                    FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`trackId`) REFERENCES `tracks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)")
            sqlite.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `eq_presets` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL,
                    `bandLevelsCsv` TEXT NOT NULL, `bassBoostStrength` INTEGER NOT NULL,
                    `virtualizerStrength` INTEGER NOT NULL, `isBuiltIn` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sqlite.execSQL(
                """
                INSERT INTO tracks VALUES (
                    42, 'content://media/external/audio/media/42', 'Legacy Groove', 'Kene', 'First LP',
                    'Afrobeats', 200000, NULL, 'audio/flac', 'FLAC', 48000, 1411, 1, 1, 1, NULL, 4, 1700000000
                )
                """.trimIndent()
            )
        }

        // Open with Room v3 + MIGRATION_1_2 + MIGRATION_2_3 (runs Room's strict TableInfo validation!)
        val migratedDb = Room.databaseBuilder(context, MuzikDatabase::class.java, dbName)
            .addMigrations(MuzikDatabase.MIGRATION_1_2, MuzikDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = migratedDb.muzikDao()
            val tracks = dao.observeAllTracks().first()
            assertEquals(1, tracks.size)
            assertEquals("Legacy Groove", tracks.first().title)
            assertEquals("Local Music", tracks.first().folderPath)

            dao.updateTrackMoodAndBpm(42L, MuzikMood.BOUNCY.id, 116)
            val updated = dao.observeAllTracks().first().first()
            assertEquals(MuzikMood.BOUNCY.id, updated.moodTag)
            assertEquals(116, updated.bpm)

            dao.insertSmartPlaylistRule(
                SmartPlaylistRuleEntity(name = "Bouncy Vibes", moodFilter = MuzikMood.BOUNCY.id, minBpm = 100)
            )
            assertEquals(1, dao.observeSmartPlaylistRules().first().size)

            dao.upsertStudioDraft(
                StudioDraftProjectEntity(
                    title = "Lagos Bounce Draft",
                    style = "Afrobeats",
                    bpm = 114,
                    prompt = "Warm marimba groove",
                    payloadJson = "{}"
                )
            )
            assertEquals(1, dao.observeStudioDrafts().first().size)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `home screen widgets inflate remote views safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val playerViews = MuzikWidgetUpdater.buildPlayerRemoteViews(
            context = context,
            titleOverride = "Sunset Groove",
            artistOverride = "Kene",
            playingOverride = true
        )
        val quickViews = MuzikWidgetUpdater.buildQuickRemoteViews(context)
        assertNotNull(playerViews)
        assertNotNull(quickViews)
    }

    @Test
    fun `equalizer manager applies preset and updates band levels`() {
        val manager = EqualizerManager()
        val preset = EqPreset(
            id = 1L,
            name = "Warm Bass",
            bandLevelsMb = listOf(550, 350, 0, -100, 150),
            bassBoostStrength = 480,
            virtualizerStrength = 180,
            isBuiltIn = true
        )
        manager.applyPreset(preset)
        val state = manager.state.value
        assertEquals("Warm Bass", state.activePresetName)
        assertEquals(550, state.bands[0].levelMb)
        assertEquals(480, state.bassBoostStrength)
        assertEquals(180, state.virtualizerStrength)

        manager.setBandLevel(2, 400)
        assertEquals("Custom", manager.state.value.activePresetName)
        assertEquals(400, manager.state.value.bands[2].levelMb)
    }

    @Test
    fun `lrc parser parses synced lyrics and finds active line`() {
        val lrc = """
            [00:05.00]First line
            [00:12.50]Second line
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        assertEquals(2, parsed.size)
        assertEquals(0, LrcParser.findActiveLineIndex(parsed, 6_000L))
        assertEquals(1, LrcParser.findActiveLineIndex(parsed, 13_000L))
    }

    @Test
    fun `wav header and synth engine render valid multi-track audio`() {
        assertEquals(440.0, midiToFrequencyHz(69), 0.01)
        val header = buildWavHeader(pcmDataSizeBytes = 1000, sampleRate = 44100)
        assertEquals(44, header.size)
        assertEquals('R'.code.toByte(), header[0])
        assertEquals('W'.code.toByte(), header[8])

        val engine = AudioSynthEngine()
        val blueprint = AiSongBlueprint(
            title = "Test Groove",
            style = "Afrobeats",
            bpm = 110,
            musicalKey = "C Minor",
            chordMidiNotes = listOf(48, 53, 55, 51),
            melodyMidiNotes = listOf(60, 0, 63, 67, 65, 0, 63, 60, 67, 0, 70, 67, 65, 63, 60, 0),
            kickSteps = listOf(1, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1, 0, 0),
            snareSteps = listOf(0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0),
            hiHatSteps = listOf(1, 0, 1, 0, 1, 0, 1, 1, 1, 0, 1, 0, 1, 0, 1, 1),
            lyrics = "Instrumental test",
            productionNotes = "Test mix"
        )
        val pcm = engine.renderMixPcm16(
            blueprint = blueprint,
            selectedPads = setOf(StudioSoundPad.WARM_RHODES, StudioSoundPad.LOFI_KIT),
            voicePcm22k = ShortArray(2000) { 1200 }
        )
        assertTrue(pcm.size > 44100 * 10)
        assertTrue(pcm.any { it != 0.toShort() })
        engine.release()
    }
}
