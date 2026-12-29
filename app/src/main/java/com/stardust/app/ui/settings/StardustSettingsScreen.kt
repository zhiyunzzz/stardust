package com.stardust.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.stardust.app.BuildConfig
import com.stardust.app.StardustApp
import com.stardust.app.core.entry.TileIconStyle
import com.stardust.app.entry.ShortcutPin
import com.stardust.app.entry.TileIconResources
import com.stardust.app.lan.LanServerService
import com.stardust.app.lan.LanServerState
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Grouped settings reached from the top bar's `...` action.
 *
 * The primary list keeps only high-frequency destinations and the live LAN
 * control. Theme switching/pack import-export/reset move into
 * [ThemeSettingsScreen], and low-frequency rules (ROM shortcut instructions,
 * delete confirmation policy, automatic rendering/focus facts) start collapsed.
 */
@Composable
fun StardustSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenThemeSettings: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onOpenStatuses: () -> Unit = {},
    onOpenExportImport: () -> Unit = {},
    debugSeedCount: Int = 0,
    debugBusy: Boolean = false,
    debugMessage: String? = null,
    onDebugSeed: (Int) -> Unit = {},
    onDebugClear: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val colors = StardustTheme.colors
    val context = LocalContext.current
    val themeRepository = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.themeRepository
    }
    val currentThemeState by (themeRepository?.state ?: remember {
        kotlinx.coroutines.flow.MutableStateFlow(null)
    }).collectAsState()
    var lowFrequencyExpanded by remember { mutableStateOf(false) }
    var shortcutMessage by remember { mutableStateOf<String?>(null) }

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
            Spacer(Modifier.width(4.dp))
            Text(text = "设置", style = StardustType.pageTitle, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Text(
                text = "星记 ${BuildConfig.VERSION_NAME}",
                style = StardustType.numericMeta,
                color = colors.textMuted,
            )
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            SettingsGroupHeader("常用管理")
            SettingsEntryRow(
                title = "主题与外观",
                meta = currentThemeState?.spec?.name?.let { "$it · 进入" } ?: "进入",
                onClick = onOpenThemeSettings,
            )
            HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            SettingsEntryRow(
                title = "状态定制",
                meta = "名称 / 图标 / 色标 / 自定义 · 进入",
                onClick = onOpenStatuses,
            )
            HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            SettingsEntryRow(
                title = "分类管理与排序",
                meta = "进入",
                onClick = onOpenCategories,
            )
            HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            SettingsEntryRow(
                title = "备份、导入与导出",
                meta = "Markdown / JSON / HTML · 进入",
                onClick = onOpenExportImport,
            )

            SettingsGroupHeader("控制中心磁贴图标")
            TileIconSettingsBlock()

            SettingsGroupHeader("LAN 工作台与 PIN")
            LanWorkbenchSettingsBlock()

            SettingsGroupHeader("更多规则与低频说明")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { lowFrequencyExpanded = !lowFrequencyExpanded }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "桌面快捷方式、删星策略与系统说明",
                    style = StardustType.body,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (lowFrequencyExpanded) "收起" else "展开",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                )
            }
            if (lowFrequencyExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 6.dp)
                        .background(colors.surfaceSheet, RoundedCornerShape(6.dp))
                        .border(stardustHairline(), colors.hairline, RoundedCornerShape(6.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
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
                    InlineNote("部分国行 ROM 需在「应用详情 → 权限」手动开启「桌面快捷方式」。")
                    if (shortcutMessage != null) {
                        InlineNote(shortcutMessage!!, modifier = Modifier.padding(top = 2.dp))
                    }
                    HorizontalDivider(
                        thickness = stardustHairline(),
                        color = colors.hairline,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    for (row in LOW_FREQUENCY_ROWS) {
                        SettingsInfoRow(title = row.title, state = row.state)
                    }
                }
            }

            SettingsGroupHeader("关于")
            SettingsInfoRow(title = "版本信息", state = "星记 ${BuildConfig.VERSION_NAME}")
            UpdateSettingsBlock()

            if (BuildConfig.DEBUG) {
                SettingsGroupHeader("调试与造数（仅 Debug 构建）")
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

@Composable
private fun SettingsGroupHeader(title: String) {
    val colors = StardustTheme.colors
    Text(
        text = title,
        style = StardustType.constellationLabel,
        color = colors.textMuted,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingsEntryRow(
    title: String,
    meta: String,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = StardustType.body,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = meta,
            style = StardustType.numericMeta,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun SettingsInfoRow(title: String, state: String) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = StardustType.bodyCompact,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = state,
            style = StardustType.numericMeta,
            color = colors.textMuted,
        )
    }
}

private data class SettingsRow(val title: String, val state: String)

private val LOW_FREQUENCY_ROWS = listOf(
    SettingsRow("删除二次确认（上挂 / 整树 / 取消）", "每次删除均需确认"),
    SettingsRow("默认删星方式", "不提供默认 · 每次必须选择"),
    SettingsRow("30 天旧碎片暗化", "自动生效"),
    SettingsRow("星座注记（后代 ≥ 3 且已命名）", "自动生效"),
    SettingsRow("短标题：首行 13 码点截断", "自动生效"),
    SettingsRow("跟随系统减动效 / 省电冻结", "跟随系统"),
    SettingsRow("长按拖星 · 4 秒撤销", "按住拖动 / 原地松开编辑"),
    SettingsRow("暗红夜视 / 勿扰接管 / OLED 防烧屏", "专注页内生效"),
)

@Composable
private fun TileIconSettingsBlock() {
    val context = LocalContext.current
    val colors = StardustTheme.colors
    val preferences = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.tileIconPreferences
    }
    val styleFlow = remember(preferences) {
        preferences?.style ?: MutableStateFlow(TileIconStyle.DEFAULT)
    }
    val selected by styleFlow.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp)
            .background(colors.surfaceSheet, RoundedCornerShape(6.dp))
            .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(6.dp)),
    ) {
        TileIconStyle.entries.forEachIndexed { index, style ->
            val isSelected = style == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = {
                            val saved = preferences?.select(style) == true
                            message = if (saved) null else "保存失败 · 已保留原磁贴图标"
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(TileIconResources.drawableRes(style)),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(
                        if (isSelected) colors.textPrimary else colors.textSecondary,
                    ),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = style.displayName,
                    style = StardustType.body,
                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        style == TileIconStyle.DEFAULT && isSelected -> "默认 · 已选"
                        isSelected -> "已选"
                        style == TileIconStyle.DEFAULT -> "默认"
                        else -> "可选"
                    },
                    style = StardustType.numericMeta,
                    color = if (isSelected) colors.textPrimary else colors.textMuted,
                    maxLines = 1,
                )
            }
            if (index < TileIconStyle.entries.lastIndex) {
                HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            }
        }
        if (message != null) {
            InlineNote(
                text = message.orEmpty(),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        InlineNote(
            text = "仅更改控制中心磁贴图标；桌面快捷方式不受影响。若无变化，请重新展开控制中心。",
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        )
    }
}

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
    var showLanHelp by remember { mutableStateOf(false) }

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
            .padding(top = 2.dp, bottom = 6.dp)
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
            Spacer(Modifier.weight(1f))
            Text(
                text = if (showLanHelp) "收起说明" else "连接说明",
                style = StardustType.numericMeta,
                color = colors.textSecondary,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { showLanHelp = !showLanHelp }
                    .padding(horizontal = 4.dp, vertical = 14.dp),
            )
        }
        if (showLanHelp) {
            InlineNote(
                "电脑与手机需连接同一 Wi-Fi / 同网段（或电脑连接手机热点）；访客网络、客户端隔离或电脑防火墙可能拦截。请关闭 VPN / 代理 TUN，或对其放行局域网。请用电脑浏览器打开上方显示的完整地址，不要用 127.0.0.1；切换网络后先停止再重新启动工作台。",
            )
            InlineNote("重置 PIN 会立即吊销所有旧会话并断开活跃 SSE 连接。")
        }
    }
}
