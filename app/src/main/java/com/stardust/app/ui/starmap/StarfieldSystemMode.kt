package com.stardust.app.ui.starmap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.StardustApp
import com.stardust.app.core.settings.ReduceMotionPolicy

/**
 * One reactive device-motion policy shared by the star map, S5 focus and S6
 * replay. [animatorEnabled] and [powerSaveMode] stay separate so tuning can
 * distinguish Reduce Motion (freeze only) from battery saver (freeze + dim),
 * while decorative motion uses [motionEnabled] for both.
 *
 * [reduceMotionPolicy] is the user's independent setting: ON forces
 * [motionEnabled] to false regardless of system readings, OFF keeps it true,
 * SYSTEM falls back to the system animator scale + battery saver reading.
 */
@Immutable
data class StarfieldSystemMode(
    val animatorEnabled: Boolean,
    val powerSaveMode: Boolean,
    val reduceMotionPolicy: ReduceMotionPolicy = ReduceMotionPolicy.SYSTEM,
) {
    val motionEnabled: Boolean
        get() = when (reduceMotionPolicy) {
            ReduceMotionPolicy.ON -> false
            ReduceMotionPolicy.OFF -> true
            ReduceMotionPolicy.SYSTEM -> animatorEnabled && !powerSaveMode
        }
}

/**
 * Reads the current policy and observes changes while composed. Battery saver
 * broadcasts its toggle (including Quick Settings); animator scale is a global
 * setting observed through its content URI. ON_RESUME remains the fallback
 * after returning from system settings.
 */
@Composable
internal fun rememberStarfieldSystemMode(): StarfieldSystemMode {
    val context = LocalContext.current
    var mode by remember(context) { mutableStateOf(readStarfieldSystemMode(context)) }
    val settings = (context.applicationContext as? StardustApp)?.container?.settingsPreferences
    // The settings StateFlow is process-scoped and stable for this composition.
    val policy = if (settings != null) {
        val prefs by settings.settings.collectAsStateWithLifecycle()
        prefs.reduceMotionPolicy
    } else {
        ReduceMotionPolicy.SYSTEM
    }

    DisposableEffect(context) {
        val appContext = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                mode = readStarfieldSystemMode(appContext)
            }
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mode = readStarfieldSystemMode(appContext)
            }
        }
        appContext.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose {
            appContext.unregisterReceiver(receiver)
            appContext.contentResolver.unregisterContentObserver(observer)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        mode = readStarfieldSystemMode(context)
    }
    return remember(mode, policy) { mode.copy(reduceMotionPolicy = policy) }
}

private fun readStarfieldSystemMode(context: Context): StarfieldSystemMode {
    val animatorScale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return StarfieldSystemMode(
        animatorEnabled = animatorScale > 0f,
        powerSaveMode = powerManager?.isPowerSaveMode == true,
    )
}
