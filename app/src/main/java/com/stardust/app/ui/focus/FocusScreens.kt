package com.stardust.app.ui.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.focus.ActiveFocus
import com.stardust.app.focus.FocusAntiBurnIn
import com.stardust.app.focus.FocusClockFormat
import com.stardust.app.focus.FocusDraft
import com.stardust.app.focus.FocusDurations
import com.stardust.app.focus.FocusShift
import com.stardust.app.focus.FocusSummary
import com.stardust.app.ui.components.stardustSkyBackground
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.starmap.SectionLabel
import com.stardust.app.ui.starmap.StarMapCanvas
import com.stardust.app.ui.starmap.StarMapViewportPolicy
import com.stardust.app.ui.starmap.StarRenderSnapshot
import com.stardust.app.ui.starmap.parseCategoryColorHex
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.delay

/**
 * S5 setup sheet. Pure flat surface, no blur: it stays inside the Compose tree
 * so the same content scales cleanly in the emulator and the 360dp device.
 */
@Composable
internal fun FocusSetupSheet(
    draft: FocusDraft,
    categories: List<CategoryEntity>,
    onMinutesChanged: (Int) -> Unit,
    onCategoryChanged: (String?) -> Unit,
    onNightVisionToggled: () -> Unit,
    onDismiss: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(colors.surfaceSheet)
                .border(
                    width = stardustHairline(),
                    color = colors.hairlineStrong,
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                )
                .clickable(
                    interactionSource = sheetInteraction,
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "进入专注",
                        style = StardustType.pageTitle,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "静默飞行、屏蔽打扰，让星星替你计时",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                ActionButton(text = "关闭", onClick = onDismiss)
            }
            SectionLabel("专注时长")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FocusDurations.presets.forEach { minutes ->
                        ChoiceChip(
                            label = "${minutes} 分钟",
                            selected = draft.plannedMinutes == minutes,
                            onClick = { onMinutesChanged(minutes) },
                        )
                    }
                }
                categories.forEach { category ->
                    FocusToggleRow(
                        label = category.name,
                        selected = draft.categoryId == category.id,
                        dot = parseCategoryColorHex(category.colorHex),
                        onClick = {
                            onCategoryChanged(
                                if (draft.categoryId == category.id) null else category.id,
                            )
                        },
                    )
                }
                FocusToggleRow(
                    label = "暗红夜视",
                    selected = draft.nightVision,
                    onClick = onNightVisionToggled,
                    selectedBadge = true,
                )
                InlineNote(
                    text = "夜视只将星点光谱压低到暗红，界面保持曜石炭黑。",
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            FocusPrimaryButton(
                text = "准备专注环境",
                modifier = Modifier.fillMaxWidth(),
                onClick = onNext,
            )
        }
    }
}

@Composable
internal fun FocusPreflightScreen(
    plannedMinutes: Int,
    categoryName: String?,
    airplaneModeOn: Boolean,
    dndAccessGranted: Boolean,
    nightVision: Boolean,
    onBack: () -> Unit,
    onOpenAirplaneSettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    shift: FocusShift = FocusShift(0f, 0f),
) {
    val colors = StardustTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
            .graphicsLayer {
                translationX = shift.xDp * density
                translationY = shift.yDp * density
            }
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionButton(text = "返回", onClick = onBack)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                Text(
                    text = "专注准备",
                    style = StardustType.pageTitle,
                    color = colors.textPrimary,
                )
                Text(
                    text = "$plannedMinutes 分钟 · ${categoryName ?: "未分类"}",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            InlineNote(
                text = "先让环境安静下来。飞行模式开启并返回后，才能开始锁机专注。",
                modifier = Modifier.padding(bottom = 12.dp),
            )
            PreflightSection(
                title = "飞行模式",
                status = if (airplaneModeOn) "已开启" else "未开启",
                statusDanger = !airplaneModeOn,
                description = if (airplaneModeOn) {
                    "蜂窝网络已关闭，专注时不会弹出通话或消息。"
                } else {
                    "请前往系统飞行模式设置开启，再返回本页继续。"
                },
                actionLabel = if (airplaneModeOn) "管理飞行模式" else "前往系统设置开启",
                onAction = onOpenAirplaneSettings,
            )
            PreflightSection(
                title = "勿扰访问权限",
                status = if (dndAccessGranted) "已授权" else "未授权",
                statusDanger = !dndAccessGranted,
                description = if (dndAccessGranted) {
                    "开始时记录当前勿扰状态，结束时只恢复由星记改动的部分。"
                } else {
                    "未授权也能专注；开启权限后，星记会在专注期间接管勿扰。"
                },
                actionLabel = if (dndAccessGranted) "管理勿扰权限" else "去授权",
                onAction = onOpenDndSettings,
            )
            if (nightVision) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NightVisionBadge("暗红夜视")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "已启用 · 开始后仅星点转入暗红光谱",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (!airplaneModeOn) {
            Text(
                text = "请先开启飞行模式并返回，开始按钮会在环境就绪后亮起。",
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        FocusPrimaryButton(
            text = "开始专注",
            enabled = airplaneModeOn,
            modifier = Modifier.fillMaxWidth(),
            onClick = onStart,
        )
    }
}

@Composable
private fun PreflightSection(
    title: String,
    status: String,
    statusDanger: Boolean,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = StardustTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(shape)
            .background(colors.surfaceSheet)
            .border(stardustHairline(), colors.hairlineStrong, shape)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = status,
                style = StardustType.numericMeta,
                color = if (statusDanger) colors.dangerText else colors.textSecondary,
            )
        }
        Text(
            text = description,
            style = StardustType.bodyCompact,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
        )
        FocusSecondaryAction(text = actionLabel, onClick = onAction)
    }
}

/** Quiet secondary action: soft fill only, no frame, still a full 48dp target. */
@Composable
private fun FocusSecondaryAction(
    text: String,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceElevated)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = colors.textPrimary,
        )
    }
}

@Composable
internal fun FocusActiveScreen(
    active: ActiveFocus,
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    motionTimeNanos: Long,
    motionEnabled: Boolean,
    dimmed: Boolean,
    nowElapsedMillis: Long,
    onToggleNightVision: () -> Unit,
    onRequestEscape: () -> Unit,
    modifier: Modifier = Modifier,
    shift: FocusShift = FocusShift(0f, 0f),
) {
    val colors = StardustTheme.colors
    val density = LocalDensity.current
    val remaining = active.remainingMillis(nowElapsedMillis)
    val clock = remember(remaining) { FocusClockFormat.format(remaining, showSeconds = true) }
    var activeSize by remember { mutableStateOf(IntSize.Zero) }
    val densityPx = density.density
    val activeRect = remember(activeSize, densityPx) {
        Rect(
            left = 56f * densityPx,
            top = 132f * densityPx,
            right = (activeSize.width - 56f * densityPx).coerceAtLeast(120f * densityPx),
            bottom = (activeSize.height - 166f * densityPx).coerceAtLeast(240f * densityPx),
        )
    }
    val activeViewport = remember(snapshot, activeRect, densityPx) {
        val bounds = StarMapViewportPolicy.contentBounds(snapshot.nodes, densityPx)
        StarMapViewportPolicy.defaultViewport(bounds, activeRect)
    }
    val motionState = rememberUpdatedState(motionTimeNanos)
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { activeSize = it }
            .stardustSkyBackground(colors)
            .pointerInput(active.sessionId) {
                detectTapGestures(onTap = { onRequestEscape() })
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = shift.xDp * density.density
                    translationY = shift.yDp * density.density
                },
        ) {
            StarMapCanvas(
                snapshot = snapshot,
                categories = categories,
                viewport = activeViewport,
                canvasSize = activeSize,
                motionTimeNanos = motionState,
                motionEnabled = motionEnabled,
                nightVisionStars = active.nightVision,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "专注中",
                    style = StardustType.constellationLabel,
                    color = colors.textSecondary,
                )
                if (active.nightVision) {
                    Spacer(modifier = Modifier.width(8.dp))
                    NightVisionBadge("暗红夜视")
                }
                if (dimmed) {
                    Text(
                        text = " · 屏幕已调暗",
                        style = StardustType.constellationLabel,
                        color = colors.textSecondary,
                    )
                }
            }
            Text(
                text = clock,
                style = StardustType.focusClock,
                color = colors.textPrimary,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .semantics { contentDescription = "剩余专注时间，点按屏幕可结束专注" },
            )
            Text(
                text = "轻触屏幕可提前结束",
                style = StardustType.numericMeta,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "本次已落星 ${active.starsCreatedCount}",
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                    modifier = Modifier.weight(1f),
                )
                ActionButton(
                    text = if (active.nightVision) "关闭夜视" else "开启夜视",
                    onClick = onToggleNightVision,
                )
            }
        }
    }
}

@Composable
internal fun FocusMeteorScreen(
    active: ActiveFocus,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
) {
    val colors = StardustTheme.colors
    val progress = remember(active.sessionId, motionEnabled) { Animatable(0f) }
    LaunchedEffect(active.sessionId, motionEnabled) {
        if (motionEnabled) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = LinearEasing),
            )
        } else {
            progress.snapTo(1f)
        }
        delay(120)
        onFinished()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics { contentDescription = "一颗流星划过星图" },
        ) {
            val p = progress.value
            val startX = size.width * 0.08f
            val startY = size.height * 0.12f
            val endX = size.width * 0.92f
            val endY = size.height * 0.86f
            val x = startX + (endX - startX) * p
            val y = startY + (endY - startY) * p
            val tailX = startX + (endX - startX) * (p - 0.25f).coerceAtLeast(0f)
            val tailY = startY + (endY - startY) * (p - 0.25f).coerceAtLeast(0f)
            drawLine(
                color = colors.accentPrimary.copy(alpha = 0.55f * (1f - p * 0.4f)),
                start = Offset(tailX, tailY),
                end = Offset(x, y),
                strokeWidth = 2.dp.toPx(),
            )
            drawCircle(
                color = colors.accentPrimary.copy(alpha = 1f - p * 0.35f),
                radius = 5.dp.toPx(),
                center = Offset(x, y),
            )
            drawCircle(
                color = colors.accentPrimary.copy(alpha = 0.25f * (1f - p)),
                radius = 14.dp.toPx(),
                center = Offset(x, y),
            )
        }
        Text(
            text = "流星已落下",
            style = StardustType.pageTitle,
            color = colors.textPrimary,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 60.dp),
        )
    }
}

@Composable
internal fun FocusEndingScreen(modifier: Modifier = Modifier) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "正在收束专注…",
            style = StardustType.body,
            color = colors.textSecondary,
        )
    }
}

@Composable
internal fun FocusSummaryScreen(
    summary: FocusSummary,
    onDismiss: () -> Unit,
    onOpenDndSettings: () -> Unit,
    modifier: Modifier = Modifier,
    shift: FocusShift = FocusShift(0f, 0f),
) {
    val colors = StardustTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
            .graphicsLayer {
                translationX = shift.xDp * density
                translationY = shift.yDp * density
            }
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "本次专注",
                style = StardustType.constellationLabel,
                color = colors.textMuted,
            )
            Text(
                text = summaryTitle(summary),
                style = StardustType.pageTitle,
                color = colors.textPrimary,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = summarySubtitle(summary),
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
            )
            SummaryMetricRow(label = "计划时长", value = "${summary.plannedMinutes} 分钟")
            SummaryMetricRow(label = "实际沉浸", value = "${summary.actualMinutes} 分钟")
            SummaryMetricRow(label = "本次落星", value = "${summary.starsCreatedCount} 颗")
            if (!summary.recordSaved) {
                val dndMessage = if (summary.dndRestorePending) {
                    "勿扰尚未恢复，见下方提示。"
                } else {
                    "勿扰已恢复。"
                }
                InlineNote(
                    text = "本次专注记录未能保存到本地；锁机已解除，$dndMessage",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (summary.airplaneModeStillOn) {
                InlineNote(
                    text = "飞行模式仍处于开启状态，网络需要时请手动关闭。",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (summary.dndRestorePending) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceSheet)
                        .border(stardustHairline(), colors.dangerMuted, RoundedCornerShape(8.dp))
                        .padding(14.dp),
                ) {
                    Text(
                        text = "勿扰状态尚未恢复",
                        style = StardustType.bodyCompact,
                        color = colors.dangerText,
                    )
                    Text(
                        text = "星记会保留原始快照；请在勿扰访问设置中重新授权后返回，或按下方提示处理。",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                    )
                    ActionButton(
                        text = "前往勿扰访问设置",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenDndSettings,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        FocusPrimaryButton(
            text = "返回星图",
            modifier = Modifier.fillMaxWidth(),
            onClick = onDismiss,
        )
    }
}

private fun summaryTitle(summary: FocusSummary): String =
    if (summary.completed) "专注完成" else "专注已提前结束"

private fun summarySubtitle(summary: FocusSummary): String =
    if (summary.completed) {
        "本次专注已完成，锁机任务已解除；勿扰按原始快照恢复。"
    } else {
        "已提前结束本次专注，锁机任务已解除；勿扰按原始快照恢复。"
    }

@Composable
private fun SummaryMetricRow(label: String, value: String) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = StardustType.bodyCompact,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = StardustType.pageTitle,
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun FocusToggleRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    dot: Color? = null,
    selectedBadge: Boolean = false,
) {
    val colors = StardustTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) colors.surfaceElevated else Color.Transparent)
            .border(
                width = stardustHairline(),
                color = if (selected) colors.hairlineStrong else colors.hairline,
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = StardustType.bodyCompact,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (selected && selectedBadge) {
            NightVisionBadge("已选")
        } else {
            Text(
                text = if (selected) "已选" else "选择",
                style = StardustType.numericMeta,
                color = if (selected) colors.textPrimary else colors.textMuted,
            )
        }
    }
}

/** Compact night-vision state badge: the only filled use of nvAccentPrimary. */
@Composable
private fun NightVisionBadge(text: String) {
    Text(
        text = text,
        style = StardustType.numericMeta,
        color = NightVisionPalette.onAccent,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(NightVisionPalette.accentPrimary)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Filled primary action for Focus flows; destructive actions stay outlined. */
@Composable
internal fun FocusPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (enabled) colors.accentPrimary else colors.surfaceElevated)
            .border(
                width = stardustHairline(),
                color = if (enabled) colors.accentPrimary else colors.hairline,
                shape = shape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = if (enabled) colors.onAccent else colors.textMuted,
        )
    }
}
