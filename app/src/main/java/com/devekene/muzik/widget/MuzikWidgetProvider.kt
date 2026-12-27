package com.devekene.muzik.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.devekene.muzik.MainActivity
import com.devekene.muzik.R
import com.devekene.muzik.playback.AudioEngineLocator
import com.devekene.muzik.playback.MuzikPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WIDGET_TAG = "MuzikWidget"

object MuzikWidgetUpdater {
    private const val PREFS_NAME = "muzik_widget_state"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val KEY_PLAYING = "is_playing"

    fun updateWidgets(context: Context, title: String?, artist: String?, isPlaying: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_TITLE, title ?: "Muzik Offline")
            .putString(KEY_ARTIST, artist ?: "Tap to pick a mood or play music")
            .putBoolean(KEY_PLAYING, isPlaying)
            .apply()

        val manager = AppWidgetManager.getInstance(context)
        val playerIds = manager.getAppWidgetIds(ComponentName(context, MuzikPlayerWidgetProvider::class.java))
        if (playerIds.isNotEmpty()) {
            val views = buildPlayerRemoteViews(context, title, artist, isPlaying)
            playerIds.forEach { id -> manager.updateAppWidget(id, views) }
        }

        val quickIds = manager.getAppWidgetIds(ComponentName(context, MuzikQuickWidgetProvider::class.java))
        if (quickIds.isNotEmpty()) {
            val views = buildQuickRemoteViews(context)
            quickIds.forEach { id -> manager.updateAppWidget(id, views) }
        }
    }

    internal fun buildPlayerRemoteViews(
        context: Context,
        titleOverride: String? = null,
        artistOverride: String? = null,
        playingOverride: Boolean? = null
    ): RemoteViews {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val title = titleOverride ?: prefs.getString(KEY_TITLE, "Muzik Offline") ?: "Muzik Offline"
        val artist = artistOverride ?: prefs.getString(KEY_ARTIST, "Tap to start listening") ?: "Tap to start listening"
        val isPlaying = playingOverride ?: prefs.getBoolean(KEY_PLAYING, false)

        val views = RemoteViews(context.packageName, R.layout.widget_muzik_player)
        views.setTextViewText(R.id.widget_track_title, title)
        views.setTextViewText(R.id.widget_track_artist, artist)
        views.setTextViewText(R.id.widget_btn_play_pause, if (isPlaying) "Pause" else "Play")

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_player_root, openPending)
        views.setOnClickPendingIntent(
            R.id.widget_btn_prev,
            broadcastActionPendingIntent(context, MuzikPlaybackService.ACTION_WIDGET_PREV, 101)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_play_pause,
            broadcastActionPendingIntent(context, MuzikPlaybackService.ACTION_WIDGET_PLAY_PAUSE, 102)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_next,
            broadcastActionPendingIntent(context, MuzikPlaybackService.ACTION_WIDGET_NEXT, 103)
        )
        return views
    }

    internal fun buildQuickRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_muzik_quick)
        views.setOnClickPendingIntent(R.id.widget_btn_moods, deepLinkPendingIntent(context, "moods", 201))
        views.setOnClickPendingIntent(R.id.widget_btn_smart_dj, deepLinkPendingIntent(context, "smart_dj", 202))
        views.setOnClickPendingIntent(R.id.widget_btn_generate, deepLinkPendingIntent(context, "generate_music", 203))
        return views
    }

    private fun deepLinkPendingIntent(context: Context, destination: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_WIDGET_DESTINATION, destination)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Uses an explicit broadcast PendingIntent handled via MediaController rather than
     * getForegroundService(), preventing ForegroundServiceDidNotStartInTimeException on Android 12+
     * when pausing playback or tapping controls with an empty library.
     */
    private fun broadcastActionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MuzikPlayerWidgetProvider::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class MuzikPlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = MuzikWidgetUpdater.buildPlayerRemoteViews(context)
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action != MuzikPlaybackService.ACTION_WIDGET_PLAY_PAUSE &&
            action != MuzikPlaybackService.ACTION_WIDGET_NEXT &&
            action != MuzikPlaybackService.ACTION_WIDGET_PREV
        ) {
            return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        val token = SessionToken(appContext, ComponentName(appContext, MuzikPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener(
            {
                CoroutineScope(Dispatchers.Main.immediate).launch {
                    var controller: MediaController? = null
                    try {
                        controller = future.get()
                        when (action) {
                            MuzikPlaybackService.ACTION_WIDGET_PLAY_PAUSE -> {
                                if (controller.mediaItemCount == 0) {
                                    val tracks = withContext(Dispatchers.IO) {
                                        val repo = AudioEngineLocator.getRepository(appContext)
                                        repo.recentlyPlayed.first().ifEmpty { repo.allTracks.first() }
                                    }
                                    if (tracks.isNotEmpty()) {
                                        val items = tracks.map { track ->
                                            val meta = MediaMetadata.Builder()
                                                .setTitle(track.title)
                                                .setArtist(track.artist)
                                                .setAlbumTitle(track.album)
                                                .setGenre(track.genre)
                                                .apply {
                                                    track.effectiveAlbumArtUri?.let { setArtworkUri(Uri.parse(it)) }
                                                }
                                                .build()
                                            MediaItem.Builder()
                                                .setMediaId(track.id.toString())
                                                .setUri(track.uriString)
                                                .setMimeType(track.mimeType)
                                                .setMediaMetadata(meta)
                                                .build()
                                        }
                                        controller.setMediaItems(items, 0, 0L)
                                        controller.prepare()
                                        controller.play()
                                    }
                                } else if (controller.isPlaying) {
                                    controller.pause()
                                } else {
                                    controller.volume = 1f
                                    controller.play()
                                }
                            }
                            MuzikPlaybackService.ACTION_WIDGET_NEXT -> {
                                if (controller.mediaItemCount > 0) {
                                    if (controller.hasNextMediaItem()) {
                                        controller.seekToNextMediaItem()
                                    } else {
                                        controller.seekTo(0, 0L)
                                    }
                                    controller.play()
                                }
                            }
                            MuzikPlaybackService.ACTION_WIDGET_PREV -> {
                                if (controller.mediaItemCount > 0) {
                                    if (controller.currentPosition > 3000L) {
                                        controller.seekTo(0L)
                                    } else if (controller.hasPreviousMediaItem()) {
                                        controller.seekToPreviousMediaItem()
                                    } else {
                                        controller.seekTo(0L)
                                    }
                                }
                            }
                        }
                        val meta = controller.currentMediaItem?.mediaMetadata
                        MuzikWidgetUpdater.updateWidgets(
                            context = appContext,
                            title = meta?.title?.toString(),
                            artist = meta?.artist?.toString(),
                            isPlaying = controller.isPlaying || controller.playWhenReady
                        )
                    } catch (e: Exception) {
                        Log.w(WIDGET_TAG, "Widget transport command failed", e)
                    } finally {
                        controller?.release()
                        MediaController.releaseFuture(future)
                        pendingResult.finish()
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }
}

class MuzikQuickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = MuzikWidgetUpdater.buildQuickRemoteViews(context)
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
    }
}
