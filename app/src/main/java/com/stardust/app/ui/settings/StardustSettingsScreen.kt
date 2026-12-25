package com.stardust.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.stardust.app.BuildConfig
import com.stardust.app.StardustApp
import com.stardust.app.entry.ShortcutPin
import com.stardust.app.lan.LanServerService
import com.stardust.app.lan.LanServerState
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline

/**
 * Minimal S2b settings skeleton reached from the top bar's `...` action.
 *
 * Full grouped contract for later slices (not all controls are implemented yet):
 *  - 星图与视觉：30 天暗化（S2b 生效）、星座注记（S2b 生效）、短标题截断（S2b 生效）、显示已落地星点（S6 计划）
 *  - 动效与手势：跟随系统减动效（S2b 生效）、长按拖星 + 4 秒撤销（S2b 生效）、手势灵敏度（S2b 计划）
 *  - 分类与删星偏好：分类管理与排序（S3 计划）、删除二次确认固定三选一（S2b 生效）、默认删星方式（不提供默认，必须每次选择）
 *  - Focus / 暗红夜视 / 防烧屏：暗红夜视（S5 计划）、DND 接管与自愈（S5 计划）、OLED 防烧屏微移（S5 计划）
 *  - 本地备份与导出：MD / JSON / 离线 HTML 导出（S6 生效）、JSON 导入冲突策略（S6 生效）
 *  - LAN 工作台与 PIN：启动工作台（S7 计划）、重置 PIN / 吊销会话（S7 计划）
 *  - 诊断与关于：版本信息（S2b 已显示）、诊断日志（S7 之后计划）
 *
 * Unimplemented rows are visibly marked with their planned slice; no row is
 * a fake switch. No blur / emoji / neon; all hit targets are >= 48dp.
 */
@Composable
fun StardustSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCategories: () -> Unit = {},
    onOpenExportImport: () -> Unit = {},
    debugSeedCount: Int = 0,
    debugBusy: Boolean = false,
    debugMessage: String? = null,
    onDebugSeed: (Int) -> Unit = {},
    onDebugClear: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val colors = StardustTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundTop)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 8.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StardustIconButton(
                icon = StardustIcons.Back,
                contentDescription = "返回星图",
                onClick = onBack,
                tint = colors.textPrimary,
            )
            Spacer(Modifier.padding(start = 4.dp))
            Text(text = "设置", style = StardustType.pageTitle, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Text(text = "星记 0.1", style = StardustType.numericMeta, color = colors.textMuted)
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            for (section in SETTINGS_SECTIONS) {
                Text(
                    text = section.title,
                    style = StardustType.constellationLabel,
                    color = colors.textMuted,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
                for (row in section.rows) {
                    val isCategoryManagerRow =
                        section.title == "分类与删星偏好" && row.title == "分类管理与排序"
                    val isExportImportRow = section.title == "本地备份与导出" &&
                        (row.title.startsWith("Markdown /") || row.title.startsWith("JSON 导入"))
                    if (section.title == "LAN 工作台与 PIN") continue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .then(
                                when {
                                    isCategoryManagerRow -> {
                                        Modifier.clickable(role = Role.Button, onClick = onOpenCategories)
                                    }
                                    isExportImportRow -> {
                                        Modifier.clickable(role = Role.Button, onClick = onOpenExportImport)
                                    }
                                    else -> Modifier
                                },
                            )
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = row.title,
                            style = StardustType.body,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = when {
                                isCategoryManagerRow -> "已生效 · S3 · 进入"
                                isExportImportRow -> "已生效 · S6 · 进入"
                                else -> row.state
                            },
                            style = StardustType.numericMeta,
                            color = if (row.live) colors.textSecondary else colors.textMuted,
                        )
                    }
                }
                if (section.title == "LAN 工作台与 PIN") {
                    LanWorkbenchSettingsBlock()
                }
                if (section.title == "星图与视觉") {
                    ThemeSettingsBlock()
                }
                if (section.title == "显示与快捷方式") {
                    val context = LocalContext.current
                    var shortcutMessage by remember { mutableStateOf<String?>(null) }
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionButton(
                            text = "固定到桌面",
                            onClick = { shortcutMessage = ShortcutPin.request(context).message },
                        )
                        ActionButton(
                            text = "打开应用详情",
                            onClick = { ShortcutPin.openAppDetails(context) },
                        )
                    }
                    InlineNote(
                        "部分国行 ROM 需要到「应用详情 → 权限」手动开启「桌面快捷方式」。",
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    if (shortcutMessage != null) {
                        InlineNote(shortcutMessage!!, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            if (BuildConfig.DEBUG) {
                Text(
                    text = "调试与造数（仅 Debug 构建）",
                    style = StardustType.constellationLabel,
                    color = colors.textMuted,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
                Text(
                    text = "当前造数：$debugSeedCount 颗 · 仅 is_debug_seed=1 会被清空",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActionButton(
                        text = "灌注 50 星",
                        enabled = !debugBusy,
                        onClick = { onDebugSeed(50) },
                    )
                    ActionButton(
                        text = "灌注 150 星",
                        enabled = !debugBusy,
                        onClick = { onDebugSeed(150) },
                    )
                    ActionButton(
                        text = "清空造数",
                        enabled = !debugBusy && debugSeedCount > 0,
                        danger = true,
                        onClick = onDebugClear,
                    )
                }
                if (debugMessage != null) {
                    InlineNote(debugMessage, modifier = Modifier.padding(top = 6.dp))
                }
                InlineNote(
                    "50 / 150 星 · 120 天跨度 · 多层树 / 命名星座 / 可暗化叶",
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private data class SettingsRow(val title: String, val state: String, val live: Boolean = false)

private data class SettingsSection(val title: String, val rows: List<SettingsRow>)

@Composable
private fun LanWorkbenchSettingsBlock() {
    val context = LocalContext.current
    val colors = StardustTheme.colors
    val controller = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.lanServerController
    }
    val lanState by (controller?.state ?: remember {
        kotlinx.coroutines.flow.MutableStateFlow<LanServerState>(LanServerState.Stopped)
    }).collectAsState()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        LanServerService.start(context)
    }

    val startLan = {
        val needsNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            LanServerService.start(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp)
            .background(colors.surfaceSheet, RoundedCornerShape(6.dp))
            .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(6.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val state = lanState) {
            is LanServerState.Running -> {
                Text(
                    text = "运行中 · ${state.url}",
                    style = StardustType.numericMeta,
                    color = colors.textPrimary,
                )
                Text(
                    text = "当前 PIN：${state.pin} · 代次 #${state.pinGeneration}",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                )
            }
            LanServerState.Starting -> {
                Text(
                    text = "正在绑定局域网端口…",
                    style = StardustType.bodyCompact,
                    color = colors.textSecondary,
                )
            }
            is LanServerState.Error -> {
                Text(
                    text = state.message,
                    style = StardustType.bodyCompact,
                    color = colors.dangerText,
                )
            }
            LanServerState.Stopped -> {
                Text(
                    text = "未运行 · 仅限当前局域网私网访问",
                    style = StardustType.bodyCompact,
                    color = colors.textSecondary,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lanState is LanServerState.Running || lanState is LanServerState.Starting) {
                ActionButton(
                    text = "停止",
                    danger = true,
                    onClick = { LanServerService.stop(context) },
                )
                if (lanState is LanServerState.Running) {
                    ActionButton(
                        text = "重置 PIN",
                        onClick = { LanServerService.resetPin(context) },
                    )
                }
            } else {
                ActionButton(
                    text = "启动工作台",
                    onClick = { startLan() },
                )
            }
        }
        InlineNote("重置 PIN 会立即吊销所有旧会话并断开活跃 SSE 连接。")
    }
}

private val SETTINGS_SECTIONS = listOf(
    SettingsSection(
        "星图与视觉",
        listOf(
            SettingsRow("30 天旧碎片暗化", "已生效 · S2b", live = true),
            SettingsRow("星座注记（后代 ≥ 3 且已命名）", "已生效 · S2b", live = true),
            SettingsRow("短标题：首行 13 码点截断", "已生效 · S2b", live = true),
            SettingsRow("显示已落地星点", "计划 · S6"),
        ),
    ),
    SettingsSection(
        "动效与手势",
        listOf(
            SettingsRow("跟随系统减动效 / 省电冻结", "已生效 · S2b", live = true),
            SettingsRow("长按拖星 · 4 秒撤销", "已生效 · S2b", live = true),
            SettingsRow("手势灵敏度", "计划 · S2b 后续"),
        ),
    ),
    SettingsSection(
        "显示与快捷方式",
        listOf(
            SettingsRow("固定「落星」到桌面", "已生效 · S4", live = true),
            SettingsRow("国行 ROM 桌面快捷方式权限", "系统应用详情 → 权限", live = true),
        ),
    ),
    SettingsSection(
        "分类与删星偏好",
        listOf(
            SettingsRow("分类管理与排序", "已生效 · S3", live = true),
            SettingsRow("删除二次确认（上挂 / 整树 / 取消）", "已生效 · S2b", live = true),
            SettingsRow("默认删星方式", "不提供默认 · 每次必须选择", live = true),
        ),
    ),
    SettingsSection(
        "Focus / 暗红夜视 / 防烧屏",
        listOf(
            SettingsRow("暗红夜视", "计划 · S5"),
            SettingsRow("专注 DND 接管与自愈", "计划 · S5"),
            SettingsRow("OLED 防烧屏微移", "计划 · S5"),
        ),
    ),
    SettingsSection(
        "本地备份与导出",
        listOf(
            SettingsRow("Markdown / JSON / 离线 HTML 导出", "已生效 · S6", live = true),
            SettingsRow("JSON 导入预览与冲突策略", "已生效 · S6", live = true),
        ),
    ),
    SettingsSection(
        "LAN 工作台与 PIN",
        listOf(
            SettingsRow("启动局域网工作台", "已生效 · S7", live = true),
            SettingsRow("重置 PIN / 吊销会话", "已生效 · S7", live = true),
        ),
    ),
    SettingsSection(
        "诊断与关于",
        listOf(
            SettingsRow("版本信息", "星记 0.1 · 已显示", live = true),
            SettingsRow("诊断日志", "计划 · S7 之后"),
        ),
    ),
)
