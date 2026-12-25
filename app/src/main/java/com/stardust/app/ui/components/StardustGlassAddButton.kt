package com.stardust.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.motion.StardustHaptics
import com.stardust.app.ui.theme.motion.StardustMotionSpec

/** Touch target of the L0 primary action. */
private const val HIT_SIZE_DP = 72

/** Visual disc inside the touch target. */
private const val VISUAL_SIZE_DP = 64

/** Outer ring: one locked 1.25dp instrument line. */
private const val RING_WIDTH_DP = 1.25f

/** Four crosshair ticks, one locked 1.0dp line each. */
private const val TICK_WIDTH_DP = 1.0f
private const val TICK_LENGTH_DP = 5f

/** Gap between the ring's inner edge and each tick's outer end. */
private const val TICK_GAP_DP = 4f

/** Plus glyph: 18dp span on a locked 1.25dp line, butt caps. */
private const val PLUS_SPAN_DP = 18f
private const val PLUS_WIDTH_DP = 1.25f

/**
 * S10c L0 primary action: a 64dp reticle disc inside a 72dp hit area.
 *
 * Pure instrument geometry: an opaque `surface.elevated` fill, one 1.25dp
 * `text.secondary` ring, four 1.0dp crosshair ticks and an 18dp / 1.25dp
 * butt-capped plus. There is no blur, no RenderEffect, no translucent wash,
 * no gradient rim and no glow anywhere in this component.
 *
 * Pressing inverts the disc to `accent.primary` with `accent.onPrimary` ink
 * over [StardustMotionSpec.PressIn] on [StardustMotionSpec.Detent]; releasing
 * returns over [StardustMotionSpec.PressOut] on [StardustMotionSpec.ShutterOpen].
 * Both curves are monotonic, so nothing overshoots, and the transition
 * hard-cuts when the system animator scale is 0.
 */
@Composable
fun StardustGlassAddButton(
    modifier: Modifier = Modifier,
    animatorEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val durationMillis = when {
        !animatorEnabled -> StardustMotionSpec.HardCut
        pressed -> StardustMotionSpec.PressIn
        else -> StardustMotionSpec.PressOut
    }
    val easing = if (pressed) StardustMotionSpec.Detent else StardustMotionSpec.ShutterOpen
    val colorSpec = tween<Color>(durationMillis = durationMillis, easing = easing)

    // Night vision keeps its locked dark-red set: the tick token #4F2B2A is
    // barely visible on the #180606 disc, so ticks read the muted red instead.
    val restingTick = if (colors.isNightVision) colors.textMuted else colors.tickMuted
    val disc by animateColorAsState(
        targetValue = if (pressed) colors.accentPrimary else colors.surfaceElevated,
        animationSpec = colorSpec,
        label = "addButtonDisc",
    )
    val ink by animateColorAsState(
        targetValue = if (pressed) colors.onAccent else colors.textPrimary,
        animationSpec = colorSpec,
        label = "addButtonInk",
    )
    val tick by animateColorAsState(
        targetValue = if (pressed) colors.onAccent else restingTick,
        animationSpec = colorSpec,
        label = "addButtonTick",
    )

    LaunchedEffect(pressed) {
        if (pressed) haptic.performHapticFeedback(StardustHaptics.tick())
    }

    Box(
        modifier = modifier
            .size(HIT_SIZE_DP.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "记录一颗星" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(VISUAL_SIZE_DP.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f
            val ringWidth = RING_WIDTH_DP.dp.toPx()
            // The ring's outer edge sits exactly on the 64dp circle.
            val ringRadius = radius - ringWidth / 2f
            drawCircle(color = disc, radius = ringRadius, center = center)
            drawCircle(
                color = colors.textSecondary,
                radius = ringRadius,
                center = center,
                style = Stroke(width = ringWidth),
            )

            val tickWidth = TICK_WIDTH_DP.dp.toPx()
            val tickOuter = radius - ringWidth - TICK_GAP_DP.dp.toPx()
            val tickInner = tickOuter - TICK_LENGTH_DP.dp.toPx()
            drawLine(
                color = tick,
                start = Offset(center.x, center.y - tickOuter),
                end = Offset(center.x, center.y - tickInner),
                strokeWidth = tickWidth,
                cap = StrokeCap.Butt,
            )
            drawLine(
                color = tick,
                start = Offset(center.x, center.y + tickOuter),
                end = Offset(center.x, center.y + tickInner),
                strokeWidth = tickWidth,
                cap = StrokeCap.Butt,
            )
            drawLine(
                color = tick,
                start = Offset(center.x - tickOuter, center.y),
                end = Offset(center.x - tickInner, center.y),
                strokeWidth = tickWidth,
                cap = StrokeCap.Butt,
            )
            drawLine(
                color = tick,
                start = Offset(center.x + tickOuter, center.y),
                end = Offset(center.x + tickInner, center.y),
                strokeWidth = tickWidth,
                cap = StrokeCap.Butt,
            )

            val half = PLUS_SPAN_DP.dp.toPx() / 2f
            val plusWidth = PLUS_WIDTH_DP.dp.toPx()
            drawLine(
                color = ink,
                start = Offset(center.x - half, center.y),
                end = Offset(center.x + half, center.y),
                strokeWidth = plusWidth,
                cap = StrokeCap.Butt,
            )
            drawLine(
                color = ink,
                start = Offset(center.x, center.y - half),
                end = Offset(center.x, center.y + half),
                strokeWidth = plusWidth,
                cap = StrokeCap.Butt,
            )
        }
    }
}
