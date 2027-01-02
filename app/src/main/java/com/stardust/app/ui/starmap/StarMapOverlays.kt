package com.stardust.app.ui.starmap

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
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
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.data.repository.StarDeleteMode
import com.stardust.app.data.repository.StarRepository
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.components.StatusGlyph
import com.stardust.app.core.status.StarStatusIcon
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.StardustPrimaryCSpec
import com.stardust.app.ui.theme.blendSrgb
import com.stardust.app.ui.theme.controlDisabledInk
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.displaySwatchColor
import com.stardust.app.ui.theme.formCPressAnimationSpec
import com.stardust.app.ui.theme.inputFocusBorder
import com.stardust.app.ui.theme.pressFill
import com.stardust.app.ui.theme.pressOutline
import com.stardust.app.ui.theme.primaryCDisabledBorder
import com.stardust.app.ui.theme.primaryCDisabledFill
import com.stardust.app.ui.theme.primaryCDisabledInk
import com.stardust.app.ui.theme.primaryCEnabledBorder
import com.stardust.app.ui.theme.primaryCEnabledFill
import com.stardust.app.ui.theme.primaryCEnabledInk
import com.stardust.app.ui.theme.primaryCPressedBorder
import com.stardust.app.ui.theme.primaryCPressedFill
import com.stardust.app.ui.theme.primaryCPressedInk
import com.stardust.app.ui.theme.selectionFill
import com.stardust.app.ui.theme.selectionOutline
import com.stardust.app.ui.theme.stardustHairline
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import kotlinx.coroutines.launch

internal fun starStatusLabel(
    status: StarStatus,
    config: StarStatusConfig = StarStatusConfig.DEFAULT,
): String = config.name(status)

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
    primary: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    pressInvert: Boolean = true,
    motionEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val ink = if (danger) colors.dangerText else colors.textPrimary
    val shape = RoundedCornerShape(6.dp)
    val pressSource = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by pressSource.collectIsPressedAsState()
    val invertTarget = if (pressInvert && enabled && pressed) 1f else 0f
    val invert by animateFloatAsState(
        targetValue = invertTarget,
        animationSpec = formCPressAnimationSpec(motionEnabled, invertTarget > 0f),
        label = "actionButtonPress",
    )
    val restingFill = Color.Transparent
    val restingBorder = if (danger) colors.dangerMuted else colors.controlOutline
    // 非主提交控件按压只抬到中性按压底，不再反色到 accent.primary。
    // 危险按钮维持 agy 规范：无填充 + 1dp dangerMuted 描边 + dangerText 文字。
    val pressedFill = if (danger) Color.Transparent else colors.pressFill
    val pressedBorder = if (danger) colors.dangerMuted else colors.pressOutline
    val fill = when {
        danger -> Color.Transparent
        primary && !enabled -> colors.primaryCDisabledFill
        primary -> blendSrgb(colors.primaryCEnabledFill, colors.primaryCPressedFill, invert)
        else -> blendSrgb(restingFill, pressedFill, invert)
    }
    val border = when {
        danger -> colors.dangerMuted
        primary && !enabled -> colors.primaryCDisabledBorder
        primary -> blendSrgb(colors.primaryCEnabledBorder, colors.primaryCPressedBorder, invert)
        else -> blendSrgb(restingBorder, pressedBorder, invert)
    }
    val borderWidth = 1.dp
    val labelColor = when {
        primary && !enabled -> colors.primaryCDisabledInk
        primary -> blendSrgb(colors.primaryCEnabledInk, colors.primaryCPressedInk, invert)
        !enabled -> colors.controlDisabledInk
        danger -> colors.dangerText
        else -> blendSrgb(ink, colors.textPrimary, invert)
    }
    val interactionModifier = Modifier.clickable(
        interactionSource = pressSource,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClick = onClick,
    )
    Box(
        modifier = modifier
            .heightIn(min = StardustPrimaryCSpec.TOUCH_TARGET_DP.dp)
            .then(interactionModifier)
            // 统一 48dp 热区包住 36dp 视觉框（上下各 6dp 透明按压区），
            // 与并排芯片同高；形式 C 主按钮仍使用同一视觉高。
            .padding(vertical = ((StardustPrimaryCSpec.TOUCH_TARGET_DP - StardustPrimaryCSpec.VISUAL_HEIGHT_DP) / 2).dp)
            .height(StardustPrimaryCSpec.VISUAL_HEIGHT_DP.dp)
            .clip(shape)
            .background(fill, shape)
            .border(
                width = borderWidth,
                color = border,
                shape = shape,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dot: Color? = null,
    icon: StarStatusIcon? = null,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val active = selected || pressed
    val shape = RoundedCornerShape(6.dp)
    val fill = when {
        selected -> colors.selectionFill
        pressed -> colors.pressFill
        else -> Color.Transparent
    }
    val outline = when {
        selected -> colors.selectionOutline
        pressed -> colors.pressOutline
        else -> if (colors.isNightVision) colors.controlOutline else colors.hairline
    }
    val labelColor = if (active) colors.textPrimary else colors.textSecondary
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 视觉框收紧到 36dp，外层 48dp 透明热区承担可点击面积（>= 48dp）。
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(shape)
                .background(fill, shape)
                .border(1.dp, outline, shape)
                .padding(start = if (icon != null) 10.dp else 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                // 状态芯片：24×24 viewport 的纯单色剪影，渲染 14dp、距文 6dp。
                StatusGlyph(
                    icon = icon,
                    color = dot ?: colors.textSecondary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
            } else if (dot != null) {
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
                color = labelColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = StardustType.constellationLabel,
        color = StardustTheme.colors.textMuted,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@Composable
internal fun InlineNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = StardustType.numericMeta,
        color = StardustTheme.colors.textSecondary,
        modifier = modifier,
    )
}

/**
 * Removes duplicate leading short-title text from the preview card body so a
 * single-line star never shows the same sentence twice.
 */
internal fun dedupPreviewBody(shortTitle: String, content: String?): String? {
    val trimmed = content?.trim().orEmpty()
    if (trimmed.isEmpty()) return "空白星点"
    val title = shortTitle.trim()
    if (title.isEmpty()) return trimmed
    if (trimmed == title) return null
    val firstLineEnd = trimmed.indexOf('\n')
    if (firstLineEnd >= 0) {
        val firstLine = trimmed.substring(0, firstLineEnd).trim()
        val rest = trimmed.substring(firstLineEnd + 1).trim()
        if (firstLine == title) return rest.ifEmpty { null }
    }
    val cleanTitle = title.removeSuffix("…").removeSuffix("...").trim()
    if (cleanTitle.isNotEmpty() && trimmed.startsWith(cleanTitle)) {
        val remainder = trimmed.removePrefix(cleanTitle).trimStart(' ', '\t', '：', ':', '-', '—', '·', '\n')
        return remainder.ifEmpty { null }
    }
    return trimmed
}

/**
 * Shared lightweight read-only star preview card used by both the main star map
 * (single-tap content inspection) and the focus stage (strictly read-only).
 * Uses flat obsidian tokens, hairline borders and tabular numerals. In reduced
 * motion or battery-saver mode ([motionEnabled] == false) it hard-cuts with
 * zero animation and zero bounce.
 */
@Composable
internal fun StarPreviewCard(
    node: StarRenderNode,
    content: String?,
    statusConfig: StarStatusConfig,
    isMotif: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isMother: Boolean = false,
    onEdit: (() -> Unit)? = null,
    readOnlyHint: String? = null,
    motionEnabled: Boolean = true,
) {
    val colors = StardustTheme.colors
    val densityPx = LocalDensity.current.density
    val shape = RoundedCornerShape(12.dp)
    val cardInteraction = remember { MutableInteractionSource() }
    val titleText = node.shortTitle.ifEmpty { "未命名" }
    val previewText = remember(titleText, content) {
        dedupPreviewBody(titleText, content)
    }
    val hasLowerArc = isMotif || isMother
    val reveal = remember(node.id, motionEnabled) { Animatable(if (motionEnabled) 0f else 1f) }
    LaunchedEffect(node.id, motionEnabled) {
        if (!motionEnabled) {
            reveal.snapTo(1f)
        } else {
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = StardustMotionSpec.SheetShift,
                    easing = StardustMotionSpec.Detent,
                ),
            )
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("star-preview-card")
            .graphicsLayer {
                val p = reveal.value
                alpha = p
                translationY = (1f - p) * 6f * densityPx
            }
            .clip(shape)
            .background(colors.surfaceSheet)
            .border(stardustHairline(), colors.hairlineStrong, shape)
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasLowerArc) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(StarMarkerArcs.motifColorFor(colors)),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = titleText,
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = buildString {
                    append("Lv.")
                    append(node.sizeLevel)
                    if (node.descendantCount > 0) {
                        append(" · ")
                        append(node.descendantCount)
                        append(" 后代")
                    }
                    append(" · ")
                    append(statusConfig.displayNameForStar(node.id, node.status))
                    when {
                        isMother -> append(" · 母星")
                        isMotif -> append(" · 母题")
                    }
                },
                style = StardustType.numericMeta,
                color = colors.textMuted,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (!previewText.isNullOrBlank()) {
            Text(
                text = previewText,
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionButton(text = "收起", onClick = onDismiss)
            if (!readOnlyHint.isNullOrBlank()) {
                InlineNote(text = readOnlyHint)
            }
            Spacer(modifier = Modifier.weight(1f))
            if (onEdit != null) {
                ActionButton(text = "编辑", onClick = onEdit)
            }
        }
    }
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
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
    motifIds: Set<String> = emptySet(),
    onToggleMotif: ((String) -> Boolean)? = null,
    motherIds: Set<String> = emptySet(),
    whisperIds: Set<String> = emptySet(),
    onSetRoles: ((starId: String, mother: Boolean, whisper: Boolean) -> Boolean)? = null,
    onValidateRoles: ((starId: String, mother: Boolean, whisper: Boolean) -> String?)? = null,
    onSelectStar: ((String) -> Unit)? = null,
    onSelectCustomStatus: ((starId: String, customStatusId: String?) -> Boolean)? = null,
    motionEnabled: Boolean = true,
) {
    val activeCustomStatus = remember(statusConfig, star.id) {
        statusConfig.customStatusForStar(star.id)
    }
    val colors = StardustTheme.colors
    val densityPx = LocalDensity.current.density
    val reveal = remember(star.id, motionEnabled) { Animatable(if (motionEnabled) 0f else 1f) }
    LaunchedEffect(star.id, motionEnabled) {
        if (!motionEnabled) {
            reveal.snapTo(1f)
        } else {
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = StardustMotionSpec.SheetShift,
                    easing = StardustMotionSpec.Detent,
                ),
            )
        }
    }
    val scope = rememberCoroutineScope()
    var draftContent by remember(star.id) { mutableStateOf(star.content) }
    var message by remember(star.id) { mutableStateOf<String?>(null) }
    var motifError by remember(star.id) { mutableStateOf<String?>(null) }
    var roleError by remember(star.id) { mutableStateOf<String?>(null) }
    var pickerOpen by remember(star.id) { mutableStateOf(false) }
    var parentError by remember(star.id) { mutableStateOf<String?>(null) }
    val isMotif = star.id in motifIds
    val peerMotifNodes = remember(snapshot, motifIds, star.id) {
        motifIds.asSequence()
            .filter { it != star.id }
            .mapNotNull { snapshot.byId[it] }
            .toList()
    }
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
                .graphicsLayer {
                    val p = reveal.value
                    alpha = p
                    translationY = (1f - p) * 6f * densityPx
                }
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceSheet)
                .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "编辑星点", style = StardustType.pageTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                ActionButton(text = "关闭", onClick = onDismiss)
            }
            InlineNote(
                "Lv.${node.sizeLevel} · ${node.descendantCount} 后代 · D${node.depth} · ${activeCustomStatus?.name ?: starStatusLabel(node.status, statusConfig)}",
                modifier = Modifier.padding(top = 2.dp),
            )

            SectionLabel("正文")
            val bodyInteraction = remember(star.id) { MutableInteractionSource() }
            val bodyFocused by bodyInteraction.collectIsFocusedAsState()
            BasicTextField(
                value = draftContent,
                onValueChange = { draftContent = it },
                interactionSource = bodyInteraction,
                textStyle = StardustType.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 160.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceRecessed)
                    .border(
                        width = if (bodyFocused) 1.dp else stardustHairline(),
                        color = if (bodyFocused) colors.inputFocusBorder else colors.controlOutline,
                        shape = RoundedCornerShape(8.dp),
                    )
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
                    primary = true,
                    motionEnabled = motionEnabled,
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
                        dot = colors.displaySwatchColor(
                            parseCategoryColorHex(category.colorHex) ?: StarSpectrum.Uncategorized,
                        ),
                        onClick = {
                            scope.launch {
                                starRepository.setCategory(star.id, category.id, clock.nowMillis())
                            }
                        },
                    )
                }
            }

            SectionLabel("状态")
            val statusTint = colors.displaySwatchColor(
                star.categoryId
                    ?.let { id -> categories.firstOrNull { it.id == id }?.colorHex }
                    ?.let(::parseCategoryColorHex)
                    ?: colors.starUncategorized,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (status in statusConfig.order) {
                    ChoiceChip(
                        label = starStatusLabel(status, statusConfig),
                        selected = activeCustomStatus == null && star.status == status,
                        dot = statusTint,
                        icon = statusConfig.icon(status),
                        onClick = {
                            scope.launch {
                                starRepository.setStatus(star.id, status, clock.nowMillis())
                                onSelectCustomStatus?.invoke(star.id, null)
                                if (status != StarStatus.LANDED) message = "已回退状态并清空落地时间"
                            }
                        },
                    )
                }
                for (custom in statusConfig.customStatuses) {
                    ChoiceChip(
                        label = custom.name,
                        selected = activeCustomStatus?.id == custom.id,
                        dot = statusTint,
                        icon = custom.icon,
                        onClick = {
                            scope.launch {
                                starRepository.setStatus(star.id, custom.baseStatus, clock.nowMillis())
                                val ok = onSelectCustomStatus?.invoke(star.id, custom.id) ?: true
                                message = if (ok) {
                                    "已标记为「${custom.name}」（兼容${starStatusLabel(custom.baseStatus, statusConfig)}）"
                                } else {
                                    "自定义状态保存失败，已保持原状"
                                }
                            }
                        },
                    )
                }
            }

            if (onToggleMotif != null) {
                SectionLabel("母题")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        label = if (isMotif) "已标母题" else "标记母题",
                        selected = isMotif,
                        dot = StarMarkerArcs.motifColorFor(colors),
                        onClick = {
                            val ok = onToggleMotif(star.id)
                            if (ok) {
                                motifError = null
                                message = if (isMotif) "已取消母题" else "已标母题"
                            } else {
                                motifError = "母题保存失败"
                            }
                        },
                    )
                    if (isMotif) {
                        Text(
                            text = "发散 ${node.descendantCount} 后代",
                            style = StardustType.numericMeta,
                            color = colors.textSecondary,
                        )
                    }
                }
                if (motifError != null) {
                    Text(
                        text = motifError!!,
                        style = StardustType.numericMeta,
                        color = colors.dangerText,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (isMotif && peerMotifNodes.isNotEmpty() && onSelectStar != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (peer in peerMotifNodes) {
                            ChoiceChip(
                                label = peer.shortTitle.ifEmpty { "未命名" },
                                selected = false,
                                dot = StarMarkerArcs.motifColorFor(colors),
                                onClick = { onSelectStar(peer.id) },
                            )
                        }
                    }
                }
            }

            if (onSetRoles != null) {
                SectionLabel("角色 · 母星与碎碎念互斥")
                val isMother = star.id in motherIds
                val isWhisper = star.id in whisperIds
                StarRoleRow(
                    motherSelected = isMother,
                    whisperSelected = isWhisper,
                    onMotherChange = {},
                    onWhisperChange = {},
                    onValidateRoleChange = onValidateRoles?.let { validator ->
                        { nextMother, nextWhisper -> validator(star.id, nextMother, nextWhisper) }
                    },
                    onValidationError = { roleError = it },
                    onRoleToggle = { nextMother, nextWhisper ->
                        // Both mutually-exclusive flags are committed in one
                        // atomic write (StarRolePreferences.setRoles); a failed
                        // write leaves the stored state untouched.
                        val saved = onSetRoles(star.id, nextMother, nextWhisper)
                        roleError = if (saved) null else "角色保存失败，已保持原状"
                    },
                )
                if (roleError != null) {
                    Text(
                        text = roleError!!,
                        style = StardustType.numericMeta,
                        color = colors.dangerText,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            SectionLabel("星座与大纲")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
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
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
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
                    color = colors.dangerText,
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
    motionEnabled: Boolean = true,
) {
    val colors = StardustTheme.colors
    var draft by remember(star.id) { mutableStateOf(star.constellationName.orEmpty()) }
    Dialog(onDismissRequest = onDismiss) {
        SheetCard {
            Column {
                Text("命名星座", style = StardustType.pageTitle, color = colors.textPrimary)
                Spacer(Modifier.height(8.dp))
                val nameInteraction = remember(star.id) { MutableInteractionSource() }
                val nameFocused by nameInteraction.collectIsFocusedAsState()
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    interactionSource = nameInteraction,
                    textStyle = StardustType.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceRecessed)
                        .border(
                            width = if (nameFocused) 1.dp else stardustHairline(),
                            color = if (nameFocused) colors.inputFocusBorder else colors.controlOutline,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(10.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    ActionButton(text = "取消", motionEnabled = motionEnabled, onClick = onDismiss)
                    ActionButton(
                        text = "保存",
                        primary = true,
                        enabled = draft.trim() != star.constellationName.orEmpty().trim(),
                        motionEnabled = motionEnabled,
                        onClick = { onSave(draft.trim().ifEmpty { null }) },
                    )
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
                        "含 $directChildCount 直接子星（共 $totalDescendants 后代），4s 内可撤销。",
                        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                    )
                    ActionButton(
                        text = "上挂子星并删除",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onChoose(StarDeleteMode.REPARENT_CHILDREN) },
                    )
                    Spacer(Modifier.height(8.dp))
                    ActionButton(
                        text = "删除整棵子树（含 $totalDescendants 后代）",
                        modifier = Modifier.fillMaxWidth(),
                        danger = true,
                        onClick = { onChoose(StarDeleteMode.CASCADE_SUBTREE) },
                    )
                    Spacer(Modifier.height(8.dp))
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
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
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
                        InlineNote("${starStatusLabel(node.status, statusConfig)}${if (row.hasChildren) " · ${node.descendantCount} 后代" else ""}")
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
    val undoInteraction = remember { MutableInteractionSource() }
    val undoPressed by undoInteraction.collectIsPressedAsState()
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
                .background(if (undoPressed) colors.pressFill else Color.Transparent)
                .clickable(
                    interactionSource = undoInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onUndo,
                )
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "撤销",
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
            )
        }
    }
}
