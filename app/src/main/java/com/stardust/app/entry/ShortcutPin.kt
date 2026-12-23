package com.stardust.app.entry

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.stardust.app.R
import com.stardust.app.core.entry.EntryRouting

/**
 * S4 pinned-shortcut helper. `requestPinShortcut` is best-effort: some
 * China-market launchers expose a separate "桌面快捷方式" permission and may
 * ignore the request — the settings page offers a direct app-details link and
 * [ShortcutPinReceiver] reports the result callback when the launcher sends it.
 */
object ShortcutPin {
    const val SHORTCUT_ID: String = "quick_capture"
    const val EXTRA_PIN_RESULT: String = "android.content.pm.extra.PIN_SHORTCUT_RESULT"
    private const val REQUEST_CODE = 4301
    private const val TAG = "StardustShortcutPin"

    sealed interface Outcome {
        val message: String
    }

    data object Requested : Outcome {
        override val message =
            "已发出固定请求，请按桌面提示确认。若没有弹出，请点「打开应用详情 → 权限」开启「桌面快捷方式」后重试。"
    }

    data object AlreadyPinned : Outcome {
        override val message = "「落星」已在桌面。"
    }

    data object Unsupported : Outcome {
        override val message = "当前桌面不支持固定快捷方式；可长按应用图标使用「落星」。"
    }

    data class Failed(val reason: String) : Outcome {
        override val message = "固定失败：$reason"
    }

    fun isPinned(context: Context): Boolean = runCatching {
        context.getSystemService(ShortcutManager::class.java)
            ?.pinnedShortcuts
            ?.any { it.id == SHORTCUT_ID } == true
    }.getOrDefault(false)

    fun request(context: Context): Outcome {
        val manager = context.getSystemService(ShortcutManager::class.java)
            ?: return Failed("系统无 ShortcutManager")
        if (!manager.isRequestPinShortcutSupported) return Unsupported
        if (isPinned(context)) return AlreadyPinned
        val info = ShortcutInfo.Builder(context, SHORTCUT_ID)
            .setShortLabel(context.getString(R.string.shortcut_quick_capture_short))
            .setLongLabel(context.getString(R.string.shortcut_quick_capture_long))
            .setIcon(Icon.createWithResource(context, R.drawable.ic_capture_entry))
            .setIntent(
                Intent(context, QuickCaptureActivity::class.java)
                    .setAction(EntryRouting.ACTION_QUICK_CAPTURE),
            )
            .build()
        val callbackIntent = Intent(context, ShortcutPinReceiver::class.java)
            .setAction(ShortcutPinReceiver.ACTION_PIN_RESULT)
        val callback = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return try {
            if (manager.requestPinShortcut(info, callback.intentSender)) {
                Requested
            } else {
                Failed("桌面未接受固定请求")
            }
        } catch (failure: Exception) {
            Log.w(TAG, "requestPinShortcut failed", failure)
            Failed(failure.javaClass.simpleName)
        }
    }

    fun openAppDetails(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { Log.w(TAG, "Cannot open app details", it) }
    }
}

/** Receives the optional result broadcast from the launcher after a pin request. */
class ShortcutPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_PIN_RESULT) return
        // AOSP docs: resultIntent is delivered when the shortcut is pinned
        // successfully; launchers are not required to send anything on denial
        // (and the result extra is not a public SDK constant). Keep the extra
        // check defensive for OEM launchers that do include it.
        val hasResult = intent.extras?.containsKey(ShortcutPin.EXTRA_PIN_RESULT) == true
        val pinned = if (hasResult) {
            intent.getBooleanExtra(ShortcutPin.EXTRA_PIN_RESULT, false)
        } else {
            true
        }
        val message = if (pinned) {
            "已把「落星」固定到桌面"
        } else {
            "桌面没有确认固定；请到「应用详情 → 权限」开启「桌面快捷方式」后重试"
        }
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val ACTION_PIN_RESULT: String = "com.stardust.app.action.SHORTCUT_PIN_RESULT"
    }
}
