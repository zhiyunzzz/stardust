package com.stardust.app.lan

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.stardust.app.MainActivity
import com.stardust.app.R
import com.stardust.app.StardustApp
import io.ktor.http.ContentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Android 13/14/15 compliant foreground service (`dataSync`) that owns the
 * embedded LAN workbench server lifecycle, holds a scoped WifiLock while active,
 * exposes a persistent private notification with explicit Stop / Reset PIN
 * actions, and tears down cleanly on stop, timeout, task removal, or destroy.
 */
class LanServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var isShuttingDown: Boolean = false

    private val controller: LanServerController
        get() = (application as StardustApp).container.lanServerController

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAndTearDown(startId)
                return START_NOT_STICKY
            }
            ACTION_RESET_PIN -> {
                val state = controller.resetPin()
                if (state is LanServerState.Running && !isShuttingDown) {
                    updateNotification(state)
                } else {
                    stopForegroundAndSelf(startId)
                }
                return START_NOT_STICKY
            }
            else -> {
                isShuttingDown = false
                val current = controller.state.value
                val initialState = if (current is LanServerState.Running) current else LanServerState.Starting
                if (!enterForeground(initialState, startId)) {
                    return START_NOT_STICKY
                }
                if (current is LanServerState.Running) {
                    acquireWifiLock()
                    return START_NOT_STICKY
                }
                acquireWifiLock()
                serviceScope.launch {
                    val state = controller.start(staticAssetProvider = ::loadWebAsset)
                    if (isShuttingDown || !isActive) {
                        controller.stop()
                        releaseWifiLock()
                        return@launch
                    }
                    when (state) {
                        is LanServerState.Running -> updateNotification(state)
                        is LanServerState.Starting -> Unit
                        is LanServerState.Error, LanServerState.Stopped -> {
                            releaseWifiLock()
                            stopForegroundAndSelf(startId)
                        }
                    }
                }
                return START_NOT_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        // Android 15 (API 35) enforces a 6-hour/24h quota for dataSync FGS.
        stopAndTearDown(startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Prevent zombie listening sockets after the user swipes the app away.
        isShuttingDown = true
        controller.stop()
        releaseWifiLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isShuttingDown = true
        controller.stop()
        releaseWifiLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopAndTearDown(startId: Int) {
        isShuttingDown = true
        controller.stop()
        releaseWifiLock()
        stopForegroundAndSelf(startId)
    }

    private fun stopForegroundAndSelf(startId: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun enterForeground(state: LanServerState, startId: Int): Boolean {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(state), fgsType)
            true
        } catch (e: SecurityException) {
            controller.reportError("无法启动前台同步服务（权限不足）：${e.message ?: "SecurityException"}")
            stopSelf(startId)
            false
        } catch (e: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                controller.reportError("当前后台限制不允许启动局域网服务，请回到星记前台重试")
                stopSelf(startId)
                false
            } else {
                throw e
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        if (wifiLock?.isHeld == true) return
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        val lock = wifiLock ?: wifiManager.createWifiLock(mode, WIFI_LOCK_TAG).apply {
            setReferenceCounted(false)
            wifiLock = this
        }
        runCatching {
            if (!lock.isHeld) lock.acquire()
        }
    }

    private fun loadWebAsset(assetName: String): LanWebAsset? {
        val contentType = when (assetName) {
            "index.html" -> ContentType.Text.Html.withParameter("charset", "utf-8")
            "style.css" -> ContentType.Text.CSS.withParameter("charset", "utf-8")
            "darkroom.css" -> ContentType.Text.CSS.withParameter("charset", "utf-8")
            "app.js", "darkroom.js", "theme-core.js" ->
                ContentType.Application.JavaScript.withParameter("charset", "utf-8")
            "theme-spec.schema.json" -> ContentType.Application.Json.withParameter("charset", "utf-8")
            else -> return null
        }
        val assetPath = if (assetName == "theme-spec.schema.json") {
            "theme/$assetName"
        } else {
            "web/$assetName"
        }
        val bytes = runCatching {
            applicationContext.assets.open(assetPath).use { it.readBytes() }
        }.getOrNull() ?: return null
        return LanWebAsset(contentType = contentType, bytes = bytes)
    }

    private fun releaseWifiLock() {
        val lock = wifiLock ?: return
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }

    private fun updateNotification(state: LanServerState) {
        if (isShuttingDown) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.lan_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.lan_notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: LanServerState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            REQ_STOP,
            Intent(this, LanServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val resetPinIntent = PendingIntent.getService(
            this,
            REQ_RESET_PIN,
            Intent(this, LanServerService::class.java).apply { action = ACTION_RESET_PIN },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when (state) {
            is LanServerState.Running -> getString(R.string.lan_notification_title_running)
            else -> getString(R.string.lan_notification_title_starting)
        }
        val text = when (state) {
            is LanServerState.Running -> "${state.url} · PIN ${state.pin}"
            is LanServerState.Error -> state.message
            else -> "正在绑定局域网端口…"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_capture_entry)
            .setContentTitle(title)
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.lan_notification_action_stop), stopIntent)

        if (state is LanServerState.Running) {
            builder.addAction(0, getString(R.string.lan_notification_action_reset_pin), resetPinIntent)
        }
        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "stardust_lan_workbench"
        const val NOTIFICATION_ID = 7001
        const val ACTION_START = "com.stardust.app.lan.ACTION_START"
        const val ACTION_STOP = "com.stardust.app.lan.ACTION_STOP"
        const val ACTION_RESET_PIN = "com.stardust.app.lan.ACTION_RESET_PIN"

        private const val WIFI_LOCK_TAG = "stardust:lan_workbench"
        private const val REQ_OPEN_APP = 71
        private const val REQ_STOP = 72
        private const val REQ_RESET_PIN = 73

        fun start(context: Context): Boolean {
            val intent = Intent(context, LanServerService::class.java).apply {
                action = ACTION_START
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: SecurityException) {
                (context.applicationContext as? StardustApp)?.container?.lanServerController
                    ?.reportError("无法启动前台同步服务（权限不足）：${e.message ?: "SecurityException"}")
                false
            } catch (e: Throwable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                    (context.applicationContext as? StardustApp)?.container?.lanServerController
                        ?.reportError("当前后台限制不允许启动局域网服务，请回到星记前台重试")
                    false
                } else {
                    throw e
                }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LanServerService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: IllegalStateException) {
                (context.applicationContext as? StardustApp)?.container?.lanServerController?.stop()
            }
        }

        fun resetPin(context: Context) {
            val intent = Intent(context, LanServerService::class.java).apply {
                action = ACTION_RESET_PIN
            }
            try {
                context.startService(intent)
            } catch (_: IllegalStateException) {
                (context.applicationContext as? StardustApp)?.container?.lanServerController?.resetPin()
            }
        }
    }
}
