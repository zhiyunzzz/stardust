package com.stardust.app.ui.starmap

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * S9 ambient overlay for the star map's quiet-playground details:
 *
 * - edge vernier ticks that slide against camera pan;
 * - the darkroom reticle around a star that is developing;
 * - a rare, silent hairline meteor after a fast long empty-map fling.
 *
 * Only the vernier is ever-present, and it is drawn inside the [Canvas] draw
 * lambda that reads `viewportState` / `ambientNanos`; when no flight is active
 * nothing here writes state, so the idle map keeps zero redraws. The frame
 * loop starts only while a meteor or develop flight is in flight.
 *
 * The vernier's alpha state machine is driven by camera motion only: a
 * `snapshotFlow` on the camera flips a local "moving" flag, the brightness is
 * animated on an [Animatable] that is read exclusively inside the draw lambda,
 * so panning never recomposes this composable and a settled map writes
 * nothing.
 */
@Composable
internal fun StarMapAmbientOverlay(
    viewportState: State<StarMapViewport>,
    meteor: StarMapMeteorFlight?,
    develop: StarMapDevelopFlight?,
    developCenterWorld: Offset?,
    ambientNanos: MutableLongState,
    onMeteorFinished: (StarMapMeteorFlight) -> Unit,
    onDevelopFinished: (StarMapDevelopFlight) -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
) {
    val latestMeteorFinished by rememberUpdatedState(onMeteorFinished)
    val latestDevelopFinished by rememberUpdatedState(onDevelopFinished)
    val meteorId = meteor?.id
    val developId = develop?.starId
    val developStart = develop?.startedAtNanos
    LaunchedEffect(meteorId, developId, developStart, motionEnabled) {
        val m = meteor
        val d = develop
        if (m == null && d == null) return@LaunchedEffect
        if (!motionEnabled) {
            // Decorative flights never exist under reduced motion: settle
            // them immediately so callers clear the flight state right away.
            if (m != null) latestMeteorFinished(m)
            if (d != null) latestDevelopFinished(d)
            return@LaunchedEffect
        }
        while (true) {
            val now = withFrameNanos { it }
            ambientNanos.longValue = now
            val meteorDone = m == null ||
                now - m.startedAtNanos >= (m.durationMs * 1_000_000f).toLong()
            val developDone = d == null ||
                now - d.startedAtNanos >= (StarMapDevelop.DURATION_MS * 1_000_000f).toLong()
            if (m != null && meteorDone) latestMeteorFinished(m)
            if (d != null && developDone) latestDevelopFinished(d)
            if (meteorDone && developDone) break
        }
    }

    // Vernier activity: 0 = resting alpha, 1 = moving alpha. Only the
    // activity/settle flip drives it, never the per-frame camera value, and
    // the value is read inside the draw lambda below.
    val vernierActivity = remember { Animatable(0f) }
    // The state machine lives for the whole composition and reads the latest
    // camera State through rememberUpdatedState: `viewportState` itself is
    // re-created whenever the default fit changes (stars added / removed,
    // canvas resized), and restarting the effect would drop `moving` while
    // the Animatable keeps its value, leaving the ruler stuck bright.
    val currentViewport by rememberUpdatedState(viewportState)
    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) {
            vernierActivity.snapTo(0f)
            return@LaunchedEffect
        }
        var last = currentViewport.value
        var moving = false
        var settleJob: Job? = null
        snapshotFlow { currentViewport.value }.collect { camera ->
            if (camera == last) return@collect
            last = camera
            settleJob?.cancel()
            settleJob = null
            if (!moving) {
                moving = true
                launch {
                    vernierActivity.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = StardustMotionSpec.VernierIn,
                            easing = StardustMotionSpec.Detent,
                        ),
                    )
                }
            }
            settleJob = launch {
                delay(StarMapVernier.SETTLE_MS)
                moving = false
                vernierActivity.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = StardustMotionSpec.VernierOut,
                        easing = StardustMotionSpec.NightFade,
                    ),
                )
            }
        }
    }

    val colors = StardustTheme.colors
    val density = LocalDensity.current
    val densityPx = density.density
    val hairlinePx = with(density) { stardustHairline().toPx() }
    val reticleStrokePx = with(density) { 0.5.dp.toPx() }
    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        val camera = viewportState.value
        val now = ambientNanos.longValue

        // Edge vernier: top edge follows panX, left edge follows panY. The
        // ruler brightens while the camera moves and sinks back once settled.
        val activity = vernierActivity.value
        drawVernierEdge(
            ticks = StarMapVernier.ticks(size.width, camera.offset.x, densityPx, activity = activity),
            color = colors.tickMuted,
            strokePx = hairlinePx,
            horizontal = true,
        )
        drawVernierEdge(
            ticks = StarMapVernier.ticks(size.height, camera.offset.y, densityPx, activity = activity),
            color = colors.tickMuted,
            strokePx = hairlinePx,
            horizontal = false,
        )

        val dev = develop
        if (motionEnabled && dev != null && developCenterWorld != null) {
            val progress = StarMapDevelop.progress(
                StarMapDevelop.elapsedMs(now, dev.startedAtNanos),
            )
            val center = Offset(
                x = camera.offset.x + developCenterWorld.x * camera.scale,
                y = camera.offset.y + developCenterWorld.y * camera.scale,
            )
            drawDevelopReticle(
                center = center,
                progress = progress,
                densityPx = densityPx,
                color = colors.tickMuted,
                strokePx = reticleStrokePx,
            )
        }

        val m = meteor
        if (motionEnabled && m != null) {
            val progress = StarMapMeteor.progressAt(m, now)
            val alpha = StarMapMeteor.alphaAt(progress) * m.peakAlpha
            if (alpha > 0.001f) {
                val (tail, head) = StarMapMeteor.streakAt(m, progress)
                drawLine(
                    color = colors.textSecondary,
                    start = tail,
                    end = head,
                    strokeWidth = m.strokeWidthPx,
                    cap = StrokeCap.Round,
                    alpha = alpha.coerceIn(0f, 1f),
                )
            }
        }
    }
}

private fun DrawScope.drawVernierEdge(
    ticks: List<StarMapVernier.Tick>,
    color: Color,
    strokePx: Float,
    horizontal: Boolean,
) {
    for (tick in ticks) {
        if (horizontal) {
            drawLine(
                color = color,
                start = Offset(tick.positionPx, 0f),
                end = Offset(tick.positionPx, tick.lengthPx),
                strokeWidth = strokePx,
                cap = StrokeCap.Butt,
                alpha = tick.alpha,
            )
        } else {
            drawLine(
                color = color,
                start = Offset(0f, tick.positionPx),
                end = Offset(tick.lengthPx, tick.positionPx),
                strokeWidth = strokePx,
                cap = StrokeCap.Butt,
                alpha = tick.alpha,
            )
        }
    }
}

/**
 * Darkroom locating reticle: four corner brackets that contract from 24dp to
 * 9dp while fading out, plus a tiny centre cross marking the exact landing
 * point. No fill, no glow, 0.5dp hairline in the theme's low-contrast line
 * token.
 */
private fun DrawScope.drawDevelopReticle(
    center: Offset,
    progress: Float,
    densityPx: Float,
    color: Color,
    strokePx: Float,
) {
    val alpha = StarMapDevelop.bracketAlpha(progress)
    if (alpha <= 0.001f) return
    val half = StarMapDevelop.bracketHalfExtentPx(progress, densityPx)
    val arm = (half * StarMapDevelop.BRACKET_ARM_RATIO).coerceAtLeast(strokePx)
    for (signX in intArrayOf(-1, 1)) {
        for (signY in intArrayOf(-1, 1)) {
            val cornerX = center.x + signX * half
            val cornerY = center.y + signY * half
            drawLine(
                color = color,
                start = Offset(cornerX, cornerY),
                end = Offset(cornerX - signX * arm, cornerY),
                strokeWidth = strokePx,
                cap = StrokeCap.Butt,
                alpha = alpha,
            )
            drawLine(
                color = color,
                start = Offset(cornerX, cornerY),
                end = Offset(cornerX, cornerY - signY * arm),
                strokeWidth = strokePx,
                cap = StrokeCap.Butt,
                alpha = alpha,
            )
        }
    }
    val gap = StarMapDevelop.CENTER_GAP_DP * densityPx
    val crossArm = StarMapDevelop.CENTER_CROSS_DP * densityPx
    val crossAlpha = alpha * 0.75f
    drawLine(
        color = color,
        start = Offset(center.x - crossArm, center.y),
        end = Offset(center.x - gap, center.y),
        strokeWidth = strokePx,
        cap = StrokeCap.Butt,
        alpha = crossAlpha,
    )
    drawLine(
        color = color,
        start = Offset(center.x + gap, center.y),
        end = Offset(center.x + crossArm, center.y),
        strokeWidth = strokePx,
        cap = StrokeCap.Butt,
        alpha = crossAlpha,
    )
    drawLine(
        color = color,
        start = Offset(center.x, center.y - crossArm),
        end = Offset(center.x, center.y - gap),
        strokeWidth = strokePx,
        cap = StrokeCap.Butt,
        alpha = crossAlpha,
    )
    drawLine(
        color = color,
        start = Offset(center.x, center.y + gap),
        end = Offset(center.x, center.y + crossArm),
        strokeWidth = strokePx,
        cap = StrokeCap.Butt,
        alpha = crossAlpha,
    )
}

/**
 * Corner camera-offset readout: fades in only while a pan/zoom/fling updates
 * [interactionTick], fades out [StarMapCameraReadout.SETTLE_MS] after the
 * last update, and emits nothing once hidden.
 */
@Composable
internal fun StarMapCameraReadout(
    viewportState: State<StarMapViewport>,
    interactionTick: State<Long>,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
) {
    val tick = interactionTick.value
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(tick) {
        if (tick <= 0L) return@LaunchedEffect
        visible = true
        delay(StarMapCameraReadout.SETTLE_MS)
        visible = false
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (motionEnabled) {
            tween(
                durationMillis = if (visible) StarMapCameraReadout.FADE_IN_MS else StarMapCameraReadout.FADE_OUT_MS,
            )
        } else {
            snap()
        },
        label = "cameraReadoutAlpha",
    )
    if (alpha <= 0.01f) return
    val density = LocalDensity.current
    val offset = viewportState.value.offset
    Text(
        text = StarMapCameraReadout.format(offset, density.density),
        style = StardustType.numericMeta.copy(
            fontWeight = FontWeight.Normal,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            letterSpacing = 0.06.em,
        ),
        color = StardustTheme.colors.textMuted,
        modifier = modifier.graphicsLayer { this.alpha = alpha },
    )
}
