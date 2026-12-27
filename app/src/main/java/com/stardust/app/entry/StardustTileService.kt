package com.stardust.app.entry

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.stardust.app.R
import com.stardust.app.StardustApp
import com.stardust.app.core.entry.EntryRouting
import com.stardust.app.core.entry.SharedPreferencesTileIconStore
import com.stardust.app.core.entry.TileIconPreferences
import com.stardust.app.core.entry.TileLaunchPolicy
import com.stardust.app.core.entry.TileLaunchRoute

/**
 * S4 Quick Settings tile: opens the transparent quick-capture entry.
 *
 * On API 34+ it uses `startActivityAndCollapse(PendingIntent)` with an
 * immutable PendingIntent, as required by the Android 14 BAL rules; API 26–33
 * keep the legacy `startActivityAndCollapse(Intent)` path. A locked device is
 * unlocked first via `unlockAndRun`.
 */
class StardustTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val preferences = (application as? StardustApp)?.container?.tileIconPreferences
            ?: TileIconPreferences(SharedPreferencesTileIconStore(this))
        preferences.refresh()
        tile.label = getString(R.string.tile_label)
        tile.contentDescription = getString(R.string.tile_content_description)
        tile.state = Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(
            this,
            TileIconResources.drawableRes(preferences.style.value),
        )
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, QuickCaptureActivity::class.java)
            .setAction(EntryRouting.ACTION_QUICK_CAPTURE)
            .putExtra(EntryRouting.EXTRA_CAPTURE_SOURCE, EntryRouting.SOURCE_TILE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val locked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLocked else false
        val plan = TileLaunchPolicy.plan(Build.VERSION.SDK_INT, locked)
        if (plan.unlockFirst) {
            unlockAndRun { launch(intent, plan.route) }
        } else {
            launch(intent, plan.route)
        }
    }

    // The legacy Intent overload is only reached on API < 34 (see
    // TileLaunchPolicy); lint cannot see the sdk gate through the enum, so the
    // compatibility branch is explicitly suppressed here.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launch(intent: Intent, route: TileLaunchRoute) {
        when (route) {
            TileLaunchRoute.PENDING_INTENT_API_34_PLUS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pending = PendingIntent.getActivity(
                        this,
                        REQUEST_CODE,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    startActivityAndCollapse(pending)
                }
            }

            TileLaunchRoute.LEGACY_INTENT -> {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private companion object {
        const val REQUEST_CODE = 4302
    }
}
