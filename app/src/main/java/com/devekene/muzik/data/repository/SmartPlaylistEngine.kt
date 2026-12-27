package com.devekene.muzik.data.repository

import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.DuplicateTrackGroup
import com.devekene.muzik.data.model.FolderSummary
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.data.model.SmartPlaylistRule
import com.devekene.muzik.data.model.SmartPlaylistSummary

object SmartPlaylistEngine {

    val builtInRules: List<SmartPlaylistRule> = listOf(
        SmartPlaylistRule(
            id = -101L,
            name = "Never Played Gems",
            subtitle = "Offline songs waiting for their first spin",
            neverPlayedOnly = true,
            isBuiltIn = true
        ),
        SmartPlaylistRule(
            id = -102L,
            name = "Lossless Favorites",
            subtitle = "Audiophile FLAC & WAV tracks you hearted",
            losslessOnly = true,
            favoritesOnly = true,
            isBuiltIn = true
        ),
        SmartPlaylistRule(
            id = -103L,
            name = "High Energy & Bounce",
            subtitle = "Upbeat 115+ BPM grooves for movement",
            minBpm = 115,
            isBuiltIn = true
        ),
        SmartPlaylistRule(
            id = -104L,
            name = "Late Night & Chill",
            subtitle = "Smooth 60–102 BPM tracks for unwinding",
            minBpm = 60,
            maxBpm = 102,
            isBuiltIn = true
        ),
        SmartPlaylistRule(
            id = -105L,
            name = "Long Mixes & Podcasts",
            subtitle = "Sessions 5 minutes or longer",
            minDurationSec = 300,
            isBuiltIn = true
        )
    )

    fun evaluateRule(rule: SmartPlaylistRule, tracks: List<AudioTrack>): List<AudioTrack> {
        return tracks.filter { track ->
            val moodOk = rule.moodFilter.isNullOrBlank() ||
                track.moodTag.equals(rule.moodFilter, ignoreCase = true) ||
                MuzikMood.fromTag(track.moodTag)?.id == MuzikMood.fromTag(rule.moodFilter)?.id

            val minBpmOk = rule.minBpm <= 0 || track.bpm >= rule.minBpm
            val maxBpmOk = rule.maxBpm <= 0 || (track.bpm in 1..rule.maxBpm)
            val losslessOk = !rule.losslessOnly || track.isLossless
            val favOk = !rule.favoritesOnly || track.isFavorite
            val neverPlayedOk = !rule.neverPlayedOnly || track.playCount == 0
            val minDurOk = rule.minDurationSec <= 0 || track.durationMs >= rule.minDurationSec * 1000L

            moodOk && minBpmOk && maxBpmOk && losslessOk && favOk && neverPlayedOk && minDurOk
        }.sortedWith(
            compareByDescending<AudioTrack> { it.isFavorite }
                .thenByDescending { it.playCount }
                .thenBy { it.title.lowercase() }
        )
    }

    fun buildSmartSummaries(
        customRules: List<SmartPlaylistRule>,
        tracks: List<AudioTrack>
    ): List<SmartPlaylistSummary> {
        return (builtInRules + customRules).map { rule ->
            SmartPlaylistSummary(
                rule = rule,
                tracks = evaluateRule(rule, tracks)
            )
        }
    }

    fun computeFolderSummaries(
        allTracks: List<AudioTrack>,
        excludedFolders: Set<String>
    ): List<FolderSummary> {
        val grouped = allTracks.groupBy { it.folderPath.ifBlank { "Local Music" } }
        val allPaths = (grouped.keys + excludedFolders).distinct().sortedBy { it.lowercase() }
        return allPaths.map { path ->
            FolderSummary(
                folderPath = path,
                trackCount = grouped[path]?.size ?: 0,
                isExcluded = path in excludedFolders
            )
        }
    }

    fun findDuplicateGroups(allTracks: List<AudioTrack>): List<DuplicateTrackGroup> {
        val grouped = allTracks.groupBy { track ->
            val normTitle = track.title.lowercase().replace(Regex("[^a-z0-9]"), "")
            val normArtist = track.artist.lowercase().replace(Regex("[^a-z0-9]"), "")
            val durationBucket = (track.durationMs / 4000L) // within 4 seconds
            "$normTitle|$normArtist|$durationBucket"
        }

        return grouped.entries
            .filter { (key, list) -> list.size > 1 && key.substringBefore("|").isNotBlank() }
            .map { (key, list) ->
                val ranked = list.sortedWith(
                    compareByDescending<AudioTrack> { it.isLossless }
                        .thenByDescending { it.sampleRateHz }
                        .thenByDescending { it.bitrateKbps }
                        .thenByDescending { it.fileSizeBytes }
                        .thenByDescending { it.playCount }
                )
                DuplicateTrackGroup(
                    key = key,
                    displayTitle = "${ranked.first().title} — ${ranked.first().artist}",
                    bestTrack = ranked.first(),
                    duplicateTracks = ranked.drop(1)
                )
            }
            .sortedByDescending { it.duplicateTracks.size }
    }
}
