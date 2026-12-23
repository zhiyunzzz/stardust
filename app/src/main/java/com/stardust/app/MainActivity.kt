package com.stardust.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stardust.app.core.entry.EntryRouting
import com.stardust.app.ui.starmap.StarMapRoute

class MainActivity : ComponentActivity() {
    /**
     * Set by S4 entry points (QuickCaptureActivity / ShareReceiver) through
     * [EntryRouting.EXTRA_LANDING_STAR_ID]; consumed once by the map to play
     * the new-star landing arc, then cleared.
     */
    private var pendingLandingStarId: String? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Only a fresh launch owns the intent extra. On configuration change
        // the same Intent is delivered again, so re-reading it would replay
        // the landing arc and haptic after the effect was already consumed.
        if (savedInstanceState == null) {
            pendingLandingStarId = intent?.getStringExtra(EntryRouting.EXTRA_LANDING_STAR_ID)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val container = (application as StardustApp).container
            StarMapRoute(
                container = container,
                pendingLandingStarId = pendingLandingStarId,
                onPendingLandingConsumed = {
                    pendingLandingStarId = null
                    intent?.removeExtra(EntryRouting.EXTRA_LANDING_STAR_ID)
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLandingStarId = intent.getStringExtra(EntryRouting.EXTRA_LANDING_STAR_ID)
    }

    override fun onResume() {
        super.onResume()
        (application as StardustApp).container.focusController.onAppForegrounded()
    }
}
