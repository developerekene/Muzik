package com.devekene.muzik.ai

import android.util.Log
import com.devekene.muzik.data.model.AudioTrack
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AiSmartDjEngine"

data class AiDjMixPlan(
    val mixTitle: String,
    val subtitle: String,
    val djNotes: String,
    val recommendedCrossfadeMs: Int,
    val recommendedEqPreset: String,
    val orderedTracks: List<AudioTrack>
)

class AiSmartDjEngine {

    private val djMixSchema = Schema.obj(
        properties = mapOf(
            "mixTitle" to Schema.string(description = "Catchy 2-5 word DJ mix title"),
            "subtitle" to Schema.string(description = "Short mood/energy tagline"),
            "djNotes" to Schema.string(description = "2-sentence transition & energy flow explanation"),
            "recommendedCrossfadeMs" to Schema.integer(description = "Crossfade duration in ms between 0 and 6000"),
            "recommendedEqPreset" to Schema.string(
                description = "One of: Studio Flat, Warm Vinyl, Deep Bass, Vocal Clarity, Late Night, Acoustic Clarity"
            ),
            "orderedTrackIds" to Schema.array(
                items = Schema.integer(),
                description = "Ordered list of track IDs chosen from the provided offline library"
            )
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = djMixSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    suspend fun curateOfflineMix(
        moodPreset: String,
        customPrompt: String,
        libraryTracks: List<AudioTrack>,
        availableEqPresetNames: List<String>
    ): AiDjMixPlan {
        if (libraryTracks.isEmpty()) {
            throw IllegalStateException("Your offline library has no tracks yet. Scan or import audio files first.")
        }

        val catalogTracks = libraryTracks.take(80)
        val catalogText = buildString {
            catalogTracks.forEach { t ->
                val durSec = (t.durationMs / 1000L).coerceAtLeast(1L)
                appendLine(
                    "ID=${t.id} | Title=${t.title} | Artist=${t.artist} | Genre=${t.genre} | Format=${t.formatLabel} | Duration=${durSec}s | Plays=${t.playCount}"
                )
            }
        }

        val eqChoices = availableEqPresetNames.ifEmpty {
            listOf("Studio Flat", "Warm Vinyl", "Deep Bass", "Vocal Clarity", "Late Night", "Acoustic Clarity")
        }.joinToString(", ")

        val instruction = buildString {
            appendLine("You are the Muzik AI Smart DJ curating a seamless offline mix exclusively from the user's own local music library.")
            appendLine("Selected Mood/Activity: $moodPreset")
            if (customPrompt.isNotBlank()) {
                appendLine("Extra user request: $customPrompt")
            }
            appendLine("Available EQ presets: $eqChoices")
            appendLine("Pick between 3 and ${minOf(15, catalogTracks.size)} track IDs from the catalog below, ordered for smooth tempo/mood progression.")
            appendLine("ONLY return numeric IDs that appear verbatim in the catalog below.")
            appendLine()
            appendLine("OFFLINE LIBRARY CATALOG:")
            append(catalogText)
        }

        try {
            val response = withTimeout(60_000L) {
                model.generateContent(content { text(instruction) })
            }
            val rawJson = response.text?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("AI Smart DJ returned an empty mix plan.")

            return parsePlan(rawJson, catalogTracks, moodPreset)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Smart DJ timed out", e)
            throw IllegalStateException("AI Smart DJ timed out after 60 seconds. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Smart DJ curation failed", e)
            throw IllegalStateException(
                e.localizedMessage ?: "Failed to curate mix with AI Smart DJ."
            )
        }
    }

    private fun parsePlan(
        rawJson: String,
        catalogTracks: List<AudioTrack>,
        moodPreset: String
    ): AiDjMixPlan {
        val obj = JSONObject(rawJson)
        val byId = catalogTracks.associateBy { it.id }
        val idsArray: JSONArray? = obj.optJSONArray("orderedTrackIds")
        val selected = buildList<AudioTrack> {
            if (idsArray != null) {
                for (i in 0 until idsArray.length()) {
                    val id = idsArray.optLong(i, Long.MIN_VALUE)
                    val track = byId[id]
                    if (track != null && none { it.id == track.id }) {
                        add(track)
                    }
                }
            }
        }.ifEmpty {
            catalogTracks.take(minOf(10, catalogTracks.size))
        }

        val title = obj.optString("mixTitle").ifBlank { "$moodPreset Mix" }
        val subtitle = obj.optString("subtitle").ifBlank { "${selected.size} curated offline tracks" }
        val notes = obj.optString("djNotes").ifBlank {
            "Sequenced for smooth mood flow and seamless transitions across your local collection."
        }
        val crossfadeMs = obj.optInt("recommendedCrossfadeMs", 2500).coerceIn(0, 6000)
        val eqPreset = obj.optString("recommendedEqPreset").ifBlank { "Studio Flat" }

        return AiDjMixPlan(
            mixTitle = title,
            subtitle = subtitle,
            djNotes = notes,
            recommendedCrossfadeMs = crossfadeMs,
            recommendedEqPreset = eqPreset,
            orderedTracks = selected
        )
    }
}
