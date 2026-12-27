package com.stardust.app.ui.starmap

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.core.category.CategoryRules
import com.stardust.app.core.status.CustomStarStatus
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.core.status.StarStatusIcon
import com.stardust.app.core.status.StarStatusPreferences
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline

private sealed interface StatusEditorTarget {
    data class BuiltIn(val status: StarStatus) : StatusEditorTarget
    data class EditCustom(val entry: CustomStarStatus) : StatusEditorTarget
    data object CreateCustom : StatusEditorTarget
}

/**
 * Display-only status customisation: built-in labels/hues/icons/order (never
 * deletable) plus optional custom statuses anchored to a Room base status.
 *
 * Rows stay intentionally quiet (tap row to edit; reorder and delete live in
 * the editor dialog) so each item avoids stacked button clutter.
 */
@Composable
internal fun StarStatusManagementScreen(
    preferences: StarStatusPreferences,
    onBack: () -> Unit,
) {
    val colors = StardustTheme.colors
    val config by preferences.config.collectAsStateWithLifecycle()
    var editorTarget by remember { mutableStateOf<StatusEditorTarget?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.backgroundTop)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StardustIconButton(
                icon = StardustIcons.Back,
                contentDescription = "返回设置",
                tint = colors.textPrimary,
                onClick = onBack,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "状态定制",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                text = "新增",
                enabled = config.customStatuses.size < StarStatusConfig.MAX_CUSTOM_STATUSES,
                onClick = {
                    message = null
                    editorTarget = StatusEditorTarget.CreateCustom
                },
            )
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            InlineNote("点按任意状态行即可编辑名称、图标、色标与顺序。内置三态不可删除；自定义状态映射到对应内置态以兼容筛选与导出。")
            if (message != null) {
                Text(
                    text = message!!,
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            SectionLabel("内置状态 · 不可删除")
            for ((index, status) in config.order.withIndex()) {
                val icon = config.icon(status)
                StatusConfigRow(
                    name = config.name(status),
                    meta = "${config.colorHex(status)} · ${icon.label} · 第 ${index + 1} 位",
                    colorHex = config.colorHex(status),
                    icon = icon,
                    onClick = {
                        message = null
                        editorTarget = StatusEditorTarget.BuiltIn(status)
                    },
                )
                HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            }

            SectionLabel("自定义状态 · ${config.customStatuses.size}/${StarStatusConfig.MAX_CUSTOM_STATUSES}")
            if (config.customStatuses.isEmpty()) {
                InlineNote(
                    "尚未新增自定义状态，可点右上角「新增」。",
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                for (entry in config.customStatuses) {
                    StatusConfigRow(
                        name = entry.name,
                        meta = "${entry.colorHex} · ${entry.icon.label} · 兼容${config.name(entry.baseStatus)}",
                        colorHex = entry.colorHex,
                        icon = entry.icon,
                        onClick = {
                            message = null
                            editorTarget = StatusEditorTarget.EditCustom(entry)
                        },
                    )
                    HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                }
            }

            if (config != StarStatusConfig.DEFAULT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InlineNote("仅重置本机状态偏好，不改数据库记录。", Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    ActionButton(
                        text = "恢复默认",
                        onClick = {
                            message = if (preferences.reset()) {
                                "已恢复默认状态设置"
                            } else {
                                "保存失败，保持原设置"
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    editorTarget?.let { target ->
        StatusEditorDialog(
            config = config,
            target = target,
            onDismiss = { editorTarget = null },
            onSaveBuiltIn = { status, name, colorHex, icon ->
                val saved = preferences.update(status, name, colorHex, icon)
                if (saved) {
                    editorTarget = null
                    message = "已保存状态设置"
                }
                saved
            },
            onMoveBuiltIn = { status, delta ->
                val moved = preferences.move(status, delta)
                if (!moved) message = "保存失败，已回滚到原顺序"
                moved
            },
            onSaveCustom = { existingId, name, colorHex, icon, baseStatus ->
                val saved = if (existingId == null) {
                    preferences.addCustomStatus(
                        rawName = name,
                        rawColor = colorHex,
                        icon = icon,
                        baseStatus = baseStatus,
                    )
                } else {
                    preferences.updateCustomStatus(
                        id = existingId,
                        rawName = name,
                        rawColor = colorHex,
                        icon = icon,
                        baseStatus = baseStatus,
                    )
                }
                if (saved) {
                    editorTarget = null
                    message = if (existingId == null) "已新增自定义状态" else "已保存自定义状态"
                }
                saved
            },
            onDeleteCustom = { id ->
                val deleted = preferences.deleteCustomStatus(id)
                if (deleted) {
                    editorTarget = null
                    message = "已删除自定义状态，原星点已安全回落至内置状态"
                }
                deleted
            },
        )
    }
}

@Composable
private fun StatusConfigRow(
    name: String,
    meta: String,
    colorHex: String,
    icon: StarStatusIcon,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val swatch = parseCategoryColorHex(colorHex) ?: StarSpectrum.Uncategorized
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusGlyph(icon = icon, color = swatch, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = StardustType.body,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = StardustType.numericMeta,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "编辑",
            style = StardustType.numericMeta,
            color = colors.textSecondary,
        )
    }
}

/** Flat glyph preview using the selectable instrument icons (no crosshair). */
@Composable
private fun StatusGlyph(
    icon: StarStatusIcon,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.25f
        val stroke = Stroke(width = 1.4.dp.toPx())
        when (icon) {
            StarStatusIcon.DOT -> {
                drawCircle(color = color, radius = r, center = center)
            }
            StarStatusIcon.RING -> {
                drawCircle(color = color, radius = r, center = center, style = stroke)
            }
            StarStatusIcon.CORE_RING -> {
                drawCircle(color = color, radius = r, center = center, style = stroke)
                drawCircle(color = color, radius = r * 0.42f, center = center)
            }
        }
    }
}

@Composable
private fun StatusEditorDialog(
    config: StarStatusConfig,
    target: StatusEditorTarget,
    onDismiss: () -> Unit,
    onSaveBuiltIn: (StarStatus, name: String, colorHex: String, StarStatusIcon) -> Boolean,
    onMoveBuiltIn: (StarStatus, Int) -> Boolean,
    onSaveCustom: (existingId: String?, name: String, colorHex: String, StarStatusIcon, StarStatus) -> Boolean,
    onDeleteCustom: (String) -> Boolean,
) {
    val colors = StardustTheme.colors
    val key = when (target) {
        is StatusEditorTarget.BuiltIn -> "b:${target.status.name}"
        is StatusEditorTarget.EditCustom -> "c:${target.entry.id}"
        StatusEditorTarget.CreateCustom -> "create"
    }
    val initialName = when (target) {
        is StatusEditorTarget.BuiltIn -> config.name(target.status)
        is StatusEditorTarget.EditCustom -> target.entry.name
        StatusEditorTarget.CreateCustom -> ""
    }
    val initialHex = when (target) {
        is StatusEditorTarget.BuiltIn -> config.colorHex(target.status)
        is StatusEditorTarget.EditCustom -> target.entry.colorHex
        StatusEditorTarget.CreateCustom -> CategoryRules.PRESET_COLORS.first()
    }
    val initialIcon = when (target) {
        is StatusEditorTarget.BuiltIn -> config.icon(target.status)
        is StatusEditorTarget.EditCustom -> target.entry.icon
        StatusEditorTarget.CreateCustom -> StarStatusIcon.DOT
    }
    val initialBase = when (target) {
        is StatusEditorTarget.BuiltIn -> target.status
        is StatusEditorTarget.EditCustom -> target.entry.baseStatus
        StatusEditorTarget.CreateCustom -> StarStatus.RAW
    }

    var name by remember(key) { mutableStateOf(initialName) }
    var colorHex by remember(key) { mutableStateOf(initialHex) }
    var icon by remember(key) { mutableStateOf(initialIcon) }
    var baseStatus by remember(key) { mutableStateOf(initialBase) }
    var customHex by remember(key) {
        mutableStateOf(if (initialHex in CategoryRules.PRESET_COLORS) "" else initialHex)
    }
    var showCustomHex by remember(key) { mutableStateOf(initialHex !in CategoryRules.PRESET_COLORS) }
    var nameError by remember(key) { mutableStateOf<String?>(null) }
    var colorError by remember(key) { mutableStateOf<String?>(null) }
    var saveError by remember(key) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(key) { mutableStateOf(false) }

    val title = when (target) {
        is StatusEditorTarget.BuiltIn -> "编辑内置状态"
        is StatusEditorTarget.EditCustom -> "编辑自定义状态"
        StatusEditorTarget.CreateCustom -> "新增自定义状态"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            SheetCard {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = title,
                        style = StardustType.pageTitle,
                        color = colors.textPrimary,
                    )
                    InlineNote(
                        "名称 1–${StarStatusConfig.MAX_NAME_LENGTH} 字且不可重名；默认兜底图标为实心圆点。",
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    SectionLabel("名称")
                    BasicTextField(
                        value = name,
                        onValueChange = { value ->
                            name = value.take(StarStatusConfig.MAX_NAME_LENGTH + 8)
                            nameError = null
                            saveError = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.backgroundTop.copy(alpha = 0.55f))
                            .border(
                                width = stardustHairline(),
                                color = if (nameError != null || saveError != null) colors.dangerMuted else colors.hairlineStrong,
                                shape = RoundedCornerShape(8.dp),
                            )
                            .padding(10.dp),
                        textStyle = StardustType.body.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.textPrimary),
                        singleLine = true,
                        decorationBox = { inner ->
                            if (name.isEmpty()) {
                                Text(text = "例如：待整理", style = StardustType.body, color = colors.textMuted)
                            }
                            inner()
                        },
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (nameError != null) {
                            Text(text = nameError!!, style = StardustType.numericMeta, color = colors.dangerText)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "${name.trim().let { it.codePointCount(0, it.length) }} / ${StarStatusConfig.MAX_NAME_LENGTH}",
                            style = StardustType.numericMeta,
                            color = colors.textMuted,
                        )
                    }

                    SectionLabel("图标")
                    val swatch = parseCategoryColorHex(colorHex) ?: StarSpectrum.Uncategorized
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (candidate in StarStatusIcon.entries) {
                            val selected = icon == candidate
                            val chipShape = RoundedCornerShape(8.dp)
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(chipShape)
                                    .background(if (selected) colors.surfaceElevated else Color.Transparent)
                                    .border(
                                        width = if (selected) 1.dp else stardustHairline(),
                                        color = if (selected) colors.textPrimary else colors.hairlineStrong,
                                        shape = chipShape,
                                    )
                                    .clickable(role = Role.RadioButton) { icon = candidate }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusGlyph(icon = candidate, color = swatch, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = candidate.label,
                                    style = StardustType.numericMeta,
                                    color = if (selected) colors.textPrimary else colors.textSecondary,
                                )
                            }
                        }
                    }

                    if (target !is StatusEditorTarget.BuiltIn) {
                        SectionLabel("兼容内置状态（用于导出 / 筛选）")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (status in config.order) {
                                ChoiceChip(
                                    label = config.name(status),
                                    selected = baseStatus == status,
                                    dot = statusConfigDotColor(config, status),
                                    onClick = { baseStatus = status },
                                )
                            }
                        }
                    } else {
                        val orderIndex = config.order.indexOf(target.status)
                        SectionLabel("顺序")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InlineNote("当前第 ${orderIndex + 1} 位 · 内置状态不可删除", Modifier.weight(1f))
                            ActionButton(
                                text = "上移",
                                enabled = orderIndex > 0,
                                onClick = {
                                    if (!onMoveBuiltIn(target.status, -1)) {
                                        saveError = "排序保存失败，已保持原状"
                                    }
                                },
                            )
                            ActionButton(
                                text = "下移",
                                enabled = orderIndex < config.order.lastIndex,
                                onClick = {
                                    if (!onMoveBuiltIn(target.status, 1)) {
                                        saveError = "排序保存失败，已保持原状"
                                    }
                                },
                            )
                        }
                    }

                    SectionLabel("色标 · ${CategoryRules.PRESET_COLORS.size} 色矿物")
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (row in CategoryRules.PRESET_COLORS.chunked(4)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                for (hex in row) {
                                    val dotColor = parseCategoryColorHex(hex) ?: colors.tickMuted
                                    val selected = colorHex == hex && customHex.isBlank()
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .border(
                                                    width = if (selected) 1.5.dp else stardustHairline(),
                                                    color = if (selected) colors.textPrimary else colors.hairlineStrong,
                                                    shape = CircleShape,
                                                )
                                                .clickable(role = Role.RadioButton) {
                                                    colorHex = hex
                                                    customHex = ""
                                                    colorError = null
                                                    saveError = null
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                showCustomHex = !showCustomHex
                                colorError = null
                                saveError = null
                            }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "自定义色值",
                            style = StardustType.numericMeta,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = when {
                                showCustomHex -> "收起"
                                customHex.isNotBlank() -> "$customHex · 展开"
                                else -> "展开"
                            },
                            style = StardustType.numericMeta,
                            color = colors.textMuted,
                        )
                    }
                    if (showCustomHex) {
                        BasicTextField(
                            value = customHex,
                            onValueChange = { value ->
                                customHex = value.take(9).uppercase()
                                CategoryRules.normalizeColorHex(customHex)?.let { colorHex = it }
                                colorError = null
                                saveError = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.backgroundTop.copy(alpha = 0.55f))
                                .border(
                                    width = stardustHairline(),
                                    color = if (colorError != null) colors.dangerMuted else colors.hairline,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .padding(10.dp),
                            textStyle = StardustType.numericMeta.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.textPrimary),
                            singleLine = true,
                            decorationBox = { inner ->
                                if (customHex.isEmpty()) {
                                    Text(text = "#A1B2C3", style = StardustType.numericMeta, color = colors.textMuted)
                                }
                                inner()
                            },
                        )
                        if (colorError != null) {
                            Text(
                                text = colorError!!,
                                style = StardustType.numericMeta,
                                color = colors.dangerText,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }

                    if (target is StatusEditorTarget.EditCustom) {
                        Spacer(Modifier.height(10.dp))
                        if (!confirmDelete) {
                            ActionButton(
                                text = "删除自定义状态",
                                danger = true,
                                onClick = { confirmDelete = true },
                            )
                        } else {
                            InlineNote("删除后，使用该状态的星点将自动回落至「${config.name(target.entry.baseStatus)}」。")
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ActionButton(text = "保留", onClick = { confirmDelete = false })
                                ActionButton(
                                    text = "确认删除",
                                    danger = true,
                                    onClick = {
                                        if (!onDeleteCustom(target.entry.id)) {
                                            saveError = "删除失败，已保持原状"
                                        }
                                    },
                                )
                            }
                        }
                    }

                    if (saveError != null) {
                        Text(
                            text = saveError!!,
                            style = StardustType.numericMeta,
                            color = colors.dangerText,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ActionButton(text = "取消", onClick = onDismiss)
                        Spacer(Modifier.weight(1f))
                        ActionButton(
                            text = if (target is StatusEditorTarget.CreateCustom) "新增状态" else "保存状态",
                            onClick = {
                                val nextNameError = when (target) {
                                    is StatusEditorTarget.BuiltIn -> config.nameError(target.status, name)
                                    is StatusEditorTarget.EditCustom -> config.customNameError(target.entry.id, name)
                                    StatusEditorTarget.CreateCustom -> config.customNameError(null, name)
                                }
                                val chosenInput = if (customHex.isNotBlank()) customHex else colorHex
                                val nextColorError = config.colorError(chosenInput)
                                nameError = nextNameError
                                colorError = nextColorError
                                saveError = null
                                if (nextNameError != null || nextColorError != null) return@ActionButton
                                val normalized = CategoryRules.normalizeColorHex(chosenInput) ?: return@ActionButton
                                val saved = when (target) {
                                    is StatusEditorTarget.BuiltIn ->
                                        onSaveBuiltIn(target.status, name.trim(), normalized, icon)
                                    is StatusEditorTarget.EditCustom ->
                                        onSaveCustom(target.entry.id, name.trim(), normalized, icon, baseStatus)
                                    StatusEditorTarget.CreateCustom ->
                                        onSaveCustom(null, name.trim(), normalized, icon, baseStatus)
                                }
                                if (!saved) saveError = "保存失败，已回滚到原设置"
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun statusConfigDotColor(config: StarStatusConfig, status: StarStatus): Color =
    parseCategoryColorHex(config.colorHex(status)) ?: StarSpectrum.Uncategorized
