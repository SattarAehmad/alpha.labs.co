package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.notifications.RenderNotificationHelper
import com.example.security.configureAppCheck
import com.example.ui.ClipForgeApp
import com.example.ui.theme.ClipForgeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)
        RenderNotificationHelper.ensureChannel(this)

        enableEdgeToEdge()

        val initialVideoId = intent?.getStringExtra(RenderNotificationHelper.EXTRA_VIDEO_ID)

        setContent {
            ClipForgeTheme {
                ClipForgeApp(initialVideoId = initialVideoId)
            }
        }
    }
}
