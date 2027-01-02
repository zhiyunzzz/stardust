package com.stardust.app.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.stardust.app.BuildConfig
import com.stardust.app.StardustApp
import com.stardust.app.core.entry.TileIconStyle
import com.stardust.app.core.settings.AirplanePolicy
import com.stardust.app.core.settings.CanvasGestureMode
import com.stardust.app.core.settings.EmptyReticleStyle
import com.stardust.app.core.settings.ReduceMotionPolicy
import com.stardust.app.core.settings.StardustSettings
import com.stardust.app.core.settings.StardustSettingsPreferences
import com.stardust.app.core.settings.TouchEffectMode
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.entry.ShortcutPin
import com.stardust.app.entry.TileIconResources
import com.stardust.app.lan.LanServerService
import com.stardust.app.lan.LanServerState
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.starmap.SectionLabel
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.pressFill
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Grouped settings reached from the top bar's `...` action.
 *
 * Strictly organized into 4 groups:
 *  1. 专注模式（飞行模式策略 / 控制中心磁贴图标）
 *  2. 画布与动效（单击/双击/关闭 / 点击长按特效 / 30 天暗化 / 减动效）
 *  3. 星图与入口（主题与外观 / 状态 / 分类 / 备份导出 / 快捷方式 / LAN 工作台与定制）
 *  4. 关于与诊断（版本信息 / 手动更新检查 / Debug 造数）
 *
 * Every option is persisted through [StardustSettingsPreferences] (its own
 * `stardust_settings` SharedPreferences file) and read back from its StateFlow.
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
        MutableStateFlow(null)
    }).collectAsState()

    val settingsPreferences = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.settingsPreferences
    }
    val settings by (settingsPreferences?.settings ?: remember { MutableStateFlow(StardustSettings()) })
        .collectAsState()
    val categoryRepository = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.categoryRepository
    }
    val categories by (categoryRepository?.observeAll() ?: remember {
        MutableStateFlow(emptyList<CategoryEntity>())
    }).collectAsState(initial = emptyList())
    val draftState = remember(settings) { settings.toDraftState() }
    var settingsMessage by remember { mutableStateOf<String?>(null) }
    fun commit(action: (StardustSettingsPreferences) -> Boolean): Boolean {
        val prefs = settingsPreferences
        val ok = prefs != null && action(prefs)
        settingsMessage = if (ok) null else "设置保存失败，已保持上次生效值"
        return ok
    }
    val callbacks = SettingsCallbacks(
        onAirplanePolicyChange = { policy -> commit { it.setAirplanePolicy(policy) } },
        onCanvasGestureModeChange = { mode -> commit { it.setCanvasGestureMode(mode) } },
        onTouchEffectModeChange = { mode -> commit { it.setTouchEffectMode(mode) } },
        onDimAfter30DaysChange = { enabled -> commit { it.setDimAfter30Days(enabled) } },
        onReduceMotionPolicyChange = { policy -> commit { it.setReduceMotionPolicy(policy) } },
    )
    var customizeExpanded by remember { mutableStateOf(false) }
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
            // ---- Group 1: 专注模式 ----
            SettingsGroupHeader("专注模式")
            SettingsOptionCard {
                SettingsOptionRowHeader(
                    title = "飞行模式策略",
                    value = draftState.airplanePolicy.label,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AirplanePolicy.entries.forEach { policy ->
                        ChoiceChip(
                            label = policy.label,
                            selected = draftState.airplanePolicy == policy,
                            onClick = {
                                callbacks.onAirplanePolicyChange(policy)
                            },
                        )
                    }
                }
                if (settingsMessage != null) {
                    InlineNote(settingsMessage!!, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            SettingsOptionCard {
                SettingsOptionRowHeader(
                    title = "专注默认夜视",
                    value = if (draftState.focusDefaultNightVision) "开启" else "关闭",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        label = "开启",
                        selected = draftState.focusDefaultNightVision,
                        onClick = {
                            commit { it.setFocusDefaultNightVision(true) }
                        },
                    )
                    ChoiceChip(
                        label = "关闭",
                        selected = !draftState.focusDefaultNightVision,
                        onClick = {
                            commit { it.setFocusDefaultNightVision(false) }
                        },
                    )
                }
                if (settingsMessage != null) {
                    InlineNote(settingsMessage!!, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            TileIconSettingsBlock()

            // ---- Group 2: 画布与动效 ----
            SettingsGroupHeader("画布与动效")
            SettingsOptionCard {
                SettingsOptionRowHeader(
                    title = "画布交互",
                    value = draftState.canvasGestureMode.label,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CanvasGestureMode.entries.forEach { mode ->
                        ChoiceChip(
                            label = mode.label,
                            selected = draftState.canvasGestureMode == mode,
                            onClick = {
                                callbacks.onCanvasGestureModeChange(mode)
                            },
                        )
                    }
                }
                HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                SettingsOptionRowHeader(
                    title = "点击与长按特效",
                    value = draftState.touchEffectMode.label,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TouchEffectMode.entries.forEach { mode ->
                        ChoiceChip(
                            label = mode.label,
                            selected = draftState.touchEffectMode == mode,
                            onClick = {
                                callbacks.onTouchEffectModeChange(mode)
                            },
                        )
                    }
                }
                HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                SettingsOptionRowHeader(
                    title = "30 天旧碎片暗化",
                    value = if (draftState.dimAfter30Days) "开启" else "关闭",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        label = "开启",
                        selected = draftState.dimAfter30Days,
                        onClick = {
                            callbacks.onDimAfter30DaysChange(true)
                        },
                    )
                    ChoiceChip(
                        label = "关闭",
                        selected = !draftState.dimAfter30Days,
                        onClick = {
                            callbacks.onDimAfter30DaysChange(false)
                        },
                    )
                }
                HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                SettingsOptionRowHeader(
                    title = "减动效",
                    value = draftState.reduceMotionPolicy.label,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReduceMotionPolicy.entries.forEach { policy ->
                        ChoiceChip(
                            label = policy.label,
                            selected = draftState.reduceMotionPolicy == policy,
                            onClick = {
                                callbacks.onReduceMotionPolicyChange(policy)
                            },
                        )
                    }
                }
            }
            // ---- Group 3: 星图与入口 ----
            SettingsGroupHeader("星图与入口")
            EmptyReticleSettingsBlock(
                selected = settings.emptyReticleStyle,
                onSelect = { style -> commit { it.setEmptyReticleStyle(style) } },
            )
            Spacer(Modifier.height(8.dp))
            SettingsOptionCard {
                SettingsOptionRowHeader(
                    title = "快速记录默认分类",
                    value = categories.firstOrNull { it.id == draftState.quickCaptureDefaultCategoryId }?.name
                        ?: "未分类",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        label = "未分类",
                        selected = draftState.quickCaptureDefaultCategoryId == null,
                        onClick = {
                            commit { it.setQuickCaptureDefaultCategoryId(null) }
                        },
                    )
                    categories.forEach { category ->
                        ChoiceChip(
                            label = category.name,
                            selected = draftState.quickCaptureDefaultCategoryId == category.id,
                            onClick = {
                                commit { it.setQuickCaptureDefaultCategoryId(category.id) }
                            },
                        )
                    }
                }
                if (settingsMessage != null) {
                    InlineNote(settingsMessage!!, modifier = Modifier.padding(top = 6.dp))
                }
            }
            SettingsEntryRow(
                title = "主题与外观",
                meta = currentThemeState?.spec?.name?.let { "$it · 进入" } ?: "进入",
                onClick = onOpenThemeSettings,
            )
            HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            SettingsEntryRow(
                title = "状态定制",
                meta = "进入",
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
                meta = "Markdown / JSON / HTML",
                onClick = onOpenExportImport,
            )
            HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionButton(
                    text = "固定到桌面",
                    onClick = { shortcutMessage = ShortcutPin.request(context).message },
                )
                ActionButton(
                    text = "应用详情",
                    onClick = { ShortcutPin.openAppDetails(context) },
                )
            }
            if (shortcutMessage != null) {
                InlineNote(shortcutMessage!!, modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(6.dp))
            LanWorkbenchControlCard(
                heading = "局域网工作台与访问口令",
                showHelpDefault = false,
            )
            Spacer(Modifier.height(6.dp))
            SettingsEntryRow(
                title = "局域网工作台界面深度定制",
                meta = if (customizeExpanded) "收起" else "展开",
                onClick = { customizeExpanded = !customizeExpanded },
            )
            if (customizeExpanded) {
                LanWorkbenchCustomizeSection()
            }

            // ---- Group 4: 关于与诊断 ----
            SettingsGroupHeader("关于与诊断")
            SettingsInfoRow(title = "版本信息", state = "星记 ${BuildConfig.VERSION_NAME}")
            UpdateSettingsBlock()
            if (BuildConfig.DEBUG) {
                HorizontalDivider(
                    thickness = stardustHairline(),
                    color = colors.hairline,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Text(
                    text = "调试测试数据：$debugSeedCount 颗",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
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
                        text = "清空测试星",
                        enabled = !debugBusy && debugSeedCount > 0,
                        danger = true,
                        onClick = onDebugClear,
                    )
                }
                if (debugMessage != null) {
                    InlineNote(debugMessage, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    SectionLabel(title)
}

@Composable
private fun SettingsOptionCard(content: @Composable () -> Unit) {
    val colors = StardustTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSheet, RoundedCornerShape(12.dp))
            .border(stardustHairline(), colors.hairline, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingsOptionRowHeader(title: String, value: String) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = StardustType.bodyCompact,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = StardustType.numericMeta,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun SettingsEntryRow(
    title: String,
    meta: String,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(if (pressed) colors.pressFill else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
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
            .background(colors.surfaceSheet, RoundedCornerShape(12.dp))
            .border(stardustHairline(), colors.hairline, RoundedCornerShape(12.dp)),
    ) {
        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            SettingsOptionRowHeader(
                title = "控制中心磁贴图标",
                value = selected.displayName,
            )
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
        ) {
            TileIconStyle.entries.forEachIndexed { index, style ->
                val isSelected = style == selected
                SelectableOptionRow(
                    title = style.displayName,
                    selected = isSelected,
                    onClick = {
                        if (!isSelected) {
                            val saved = preferences?.select(style) == true
                            message = if (saved) null else "保存失败，已保留原图标"
                        }
                    },
                    meta = when {
                        style == TileIconStyle.DEFAULT && isSelected -> "默认 · 已选"
                        isSelected -> "已选"
                        style == TileIconStyle.DEFAULT -> "默认"
                        else -> "可选"
                    },
                    leadingIcon = { tint ->
                        Image(
                            painter = painterResource(TileIconResources.drawableRes(style)),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            colorFilter = ColorFilter.tint(tint),
                        )
                    },
                )
                if (index < TileIconStyle.entries.lastIndex) {
                    HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                }
            }
        }
        if (message != null) {
            Text(
                text = message.orEmpty(),
                style = StardustType.numericMeta,
                color = colors.dangerText,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun EmptyReticleSettingsBlock(
    selected: EmptyReticleStyle,
    onSelect: (EmptyReticleStyle) -> Boolean,
) {
    val colors = StardustTheme.colors
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSheet, RoundedCornerShape(12.dp))
            .border(stardustHairline(), colors.hairline, RoundedCornerShape(12.dp)),
    ) {
        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsOptionRowHeader(
                    title = "空态准星",
                    value = selected.displayName,
                )
                Text(
                    text = "仅影响空库星图占位准星",
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
        ) {
            EmptyReticleStyle.entries.forEachIndexed { index, style ->
                val isSelected = style == selected
                SelectableOptionRow(
                    title = if (style == EmptyReticleStyle.DEFAULT) {
                        "${style.displayName}（默认）"
                    } else {
                        style.displayName
                    },
                    selected = isSelected,
                    onClick = {
                        if (!isSelected) {
                            message = if (onSelect(style)) null else "保存失败，已保持原准星"
                        }
                    },
                    meta = when {
                        style == EmptyReticleStyle.DEFAULT && isSelected -> "默认 · 已选"
                        isSelected -> "已选"
                        style == EmptyReticleStyle.DEFAULT -> "默认"
                        else -> "可选"
                    },
                    leadingIcon = { tint ->
                        Image(
                            painter = painterResource(EmptyReticleResources.drawableRes(style)),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            colorFilter = ColorFilter.tint(tint),
                        )
                    },
                )
                if (index < EmptyReticleStyle.entries.lastIndex) {
                    HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                }
            }
        }
        if (message != null) {
            Text(
                text = message.orEmpty(),
                style = StardustType.numericMeta,
                color = colors.dangerText,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Shared LAN workbench control card reused by Settings and ThemeSettingsScreen.
 * Supports starting/stopping the embedded service, copying the LAN URL,
 * toggling masked/visible PIN display, resetting PIN and showing auth /
 * subnet / proxy TUN guidance. All colors flow from [StardustTheme.colors] so
 * night-vision red mapping works automatically.
 */
@Composable
internal fun LanWorkbenchControlCard(
    heading: String,
    modifier: Modifier = Modifier,
    startLabel: String = "启动工作台",
    showHelpDefault: Boolean = false,
    compactEditGate: Boolean = false,
) {
    val context = LocalContext.current
    val colors = StardustTheme.colors
    val controller = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.lanServerController
    }
    val lanState by (controller?.state ?: remember {
        MutableStateFlow<LanServerState>(LanServerState.Stopped)
    }).collectAsState()
    var showLanHelp by remember { mutableStateOf(showHelpDefault) }
    var showPin by remember { mutableStateOf(false) }
    var copyFeedback by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        LanServerService.start(context)
    }

    val startLan = {
        copyFeedback = null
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
    val copyUrl: (String) -> Unit = { url ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("星记局域网地址", url))
        copyFeedback = if (clipboard != null) "已复制局域网地址" else "复制失败，请手动抄写"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceSheet, RoundedCornerShape(6.dp))
            .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(6.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = heading,
            style = StardustType.body,
            color = colors.textPrimary,
        )
        when (val state = lanState) {
            is LanServerState.Running -> {
                if (compactEditGate) {
                    Text(
                        text = "编辑门禁：已开启",
                        style = StardustType.numericMeta,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = state.url,
                        style = StardustType.numericMeta,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "在电脑浏览器打开该地址，输入设置页中显示的访问口令登录，再点顶部「光学暗房」编辑主题；保存后自动同步到手机。启动/停止与口令管理见设置页「局域网工作台与访问口令」。",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                    )
                    ActionButton(text = "复制地址", onClick = { copyUrl(state.url) })
                    if (copyFeedback != null) {
                        InlineNote(copyFeedback!!)
                    }
                } else {
                    Text(
                        text = state.url,
                        style = StardustType.numericMeta,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = if (showPin) {
                            "口令：${state.pin}"
                        } else {
                            "口令：••••"
                        },
                        style = StardustType.numericMeta,
                        color = colors.textSecondary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionButton(
                            text = "复制地址",
                            onClick = { copyUrl(state.url) },
                        )
                        ActionButton(
                            text = if (showPin) "隐藏口令" else "查看口令",
                            onClick = { showPin = !showPin },
                        )
                        ActionButton(
                            text = "重置口令",
                            onClick = {
                                showPin = false
                                LanServerService.resetPin(context)
                            },
                        )
                        ActionButton(
                            text = "停止",
                            danger = true,
                            onClick = {
                                showPin = false
                                LanServerService.stop(context)
                            },
                        )
                    }
                    if (copyFeedback != null) {
                        InlineNote(copyFeedback!!)
                    }
                }
            }
            LanServerState.Starting -> {
                if (compactEditGate) {
                    Text(
                        text = "编辑门禁：等待绑定",
                        style = StardustType.numericMeta,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = "正在启动局域网服务并绑定端口，绑定完成后才可编辑主题。",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                    )
                    ActionButton(text = "等待绑定…", enabled = false, onClick = {})
                } else {
                    Text(
                        text = "正在启动局域网服务并绑定端口…",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                    )
                    ActionButton(
                        text = "停止",
                        danger = true,
                        onClick = { LanServerService.stop(context) },
                    )
                }
            }
            is LanServerState.Error -> {
                if (compactEditGate) {
                    Text(
                        text = "编辑门禁：启动失败",
                        style = StardustType.numericMeta,
                        color = colors.dangerText,
                    )
                    Text(
                        text = state.message,
                        style = StardustType.bodyCompact,
                        color = colors.dangerText,
                    )
                    Text(
                        text = "端口绑定成功前不可编辑，请重试启动。",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                    )
                } else {
                    Text(
                        text = state.message,
                        style = StardustType.bodyCompact,
                        color = colors.dangerText,
                    )
                }
                ActionButton(
                    text = startLabel,
                    onClick = { startLan() },
                )
            }
            LanServerState.Stopped -> {
                if (compactEditGate) {
                    Text(
                        text = "编辑门禁：未开启",
                        style = StardustType.numericMeta,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = "局域网工作台未启动。请先启动，完成端口绑定后即可在电脑浏览器编辑主题。",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                    )
                } else {
                    Text(
                        text = "未启动 · 仅限当前局域网访问",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                    )
                }
                ActionButton(
                    text = startLabel,
                    onClick = { startLan() },
                )
            }
        }
        if (!compactEditGate) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                ActionButton(
                    text = if (showLanHelp) "收起避坑说明" else "连接与鉴权说明",
                    onClick = { showLanHelp = !showLanHelp },
                )
            }
            if (showLanHelp) {
                InlineNote(
                    "电脑与手机需在同一 Wi-Fi / 同网段（或电脑连手机热点）；访客网络、客户端隔离或防火墙可能拦截。请关闭 VPN / 代理 TUN 或放行局域网。请在电脑浏览器打开完整局域网地址，勿用 127.0.0.1；换网后先停止再重启。",
                )
                InlineNote("鉴权：使用上方口令登录；重置口令会立即吊销旧会话与已连接的网页端。")
            }
        }
    }
}
