package com.stardust.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.StardustApp
import com.stardust.app.core.update.UpdateCoordinator
import com.stardust.app.core.update.UpdateRetry
import com.stardust.app.core.update.UpdateState
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * S8 manual update checker shown under the About group. The GitHub request is
 * sent only after an explicit tap; there is no background polling, periodic
 * work or silent download. All update artifacts live in app-private cache.
 */
@Composable
internal fun UpdateSettingsBlock(
    modifier: Modifier = Modifier,
    coordinator: UpdateCoordinator? = null,
) {
    val context = LocalContext.current
    val appCoordinator = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.updateCoordinator
    }
    val active = coordinator ?: appCoordinator
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (active == null) {
            InlineNote("当前环境无法使用更新检查。")
        } else {
            UpdateContent(active)
        }
    }
}

@Composable
private fun UpdateContent(coordinator: UpdateCoordinator) {
    val colors = StardustTheme.colors
    val state by coordinator.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(coordinator, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { coordinator.onHostResumed() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            coordinator.dispose()
        }
    }

    when (val current = state) {
        UpdateState.Idle -> {
            ActionButton(
                text = "检查更新",
                onClick = { scope.launch { coordinator.checkForUpdates() } },
            )
            InlineNote("仅在你点击后查询 GitHub Releases 最新发布；无后台轮询，不自动下载。")
        }
        UpdateState.Checking -> {
            ActionButton(text = "正在检查…", enabled = false, onClick = {})
            InlineNote("正在查询 GitHub Releases 最新发布…")
        }
        is UpdateState.UpToDate -> {
            ActionButton(
                text = "检查更新",
                onClick = { scope.launch { coordinator.checkForUpdates() } },
            )
            InlineNote("已是最新版本（${current.currentVersion}）")
        }
        is UpdateState.Available -> {
            Text(
                text = "发现新版本 v${current.newVersion}",
                style = StardustType.body,
                color = colors.textPrimary,
            )
            if (current.release.title.isNotBlank() && current.release.title != current.release.tagName) {
                Text(
                    text = current.release.title,
                    style = StardustType.bodyCompact,
                    color = colors.textSecondary,
                )
            }
            Text(
                text = current.release.notes.ifBlank { "（该版本没有更新说明）" },
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState()),
            )
            InlineNote("${current.asset.name} · ${formatBytes(current.asset.sizeBytes)}")
            InlineNote("SHA-256：${current.expectedSha256}")
            ActionButton(
                text = "下载并校验",
                onClick = { scope.launch { coordinator.downloadAndVerify() } },
            )
            InlineNote("仅下载到应用私有缓存；SHA-256 校验一致且获得安装授权后，才会打开系统安装器。")
        }
        is UpdateState.Downloading -> {
            val total = current.totalBytes
            val percent = total?.takeIf { it > 0L }?.let {
                ((current.bytesDownloaded * 100L) / it).coerceIn(0L, 100L)
            }
            Text(
                text = if (percent != null) "正在下载… $percent%" else "正在下载…",
                style = StardustType.numericMeta,
                color = colors.textPrimary,
            )
            InlineNote(
                "${formatBytes(current.bytesDownloaded)} / ${
                    total?.let { formatBytes(it) } ?: "大小未知"
                }",
            )
            ActionButton(text = "下载中…", enabled = false, onClick = {})
        }
        is UpdateState.Verifying -> {
            Text(
                text = "正在校验 SHA-256…",
                style = StardustType.numericMeta,
                color = colors.textSecondary,
            )
            ActionButton(text = "校验中…", enabled = false, onClick = {})
            InlineNote("校验通过前不会打开系统安装器；离开设置页会取消并清理未完成下载。")
        }
        is UpdateState.NeedsInstallPermission -> {
            Text(
                text = "v${current.release.tagName} 安装包已通过 SHA-256 校验",
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
            )
            InlineNote("需要允许星记「安装未知应用」。去授权后返回本页，会重新校验安装包再打开系统安装器。")
            ActionButton(
                text = "去授权",
                onClick = { scope.launch { coordinator.requestInstallPermission() } },
            )
        }
        is UpdateState.ReadyToInstall -> {
            Text(
                text = "v${current.release.tagName} · 已打开系统安装器",
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
            )
            InlineNote("请在系统界面确认安装；星记不会自动安装。若安装器已关闭，可重新校验并再次打开。")
            ActionButton(
                text = "重新打开系统安装器",
                onClick = { scope.launch { coordinator.installVerified() } },
            )
        }
        is UpdateState.Failed -> {
            Text(
                text = current.message,
                style = StardustType.bodyCompact,
                color = colors.dangerText,
            )
            val retryLabel = when (current.retry) {
                UpdateRetry.CHECK -> "重新检查"
                UpdateRetry.DOWNLOAD -> "重新下载并校验"
                UpdateRetry.INSTALL -> "重新尝试安装"
            }
            ActionButton(
                text = retryLabel,
                onClick = {
                    scope.launch {
                        when (current.retry) {
                            UpdateRetry.CHECK -> coordinator.checkForUpdates()
                            UpdateRetry.DOWNLOAD -> coordinator.downloadAndVerify()
                            UpdateRetry.INSTALL -> coordinator.installVerified()
                        }
                    }
                },
            )
        }
    }
}

private fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes < 0L) return "大小未知"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb)
    return String.format(Locale.ROOT, "%.2f MB", kb / 1024.0)
}
