package com.devekene.muzik

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.devekene.muzik.ai.configureAppCheck
import com.devekene.muzik.ui.MuzikApp

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_WIDGET_DESTINATION = "muzik_widget_destination"
    }

    private var pendingWidgetDestination by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC
        pendingWidgetDestination = intent?.getStringExtra(EXTRA_WIDGET_DESTINATION)
        setContent {
            MuzikApp(
                widgetDestination = pendingWidgetDestination,
                onConsumeWidgetDestination = { pendingWidgetDestination = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_WIDGET_DESTINATION)?.let { dest ->
            pendingWidgetDestination = dest
        }
    }

    override fun onResume() {
        super.onResume()
        volumeControlStream = AudioManager.STREAM_MUSIC
    }
}
