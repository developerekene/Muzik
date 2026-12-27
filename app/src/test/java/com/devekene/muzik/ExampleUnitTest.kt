package com.devekene.muzik

import com.devekene.muzik.ai.AcousticFeatureVector
import com.devekene.muzik.ai.AiSongBlueprint
import com.devekene.muzik.ai.AudioSynthEngine
import com.devekene.muzik.ai.MoodScannerEngine
import com.devekene.muzik.ai.StudioMixSettings
import com.devekene.muzik.ai.StudioSoundPad
import com.devekene.muzik.ai.buildWavHeader
import com.devekene.muzik.ai.midiToFrequencyHz
import com.devekene.muzik.data.local.ListeningSessionEntity
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.EqPreset
import com.devekene.muzik.data.model.MasteringProfile
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.data.model.SmartPlaylistRule
import com.devekene.muzik.data.model.StemMixState
import com.devekene.muzik.data.repository.MuzikRepository
import com.devekene.muzik.data.repository.SmartPlaylistEngine
import com.devekene.muzik.playback.AudioTrimmerEngine
import com.devekene.muzik.playback.EqualizerManager
import com.devekene.muzik.playback.HeadphoneAutoEqCatalog
import com.devekene.muzik.playback.LrcParser
import com.devekene.muzik.playback.MuzikDspAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ExampleUnitTest {

    @Test
    fun lrcParserHandlesSyncedTimestampsAndPlainFallback() {
        val syncedRaw = """
            [ar:Muzik Artist]
            [00:02.50]Welcome to the sound
            [00:08.00][00:24.00]Chorus line repeats
            [00:14.250]Feel the bassline drop
        """.trimIndent()

        val parsed = LrcParser.parse(syncedRaw)
        assertEquals(4, parsed.size)
        assertEquals(2_500L, parsed[0].timestampMs)
        assertEquals("Welcome to the sound", parsed[0].text)
        assertEquals(8_000L, parsed[1].timestampMs)
        assertEquals(14_250L, parsed[2].timestampMs)
        assertEquals(24_000L, parsed[3].timestampMs)
        assertTrue(parsed.all { it.isSynced })

        assertEquals(-1, LrcParser.findActiveLineIndex(parsed, 1_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(parsed, 3_000L))
        assertEquals(1, LrcParser.findActiveLineIndex(parsed, 10_000L))
        assertEquals(3, LrcParser.findActiveLineIndex(parsed, 30_000L))

        val generated = LrcParser.buildSyncedLrcFromPlainLyrics("Line one\nLine two\nLine three", 30_000L)
        val reparsed = LrcParser.parse(generated)
        assertEquals(3, reparsed.size)
        assertTrue(reparsed.all { it.isSynced })
        assertTrue(reparsed[1].timestampMs > reparsed[0].timestampMs)
    }

    @Test
    fun dspAudioProcessorSupportsStemKaraokeReplayGainAndMastering() {
        val sampleRate = 44100
        val frames = 2048
        val stereoCenterVocal = ShortArray(frames * 2)
        // Generate a 1 kHz center-panned vocal-band sine wave (L == R)
        for (f in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * f / sampleRate) * 14_000.0).toInt().toShort()
            stereoCenterVocal[f * 2] = s
            stereoCenterVocal[f * 2 + 1] = s
        }

        val normalProcessor = MuzikDspAudioProcessor()
        val normalOut = normalProcessor.processPcmBuffer(stereoCenterVocal, channels = 2, sampleRate = sampleRate)
        val normalEnergy = normalOut.map { abs(it.toInt()) }.average()

        // Karaoke mode (muted vocals) attenuates center-panned mid-band vocals significantly
        val karaokeProcessor = MuzikDspAudioProcessor()
        karaokeProcessor.updateStemMix(StemMixState(vocalsMuted = true))
        val karaokeOut = karaokeProcessor.processPcmBuffer(stereoCenterVocal, channels = 2, sampleRate = sampleRate)
        val karaokeEnergy = karaokeOut.map { abs(it.toInt()) }.average()
        assertTrue("Karaoke mode should reduce center vocal energy", karaokeEnergy < normalEnergy * 0.45)

        // Muting all stems produces near-silence
        val mutedProcessor = MuzikDspAudioProcessor()
        mutedProcessor.updateStemMix(
            StemMixState(vocalsGain = 0f, drumsGain = 0f, bassGain = 0f, instrumentsGain = 0f)
        )
        val mutedOut = mutedProcessor.processPcmBuffer(stereoCenterVocal, channels = 2, sampleRate = sampleRate)
        val mutedPeak = mutedOut.maxOf { abs(it.toInt()) }
        assertTrue("All-zero stem gains should mute output", mutedPeak < 50)

        // Mastering profile alters dynamics/harmonics without clipping overflow
        val masterProcessor = MuzikDspAudioProcessor()
        masterProcessor.updateReplayGain(enabled = true, targetLufsDb = -14f)
        masterProcessor.updateMasteringProfile(MasteringProfile.CLUB_PUNCH)
        val masteredOut = masterProcessor.processPcmBuffer(stereoCenterVocal, channels = 2, sampleRate = sampleRate)
        assertTrue(masteredOut.any { it != 0.toShort() })
        assertNotEquals(normalOut.toList(), masteredOut.toList())
    }

    @Test
    fun tenBandParametricEqAndAutoEqCatalogBoostTargetFrequency() {
        val sampleRate = 44100
        val frames = 4096
        val stereo1k = ShortArray(frames * 2)
        for (f in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * f / sampleRate) * 6_000.0).toInt().toShort()
            stereo1k[f * 2] = s
            stereo1k[f * 2 + 1] = s
        }

        val flatProc = MuzikDspAudioProcessor()
        val flatOut = flatProc.processPcmBuffer(stereo1k, channels = 2, sampleRate = sampleRate)
        val flatRms = flatOut.drop(2000).map { abs(it.toInt()) }.average()

        // Band index 5 is 1 kHz; boosting +9 dB should significantly raise 1 kHz energy
        val boostedProc = MuzikDspAudioProcessor()
        boostedProc.updateTenBandEq(true, listOf(0f, 0f, 0f, 0f, 0f, 9f, 0f, 0f, 0f, 0f))
        val boostedOut = boostedProc.processPcmBuffer(stereo1k, channels = 2, sampleRate = sampleRate)
        val boostedRms = boostedOut.drop(2000).map { abs(it.toInt()) }.average()
        assertTrue("1 kHz +9 dB peaking filter should boost 1 kHz sine energy", boostedRms > flatRms * 1.8)

        val sonyMatch = HeadphoneAutoEqCatalog.findBestMatchForDeviceName("Sony WH-1000XM5")
        assertNotNull(sonyMatch)
        assertEquals("sony_wh1000xm5", sonyMatch?.id)
        val carMatch = HeadphoneAutoEqCatalog.findBestMatchForDeviceName("Toyota Car Audio")
        assertNotNull(carMatch)
        assertEquals("car_cabin_clear", carMatch?.id)
    }

    @Test
    fun moodScannerClassifiesKeywordsAndAcousticVectors() {
        val heartbreak = MoodScannerEngine.classifyDeterministic(
            trackId = 1L,
            title = "Broken Heartbreak Goodbye",
            artist = "Nova",
            album = "Tears",
            genre = "R&B"
        )
        assertEquals(MuzikMood.HEARTBREAK, heartbreak.mood)

        val bouncy = MoodScannerEngine.classifyDeterministic(
            trackId = 2L,
            title = "Lagos Sunset",
            artist = "Kene",
            album = "Afrobeats Bounce",
            genre = "Afrobeats"
        )
        assertEquals(MuzikMood.BOUNCY, bouncy.mood)

        val alone = MoodScannerEngine.classifyDeterministic(
            trackId = 3L,
            title = "Walking Alone in Solitude",
            artist = "Echo",
            album = "Quiet",
            genre = "Indie"
        )
        assertEquals(MuzikMood.ALONE, alone.mood)

        val danceByAcoustics = MoodScannerEngine.classifyDeterministic(
            trackId = 4L,
            title = "Untitled 04",
            artist = "Unknown",
            album = "Unknown",
            genre = "Unknown",
            acoustic = AcousticFeatureVector(
                rmsEnergy = 0.20f,
                zeroCrossingRate = 0.06f,
                bassRatio = 0.55f,
                estimatedBpm = 124
            )
        )
        assertEquals(MuzikMood.DANCE, danceByAcoustics.mood)
        assertEquals(124, danceByAcoustics.bpm)
    }

    @Test
    fun smartPlaylistEngineEvaluatesRulesFoldersAndDuplicates() {
        val t1 = AudioTrack(
            id = 1L,
            uriString = "content://a/1",
            title = "Midnight Groove",
            artist = "Kene",
            album = "Nights",
            genre = "Afrobeats",
            durationMs = 210_000L,
            albumArtUri = null,
            formatLabel = "FLAC",
            mimeType = "audio/flac",
            sampleRateHz = 96000,
            bitrateKbps = 2100,
            isLossless = true,
            isOfflineAvailable = true,
            isFavorite = true,
            lastPlayedAt = null,
            playCount = 3,
            dateAdded = 1_700_000_000L,
            folderPath = "Music/HiRes",
            moodTag = MuzikMood.BOUNCY.id,
            bpm = 118
        )
        val t2DuplicateLowerQuality = t1.copy(
            id = 2L,
            uriString = "content://a/2",
            formatLabel = "MP3",
            mimeType = "audio/mpeg",
            sampleRateHz = 44100,
            bitrateKbps = 192,
            isLossless = false,
            isFavorite = false,
            folderPath = "Downloads"
        )
        val t3Chill = t1.copy(
            id = 3L,
            uriString = "content://a/3",
            title = "Rainy Window",
            durationMs = 195_000L,
            isLossless = false,
            isFavorite = false,
            playCount = 0,
            folderPath = "Music/Chill",
            moodTag = MuzikMood.SAD.id,
            bpm = 82
        )

        val rule = SmartPlaylistRule(
            id = 10L,
            name = "Bouncy Lossless",
            moodFilter = MuzikMood.BOUNCY.id,
            minBpm = 110,
            losslessOnly = true
        )
        val matched = SmartPlaylistEngine.evaluateRule(rule, listOf(t1, t2DuplicateLowerQuality, t3Chill))
        assertEquals(listOf(1L), matched.map { it.id })

        val dupes = SmartPlaylistEngine.findDuplicateGroups(listOf(t1, t2DuplicateLowerQuality, t3Chill))
        assertEquals(1, dupes.size)
        assertEquals(1L, dupes.first().bestTrack.id)
        assertEquals(listOf(2L), dupes.first().duplicateTracks.map { it.id })

        val folders = SmartPlaylistEngine.computeFolderSummaries(
            listOf(t1, t2DuplicateLowerQuality, t3Chill),
            excludedFolders = setOf("Downloads")
        )
        assertTrue(folders.first { it.folderPath == "Downloads" }.isExcluded)
        assertFalse(folders.first { it.folderPath == "Music/HiRes" }.isExcluded)
    }

    @Test
    fun audioTrimmerAppliesFadesAndResamplesTo22k() {
        val pcm = ShortArray(4410) { 10_000.toShort() }
        AudioTrimmerEngine.applyFadesInPlace(pcm, sampleRate = 44100, fadeInMs = 20, fadeOutMs = 20)
        assertEquals(0.toShort(), pcm.first())
        assertEquals(0.toShort(), pcm.last())
        assertEquals(10_000.toShort(), pcm[pcm.size / 2])

        val resampled = AudioTrimmerEngine.resampleTo22k(pcm, sourceRate = 44100)
        assertEquals(2205, resampled.size)
    }

    @Test
    fun listeningStatsComputesTotalsLosslessRatioTopBucketsAndStreak() {
        val now = System.currentTimeMillis()
        val oneDayMs = 86_400_000L
        val sessions = listOf(
            ListeningSessionEntity(1, 10L, "Midnight Echo", "Kene", "Afrobeats", true, 180_000L, now),
            ListeningSessionEntity(2, 10L, "Midnight Echo", "Kene", "Afrobeats", true, 120_000L, now - oneDayMs),
            ListeningSessionEntity(3, 11L, "City Lights", "Nova", "Electronic", false, 100_000L, now - oneDayMs * 2)
        )

        val stats = MuzikRepository.computeListeningStats(sessions)
        assertEquals(400_000L, stats.totalListeningMs)
        assertEquals(3, stats.totalSessions)
        assertEquals(75, stats.losslessPercent)
        assertEquals(3, stats.streakDays)
        assertEquals("Kene", stats.topArtists.first().label)
        assertEquals("Afrobeats", stats.topGenres.first().label)
        assertTrue(stats.topTracks.first().label.startsWith("Midnight Echo"))
    }

    @Test
    fun multiTrackSynthEngineSupportsStemsSoloMuteVocalFxAndMastering() {
        assertEquals(440.0, midiToFrequencyHz(69), 0.01)
        val header = buildWavHeader(pcmDataSizeBytes = 1000, sampleRate = 44100)
        assertEquals(44, header.size)
        assertEquals('R'.code.toByte(), header[0])
        assertEquals('I'.code.toByte(), header[1])
        assertEquals('W'.code.toByte(), header[8])
        assertEquals('E'.code.toByte(), header[11])

        val engine = AudioSynthEngine()
        val blueprint = AiSongBlueprint(
            title = "Sunset Groove",
            style = "Afrobeats",
            bpm = 108,
            musicalKey = "C Minor",
            chordMidiNotes = listOf(48, 53, 55, 51),
            melodyMidiNotes = listOf(60, 0, 63, 67, 65, 0, 63, 60, 67, 0, 70, 67, 65, 63, 60, 0),
            kickSteps = listOf(1, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1, 0, 0),
            snareSteps = listOf(0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0),
            hiHatSteps = listOf(1, 0, 1, 0, 1, 0, 1, 1, 1, 0, 1, 0, 1, 0, 1, 1),
            lyrics = "Golden evening skies\nDancing under city lights",
            productionNotes = "Test mix"
        )

        val stems = engine.synthesizeStemTracks(
            blueprint = blueprint,
            selectedPads = setOf(StudioSoundPad.WARM_RHODES, StudioSoundPad.LOFI_KIT, StudioSoundPad.SUB_808),
            voicePcm22k = ShortArray(4000) { idx -> (sin(idx * 0.12) * 8000).toInt().toShort() }
        )
        assertTrue(stems.hasVoice)
        assertTrue(stems.totalSamples > 44100 * 10)
        assertTrue(stems.drums.any { it != 0.0 })
        assertTrue(stems.bass.any { it != 0.0 })
        assertTrue(stems.chords.any { it != 0.0 })

        val fullMix = engine.renderStemsToPcm16(
            stems,
            StudioMixSettings(
                vocalReverb = 0.5f,
                vocalPitchWarmth = 0.6f,
                masteringProfile = MasteringProfile.WARM_ANALOG
            )
        )
        assertTrue(fullMix.any { it != 0.toShort() })

        val soloDrums = engine.renderStemsToPcm16(
            stems,
            StudioMixSettings(soloTrack = "drums", masteringProfile = MasteringProfile.OFF)
        )
        assertTrue(soloDrums.any { it != 0.toShort() })
        assertFalse(fullMix.contentEquals(soloDrums))

        val allMuted = engine.renderStemsToPcm16(
            stems,
            StudioMixSettings(
                voiceMuted = true,
                chordsMuted = true,
                bassMuted = true,
                drumsMuted = true,
                masteringProfile = MasteringProfile.OFF
            )
        )
        assertTrue(allMuted.all { it == 0.toShort() })
        engine.release()
    }

    @Test
    fun equalizerManagerAppliesPresetsAndCustomBands() {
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
        assertEquals("Warm Bass", manager.state.value.activePresetName)
        assertEquals(550, manager.state.value.bands[0].levelMb)
        manager.setBandLevel(2, 400)
        assertEquals("Custom", manager.state.value.activePresetName)
        assertEquals(400, manager.state.value.bands[2].levelMb)
    }
}
