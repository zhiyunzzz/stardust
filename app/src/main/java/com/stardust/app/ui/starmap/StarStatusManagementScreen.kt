package com.stardust.app.ui.starmap

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.core.status.CustomStarStatus
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.core.status.StarStatusIcon
import com.stardust.app.core.status.StarStatusPreferences
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.components.StatusGlyph
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.displaySwatchColor
import com.stardust.app.ui.theme.inputFocusBorder
import com.stardust.app.ui.theme.pressFill
import com.stardust.app.ui.theme.pressOutline
import com.stardust.app.ui.theme.selectionFill
import com.stardust.app.ui.theme.selectionOutline
import com.stardust.app.ui.theme.stardustHairline

private sealed interface StatusEditorTarget {
    data class BuiltIn(val status: StarStatus) : StatusEditorTarget
    data class EditCustom(val entry: CustomStarStatus) : StatusEditorTarget
    data object CreateCustom : StatusEditorTarget
}

/**
 * Display-only status customisation: built-in names/icons/order (never
 * deletable) plus optional custom statuses anchored to a Room base status.
 *
 * Status shapes are deliberately colourless; previews use the neutral
 * uncategorised tint and real star glyphs are tinted by their category.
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
    val neutralTint = colors.displaySwatchColor(colors.starUncategorized)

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
            InlineNote("点按任意状态行即可编辑名称、图标与顺序。内置三态不可删除；自定义状态映射到对应内置态以兼容筛选与导出。")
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
                    meta = "${icon.label} · 第 ${index + 1} 位",
                    tint = neutralTint,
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
                        meta = "${entry.icon.label} · 兼容${config.name(entry.baseStatus)}",
                        tint = neutralTint,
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
            onSaveBuiltIn = { status, name, icon ->
                val saved = preferences.update(status, name, icon)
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
            onSaveCustom = { existingId, name, icon, baseStatus ->
                val saved = if (existingId == null) {
                    preferences.addCustomStatus(
                        rawName = name,
                        icon = icon,
                        baseStatus = baseStatus,
                    )
                } else {
                    preferences.updateCustomStatus(
                        id = existingId,
                        rawName = name,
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
    tint: Color,
    icon: StarStatusIcon,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 10.dp, end = 12.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusGlyph(icon = icon, color = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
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

@Composable
private fun IconOptionGrid(
    title: String,
    icons: List<StarStatusIcon>,
    selectedIcon: StarStatusIcon,
    tint: Color,
    onSelect: (StarStatusIcon) -> Unit,
) {
    val colors = StardustTheme.colors
    SectionLabel(title)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (rowIcons in icons.chunked(3)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (candidate in rowIcons) {
                    val selected = selectedIcon == candidate
                    val interaction = remember(candidate) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val active = selected || pressed
                    val shape = RoundedCornerShape(6.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(shape)
                            .background(
                                when {
                                    selected -> colors.selectionFill
                                    pressed -> colors.pressFill
                                    else -> Color.Transparent
                                },
                                shape,
                            )
                            .border(
                                width = 1.dp,
                                color = when {
                                    selected -> colors.selectionOutline
                                    pressed -> colors.pressOutline
                                    colors.isNightVision -> colors.controlOutline
                                    else -> colors.hairline
                                },
                                shape = shape,
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.RadioButton,
                            ) { onSelect(candidate) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            StatusGlyph(icon = candidate, color = tint, modifier = Modifier.size(24.dp))
                            Text(
                                text = candidate.label,
                                style = StardustType.numericMeta,
                                color = if (active) colors.textPrimary else colors.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                repeat(3 - rowIcons.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun StatusEditorDialog(
    config: StarStatusConfig,
    target: StatusEditorTarget,
    onDismiss: () -> Unit,
    onSaveBuiltIn: (StarStatus, name: String, StarStatusIcon) -> Boolean,
    onMoveBuiltIn: (StarStatus, Int) -> Boolean,
    onSaveCustom: (existingId: String?, name: String, StarStatusIcon, StarStatus) -> Boolean,
    onDeleteCustom: (String) -> Boolean,
) {
    val colors = StardustTheme.colors
    val neutralTint = colors.displaySwatchColor(colors.starUncategorized)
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
    var icon by remember(key) { mutableStateOf(initialIcon) }
    var baseStatus by remember(key) { mutableStateOf(initialBase) }
    var nameError by remember(key) { mutableStateOf<String?>(null) }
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
                        "名称 1–${StarStatusConfig.MAX_NAME_LENGTH} 字且不可重名；图标只描述形状，颜色随所属分类。",
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    SectionLabel("名称")
                    val nameInteraction = remember { MutableInteractionSource() }
                    val nameFocused by nameInteraction.collectIsFocusedAsState()
                    val fieldShape = RoundedCornerShape(6.dp)
                    BasicTextField(
                        value = name,
                        onValueChange = { value ->
                            name = value.take(StarStatusConfig.MAX_NAME_LENGTH + 8)
                            nameError = null
                            saveError = null
                        },
                        interactionSource = nameInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(fieldShape)
                            .background(colors.surfaceRecessed)
                            .border(
                                width = 1.dp,
                                color = when {
                                    nameError != null || saveError != null -> colors.dangerMuted
                                    nameFocused -> colors.inputFocusBorder
                                    else -> colors.controlOutline
                                },
                                shape = fieldShape,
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

                    IconOptionGrid(
                        title = "默认三态",
                        icons = StarStatusIcon.entries.filter { it.isDefault },
                        selectedIcon = icon,
                        tint = neutralTint,
                        onSelect = { icon = it },
                    )
                    IconOptionGrid(
                        title = "可选图标",
                        icons = StarStatusIcon.entries.filterNot { it.isDefault },
                        selectedIcon = icon,
                        tint = neutralTint,
                        onSelect = { icon = it },
                    )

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
                                    dot = neutralTint,
                                    icon = config.icon(status),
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
                                nameError = nextNameError
                                saveError = null
                                if (nextNameError != null) return@ActionButton
                                val saved = when (target) {
                                    is StatusEditorTarget.BuiltIn ->
                                        onSaveBuiltIn(target.status, name.trim(), icon)
                                    is StatusEditorTarget.EditCustom ->
                                        onSaveCustom(target.entry.id, name.trim(), icon, baseStatus)
                                    StatusEditorTarget.CreateCustom ->
                                        onSaveCustom(null, name.trim(), icon, baseStatus)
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
