package com.devekene.muzik.playback

import androidx.compose.runtime.Immutable

@Immutable
data class LrcLine(
    val timestampMs: Long,
    val text: String,
    val isSynced: Boolean = true
)

object LrcParser {

    private val timestampRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(rawContent: String?, fallbackDurationMs: Long = 0L): List<LrcLine> {
        if (rawContent.isNullOrBlank()) return emptyList()

        val syncedLines = mutableListOf<LrcLine>()
        val plainLines = mutableListOf<String>()

        rawContent.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) return@forEach

            val matches = timestampRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lyricText = trimmed.replace(timestampRegex, "").trim()
                if (lyricText.isNotEmpty()) {
                    matches.forEach { match ->
                        val min = match.groupValues[1].toLongOrNull() ?: 0L
                        val sec = match.groupValues[2].toLongOrNull() ?: 0L
                        val fracRaw = match.groupValues[3]
                        val millis = when (fracRaw.length) {
                            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                            3 -> fracRaw.toLongOrNull() ?: 0L
                            else -> 0L
                        }
                        syncedLines.add(
                            LrcLine(
                                timestampMs = min * 60_000L + sec * 1000L + millis,
                                text = lyricText,
                                isSynced = true
                            )
                        )
                    }
                }
            } else if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
                // Skip metadata tags like [ar:Artist], keep regular plain lyric lines
                plainLines.add(trimmed)
            }
        }

        if (syncedLines.isNotEmpty()) {
            return syncedLines.sortedBy { it.timestampMs }
        }

        if (plainLines.isEmpty()) return emptyList()

        val totalMs = fallbackDurationMs.coerceAtLeast(plainLines.size * 4000L)
        val step = totalMs / plainLines.size.coerceAtLeast(1)
        return plainLines.mapIndexed { idx, line ->
            LrcLine(
                timestampMs = idx * step,
                text = line,
                isSynced = false
            )
        }
    }

    fun findActiveLineIndex(lines: List<LrcLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= positionMs + 150L) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    fun buildSyncedLrcFromPlainLyrics(lyrics: String, durationMs: Long): String {
        val cleanLines = lyrics.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("Instrumental session", ignoreCase = true) }
            .toList()
        if (cleanLines.isEmpty()) return ""

        val safeDuration = durationMs.coerceAtLeast(cleanLines.size * 3000L)
        val leadInMs = (safeDuration * 0.06).toLong().coerceAtMost(2000L)
        val usableMs = (safeDuration - leadInMs).coerceAtLeast(1000L)
        val step = usableMs / cleanLines.size.coerceAtLeast(1)

        return buildString {
            cleanLines.forEachIndexed { idx, line ->
                val ts = leadInMs + idx * step
                appendLine("${formatLrcTimestamp(ts)}$line")
            }
        }.trim()
    }

    fun formatLrcTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val minutes = clamped / 60_000L
        val seconds = (clamped % 60_000L) / 1000L
        val centis = (clamped % 1000L) / 10L
        return String.format("[%02d:%02d.%02d]", minutes, seconds, centis)
    }
}
