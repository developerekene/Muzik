package com.devekene.muzik.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.devekene.muzik.MainActivity
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.widget.MuzikWidgetUpdater
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class MuzikPlaybackService : MediaLibraryService() {

    companion object {
        const val ACTION_WIDGET_PLAY_PAUSE = "com.devekene.muzik.ACTION_WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.devekene.muzik.ACTION_WIDGET_NEXT"
        const val ACTION_WIDGET_PREV = "com.devekene.muzik.ACTION_WIDGET_PREV"

        private const val ROOT_ID = "muzik_root"
        private const val CAT_RECENT = "cat_recent"
        private const val CAT_MOODS = "cat_moods"
        private const val CAT_PLAYLISTS = "cat_playlists"
        private const val CAT_ARTISTS = "cat_artists"
        private const val CAT_HIFI = "cat_hifi"
        private const val CAT_ALL = "cat_all"
        private const val PREFIX_MOOD = "mood_"
        private const val PREFIX_PLAYLIST = "pl_"
        private const val PREFIX_ARTIST = "artist_"
        private const val PREFIX_TRACK = "track_"
    }

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var exoPlayer: ExoPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var fadeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        val eqManager = AudioEngineLocator.getEqualizerManager()
        val dspProcessor = AudioEngineLocator.getDspAudioProcessor()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(dspProcessor))
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                eqManager.attachToAudioSession(audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val crossfadeMs = AudioEngineLocator.crossfadeDurationMs
                if (crossfadeMs > 0 && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    applySmoothFadeIn(player, crossfadeMs.coerceAtMost(2500))
                } else {
                    player.volume = 1f
                }
                pushWidgetState(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                        eqManager.attachToAudioSession(player.audioSessionId)
                    }
                    val crossfadeMs = AudioEngineLocator.crossfadeDurationMs
                    if (crossfadeMs > 0 && player.volume < 0.99f) {
                        applySmoothFadeIn(player, (crossfadeMs / 2).coerceIn(250, 1200))
                    }
                }
                pushWidgetState(player)
            }
        })

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            eqManager.attachToAudioSession(player.audioSessionId)
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        exoPlayer = player
        mediaLibrarySession = MediaLibrarySession.Builder(this, player, MuzikLibraryCallback())
            .setSessionActivity(sessionActivityPendingIntent)
            .build()

        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val player = exoPlayer
        when (intent?.action) {
            ACTION_WIDGET_PLAY_PAUSE -> {
                if (player != null) {
                    if (player.mediaItemCount == 0) {
                        serviceScope.launch {
                            val repo = AudioEngineLocator.getRepository(this@MuzikPlaybackService)
                            val recent = repo.recentlyPlayed.first().ifEmpty { repo.allTracks.first() }
                            if (recent.isNotEmpty()) {
                                player.setMediaItems(recent.map(::trackToPlayableMediaItem))
                                player.prepare()
                                player.play()
                            }
                        }
                    } else if (player.isPlaying) {
                        player.pause()
                    } else {
                        player.volume = 1f
                        player.play()
                    }
                }
            }
            ACTION_WIDGET_NEXT -> {
                if (player != null && player.mediaItemCount > 0) {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                    } else {
                        player.seekTo(0, 0L)
                    }
                    player.play()
                }
            }
            ACTION_WIDGET_PREV -> {
                if (player != null && player.mediaItemCount > 0) {
                    if (player.currentPosition > 3000L) {
                        player.seekTo(0L)
                    } else if (player.hasPreviousMediaItem()) {
                        player.seekToPreviousMediaItem()
                    } else {
                        player.seekTo(0L)
                    }
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun pushWidgetState(player: ExoPlayer) {
        val meta = player.currentMediaItem?.mediaMetadata
        MuzikWidgetUpdater.updateWidgets(
            context = this,
            title = meta?.title?.toString(),
            artist = meta?.artist?.toString(),
            isPlaying = player.isPlaying
        )
    }

    private fun applySmoothFadeIn(player: ExoPlayer, durationMs: Int) {
        fadeJob?.cancel()
        fadeJob = serviceScope.launch {
            val steps = 16
            val stepDelay = (durationMs / steps).toLong().coerceAtLeast(15L)
            for (step in 1..steps) {
                player.volume = (step.toFloat() / steps.toFloat()).coerceIn(0.05f, 1f)
                delay(stepDelay)
            }
            player.volume = 1f
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        fadeJob?.cancel()
        serviceScope.cancel()
        mediaLibrarySession?.run {
            player.release()
            release()
            mediaLibrarySession = null
        }
        exoPlayer = null
        super.onDestroy()
    }

    private fun browsableItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .build()
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun trackToPlayableMediaItem(track: AudioTrack): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setGenre(track.genre)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply {
                track.effectiveAlbumArtUri?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId("$PREFIX_TRACK${track.id}")
            .setUri(track.uriString)
            .setMimeType(track.mimeType)
            .setMediaMetadata(metadata)
            .build()
    }

    private inner class MuzikLibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = browsableItem(ROOT_ID, "Muzik Library")
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val repo = AudioEngineLocator.getRepository(this@MuzikPlaybackService)
                    val items: List<MediaItem> = when {
                        parentId == ROOT_ID -> listOf(
                            browsableItem(CAT_RECENT, "Recently Played", "Jump back in"),
                            browsableItem(CAT_MOODS, "Moods", "Happy, Sad, Dance, Bouncy & more"),
                            browsableItem(CAT_PLAYLISTS, "Playlists", "Your mixes", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                            browsableItem(CAT_ARTISTS, "Artists", "Browse by artist", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                            browsableItem(CAT_HIFI, "Hi-Fi Lossless", "FLAC & WAV tracks"),
                            browsableItem(CAT_ALL, "All Local Music", "Full offline library")
                        )
                        parentId == CAT_RECENT -> repo.recentlyPlayed.first().map(::trackToPlayableMediaItem)
                        parentId == CAT_MOODS -> {
                            val tracks = repo.allTracks.first()
                            MuzikMood.entries.map { mood ->
                                val count = tracks.count { it.resolvedMood == mood }
                                browsableItem("$PREFIX_MOOD${mood.id}", mood.label, "$count songs")
                            }
                        }
                        parentId.startsWith(PREFIX_MOOD) -> {
                            val moodId = parentId.removePrefix(PREFIX_MOOD)
                            val mood = MuzikMood.fromTag(moodId)
                            repo.allTracks.first()
                                .filter { it.resolvedMood == mood }
                                .shuffled()
                                .map(::trackToPlayableMediaItem)
                        }
                        parentId == CAT_PLAYLISTS -> {
                            repo.playlists.first().map { pl ->
                                browsableItem(
                                    "$PREFIX_PLAYLIST${pl.id}",
                                    pl.name,
                                    "${pl.trackCount} tracks",
                                    MediaMetadata.MEDIA_TYPE_PLAYLIST
                                )
                            }
                        }
                        parentId.startsWith(PREFIX_PLAYLIST) -> {
                            val plId = parentId.removePrefix(PREFIX_PLAYLIST).toLongOrNull() ?: -1L
                            if (plId > 0L) {
                                repo.observePlaylistTracks(plId).first().map(::trackToPlayableMediaItem)
                            } else emptyList()
                        }
                        parentId == CAT_ARTISTS -> {
                            repo.allTracks.first()
                                .groupBy { it.artist }
                                .entries
                                .sortedBy { it.key.lowercase() }
                                .map { (artist, list) ->
                                    browsableItem(
                                        "$PREFIX_ARTIST$artist",
                                        artist,
                                        "${list.size} tracks",
                                        MediaMetadata.MEDIA_TYPE_ARTIST
                                    )
                                }
                        }
                        parentId.startsWith(PREFIX_ARTIST) -> {
                            val artistName = parentId.removePrefix(PREFIX_ARTIST)
                            repo.allTracks.first()
                                .filter { it.artist == artistName }
                                .map(::trackToPlayableMediaItem)
                        }
                        parentId == CAT_HIFI -> repo.losslessTracks.first().map(::trackToPlayableMediaItem)
                        parentId == CAT_ALL -> repo.allTracks.first().map(::trackToPlayableMediaItem)
                        else -> emptyList()
                    }
                    val safeStart = (page * pageSize).coerceAtLeast(0)
                    val paged = if (safeStart < items.size) {
                        items.subList(safeStart, (safeStart + pageSize).coerceAtMost(items.size))
                    } else emptyList()
                    future.set(LibraryResult.ofItemList(ImmutableList.copyOf(paged), params))
                } catch (_: Exception) {
                    future.set(LibraryResult.ofItemList(ImmutableList.of(), params))
                }
            }
            return future
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val future = SettableFuture.create<LibraryResult<MediaItem>>()
            serviceScope.launch(Dispatchers.IO) {
                val trackId = mediaId.removePrefix(PREFIX_TRACK).toLongOrNull()
                val repo = AudioEngineLocator.getRepository(this@MuzikPlaybackService)
                val track = trackId?.let { id -> repo.allTracks.first().firstOrNull { it.id == id } }
                if (track != null) {
                    future.set(LibraryResult.ofItem(trackToPlayableMediaItem(track), null))
                } else {
                    future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
                }
            }
            return future
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val future = SettableFuture.create<MutableList<MediaItem>>()
            serviceScope.launch(Dispatchers.IO) {
                val repo = AudioEngineLocator.getRepository(this@MuzikPlaybackService)
                val all = repo.allTracks.first()
                val byId = all.associateBy { it.id }
                val resolved = mediaItems.mapNotNull { item ->
                    if (item.localConfiguration?.uri != null) {
                        item
                    } else {
                        val rawId = item.mediaId.removePrefix(PREFIX_TRACK).toLongOrNull()
                        val track = rawId?.let { byId[it] }
                        track?.let(::trackToPlayableMediaItem) ?: item
                    }
                }.toMutableList()
                future.set(resolved)
            }
            return future
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val future = SettableFuture.create<LibraryResult<Void>>()
            serviceScope.launch(Dispatchers.IO) {
                val matches = searchTracks(query)
                session.notifySearchResultChanged(browser, query, matches.size, params)
                future.set(LibraryResult.ofVoid(params))
            }
            return future
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(Dispatchers.IO) {
                val matches = searchTracks(query).map(::trackToPlayableMediaItem)
                val start = (page * pageSize).coerceAtLeast(0)
                val paged = if (start < matches.size) {
                    matches.subList(start, (start + pageSize).coerceAtMost(matches.size))
                } else emptyList()
                future.set(LibraryResult.ofItemList(ImmutableList.copyOf(paged), params))
            }
            return future
        }

        private suspend fun searchTracks(query: String): List<AudioTrack> {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return emptyList()
            val repo = AudioEngineLocator.getRepository(this@MuzikPlaybackService)
            val all = repo.allTracks.first()
            return all.filter { track ->
                track.title.lowercase().contains(q) ||
                    track.artist.lowercase().contains(q) ||
                    track.album.lowercase().contains(q) ||
                    track.genre.lowercase().contains(q) ||
                    (track.resolvedMood?.label?.lowercase()?.contains(q) == true)
            }
        }
    }
}
