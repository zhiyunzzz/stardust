package com.stardust.app.ui.focus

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.ui.list.StarExplorerPolicy
import com.stardust.app.ui.list.StarExplorerQuery
import com.stardust.app.ui.list.StarListMode
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.inputFocusBorder
import com.stardust.app.ui.theme.stardustHairline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Strictly read-only inspiration drawer mounted inside the active focus stage.
 * Lists stars in reverse chronological order with keyword filtering without
 * interrupting the focus timer, OLED shift or lock-task session.
 * Zero blur, zero glow, zero emoji, tabular numerals throughout.
 */
@Composable
internal fun FocusInspirationDrawer(
    stars: List<StarEntity>,
    categories: List<CategoryEntity>,
    statusConfig: StarStatusConfig,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    var keyword by remember { mutableStateOf("") }
    val rows = remember(stars, categories, keyword) {
        StarExplorerPolicy.timeline(
            stars = stars,
            categories = categories,
            query = StarExplorerQuery(
                search = keyword,
                mode = StarListMode.TIMELINE,
            ),
        )
    }
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.ROOT) }
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(colors.scrim)
                .clickable(
                    interactionSource = scrimInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onDismiss,
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceSheet)
                .border(
                    width = stardustHairline(),
                    color = colors.hairlineStrong,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                )
                .clickable(
                    interactionSource = sheetInteraction,
                    indication = null,
                    onClick = {},
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(WindowInsets.ime),
                )
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "只读灵感",
                    style = StardustType.pageTitle,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "${rows.size} 条",
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                )
                Spacer(Modifier.weight(1f))
                ActionButton(text = "收起", onClick = onDismiss)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val searchInteraction = remember { MutableInteractionSource() }
                val searchFocused by searchInteraction.collectIsFocusedAsState()
                BasicTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    interactionSource = searchInteraction,
                    singleLine = true,
                    textStyle = StardustType.bodyCompact.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceRecessed)
                        .border(
                            width = if (searchFocused) 1.dp else stardustHairline(),
                            color = if (searchFocused) colors.inputFocusBorder else colors.controlOutline,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    decorationBox = { inner ->
                        if (keyword.isEmpty()) {
                            Text(
                                text = "关键词筛选（时间倒序）",
                                style = StardustType.bodyCompact,
                                color = colors.textMuted,
                            )
                        }
                        inner()
                    },
                )
                if (keyword.isNotEmpty()) {
                    ActionButton(text = "清空", onClick = { keyword = "" })
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
            if (rows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InlineNote(if (keyword.isBlank()) "暂无灵感" else "无匹配结果")
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    items(rows, key = { it.star.id }) { row ->
                        val star = row.star
                        val timeText = remember(star.lastInteractedAt) {
                            dateFormat.format(Date(star.lastInteractedAt))
                        }
                        val statusText = statusConfig.displayNameForStar(star.id, star.status)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = timeText,
                                    style = StardustType.numericMeta,
                                    color = colors.textMuted,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = statusText,
                                    style = StardustType.numericMeta,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Text(
                                text = star.content.trim().ifEmpty { "空白星点" },
                                style = StardustType.bodyCompact,
                                color = colors.textPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
                    }
                }
            }
        }
    }
}
