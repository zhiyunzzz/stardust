package com.stardust.app.focus

import android.app.Activity
import android.app.ActivityManager
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.view.WindowManager

private class SharedPreferencesFocusStore(
    private val prefs: SharedPreferences,
) : FocusPrefsStore {
    override fun readString(key: String): String? = prefs.getString(key, null)
    override fun readInt(key: String): Int? =
        if (prefs.contains(key)) prefs.getInt(key, 0) else null

    override fun readLong(key: String): Long? =
        if (prefs.contains(key)) prefs.getLong(key, 0L) else null

    override fun readBoolean(key: String): Boolean? =
        if (prefs.contains(key)) prefs.getBoolean(key, false) else null

    @SuppressLint("ApplySharedPref")
    override fun edit(block: (MutableMap<String, Any?>) -> Unit): Boolean {
        val changes = mutableMapOf<String, Any?>()
        block(changes)
        val editor = prefs.edit()
        for ((key, value) in changes) {
            when (value) {
                null -> editor.remove(key)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                else -> error("Unsupported focus pref value for $key: ${value::class}")
            }
        }
        // DND ownership must reach disk before the system filter is changed.
        return editor.commit()
    }
}

/** One private preferences file backs both the DND ledger and active session. */
fun Context.focusPrefsStore(): FocusPrefsStore =
    SharedPreferencesFocusStore(getSharedPreferences("stardust_focus_state", Context.MODE_PRIVATE))

class AndroidInterruptionFilterGateway(context: Context) : InterruptionFilterGateway {
    private val notificationManager =
        context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun isNotificationPolicyAccessGranted(): Boolean =
        notificationManager.isNotificationPolicyAccessGranted

    override fun currentInterruptionFilter(): Int =
        notificationManager.currentInterruptionFilter

    override fun setInterruptionFilter(filter: Int): Boolean {
        notificationManager.setInterruptionFilter(filter)
        return true
    }
}

fun Context.isAirplaneModeOn(): Boolean =
    Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

fun Activity.isInLockTaskMode(): Boolean {
    val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return activityManager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
}

/** Idempotent; only safe to call after the user explicitly starts focus. */
fun Activity.startFocusLockTaskIfNeeded() {
    if (!isInLockTaskMode()) startLockTask()
}

/** Guarded because stopLockTask throws when the system ended pinning itself. */
fun Activity.stopFocusLockTaskIfNeeded() {
    if (isInLockTaskMode()) stopLockTask()
}

fun Activity.setFocusKeepScreenOn(enabled: Boolean) {
    if (enabled) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

fun Activity.setFocusScreenDimmed(dimmed: Boolean) {
    val attributes = window.attributes
    val target = if (dimmed) 0.22f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    if (attributes.screenBrightness != target) {
        attributes.screenBrightness = target
        window.attributes = attributes
    }
}
