package com.stardust.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stardust.app.StardustApp
import com.stardust.app.core.theme.ThemePackCodec
import com.stardust.app.core.theme.ThemePackDecodeResult
import com.stardust.app.core.theme.ThemeWriteResult
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.launch

/**
 * Restrained Android theme entry: presets, reset and portable pack files only.
 * The LAN workbench owns the full tuning surface. Every action is >= 48dp and
 * this block never blurs over text or content.
 */
@Composable
internal fun ThemeSettingsBlock() {
    val context = LocalContext.current
    val container = remember(context) {
        (context.applicationContext as? StardustApp)?.container
    } ?: return
    val colors = StardustTheme.colors
    val repository = container.themeRepository
    val defaults = container.themeDefaults
    val state by repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf<String?>(null) }

    fun report(result: ThemeWriteResult) {
        message = when (result) {
            is ThemeWriteResult.Success -> "已生效 · ${result.state.spec.name}"
            is ThemeWriteResult.Conflict -> "主题已更新，请重试"
            is ThemeWriteResult.Invalid -> result.violations.firstOrNull()?.message ?: "主题校验未通过"
            is ThemeWriteResult.Failure -> result.message
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) {
            message = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("无法打开导出文件")
            }.fold({ "主题包已导出" }, { "导出失败：${it.message ?: "写入错误"}" })
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (out.size() <= ThemePackCodec.MAX_BYTES) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                } ?: error("无法打开导入文件")
            }.getOrNull()
            if (bytes == null || bytes.size > ThemePackCodec.MAX_BYTES) {
                message = "导入失败：文件不可读或超过 32 KiB"
            } else {
                when (val decoded = ThemePackCodec.decode(bytes.toString(Charsets.UTF_8), defaults)) {
                    is ThemePackDecodeResult.Ok -> scope.launch {
                        report(repository.save(repository.current().version, decoded.pack.spec.toJson()))
                    }
                    is ThemePackDecodeResult.Invalid -> message =
                        decoded.violations.firstOrNull()?.message ?: decoded.message
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp)
            .background(colors.surfaceSheet, RoundedCornerShape(12.dp))
            .border(stardustHairline(), colors.hairline, RoundedCornerShape(12.dp))
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val presets = defaults.presets.sortedBy { it.order }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
        ) {
            presets.forEachIndexed { index, preset ->
                val selected = state.spec.root == preset.spec.root
                SelectableOptionRow(
                    title = preset.label,
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            scope.launch {
                                report(repository.applyPreset(preset.id, repository.current().version))
                            }
                        }
                    },
                    meta = if (selected) "当前" else "可选",
                )
                if (index < presets.lastIndex) {
                    HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionButton(
                text = "恢复默认",
                onClick = { scope.launch { report(repository.reset(repository.current().version)) } },
            )
            ActionButton(
                text = "导出主题包",
                onClick = {
                    pendingExport = ThemePackCodec.encode(repository.current().spec, System.currentTimeMillis())
                    exportLauncher.launch("stardust-theme.json")
                },
            )
            ActionButton(
                text = "导入主题包",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
            )
        }
        if (message != null) {
            InlineNote(message!!, modifier = Modifier.padding(horizontal = 14.dp))
        }
    }
}
