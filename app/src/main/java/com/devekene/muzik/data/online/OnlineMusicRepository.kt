package com.devekene.muzik.data.online

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OnlineTrackResult(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val durationMs: Long,
    val artworkUrl: String?,
    val audioUrl: String,
    val sourceLabel: String,
    val isFullLength: Boolean = true
)

data class DownloadedMp3Result(
    val uriString: String,
    val displayLocation: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val localArtworkUri: String?,
    val formatLabel: String = "MP3",
    val mimeType: String = "audio/mpeg"
)

class OnlineMusicRepository(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Searches real public HTTPS music catalogs (Audius full-length MP3s, Deezer MP3 catalog,
     * and Internet Archive open MP3 library) with zero API keys or Firebase backend required.
     */
    suspend fun searchSongs(rawQuery: String): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isBlank()) return@withContext emptyList()
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to search online.")
        }

        coroutineScope {
            val audiusDeferred = async { runCatching { searchAudius(query) }.getOrDefault(emptyList()) }
            val deezerDeferred = async { runCatching { searchDeezer(query) }.getOrDefault(emptyList()) }
            val archiveDeferred = async { runCatching { searchInternetArchive(query) }.getOrDefault(emptyList()) }

            val combined = buildList {
                addAll(audiusDeferred.await())
                addAll(archiveDeferred.await())
                addAll(deezerDeferred.await())
            }

            // Deduplicate by normalized title + artist, keeping full-length tracks first
            val seen = HashSet<String>()
            combined.filter { track ->
                val key = "${track.title.lowercase().trim()}|${track.artist.lowercase().trim()}"
                track.audioUrl.isNotBlank() && seen.add(key)
            }
        }
    }

    private fun searchAudius(query: String): List<OnlineTrackResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.audius.co/v1/tracks/search?query=$encoded&limit=15&app_name=Muzik"
        val body = executeGetText(url) ?: return emptyList()
        val root = JSONObject(body)
        val data = root.optJSONArray("data") ?: return emptyList()
        val results = mutableListOf<OnlineTrackResult>()

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = item.optString("title").trim().takeIf { it.isNotBlank() } ?: continue
            val userObj = item.optJSONObject("user")
            val artist = userObj?.optString("name")?.trim()?.takeIf { it.isNotBlank() } ?: "Independent Artist"
            val genre = item.optString("genre").trim().ifBlank { "Online Music" }
            val durationSec = item.optLong("duration", 0L).coerceAtLeast(0L)
            val artworkObj = item.optJSONObject("artwork")
            val artUrl = artworkObj?.optString("480x480")?.takeIf { it.startsWith("https://") }
                ?: artworkObj?.optString("150x150")?.takeIf { it.startsWith("https://") }
            val streamUrl = "https://api.audius.co/v1/tracks/$id/stream?app_name=Muzik"

            results.add(
                OnlineTrackResult(
                    id = "audius_$id",
                    title = title,
                    artist = artist,
                    album = "Muzik Downloads",
                    genre = genre,
                    durationMs = durationSec * 1000L,
                    artworkUrl = artUrl,
                    audioUrl = streamUrl,
                    sourceLabel = "Full MP3",
                    isFullLength = true
                )
            )
        }
        return results
    }

    private fun searchDeezer(query: String): List<OnlineTrackResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.deezer.com/search?q=$encoded&limit=15"
        val body = executeGetText(url) ?: return emptyList()
        val root = JSONObject(body)
        val data = root.optJSONArray("data") ?: return emptyList()
        val results = mutableListOf<OnlineTrackResult>()

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            val title = item.optString("title").trim().takeIf { it.isNotBlank() } ?: continue
            val previewUrl = item.optString("preview").trim().takeIf { it.startsWith("http") } ?: continue
            val secureAudioUrl = normalizeHttpsUrl(previewUrl)
            val artist = item.optJSONObject("artist")?.optString("name")?.trim()?.ifBlank { "Unknown Artist" }
                ?: "Unknown Artist"
            val albumObj = item.optJSONObject("album")
            val album = albumObj?.optString("title")?.trim()?.ifBlank { "Single" } ?: "Single"
            val artUrl = albumObj?.optString("cover_medium")?.takeIf { it.startsWith("http") }
                ?.let { normalizeHttpsUrl(it) }

            results.add(
                OnlineTrackResult(
                    id = "deezer_$id",
                    title = title,
                    artist = artist,
                    album = album,
                    genre = "Online Music",
                    durationMs = 30_000L,
                    artworkUrl = artUrl,
                    audioUrl = secureAudioUrl,
                    sourceLabel = "MP3 Clip",
                    isFullLength = false
                )
            )
        }
        return results
    }

    private fun searchInternetArchive(query: String): List<OnlineTrackResult> {
        val safeQuery = query.replace("\"", "").trim()
        val qParam = URLEncoder.encode(
            "mediatype:(audio) AND format:(\"VBR MP3\" OR \"MP3\") AND ($safeQuery)",
            "UTF-8"
        )
        val searchUrl =
            "https://archive.org/advancedsearch.php?q=$qParam&fl[]=identifier&fl[]=title&fl[]=creator&rows=6&output=json"
        val body = executeGetText(searchUrl) ?: return emptyList()
        val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs") ?: JSONArray()
        val results = mutableListOf<OnlineTrackResult>()

        for (i in 0 until minOf(docs.length(), 4)) {
            val doc = docs.optJSONObject(i) ?: continue
            val identifier = doc.optString("identifier").takeIf { it.isNotBlank() } ?: continue
            val docTitle = doc.optString("title").trim().ifBlank { identifier }
            val creator = when (val rawCreator = doc.opt("creator")) {
                is JSONArray -> rawCreator.optString(0).trim().ifBlank { "Archive Artist" }
                is String -> rawCreator.trim().ifBlank { "Archive Artist" }
                else -> "Archive Artist"
            }
            val resolved = resolveInternetArchiveMp3(identifier, docTitle, creator)
            if (resolved != null) {
                results.add(resolved)
            }
        }
        return results
    }

    private fun resolveInternetArchiveMp3(
        identifier: String,
        fallbackTitle: String,
        fallbackArtist: String
    ): OnlineTrackResult? {
        val metaText = executeGetText("https://archive.org/metadata/$identifier") ?: return null
        val root = JSONObject(metaText)
        val files = root.optJSONArray("files") ?: return null
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name")
            if (!name.endsWith(".mp3", ignoreCase = true)) continue
            val encodedName = Uri.encode(name, "/")
            val downloadUrl = "https://archive.org/download/$identifier/$encodedName"
            val trackTitle = f.optString("title").trim().ifBlank {
                name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').ifBlank { fallbackTitle }
            }
            val lengthSec = parseArchiveLengthSeconds(f.optString("length"))
            return OnlineTrackResult(
                id = "archive_${identifier}_${name.hashCode()}",
                title = trackTitle,
                artist = fallbackArtist,
                album = fallbackTitle,
                genre = "Open Audio",
                durationMs = if (lengthSec > 0L) lengthSec * 1000L else 180_000L,
                artworkUrl = "https://archive.org/services/img/$identifier",
                audioUrl = downloadUrl,
                sourceLabel = "Full MP3",
                isFullLength = true
            )
        }
        return null
    }

    /**
     * Resolves an external pasted URL (direct audio link OR webpage embedding an MP3/audio link)
     * and downloads it to the device as an MP3 file in Music/Muzik Downloads/.
     */
    suspend fun downloadFromExternalUrl(
        rawUrl: String,
        customTitle: String = "",
        customArtist: String = "",
        onProgress: (Float) -> Unit
    ): DownloadedMp3Result = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data first.")
        }
        val normalizedUrl = normalizeHttpsUrl(rawUrl)
        if (!looksLikeUrl(normalizedUrl)) {
            throw IllegalArgumentException("Please paste a valid song URL starting with https://")
        }

        onProgress(0.05f)
        val probeRequest = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        var resolvedAudioUrl = normalizedUrl
        var pageTitle: String? = null
        var pageArtUrl: String? = null

        client.newCall(probeRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Server responded with HTTP ${response.code}. Check the link and try again.")
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                val html = response.body?.string().orEmpty()
                val extracted = extractAudioUrlFromHtml(html, normalizedUrl)
                    ?: throw IllegalStateException(
                        "No downloadable audio file found at that webpage. Try pasting a direct MP3/audio link or search by song name."
                    )
                resolvedAudioUrl = normalizeHttpsUrl(extracted)
                pageTitle = extractHtmlTitle(html)
                pageArtUrl = extractOgImage(html)
            }
        }

        val inferredName = inferTitleFromUrl(resolvedAudioUrl)
        val finalTitle = customTitle.trim().ifBlank { pageTitle?.takeIf { it.isNotBlank() } ?: inferredName }
        val finalArtist = customArtist.trim().ifBlank { "Online Download" }

        val syntheticTrack = OnlineTrackResult(
            id = "url_${resolvedAudioUrl.hashCode()}",
            title = finalTitle,
            artist = finalArtist,
            album = "Muzik Downloads",
            genre = "Downloaded",
            durationMs = 0L,
            artworkUrl = pageArtUrl,
            audioUrl = resolvedAudioUrl,
            sourceLabel = "Direct URL",
            isFullLength = true
        )
        downloadTrackAsMp3(syntheticTrack, onProgress)
    }

    /**
     * Streams an audio URL directly to a verified temporary file, inspects real audio metadata,
     * and publishes it as an MP3 file in the user's Music/Muzik Downloads folder via MediaStore.
     */
    suspend fun downloadTrackAsMp3(
        track: OnlineTrackResult,
        onProgress: (Float) -> Unit
    ): DownloadedMp3Result = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to download.")
        }

        val secureUrl = normalizeHttpsUrl(track.audioUrl)
        val tempFile = File(context.cacheDir, "dl_${System.currentTimeMillis()}.mp3")
        try {
            val request = Request.Builder()
                .url(secureUrl)
                .header("User-Agent", USER_AGENT)
                .build()

            var downloadedBytes = 0L
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${response.code}).")
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html")) {
                    throw IllegalStateException("The link returned a webpage instead of an audio file.")
                }
                val body = response.body ?: throw IllegalStateException("Empty audio response from server.")
                val totalBytes = body.contentLength()

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var bytesRead: Int
                        var firstChunkChecked = false
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            if (!firstChunkChecked && bytesRead > 0) {
                                firstChunkChecked = true
                                val headText = String(buffer, 0, minOf(bytesRead, 64), Charsets.UTF_8).trimStart().lowercase()
                                if (headText.startsWith("<!doctype html") || headText.startsWith("<html")) {
                                    throw IllegalStateException("The source returned HTML instead of MP3 audio.")
                                }
                            }
                            output.write(buffer, 0, bytesRead)
                            downloadedBytes += bytesRead
                            if (totalBytes > 0L) {
                                onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.05f, 0.92f))
                            } else {
                                onProgress(0.55f)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (downloadedBytes < 4 * 1024L) {
                throw IllegalStateException("Downloaded file was too small to be a valid song.")
            }

            // Probe actual duration & embedded metadata from downloaded file
            var probedDurationMs = track.durationMs
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(tempFile.absolutePath)
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (dur != null && dur > 0L) {
                    probedDurationMs = dur
                }
            } catch (_: Exception) {
            } finally {
                runCatching { retriever.release() }
            }

            onProgress(0.95f)
            val safeFileName = sanitizeMp3Filename(track.title, track.artist)
            val saved = saveMp3ToDeviceStorage(
                sourceTempFile = tempFile,
                fileName = safeFileName,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = probedDurationMs
            )

            // Download cover artwork to internal storage so the track keeps artwork 100% offline
            val localArtUri = track.artworkUrl?.let { artUrl ->
                downloadArtworkLocally(artUrl, track.id)
            }

            onProgress(1f)
            DownloadedMp3Result(
                uriString = saved.first,
                displayLocation = saved.second,
                fileSizeBytes = downloadedBytes,
                durationMs = probedDurationMs.coerceAtLeast(1000L),
                title = track.title,
                artist = track.artist,
                album = track.album,
                genre = track.genre,
                localArtworkUri = localArtUri,
                formatLabel = "MP3",
                mimeType = "audio/mpeg"
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun saveMp3ToDeviceStorage(
        sourceTempFile: File,
        fileName: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): Pair<String, String> {
        val relativeDir = "${Environment.DIRECTORY_MUSIC}/Muzik Downloads"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, artist)
                put(MediaStore.Audio.Media.ALBUM, album)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativeDir)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                if (durationMs > 0L) {
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                }
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sourceTempFile.inputStream().use { input -> input.copyTo(out) }
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                return uri.toString() to "$relativeDir/$fileName"
            }
        }

        val musicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            ?.let { File(it, "Muzik Downloads") }
            ?: File(context.filesDir, "muzik_downloads")
        musicDir.mkdirs()
        val destFile = File(musicDir, fileName)
        sourceTempFile.inputStream().use { input ->
            FileOutputStream(destFile).use { output -> input.copyTo(output) }
        }
        return Uri.fromFile(destFile).toString() to "Muzik Downloads/$fileName"
    }

    private fun downloadArtworkLocally(artUrl: String, trackKey: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(normalizeHttpsUrl(artUrl))
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.size < 256) return@runCatching null
                val artDir = File(context.filesDir, "custom_art").apply { mkdirs() }
                val file = File(artDir, "online_${kotlin.math.abs(trackKey.hashCode())}_${System.currentTimeMillis() % 100000}.jpg")
                file.writeBytes(bytes)
                Uri.fromFile(file).toString()
            }
        }.getOrNull()
    }

    private fun executeGetText(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }

    companion object {
        private const val USER_AGENT = "MuzikAndroid/0.0.5 (Offline Audio Player)"

        fun looksLikeUrl(input: String): Boolean {
            val trimmed = input.trim().lowercase()
            return trimmed.startsWith("https://") ||
                trimmed.startsWith("http://") ||
                (trimmed.contains(".") && !trimmed.contains(" ") && trimmed.contains("/"))
        }

        fun normalizeHttpsUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            return when {
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
                trimmed.startsWith("//") -> "https:$trimmed"
                else -> "https://$trimmed"
            }
        }

        fun sanitizeMp3Filename(title: String, artist: String = ""): String {
            val rawBase = if (artist.isNotBlank() && !artist.equals("Online Download", ignoreCase = true)) {
                "$artist - $title"
            } else {
                title
            }
            val cleaned = rawBase
                .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(72)
                .ifBlank { "Muzik_Track_${System.currentTimeMillis() % 10000}" }
            return if (cleaned.endsWith(".mp3", ignoreCase = true)) cleaned else "$cleaned.mp3"
        }

        fun inferTitleFromUrl(url: String): String {
            val pathSegment = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
            val decoded = runCatching { java.net.URLDecoder.decode(pathSegment, "UTF-8") }.getOrDefault(pathSegment)
            val stripped = decoded
                .substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            return stripped.ifBlank { "Downloaded Song" }
        }

        fun extractAudioUrlFromHtml(html: String, baseUrl: String): String? {
            val patterns = listOf(
                Regex("""<meta[^>]+property=["']og:audio(?::secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:audio(?::secure_url)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<(?:audio|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""(https?://[^\s"'<>]+\.mp3(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE),
                Regex("""(https?://[^\s"'<>]+\.(?:m4a|aac|ogg|wav|flac)(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE)
            )
            for (regex in patterns) {
                val found = regex.find(html)?.groupValues?.getOrNull(1)?.trim()
                if (!found.isNullOrBlank()) {
                    return resolveRelativeUrl(found, baseUrl)
                }
            }
            return null
        }

        private fun resolveRelativeUrl(candidate: String, baseUrl: String): String {
            return when {
                candidate.startsWith("http://", true) || candidate.startsWith("https://", true) -> candidate
                candidate.startsWith("//") -> "https:$candidate"
                candidate.startsWith("/") -> {
                    val origin = Regex("^(https?://[^/]+)", RegexOption.IGNORE_CASE).find(baseUrl)?.groupValues?.getOrNull(1)
                    if (origin != null) "$origin$candidate" else candidate
                }
                else -> baseUrl.substringBeforeLast('/') + "/" + candidate
            }
        }

        private fun extractHtmlTitle(html: String): String? {
            val og = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!og.isNullOrBlank()) return og
            return Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
        }

        private fun extractOgImage(html: String): String? {
            return Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.startsWith("http", ignoreCase = true) }
        }

        private fun parseArchiveLengthSeconds(raw: String): Long {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return 0L
            if (trimmed.contains(":")) {
                val parts = trimmed.split(":").mapNotNull { it.toLongOrNull() }
                return when (parts.size) {
                    2 -> parts[0] * 60 + parts[1]
                    3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                    else -> 0L
                }
            }
            return trimmed.toDoubleOrNull()?.toLong() ?: 0L
        }
    }
}
