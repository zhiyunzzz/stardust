package com.stardust.app.entry

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.stardust.app.MainActivity
import com.stardust.app.StardustApp
import com.stardust.app.core.entry.EntryRouting
import com.stardust.app.ui.starmap.QuickCaptureRoute

/**
 * S4 transparent quick-capture entry. It hosts the same shared-draft
 * [QuickCaptureRoute] as the in-map sheet; after a successful save it hands the
 * new star id to [MainActivity], which plays the landing animation.
 */
class QuickCaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val container = (application as StardustApp).container
            QuickCaptureRoute(
                container = container,
                onDismiss = { finish() },
                onSaved = { star ->
                    startActivity(
                        Intent(this@QuickCaptureActivity, MainActivity::class.java)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            )
                            .putExtra(EntryRouting.EXTRA_LANDING_STAR_ID, star.id),
                    )
                    finish()
                },
            )
        }
    }
}
