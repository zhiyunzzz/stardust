package com.stardust.app.ui.starmap

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.stardust.app.core.category.CategoryRules
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.displaySwatchColor
import com.stardust.app.ui.theme.inputFocusBorder
import com.stardust.app.ui.theme.stardustHairline
import java.util.UUID
import kotlinx.coroutines.launch

private const val CATEGORY_TAG = "StardustCategories"

/**
 * Independent category management page (S3). Reuses the Room transaction in
 * CategoryRepository.deleteCategory: stars lose only their category_id and
 * bump updated_at/version, focus history references are cleared, no star row
 * is ever deleted here. Flat surfaces only — no blur on any text.
 */
@Composable
internal fun CategoryManagementScreen(
    categories: List<CategoryEntity>,
    stars: List<StarEntity>,
    categoryRepository: CategoryRepository,
    clock: AppClock,
    onBack: () -> Unit,
) {
    val colors = StardustTheme.colors
    val scope = rememberCoroutineScope()
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<CategoryEntity?>(null) }
    var busy by remember { mutableStateOf(false) }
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
                .padding(start = 8.dp, end = 20.dp),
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
                text = "分类管理",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                text = "新建分类",
                enabled = !busy,
                onClick = {
                    editing = null
                    message = null
                    editorOpen = true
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
            InlineNote("删除分类不会删星；受影响星点会褪回银白，updated_at 更新且 version +1。")
            if (message != null) {
                Text(
                    text = message!!,
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (categories.isEmpty()) {
                Spacer(Modifier.height(28.dp))
                Text(
                    text = "还没有分类",
                    style = StardustType.body,
                    color = colors.textSecondary,
                )
                InlineNote(
                    "新建第一个分类后，可在秒记与详情里给星点着色。",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            val ordered = categories.sortedWith(
                compareBy<CategoryEntity>({ it.sortOrder }, { it.createdAt }, { it.id }),
            )
            for (category in ordered) {
                val starCount = stars.count { it.categoryId == category.id }
                CategoryRow(
                    category = category,
                    starCount = starCount,
                    enabled = !busy,
                    onEdit = {
                        editing = category
                        message = null
                        editorOpen = true
                    },
                    onDelete = {
                        message = null
                        pendingDelete = category
                    },
                )
                HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (editorOpen) {
        CategoryEditorDialog(
            initial = editing,
            onDismiss = { editorOpen = false },
            onSave = { name, colorHex ->
                val target = editing
                editorOpen = false
                scope.launch {
                    busy = true
                    val result = runCatching {
                        if (target == null) {
                            categoryRepository.create(
                                id = UUID.randomUUID().toString(),
                                name = name,
                                colorHex = colorHex,
                                now = clock.nowMillis(),
                                sortOrder = CategoryRules.nextSortOrder(categories),
                            )
                            true
                        } else {
                            categoryRepository.update(
                                id = target.id,
                                name = name,
                                colorHex = colorHex,
                                sortOrder = target.sortOrder,
                            )
                        }
                    }.onFailure {
                        Log.w(CATEGORY_TAG, "Category save failed", it)
                    }.getOrNull()
                    busy = false
                    message = when (result) {
                        true -> if (target == null) "已新建分类「$name」" else "已更新分类「$name」"
                        false -> "分类已不存在，未保存"
                        null -> "保存失败，请重试"
                    }
                }
            },
        )
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        val affected = stars.count { it.categoryId == deleteTarget.id }
        Dialog(
            onDismissRequest = { if (!busy) pendingDelete = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                SheetCard {
                    Column {
                        Text(
                            text = "删除分类「${deleteTarget.name}」？",
                            style = StardustType.pageTitle,
                            color = colors.textPrimary,
                        )
                        InlineNote(
                            "这 $affected 颗星会褪回银白，updated_at 更新且 version +1；星点不会丢失。Focus 会话里的分类引用会一并清空。",
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ActionButton(
                                text = "取消",
                                enabled = !busy,
                                onClick = { pendingDelete = null },
                            )
                            Spacer(Modifier.weight(1f))
                            ActionButton(
                                text = if (busy) "删除中…" else "删除分类",
                                enabled = !busy,
                                danger = true,
                                onClick = {
                                    if (busy) return@ActionButton
                                    scope.launch {
                                        busy = true
                                        val deleted = runCatching {
                                            categoryRepository.deleteCategory(
                                                deleteTarget.id,
                                                clock.nowMillis(),
                                            )
                                        }.onFailure {
                                            Log.w(CATEGORY_TAG, "Category delete failed", it)
                                        }.getOrNull()
                                        busy = false
                                        pendingDelete = null
                                        message = when (deleted) {
                                            true -> "已删除分类「${deleteTarget.name}」，$affected 颗星已褪回银白"
                                            false -> "分类已不存在"
                                            null -> "删除失败，请重试"
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    category: CategoryEntity,
    starCount: Int,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = StardustTheme.colors
    val dot = colors.displaySwatchColor(
        parseCategoryColorHex(category.colorHex) ?: StarSpectrum.Uncategorized,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = category.name,
                style = StardustType.body,
                color = colors.textPrimary,
            )
            Text(
                text = "$starCount 颗星 · 排序 ${category.sortOrder} · ${category.colorHex}",
                style = StardustType.numericMeta,
                color = colors.textMuted,
            )
        }
        StardustIconButton(
            icon = StardustIcons.Palette,
            contentDescription = "编辑 ${category.name}",
            enabled = enabled,
            onClick = onEdit,
        )
        StardustIconButton(
            icon = StardustIcons.Delete,
            contentDescription = "删除 ${category.name}",
            enabled = enabled,
            tint = colors.dangerMuted,
            onClick = onDelete,
        )
    }
}

/**
 * Flat category editor shared by this page and the quick-capture sheet's
 * inline "+ 新建分类". Callers close the dialog from [onSave] before launching
 * persistence so the same form can never submit twice; no third dialog is
 * opened from here (quick-capture overlay depth stays at two).
 */
@Composable
internal fun CategoryEditorDialog(
    initial: CategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorHex: String) -> Unit,
) {
    val colors = StardustTheme.colors
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    val initialHex = remember(initial?.id) {
        initial?.colorHex?.let { CategoryRules.normalizeColorHex(it) }
            ?: CategoryRules.PRESET_COLORS.first()
    }
    var colorHex by remember(initial?.id) { mutableStateOf(initialHex) }
    var customHex by remember(initial?.id) {
        mutableStateOf(if (initialHex in CategoryRules.PRESET_COLORS) "" else initialHex)
    }
    var showCustomHex by remember(initial?.id) {
        mutableStateOf(initialHex !in CategoryRules.PRESET_COLORS)
    }
    var error by remember(initial?.id) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            SheetCard {
                Column {
                    Text(
                        text = if (initial == null) "新建分类" else "编辑分类",
                        style = StardustType.pageTitle,
                        color = colors.textPrimary,
                    )
                    InlineNote(
                        "名称 1–${CategoryRules.MAX_NAME_LENGTH} 字；颜色从 ${CategoryRules.PRESET_COLORS.size} 种低饱和矿物色里选，也可展开自填 #RRGGBB。",
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    SectionLabel("名称")
                    val nameInteraction = remember { MutableInteractionSource() }
                    val nameFocused by nameInteraction.collectIsFocusedAsState()
                    BasicTextField(
                        value = name,
                        onValueChange = { value ->
                            name = value.take(CategoryRules.MAX_NAME_LENGTH + 4)
                            error = null
                        },
                        interactionSource = nameInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceRecessed)
                            .border(
                                width = if (error != null || nameFocused) 1.dp else stardustHairline(),
                                color = when {
                                    error != null -> colors.dangerMuted
                                    nameFocused -> colors.inputFocusBorder
                                    else -> colors.controlOutline
                                },
                                shape = RoundedCornerShape(8.dp),
                            )
                            .padding(10.dp),
                        textStyle = StardustType.body.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.textPrimary),
                        singleLine = true,
                        decorationBox = { inner ->
                            if (name.isEmpty()) {
                                Text(
                                    text = "例如：项目开发",
                                    style = StardustType.body,
                                    color = colors.textMuted,
                                )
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
                        if (error != null) {
                            Text(
                                text = error!!,
                                style = StardustType.numericMeta,
                                color = colors.dangerText,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "${name.length} / ${CategoryRules.MAX_NAME_LENGTH}",
                            style = StardustType.numericMeta,
                            color = colors.textMuted,
                        )
                    }

                    SectionLabel("色值 · ${CategoryRules.PRESET_COLORS.size} 色矿物")
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        // Four columns keep every swatch a full 48dp touch target on a 360dp screen.
                        for (row in CategoryRules.PRESET_COLORS.chunked(4)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                for (hex in row) {
                                    val swatch = colors.displaySwatchColor(
                                        parseCategoryColorHex(hex) ?: StarSpectrum.Uncategorized,
                                    )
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
                                                    error = null
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(swatch),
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
                            .clickable(role = Role.Button) { showCustomHex = !showCustomHex }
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
                        val hexInteraction = remember { MutableInteractionSource() }
                        val hexFocused by hexInteraction.collectIsFocusedAsState()
                        BasicTextField(
                            value = customHex,
                            onValueChange = { value ->
                                customHex = value.take(9).uppercase()
                                CategoryRules.normalizeColorHex(customHex)?.let { colorHex = it }
                                error = null
                            },
                            interactionSource = hexInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceRecessed)
                                .border(
                                    width = if (hexFocused) 1.dp else stardustHairline(),
                                    color = if (hexFocused) colors.inputFocusBorder else colors.controlOutline,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .padding(10.dp),
                            textStyle = StardustType.numericMeta.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.textPrimary),
                            singleLine = true,
                            decorationBox = { inner ->
                                if (customHex.isEmpty()) {
                                    Text(
                                        text = "#A1B2C3",
                                        style = StardustType.numericMeta,
                                        color = colors.textMuted,
                                    )
                                }
                                inner()
                            },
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
                            text = "保存分类",
                            onClick = {
                                val nameError = CategoryRules.nameError(name)
                                if (nameError != null) {
                                    error = nameError
                                    return@ActionButton
                                }
                                val normalized = if (customHex.isNotBlank()) {
                                    CategoryRules.normalizeColorHex(customHex)
                                } else {
                                    CategoryRules.normalizeColorHex(colorHex)
                                }
                                if (normalized == null) {
                                    error = "颜色需为 #RRGGBB"
                                    return@ActionButton
                                }
                                onSave(name.trim(), normalized)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Keeps swatch colouring in one place; kept here so the page stays self-contained. */
internal fun categorySwatchColor(colorHex: String): Color =
    parseCategoryColorHex(colorHex) ?: StarSpectrum.Uncategorized
