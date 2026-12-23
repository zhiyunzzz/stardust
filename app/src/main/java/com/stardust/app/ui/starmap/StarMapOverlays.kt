package com.stardust.app.ui.starmap

import androidx.activity.compose.BackHandler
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
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.CycleDetectedException
import com.stardust.app.data.StarNotFoundException
import com.stardust.app.data.VersionConflictException
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.repository.StarDeleteMode
import com.stardust.app.data.repository.StarRepository
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.launch

internal fun starStatusLabel(status: StarStatus): String = when (status) {
    StarStatus.RAW -> "原星"
    StarStatus.INCUBATING -> "孵化"
    StarStatus.LANDED -> "已落地"
}

@Composable
internal fun SheetCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(12.dp))
            .padding(18.dp),
    ) {
        content()
    }
}

@Composable
internal fun ActionButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val ink = if (danger) colors.dangerMuted else colors.textPrimary
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = stardustHairline(),
                color = if (danger) colors.dangerMuted.copy(alpha = 0.72f) else colors.hairlineStrong,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = if (enabled) ink else colors.textMuted,
        )
    }
}

@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dot: Color? = null,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.surfaceElevated else Color.Transparent)
            .border(
                width = stardustHairline(),
                color = if (selected) colors.hairlineStrong else colors.hairline,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = StardustType.bodyCompact,
            color = if (selected) colors.textPrimary else colors.textSecondary,
        )
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = StardustType.constellationLabel,
        color = StardustTheme.colors.textMuted,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
    )
}

@Composable
internal fun InlineNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = StardustType.numericMeta,
        color = StardustTheme.colors.textMuted,
        modifier = modifier,
    )
}

/**
 * S2b detail drawer. Pure flat presentation: no blur, no emoji, no glow.
 * Every edit goes through the Room repository so timestamps / version follow
 * the GATE1_PLAN transaction rules (including the pure-reignite exception).
 */
@Composable
internal fun StarDetailDialog(
    star: StarEntity,
    node: StarRenderNode,
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    starRepository: StarRepository,
    clock: AppClock,
    onDismiss: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenNaming: () -> Unit,
    onRequestDelete: () -> Unit,
    onRestoreAuto: () -> Unit,
    onReignited: () -> Unit = {},
) {
    val colors = StardustTheme.colors
    val scope = rememberCoroutineScope()
    var draftContent by remember(star.id) { mutableStateOf(star.content) }
    var message by remember(star.id) { mutableStateOf<String?>(null) }
    var pickerOpen by remember(star.id) { mutableStateOf(false) }
    var parentError by remember(star.id) { mutableStateOf<String?>(null) }
    val descendantIds = remember(snapshot, star.id) {
        snapshot.outlineRowsFor(star.id).map { it.id }.toSet()
    }
    val parentLabel = star.parentId?.let { snapshot.byId[it]?.shortTitle?.ifEmpty { "未命名" } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceElevated)
                .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "星点详情", style = StardustType.pageTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                ActionButton(text = "关闭", onClick = onDismiss)
            }
            InlineNote(
                "Lv.${node.sizeLevel} · ${node.descendantCount} 个后代 · 深度 ${node.depth} · ${starStatusLabel(node.status)}",
                modifier = Modifier.padding(top = 4.dp),
            )

            SectionLabel("正文")
            BasicTextField(
                value = draftContent,
                onValueChange = { draftContent = it },
                textStyle = StardustType.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 88.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.backgroundTop.copy(alpha = 0.55f))
                    .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                decorationBox = { inner ->
                    if (draftContent.isEmpty()) {
                        Text("写点什么…", style = StardustType.body, color = colors.textMuted)
                    }
                    inner()
                },
            )
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionButton(
                    text = "保存正文",
                    enabled = draftContent != star.content && draftContent.isNotBlank(),
                    onClick = {
                        scope.launch {
                            starRepository.updateContent(star.id, draftContent, clock.nowMillis())
                            message = "已保存正文"
                        }
                    },
                )
                if (node.isDimmed) {
                    ActionButton(
                        text = "复燃",
                        onClick = {
                            scope.launch {
                                starRepository.reignite(star.id, clock.nowMillis())
                                message = "已复燃：仅更新最后互动时间"
                                onReignited()
                            }
                        },
                    )
                }
                if (message != null) InlineNote(message!!)
            }

            SectionLabel("分类 · 可清空")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(
                    label = "未分类",
                    selected = star.categoryId == null,
                    onClick = {
                        scope.launch {
                            starRepository.setCategory(star.id, null, clock.nowMillis())
                        }
                    },
                )
                for (category in categories) {
                    ChoiceChip(
                        label = category.name,
                        selected = star.categoryId == category.id,
                        dot = parseCategoryColorHex(category.colorHex),
                        onClick = {
                            scope.launch {
                                starRepository.setCategory(star.id, category.id, clock.nowMillis())
                            }
                        },
                    )
                }
            }

            SectionLabel("状态")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (status in StarStatus.entries) {
                    ChoiceChip(
                        label = starStatusLabel(status),
                        selected = star.status == status,
                        onClick = {
                            scope.launch {
                                starRepository.setStatus(star.id, status, clock.nowMillis())
                                if (status != StarStatus.LANDED) message = "已回退状态并清空落地时间"
                            }
                        },
                    )
                }
            }

            SectionLabel("星座与大纲")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (node.descendantCount >= 3) {
                    ActionButton(text = if (star.constellationName.isNullOrBlank()) "命名星座" else "编辑星座名", onClick = onOpenNaming)
                } else {
                    InlineNote("后代 ≥ 3 后可命名星座")
                }
                if (node.descendantCount >= 1) {
                    ActionButton(text = "展开大纲", onClick = onOpenOutline)
                }
            }
            if (!star.constellationName.isNullOrBlank()) {
                Text(
                    text = star.constellationName,
                    style = StardustType.constellationLabel,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            SectionLabel("父星")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InlineNote(parentLabel?.let { "当前：$it" } ?: "当前：根星")
                ActionButton(text = "更改父星…", onClick = { parentError = null; pickerOpen = true })
                if (star.parentId != null) {
                    ActionButton(
                        text = "设为根星",
                        onClick = {
                            scope.launch {
                                val error = moveParent(starRepository, star.id, null, clock.nowMillis())
                                parentError = error
                            }
                        },
                    )
                }
                if (star.isManualPos) {
                    ActionButton(text = "恢复自动摆位", onClick = onRestoreAuto)
                }
            }
            if (parentError != null) {
                Text(
                    text = parentError!!,
                    style = StardustType.numericMeta,
                    color = colors.dangerMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionButton(text = "删除这颗星…", danger = true, onClick = onRequestDelete)
                Spacer(Modifier.weight(1f))
                InlineNote("删除后 4 秒内可撤销")
            }
        }
    }

    if (pickerOpen) {
        StarParentPickerDialog(
            star = star,
            snapshot = snapshot,
            descendantIds = descendantIds,
            onDismiss = { pickerOpen = false },
            onPick = { newParentId ->
                scope.launch {
                    val error = moveParent(starRepository, star.id, newParentId, clock.nowMillis())
                    parentError = error
                    if (error == null) {
                        pickerOpen = false
                        message = "已更改父星"
                    }
                }
            },
        )
    }
}

private suspend fun moveParent(
    repository: StarRepository,
    starId: String,
    newParentId: String?,
    nowMillis: Long,
): String? = try {
    repository.moveStar(starId, newParentId, nowMillis, expectedVersion = null)
    null
} catch (error: CycleDetectedException) {
    "不能移动到自己的后代之下"
} catch (error: VersionConflictException) {
    "版本冲突，请重试"
} catch (error: StarNotFoundException) {
    "目标星已不存在"
}

@Composable
private fun StarParentPickerDialog(
    star: StarEntity,
    snapshot: StarRenderSnapshot,
    descendantIds: Set<String>,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val colors = StardustTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        SheetCard {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text("更改父星", style = StardustType.pageTitle, color = colors.textPrimary)
                InlineNote("不能选择自己或自己的后代；可升格为根星。", modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(8.dp))
                ActionButton(
                    text = "升格为根星（无父星）",
                    enabled = star.parentId != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onPick(null) },
                )
                for (candidate in snapshot.nodes) {
                    if (candidate.id in descendantIds) continue
                    if (candidate.id == star.parentId) continue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { onPick(candidate.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.tickMuted),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = candidate.shortTitle.ifEmpty { "未命名" },
                            style = StardustType.body,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        InlineNote("${candidate.descendantCount} 后代")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ActionButton(text = "取消", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
internal fun StarNamingDialog(
    star: StarEntity,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    val colors = StardustTheme.colors
    var draft by remember(star.id) { mutableStateOf(star.constellationName.orEmpty()) }
    Dialog(onDismissRequest = onDismiss) {
        SheetCard {
            Column {
                Text("命名星座", style = StardustType.pageTitle, color = colors.textPrimary)
                InlineNote("留空并保存可清除星座名。", modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(10.dp))
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = StardustType.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.backgroundTop.copy(alpha = 0.55f))
                        .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    ActionButton(text = "取消", onClick = onDismiss)
                    ActionButton(text = "保存", onClick = { onSave(draft.trim().ifEmpty { null }) })
                }
            }
        }
    }
}

@Composable
internal fun StarDeleteDialog(
    star: StarEntity,
    directChildCount: Int,
    totalDescendants: Int,
    onDismiss: () -> Unit,
    onChoose: (StarDeleteMode) -> Unit,
) {
    val colors = StardustTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        SheetCard {
            Column {
                Text(
                    text = if (directChildCount == 0) "删除这颗星？" else "如何删除这颗星？",
                    style = StardustType.pageTitle,
                    color = colors.textPrimary,
                )
                if (directChildCount == 0) {
                    InlineNote("删除后 4 秒内可撤销。", modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        ActionButton(text = "取消", onClick = onDismiss)
                        ActionButton(
                            text = "删除",
                            danger = true,
                            onClick = { onChoose(StarDeleteMode.REPARENT_CHILDREN) },
                        )
                    }
                } else {
                    InlineNote(
                        "它还有 $directChildCount 颗直接子星（共 $totalDescendants 颗后代）。请选择处理方式；删除后 4 秒内可撤销。",
                        modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                    )
                    ActionButton(
                        text = "上挂子星并删除",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onChoose(StarDeleteMode.REPARENT_CHILDREN) },
                    )
                    InlineNote("直接子星改挂到它的父星，其余星保留。", modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                    ActionButton(
                        text = "删除整棵子树",
                        modifier = Modifier.fillMaxWidth(),
                        danger = true,
                        onClick = { onChoose(StarDeleteMode.CASCADE_SUBTREE) },
                    )
                    InlineNote("连同 $totalDescendants 颗后代一起删除。", modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                    ActionButton(text = "取消", modifier = Modifier.fillMaxWidth(), onClick = onDismiss)
                }
            }
        }
    }
}

/** Full-screen iterative outline subpage (no blur, no nested sheets). */
@Composable
internal fun StarOutlineScreen(
    snapshot: StarRenderSnapshot,
    rootId: String,
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val colors = StardustTheme.colors
    val rows = remember(snapshot, rootId) { snapshot.outlineRowsFor(rootId) }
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
                contentDescription = "返回星图",
                onClick = onBack,
                tint = colors.textPrimary,
            )
            Spacer(Modifier.width(4.dp))
            Text("星图大纲", style = StardustType.pageTitle, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            InlineNote("${rows.size} 颗 · 子树")
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        ) {
            if (rows.isEmpty()) {
                InlineNote("这颗星没有可展开的后代。", modifier = Modifier.padding(20.dp))
            }
            for (row in rows) {
                val node = snapshot.byId[row.id]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onSelect(row.id) }
                        .padding(start = (20 + row.depth.coerceAtMost(12) * 12).dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(if (row.depth == 0) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(if (row.depth == 0) colors.textSecondary else colors.tickMuted),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = row.shortTitle,
                        style = if (row.depth == 0) StardustType.body else StardustType.bodyCompact,
                        color = if (row.depth == 0) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    if (node != null) {
                        InlineNote("${starStatusLabel(node.status)}${if (row.hasChildren) " · ${node.descendantCount} 后代" else ""}")
                    }
                }
            }
        }
    }
}

@Composable
internal fun StarUndoBar(
    label: String,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(12.dp))
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = StardustType.bodyCompact, color = colors.textPrimary)
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onUndo)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "撤销", style = StardustType.bodyCompact, color = colors.textPrimary)
        }
    }
}
