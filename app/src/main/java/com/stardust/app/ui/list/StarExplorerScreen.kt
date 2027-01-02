package com.stardust.app.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.ui.components.StardustIcon
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.components.StatusGlyph
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.starmap.SheetCard
import com.stardust.app.ui.starmap.starStatusLabel
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.displaySwatchColor
import com.stardust.app.ui.theme.inputFocusBorder
import com.stardust.app.ui.theme.stardustHairline
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val RowShape = RoundedCornerShape(8.dp)
private val RowDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())

/**
 * L1 list panel: search, category/status filters, timeline/indented
 * constellation tree, random sky survey and the entry to star-track replay.
 */
@Composable
fun StarExplorerScreen(
    stars: List<StarEntity>,
    categories: List<CategoryEntity>,
    onBack: () -> Unit,
    onOpenStar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenTimelapse: () -> Unit = {},
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
) {
    val colors = StardustTheme.colors
    val icons = StardustIcons
    var search by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedStatuses by remember { mutableStateOf(emptySet<StarStatus>()) }
    var hideLanded by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(StarListMode.TIMELINE) }
    var collapsed by remember { mutableStateOf(emptySet<String>()) }
    var spotlightId by remember { mutableStateOf<String?>(null) }

    val categoryFilter: StarCategoryFilter = when (val id = selectedCategoryId) {
        null -> StarCategoryFilter.All
        UNCATEGORIZED_FILTER -> StarCategoryFilter.Uncategorized
        else -> StarCategoryFilter.One(id)
    }
    val query = StarExplorerQuery(
        search = search,
        category = categoryFilter,
        statuses = selectedStatuses,
        hideLanded = hideLanded,
        mode = mode,
    )
    val filteredStars = remember(stars, categories, query) {
        StarExplorerPolicy.filter(stars, categories, query)
    }
    val rows = remember(stars, categories, query, collapsed) {
        when (mode) {
            StarListMode.TIMELINE -> StarExplorerPolicy.timeline(stars, categories, query)
            StarListMode.CONSTELLATION -> StarExplorerPolicy.forest(stars, categories, query, collapsed)
        }
    }
    val activeSpotlight = spotlightId?.let { id -> filteredStars.firstOrNull { it.id == id } }
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val hasActiveFilters = search.isNotBlank() || selectedCategoryId != null ||
        selectedStatuses.isNotEmpty() || hideLanded
    val clearFilters: () -> Unit = {
        search = ""
        selectedCategoryId = null
        selectedStatuses = emptySet()
        hideLanded = false
        spotlightId = null
    }

    BackHandler {
        when {
            activeSpotlight != null -> spotlightId = null
            else -> onBack()
        }
    }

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
                icon = icons.Back,
                contentDescription = "返回星图",
                onClick = onBack,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "星点列表",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            InlineNote("${filteredStars.size} / ${stars.size} 颗")
        }
        HorizontalDivider(color = colors.hairline, thickness = stardustHairline())

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RowShape,
                    textStyle = StardustType.body.copy(color = colors.textPrimary),
                    placeholder = {
                        Text(
                            text = "搜索星点、星座或分类",
                            style = StardustType.body,
                            color = colors.textMuted,
                        )
                    },
                    leadingIcon = {
                        StardustIcon(
                            imageVector = icons.Search,
                            contentDescription = null,
                            tint = colors.textMuted,
                        )
                    },
                    trailingIcon = if (search.isNotEmpty()) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { search = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "清空",
                                    style = StardustType.numericMeta,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceRecessed,
                        unfocusedContainerColor = colors.surfaceRecessed,
                        focusedBorderColor = colors.inputFocusBorder,
                        unfocusedBorderColor = colors.controlOutline,
                        cursorColor = colors.textPrimary,
                    ),
                )
            }

            item(key = "filter-category") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "分类筛选",
                        style = StardustType.constellationLabel,
                        color = colors.textMuted,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChoiceChip(
                            label = "全部",
                            selected = selectedCategoryId == null,
                            onClick = { selectedCategoryId = null },
                        )
                        ChoiceChip(
                            label = "未分类",
                            selected = selectedCategoryId == UNCATEGORIZED_FILTER,
                            dot = colors.displaySwatchColor(colors.starUncategorized),
                            onClick = { selectedCategoryId = UNCATEGORIZED_FILTER },
                        )
                        categories.forEach { category ->
                            ChoiceChip(
                                label = category.name,
                                selected = selectedCategoryId == category.id,
                                dot = colors.displaySwatchColor(
                                    categoryDot(category.colorHex, colors.starUncategorized),
                                ),
                                onClick = {
                                    selectedCategoryId =
                                        if (selectedCategoryId == category.id) null else category.id
                                },
                            )
                        }
                    }
                }
            }

            item(key = "filter-status") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "状态筛选",
                        style = StardustType.constellationLabel,
                        color = colors.textMuted,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        statusConfig.order.forEach { status ->
                            ChoiceChip(
                                label = starStatusLabel(status, statusConfig),
                                selected = status in selectedStatuses,
                                dot = colors.displaySwatchColor(colors.starUncategorized),
                                icon = statusConfig.icon(status),
                                onClick = {
                                    selectedStatuses = if (status in selectedStatuses) {
                                        selectedStatuses - status
                                    } else {
                                        selectedStatuses + status
                                    }
                                },
                            )
                        }
                        ChoiceChip(
                            label = "隐藏已落地",
                            selected = hideLanded,
                            onClick = { hideLanded = !hideLanded },
                        )
                    }
                }
            }

            item(key = "mode-actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(
                            label = "时间倒序",
                            selected = mode == StarListMode.TIMELINE,
                            modifier = Modifier.weight(1f),
                            onClick = { mode = StarListMode.TIMELINE },
                        )
                        ChoiceChip(
                            label = "星座树",
                            selected = mode == StarListMode.CONSTELLATION,
                            modifier = Modifier.weight(1f),
                            onClick = { mode = StarListMode.CONSTELLATION },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(
                            text = "星轨回放",
                            modifier = Modifier.weight(1f),
                            enabled = stars.isNotEmpty(),
                            onClick = onOpenTimelapse,
                        )
                        ActionButton(
                            text = "巡天抽一颗",
                            modifier = Modifier.weight(1f),
                            enabled = filteredStars.isNotEmpty(),
                            onClick = {
                                spotlightId = StarExplorerPolicy.pickRandom(filteredStars)?.id
                            },
                        )
                    }
                }
            }

            activeSpotlight?.let { star ->
                item(key = "spotlight-${star.id}") {
                    SpotlightCard(
                        star = star,
                        category = star.categoryId?.let(categoryById::get),
                        canPickAnother = filteredStars.size > 1,
                        statusConfig = statusConfig,
                        onOpen = { onOpenStar(star.id) },
                        onPickAnother = {
                            spotlightId = StarExplorerPolicy.pickRandom(filteredStars)?.id
                        },
                    )
                }
            } ?: run {
                item(key = "list-label") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (mode == StarListMode.TIMELINE) "时间倒序" else "星座树",
                            style = StardustType.constellationLabel,
                            color = colors.textMuted,
                        )
                        Spacer(Modifier.weight(1f))
                        if (hasActiveFilters) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .widthIn(min = 48.dp)
                                    .clip(RowShape)
                                    .clickable(role = Role.Button, onClick = clearFilters)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "重置筛选",
                                    style = StardustType.numericMeta,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                    }
                }

                if (rows.isEmpty()) {
                    item(key = "empty") {
                        SheetCard {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = if (stars.isEmpty()) "星图还空着" else "没有符合条件的星点",
                                    style = StardustType.pageTitle,
                                    color = colors.textPrimary,
                                )
                                InlineNote(
                                    if (stars.isEmpty()) {
                                        "回到星图，点底栏的「＋」落下第一颗星。"
                                    } else {
                                        "可以放宽关键词、分类或状态筛选。"
                                    },
                                )
                                if (hasActiveFilters) {
                                    ActionButton(
                                        text = "重置筛选",
                                        onClick = clearFilters,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = rows,
                        key = { row -> "${mode.name}-${row.star.id}" },
                    ) { row ->
                        if (mode == StarListMode.TIMELINE) {
                            StarTimelineRow(
                                star = row.star,
                                category = row.star.categoryId?.let(categoryById::get),
                                statusConfig = statusConfig,
                                onClick = { onOpenStar(row.star.id) },
                            )
                        } else {
                            StarForestRow(
                                row = row,
                                category = row.star.categoryId?.let(categoryById::get),
                                statusConfig = statusConfig,
                                onClick = { onOpenStar(row.star.id) },
                                onToggle = {
                                    collapsed = if (row.star.id in collapsed) {
                                        collapsed - row.star.id
                                    } else {
                                        collapsed + row.star.id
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

private const val UNCATEGORIZED_FILTER = "__uncategorized__"

@Composable
private fun SpotlightCard(
    star: StarEntity,
    category: CategoryEntity?,
    canPickAnother: Boolean,
    statusConfig: StarStatusConfig,
    onOpen: () -> Unit,
    onPickAnother: () -> Unit,
) {
    val colors = StardustTheme.colors
    val statusTint = colors.displaySwatchColor(
        categoryDot(category?.colorHex, colors.starUncategorized),
    )
    SheetCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusTint),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "巡天 · 随机星光",
                    style = StardustType.constellationLabel,
                    color = colors.textMuted,
                )
            }
            Text(
                text = rowTitle(star),
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusGlyph(
                    icon = statusConfig.displayIconForStar(star.id, star.status),
                    color = statusTint,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(6.dp))
                InlineNote(metaLine(star, category, statusConfig))
            }
            if (star.content.isNotBlank() && star.content.trim() != rowTitle(star)) {
                Text(
                    text = star.content.trim(),
                    style = StardustType.body,
                    color = colors.textSecondary,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            InlineNote("点返回退出巡天；不选父星之外，不会改动任何星点。")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    text = "查看星图",
                    modifier = Modifier.weight(1f),
                    onClick = onOpen,
                )
                ActionButton(
                    text = "再抽一颗",
                    modifier = Modifier.weight(1f),
                    enabled = canPickAnother,
                    onClick = onPickAnother,
                )
            }
        }
    }
}

@Composable
private fun StarTimelineRow(
    star: StarEntity,
    category: CategoryEntity?,
    statusConfig: StarStatusConfig,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val statusTint = colors.displaySwatchColor(
        categoryDot(category?.colorHex, colors.starUncategorized),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RowShape)
            .background(colors.surfaceSheet)
            .border(stardustHairline(), colors.hairline, RowShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(statusTint),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = rowTitle(star),
                style = StardustType.body,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusGlyph(
                    icon = statusConfig.displayIconForStar(star.id, star.status),
                    color = statusTint,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = starStatusLabel(star.status, statusConfig),
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                )
                Text(
                    text = " · ",
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                )
                Text(
                    text = category?.name ?: "未分类",
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatDate(star.lastInteractedAt),
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                )
            }
        }
    }
}

@Composable
private fun StarForestRow(
    row: StarExplorerRow,
    category: CategoryEntity?,
    statusConfig: StarStatusConfig,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = StardustTheme.colors
    val statusTint = colors.displaySwatchColor(
        categoryDot(category?.colorHex, colors.starUncategorized),
    )
    val indent = (row.depth.coerceAtMost(7) * 14).dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = indent)
            .clip(RowShape)
            .background(colors.surfaceSheet)
            .border(stardustHairline(), colors.hairline, RowShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.hasChildren) {
            Box(
                modifier = Modifier
                    .widthIn(min = 56.dp)
                    .heightIn(min = 48.dp)
                    .clip(RowShape)
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (row.collapsed) "展开" else "折叠",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                )
            }
        } else {
            Spacer(Modifier.width(56.dp))
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(statusTint),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = rowTitle(row.star),
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusGlyph(
                    icon = statusConfig.displayIconForStar(row.star.id, row.star.status),
                    color = statusTint,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = metaLine(row.star, category, statusConfig),
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun rowTitle(star: StarEntity): String =
    star.content.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "未命名星点"

private fun metaLine(
    star: StarEntity,
    category: CategoryEntity?,
    statusConfig: StarStatusConfig,
): String =
    "${starStatusLabel(star.status, statusConfig)} · ${category?.name ?: "未分类"} · ${formatDate(star.lastInteractedAt)}"

private fun formatDate(millis: Long): String = RowDateFormatter.format(Instant.ofEpochMilli(millis))

private fun categoryDot(colorHex: String?, fallback: Color): Color {
    val hex = colorHex?.trim()?.takeIf { it.isNotEmpty() } ?: return fallback
    val normalized = if (hex.startsWith('#')) hex else "#$hex"
    return runCatching { Color(normalized.toColorInt()) }
        .getOrElse { fallback }
}
