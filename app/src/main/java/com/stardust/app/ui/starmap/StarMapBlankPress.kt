package com.stardust.app.ui.starmap

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.StardustTheme
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure timing / geometry contract for the blank-area two-phase press.
 *
 * Phase 1 (0..180ms): a calm double concentric ripple + centre crosshair. No
 * dial or hand. Releasing inside 180ms lets the ripple finish to 520ms.
 * Phase 2 (180..880ms): a minimal 90dp clock dial fades in at the touch point
 * while the arc and hand sweep clockwise from 12 o'clock (700ms charge).
 * Reaching 360° triggers haptics and a 160ms scale/fade before opening focus.
 * Releasing/moving inside phase 2 cancels with a 120ms fade.
 *
 * The overlay reads only [BlankPressFrame] values inside the Canvas draw
 * lambda, so idle time adds no frames and animation frames redraw only the
 * tiny overlay Canvas (never the star map / S8a parallax path).
 */
object BlankPressGeometry {
    // ---- Phase 1: tap / momentary touch (0..180ms) ----
    const val RIPPLE_OUTER_START_RADIUS_DP = 10f
    const val RIPPLE_OUTER_END_RADIUS_DP = 56f
    const val RIPPLE_OUTER_DURATION_MS = 520L
    const val RIPPLE_OUTER_START_ALPHA = 0.72f
    const val RIPPLE_OUTER_STROKE_DP = 1.25f

    const val RIPPLE_INNER_DELAY_MS = 80L
    const val RIPPLE_INNER_START_RADIUS_DP = 6f
    const val RIPPLE_INNER_END_RADIUS_DP = 36f
    const val RIPPLE_INNER_DURATION_MS = 440L
    const val RIPPLE_INNER_START_ALPHA = 0.50f
    const val RIPPLE_INNER_STROKE_DP = 0.75f

    /** Both rings end together: max(outer 520ms, inner 80ms + 440ms). */
    const val RIPPLE_TOTAL_MS = 520L

    const val CROSSHAIR_LENGTH_DP = 8f
    const val CROSSHAIR_STROKE_DP = 0.75f
    const val CROSSHAIR_DURATION_MS = 280L

    // ---- Phase 2: long-press confirmation -> dial sweep (180..880ms) ----
    const val LONG_PRESS_DELAY_MS = 180L
    const val CHARGE_DURATION_MS = 700L
    const val TOTAL_HOLD_MS = LONG_PRESS_DELAY_MS + CHARGE_DURATION_MS

    /** 45dp radius + 1.25dp arc stroke => 91.25dp visual diameter (88–96dp). */
    const val DIAL_RADIUS_DP = 45f
    const val DIAL_DIAMETER_DP = DIAL_RADIUS_DP * 2f
    const val DIAL_ENTER_DURATION_MS = 140L
    const val DIAL_TRACK_STROKE_DP = 0.5f
    const val DIAL_ARC_STROKE_DP = 1.25f
    const val DIAL_HAND_STROKE_DP = 1f
    const val DIAL_PIVOT_DIAMETER_DP = 2f
    const val DIAL_TICK_COUNT = 12
    const val DIAL_TICK_MINOR_LENGTH_DP = 3f
    const val DIAL_TICK_MAJOR_LENGTH_DP = 5.5f
    const val DIAL_TICK_STROKE_DP = 0.75f
    const val DIAL_CONFIRM_EXIT_MS = 160L
    const val DIAL_CONFIRM_SCALE = 1.08f
    const val DIAL_CANCEL_FADE_MS = 120L
    const val DIAL_CANCEL_SCALE = 0.95f
}

internal fun easeOutCubic(fraction: Float): Float {
    val p = fraction.coerceIn(0f, 1f)
    val inverse = 1f - p
    return 1f - inverse * inverse * inverse
}

/** A single expanding/fading ring sampled at a moment in time. */
data class BlankRippleFrame(
    val radiusDp: Float,
    val alpha: Float,
)

/** Everything the overlay Canvas needs for one frame (pure value, no Compose state). */
data class BlankPressFrame(
    val outerRipple: BlankRippleFrame? = null,
    val innerRipple: BlankRippleFrame? = null,
    val crosshairAlpha: Float = 0f,
    val dialAlpha: Float = 0f,
    val dialScale: Float = 1f,
    val dialProgress: Float = 0f,
)

/**
 * Lifecycle of one blank-area press. [Active] owns the gesture; [RippleOnly]
 * keeps a sub-180ms tap's ripple alive; [Confirmed] plays the 160ms exit and
 * then opens focus; [Cancelled] freezes the dial and fades it out in 120ms.
 */
sealed interface BlankPressState {
    val origin: Offset
    val startedAtMillis: Long

    data class Active(
        override val origin: Offset,
        override val startedAtMillis: Long,
    ) : BlankPressState

    data class RippleOnly(
        override val origin: Offset,
        override val startedAtMillis: Long,
    ) : BlankPressState

    data class Confirmed(
        override val origin: Offset,
        override val startedAtMillis: Long,
        val atMillis: Long,
    ) : BlankPressState

    data class Cancelled(
        override val origin: Offset,
        override val startedAtMillis: Long,
        val atMillis: Long,
        val progress: Float,
        val dialAlpha: Float,
    ) : BlankPressState
}

/** Clockwise sweep from 12 o'clock: 0 → -90°, 0.25 → 0° (3 o'clock), 1 → 270°. */
fun blankDialHandAngleDegrees(progress: Float): Float =
    -90f + 360f * progress.coerceIn(0f, 1f)

fun blankDialSweepDegrees(progress: Float): Float =
    360f * progress.coerceIn(0f, 1f)

/** 12 tick angles, index 0 at 12 o'clock; indices 0/3/6/9 are 12/3/6/9 o'clock. */
fun blankDialTickAnglesDegrees(): List<Float> =
    List(BlankPressGeometry.DIAL_TICK_COUNT) { index -> index * 30f - 90f }

/** Dial fade-in alpha: hidden at 180ms, fully visible after 140ms more. */
fun blankDialEnterAlpha(elapsedMillis: Long): Float {
    val delay = BlankPressGeometry.LONG_PRESS_DELAY_MS
    if (elapsedMillis <= delay) return 0f
    return easeOutCubic((elapsedMillis - delay).toFloat() / BlankPressGeometry.DIAL_ENTER_DURATION_MS)
}

/** Linear 700ms charge: 0 at 180ms, 1 at 880ms. */
fun blankDialChargeProgress(elapsedMillis: Long): Float {
    val delay = BlankPressGeometry.LONG_PRESS_DELAY_MS
    if (elapsedMillis <= delay) return 0f
    return ((elapsedMillis - delay).toFloat() / BlankPressGeometry.CHARGE_DURATION_MS)
        .coerceIn(0f, 1f)
}

private fun rippleFrame(
    elapsedMillis: Long,
    delayMillis: Long,
    durationMillis: Long,
    startRadiusDp: Float,
    endRadiusDp: Float,
    startAlpha: Float,
    fade: Float,
): BlankRippleFrame? {
    val local = elapsedMillis - delayMillis
    if (local < 0L) return null
    val fadeAlpha = fade.coerceIn(0f, 1f)
    if (local == 0L) return BlankRippleFrame(startRadiusDp, startAlpha * fadeAlpha)
    if (local >= durationMillis) return null
    val eased = easeOutCubic(local.toFloat() / durationMillis)
    return BlankRippleFrame(
        radiusDp = startRadiusDp + (endRadiusDp - startRadiusDp) * eased,
        alpha = startAlpha * (1f - eased) * fadeAlpha,
    )
}

private fun crosshairAlpha(elapsedMillis: Long, fade: Float): Float {
    if (elapsedMillis < 0L) return 0f
    if (elapsedMillis >= BlankPressGeometry.CROSSHAIR_DURATION_MS) return 0f
    val eased = easeOutCubic(
        elapsedMillis.toFloat() / BlankPressGeometry.CROSSHAIR_DURATION_MS,
    )
    return (1f - eased).coerceIn(0f, 1f) * fade.coerceIn(0f, 1f)
}

private fun exitFraction(nowMillis: Long, atMillis: Long, durationMillis: Long): Float =
    ((nowMillis - atMillis).toFloat() / durationMillis).coerceIn(0f, 1f)

/** Samples every visual layer for [press] at [nowMillis] (uptimeMillis timebase). */
fun blankPressFrame(press: BlankPressState, nowMillis: Long): BlankPressFrame {
    val elapsed = (nowMillis - press.startedAtMillis).coerceAtLeast(0L)
    return when (press) {
        is BlankPressState.Active -> {
            val dialAlpha = blankDialEnterAlpha(elapsed)
            BlankPressFrame(
                outerRipple = rippleFrame(
                    elapsed,
                    delayMillis = 0L,
                    durationMillis = BlankPressGeometry.RIPPLE_OUTER_DURATION_MS,
                    startRadiusDp = BlankPressGeometry.RIPPLE_OUTER_START_RADIUS_DP,
                    endRadiusDp = BlankPressGeometry.RIPPLE_OUTER_END_RADIUS_DP,
                    startAlpha = BlankPressGeometry.RIPPLE_OUTER_START_ALPHA,
                    fade = 1f,
                ),
                innerRipple = rippleFrame(
                    elapsed,
                    delayMillis = BlankPressGeometry.RIPPLE_INNER_DELAY_MS,
                    durationMillis = BlankPressGeometry.RIPPLE_INNER_DURATION_MS,
                    startRadiusDp = BlankPressGeometry.RIPPLE_INNER_START_RADIUS_DP,
                    endRadiusDp = BlankPressGeometry.RIPPLE_INNER_END_RADIUS_DP,
                    startAlpha = BlankPressGeometry.RIPPLE_INNER_START_ALPHA,
                    fade = 1f,
                ),
                crosshairAlpha = crosshairAlpha(elapsed, fade = 1f),
                dialAlpha = dialAlpha,
                dialScale = 1f,
                dialProgress = blankDialChargeProgress(elapsed),
            )
        }
        is BlankPressState.RippleOnly -> BlankPressFrame(
            outerRipple = rippleFrame(
                elapsed,
                delayMillis = 0L,
                durationMillis = BlankPressGeometry.RIPPLE_OUTER_DURATION_MS,
                startRadiusDp = BlankPressGeometry.RIPPLE_OUTER_START_RADIUS_DP,
                endRadiusDp = BlankPressGeometry.RIPPLE_OUTER_END_RADIUS_DP,
                startAlpha = BlankPressGeometry.RIPPLE_OUTER_START_ALPHA,
                fade = 1f,
            ),
            innerRipple = rippleFrame(
                elapsed,
                delayMillis = BlankPressGeometry.RIPPLE_INNER_DELAY_MS,
                durationMillis = BlankPressGeometry.RIPPLE_INNER_DURATION_MS,
                startRadiusDp = BlankPressGeometry.RIPPLE_INNER_START_RADIUS_DP,
                endRadiusDp = BlankPressGeometry.RIPPLE_INNER_END_RADIUS_DP,
                startAlpha = BlankPressGeometry.RIPPLE_INNER_START_ALPHA,
                fade = 1f,
            ),
            crosshairAlpha = crosshairAlpha(elapsed, fade = 1f),
            dialAlpha = 0f,
            dialScale = 1f,
            dialProgress = 0f,
        )
        is BlankPressState.Confirmed -> {
            val exit = exitFraction(
                nowMillis,
                press.atMillis,
                BlankPressGeometry.DIAL_CONFIRM_EXIT_MS,
            )
            BlankPressFrame(
                outerRipple = null,
                innerRipple = null,
                crosshairAlpha = 0f,
                dialAlpha = 1f - exit,
                dialScale = 1f + (BlankPressGeometry.DIAL_CONFIRM_SCALE - 1f) * exit,
                dialProgress = 1f,
            )
        }
        is BlankPressState.Cancelled -> {
            val exit = exitFraction(
                nowMillis,
                press.atMillis,
                BlankPressGeometry.DIAL_CANCEL_FADE_MS,
            )
            val fade = 1f - exit
            BlankPressFrame(
                outerRipple = rippleFrame(
                    elapsed,
                    delayMillis = 0L,
                    durationMillis = BlankPressGeometry.RIPPLE_OUTER_DURATION_MS,
                    startRadiusDp = BlankPressGeometry.RIPPLE_OUTER_START_RADIUS_DP,
                    endRadiusDp = BlankPressGeometry.RIPPLE_OUTER_END_RADIUS_DP,
                    startAlpha = BlankPressGeometry.RIPPLE_OUTER_START_ALPHA,
                    fade = fade,
                ),
                innerRipple = rippleFrame(
                    elapsed,
                    delayMillis = BlankPressGeometry.RIPPLE_INNER_DELAY_MS,
                    durationMillis = BlankPressGeometry.RIPPLE_INNER_DURATION_MS,
                    startRadiusDp = BlankPressGeometry.RIPPLE_INNER_START_RADIUS_DP,
                    endRadiusDp = BlankPressGeometry.RIPPLE_INNER_END_RADIUS_DP,
                    startAlpha = BlankPressGeometry.RIPPLE_INNER_START_ALPHA,
                    fade = fade,
                ),
                crosshairAlpha = crosshairAlpha(elapsed, fade = fade),
                dialAlpha = press.dialAlpha * fade,
                dialScale = BlankPressGeometry.DIAL_CANCEL_SCALE +
                    (1f - BlankPressGeometry.DIAL_CANCEL_SCALE) * fade,
                dialProgress = press.progress,
            )
        }
    }
}

/**
 * Pure up-event transition. Releasing within 180ms completes as a ripple-only
 * tap; releasing at 180ms+ freezes the dial for the 120ms cancel fade.
 */
fun blankPressOnUp(active: BlankPressState.Active, atMillis: Long): BlankPressState {
    val elapsed = (atMillis - active.startedAtMillis).coerceAtLeast(0L)
    if (elapsed <= BlankPressGeometry.LONG_PRESS_DELAY_MS) {
        return BlankPressState.RippleOnly(active.origin, active.startedAtMillis)
    }
    return blankPressCancelled(active, atMillis)!!
}

/**
 * Cancel transition for a press that is already in dial phase. Returns null
 * when the press is still in phase 1: moving before 180ms must reset to zero
 * immediately, with no lingering ripple or fade.
 */
fun blankPressCancelled(active: BlankPressState.Active, atMillis: Long): BlankPressState.Cancelled? {
    val elapsed = (atMillis - active.startedAtMillis).coerceAtLeast(0L)
    if (elapsed <= BlankPressGeometry.LONG_PRESS_DELAY_MS) return null
    val frame = blankPressFrame(active, atMillis)
    return BlankPressState.Cancelled(
        origin = active.origin,
        startedAtMillis = active.startedAtMillis,
        atMillis = atMillis,
        progress = frame.dialProgress,
        dialAlpha = frame.dialAlpha,
    )
}

/**
 * Blank-area geometry check for the bottom controls that sit above the canvas:
 * the 76dp glass "+" (bottom-centre, 20dp above nav bar), the 56dp Fit All
 * target (bottom-end, only while visible) and the 48dp+ undo bar (bottom-centre,
 * 108dp above nav bar). Star hits are checked separately by the caller.
 */
object BlankPressHitTest {
    const val GLASS_ADD_SIZE_DP = 76f
    const val GLASS_ADD_BOTTOM_DP = 20f
    const val GLASS_ADD_MARGIN_DP = 4f
    const val FIT_ALL_SIZE_DP = 56f
    const val FIT_ALL_END_DP = 20f
    const val FIT_ALL_BOTTOM_DP = 30f
    const val UNDO_BAR_BOTTOM_DP = 108f

    fun isBlankArea(
        point: Offset,
        canvasSize: IntSize,
        densityPx: Float,
        navBarBottomPx: Float,
        fitAllVisible: Boolean,
        undoBarSize: IntSize = IntSize.Zero,
    ): Boolean {
        if (canvasSize.width <= 0 || canvasSize.height <= 0 || densityPx <= 0f) return false
        if (point.x < 0f || point.y < 0f ||
            point.x > canvasSize.width.toFloat() || point.y > canvasSize.height.toFloat()
        ) {
            return false
        }
        val width = canvasSize.width.toFloat()
        val height = canvasSize.height.toFloat()
        val bottomInset = navBarBottomPx.coerceAtLeast(0f)

        // Glass "+" is a circle: its hit target is the full 76dp button.
        val addRadius = GLASS_ADD_SIZE_DP * 0.5f * densityPx
        val addCenter = Offset(
            x = width * 0.5f,
            y = height - bottomInset - GLASS_ADD_BOTTOM_DP * densityPx - addRadius,
        )
        if ((point - addCenter).getDistance() <= addRadius + GLASS_ADD_MARGIN_DP * densityPx) {
            return false
        }

        if (fitAllVisible) {
            val right = width - FIT_ALL_END_DP * densityPx
            val bottom = height - bottomInset - FIT_ALL_BOTTOM_DP * densityPx
            val fitAllRect = Rect(
                left = right - FIT_ALL_SIZE_DP * densityPx,
                top = bottom - FIT_ALL_SIZE_DP * densityPx,
                right = right,
                bottom = bottom,
            )
            if (fitAllRect.contains(point)) return false
        }

        if (undoBarSize.width > 0 && undoBarSize.height > 0) {
            val bottom = height - bottomInset - UNDO_BAR_BOTTOM_DP * densityPx
            val left = (width - undoBarSize.width) * 0.5f
            val undoRect = Rect(
                left = left,
                top = bottom - undoBarSize.height,
                right = left + undoBarSize.width,
                bottom = bottom,
            )
            if (undoRect.contains(point)) return false
        }
        return true
    }
}

/**
 * Draws one sampled frame. All colours come from the active [StardustPalette]
 * (Night Vision => all dark red); there are no fills, glows or blurs.
 */
internal fun DrawScope.drawBlankPressFrame(
    frame: BlankPressFrame,
    origin: Offset,
    palette: StardustPalette,
) {
    frame.outerRipple?.let { ripple ->
        drawRippleRing(
            color = palette.accentPrimary,
            center = origin,
            radiusDp = ripple.radiusDp,
            strokeDp = BlankPressGeometry.RIPPLE_OUTER_STROKE_DP,
            alpha = ripple.alpha,
        )
    }
    frame.innerRipple?.let { ripple ->
        drawRippleRing(
            color = palette.accentPrimary,
            center = origin,
            radiusDp = ripple.radiusDp,
            strokeDp = BlankPressGeometry.RIPPLE_INNER_STROKE_DP,
            alpha = ripple.alpha,
        )
    }
    if (frame.crosshairAlpha > 0.001f) {
        val half = (BlankPressGeometry.CROSSHAIR_LENGTH_DP * 0.5f).dp.toPx()
        val stroke = BlankPressGeometry.CROSSHAIR_STROKE_DP.dp.toPx()
        val color = palette.textPrimary.withAlpha(frame.crosshairAlpha)
        drawLine(color, Offset(origin.x - half, origin.y), Offset(origin.x + half, origin.y), stroke, StrokeCap.Round)
        drawLine(color, Offset(origin.x, origin.y - half), Offset(origin.x, origin.y + half), stroke, StrokeCap.Round)
    }
    if (frame.dialAlpha > 0.001f) {
        drawDial(frame, origin, palette)
    }
}

private fun DrawScope.drawRippleRing(
    color: Color,
    center: Offset,
    radiusDp: Float,
    strokeDp: Float,
    alpha: Float,
) {
    val effectiveAlpha = (color.alpha * alpha.coerceIn(0f, 1f)).coerceIn(0f, 1f)
    if (effectiveAlpha <= 0.001f) return
    drawCircle(
        color = color.copy(alpha = effectiveAlpha),
        radius = radiusDp.dp.toPx(),
        center = center,
        style = Stroke(width = strokeDp.dp.toPx()),
    )
}

private fun DrawScope.drawDial(
    frame: BlankPressFrame,
    center: Offset,
    palette: StardustPalette,
) {
    val alpha = frame.dialAlpha.coerceIn(0f, 1f)
    if (alpha <= 0.001f) return
    val radius = BlankPressGeometry.DIAL_RADIUS_DP.dp.toPx()
    val progress = frame.dialProgress.coerceIn(0f, 1f)
    scale(scaleX = frame.dialScale, scaleY = frame.dialScale, pivot = center) {
        // Very low-contrast full track.
        drawCircle(
            color = palette.textMuted.withAlpha(0.45f * alpha),
            radius = radius,
            center = center,
            style = Stroke(width = BlankPressGeometry.DIAL_TRACK_STROKE_DP.dp.toPx()),
        )
        // 12 short ticks; 3/6/9/12 o'clock are slightly longer, never numbered.
        val tickColor = palette.tickMuted.withAlpha(alpha)
        val tickStroke = BlankPressGeometry.DIAL_TICK_STROKE_DP.dp.toPx()
        blankDialTickAnglesDegrees().forEachIndexed { index, degrees ->
            val radians = Math.toRadians(degrees.toDouble())
            val direction = Offset(cos(radians).toFloat(), sin(radians).toFloat())
            val length = (if (index % 3 == 0) {
                BlankPressGeometry.DIAL_TICK_MAJOR_LENGTH_DP
            } else {
                BlankPressGeometry.DIAL_TICK_MINOR_LENGTH_DP
            }).dp.toPx()
            drawLine(
                color = tickColor,
                start = center + direction * radius,
                end = center + direction * (radius - length),
                strokeWidth = tickStroke,
                cap = StrokeCap.Round,
            )
        }
        // Clockwise arc from 12 o'clock, butt caps.
        val sweep = blankDialSweepDegrees(progress)
        if (sweep > 0.01f) {
            drawArc(
                color = palette.accentPrimary.withAlpha(alpha),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(
                    width = BlankPressGeometry.DIAL_ARC_STROKE_DP.dp.toPx(),
                    cap = StrokeCap.Butt,
                ),
            )
        }
        // 1dp hand from the pivot to the current arc end.
        val handRadians = Math.toRadians(blankDialHandAngleDegrees(progress).toDouble())
        val handEnd = center + Offset(cos(handRadians).toFloat(), sin(handRadians).toFloat()) * radius
        val handColor = palette.textPrimary.withAlpha(alpha)
        drawLine(
            color = handColor,
            start = center,
            end = handEnd,
            strokeWidth = BlankPressGeometry.DIAL_HAND_STROKE_DP.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // 2dp pivot dot.
        drawCircle(
            color = handColor,
            radius = (BlankPressGeometry.DIAL_PIVOT_DIAMETER_DP * 0.5f).dp.toPx(),
            center = center,
        )
    }
}

private fun Color.withAlpha(multiplier: Float): Color =
    copy(alpha = (alpha * multiplier.coerceIn(0f, 1f)).coerceIn(0f, 1f))

/**
 * The only Compose surface for the press: a full-canvas overlay Canvas that
 * exists solely while [press] is non-null. Frame time is a [mutableLongStateOf]
 * read inside the draw lambda, so each animation frame invalidates draw only;
 * the enclosing StarMapScreen is not recomposed per frame.
 */
@Composable
internal fun StarMapBlankPressOverlay(
    press: BlankPressState?,
    onConfirm: (BlankPressState.Active) -> Unit,
    onFocus: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
) {
    if (press == null) return
    val palette = StardustTheme.colors
    val frameTime = remember(press) { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val latestOnConfirm by rememberUpdatedState(onConfirm)
    val latestOnFocus by rememberUpdatedState(onFocus)
    val latestOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(press, motionEnabled) {
        if (!motionEnabled) {
            // Reduced motion skips ripple / exit animations. The hold gate is
            // still the same physical duration; it just resolves by time
            // instead of redrawing a per-frame charge indicator.
            if (press is BlankPressState.Active) {
                val remaining = press.startedAtMillis +
                    BlankPressGeometry.TOTAL_HOLD_MS - SystemClock.uptimeMillis()
                if (remaining > 0L) delay(remaining)
                latestOnConfirm(press)
            } else {
                if (press is BlankPressState.Confirmed) latestOnFocus()
                latestOnFinished()
            }
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { }
            val now = SystemClock.uptimeMillis()
            frameTime.longValue = now
            when (press) {
                is BlankPressState.Active -> {
                    if (now - press.startedAtMillis >= BlankPressGeometry.TOTAL_HOLD_MS) {
                        latestOnConfirm(press)
                        break
                    }
                }
                is BlankPressState.RippleOnly -> {
                    if (now - press.startedAtMillis >= BlankPressGeometry.RIPPLE_TOTAL_MS) {
                        latestOnFinished()
                        break
                    }
                }
                is BlankPressState.Confirmed -> {
                    if (now - press.atMillis >= BlankPressGeometry.DIAL_CONFIRM_EXIT_MS) {
                        latestOnFocus()
                        latestOnFinished()
                        break
                    }
                }
                is BlankPressState.Cancelled -> {
                    if (now - press.atMillis >= BlankPressGeometry.DIAL_CANCEL_FADE_MS) {
                        latestOnFinished()
                        break
                    }
                }
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        if (!motionEnabled) return@Canvas
        val frame = blankPressFrame(press, frameTime.longValue)
        drawBlankPressFrame(frame, press.origin, palette)
    }
}
