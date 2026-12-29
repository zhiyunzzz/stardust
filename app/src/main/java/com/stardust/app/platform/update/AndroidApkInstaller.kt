package com.stardust.app.platform.update

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.stardust.app.core.update.ApkInstaller
import com.stardust.app.core.update.InstallLaunchResult
import java.io.File

/**
 * Hands a verified, app-private APK to the system package installer through a
 * narrowly scoped FileProvider URI. Stardust never installs packages itself.
 */
class AndroidApkInstaller(context: Context) : ApkInstaller {
    private val appContext: Context = context.applicationContext

    override fun canRequestPackageInstalls(): Boolean =
        appContext.packageManager.canRequestPackageInstalls()

    override fun openInstallPermissionSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${appContext.packageName}".toUri(),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    override fun launchInstaller(apkFile: File): InstallLaunchResult {
        if (!canRequestPackageInstalls()) return InstallLaunchResult.PermissionRequired
        return try {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, APK_MIME_TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.clipData = ClipData.newRawUri("apk", uri)
            appContext.startActivity(intent)
            InstallLaunchResult.Opened
        } catch (e: ActivityNotFoundException) {
            InstallLaunchResult.Failed("未找到系统安装器，无法继续安装")
        } catch (e: SecurityException) {
            InstallLaunchResult.Failed("无法授予系统安装器读取安装包的权限，已停止安装")
        } catch (e: IllegalArgumentException) {
            InstallLaunchResult.Failed("安装包路径无效，无法打开系统安装器")
        }
    }

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
