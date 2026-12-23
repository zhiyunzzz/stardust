package com.stardust.app.ui.starmap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.StarSpectrum
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The S2a star-map Canvas.
 *
 * Draw order: fixed-screen background dust → static/dynamic celestial rulers
 * → world-space edges → three-layer stars (RAW / INCUBATING / LANDED) →
 * screen-space constellation labels. The world pass uses exactly
 * `translate(offset) → scale(scale, scale, pivot = Offset.Zero)`.
 *
 * All heavy data (scene, radial-gradient brushes, tick lists, dash effect) is
 * computed in composition and remembered; the draw lambda performs only
 * leaf-level drawing and never recurses over the tree.
 */
@Composable
internal fun StarMapCanvas(
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    viewport: StarMapViewport,
    canvasSize: IntSize,
    motionTimeNanos: State<Long>,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
    selectedBranchIds: Set<String> = emptySet(),
    draggingId: String? = null,
    dragWorld: Offset? = null,
    landingEffect: StarLandingEffect? = null,
    landingOrigin: Offset? = null,
    nightVisionStars: Boolean = false,
) {
    val colors = StardustTheme.colors
    val scenePalette = if (nightVisionStars) NightVisionPalette else colors
    val density = LocalDensity.current
    val densityPx = density.density
    val textMeasurer = rememberTextMeasurer(cacheSize = 48)

    val scene = remember(snapshot, categories, scenePalette, densityPx) {
        buildStarMapScene(snapshot = snapshot, categories = categories, palette = scenePalette, densityPx = densityPx)
    }
    val dust = remember { StarMapBackdrop.generateStarDust() }
    val labelStyle: TextStyle = remember(colors) {
        StardustType.constellationLabel.copy(color = colors.textSecondary.copy(alpha = 0.58f))
    }
    val tickStyle: TextStyle = remember(colors) {
        StardustType.celestialTick.copy(color = colors.tickMuted)
    }

    val viewportRect = remember(canvasSize) {
        Rect(0f, 0f, canvasSize.width.toFloat(), canvasSize.height.toFloat())
    }
    // Sparse at the default camera (whole-hour short labels), denser on zoom.
    val minMajorSpacingPx = with(density) { 72.dp.toPx() }
    val raTicks = remember(viewport, viewportRect, densityPx, minMajorSpacingPx) {
        StarMapTicks.visibleRaTicks(
            viewport = viewport,
            viewportRect = viewportRect,
            densityPx = densityPx,
            minMajorSpacingPx = minMajorSpacingPx,
        )
    }
    val decTicks = remember(viewport, viewportRect, densityPx, minMajorSpacingPx) {
        StarMapTicks.visibleDecTicks(
            viewport = viewport,
            viewportRect = viewportRect,
            densityPx = densityPx,
            minMajorSpacingPx = minMajorSpacingPx,
        )
    }

    val hairlinePx = with(density) { 1f.toDp().toPx() }
    val majorTickLengthPx = with(density) { 9.dp.toPx() }
    val minorTickLengthPx = with(density) { 5.dp.toPx() }
    val labelGapPx = with(density) { 4.dp.toPx() }
    val labelLiftPx = with(density) { 14.dp.toPx() }
    val dashEffect = remember(densityPx) {
        PathEffect.dashPathEffect(
            intervals = floatArrayOf(2.5f * densityPx, 3.5f * densityPx),
            phase = 0f,
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Motion ticks are elapsed nanos since the animation clock started, so
        // the Double division stays precise even after long uptimes.
        val seconds = (motionTimeNanos.value / 1_000_000_000.0).toFloat()

        drawDust(
            dust = dust,
            seconds = seconds,
            motionEnabled = motionEnabled,
            dustColor = StarSpectrum.Uncategorized,
        )
        drawTickRulers(
            raTicks = raTicks,
            decTicks = decTicks,
            viewport = viewport,
            hairlinePx = hairlinePx,
            majorTickLengthPx = majorTickLengthPx,
            minorTickLengthPx = minorTickLengthPx,
            labelGapPx = labelGapPx,
            tickMuted = colors.tickMuted,
            tickStyle = tickStyle,
            textMeasurer = textMeasurer,
        )

        withTransform({
            translate(left = viewport.offset.x, top = viewport.offset.y)
            scale(scaleX = viewport.scale, scaleY = viewport.scale, pivot = Offset.Zero)
        }) {
            // The world pass is scaled; compensate so an edge never becomes
            // thinner than one physical pixel on screen (screen = world * scale).
            val minWorldStroke = hairlinePx / viewport.scale.coerceAtLeast(0.01f)
            val selectionActive = selectedBranchIds.isNotEmpty()
            val preview = dragWorld?.takeIf { draggingId != null }
            for (edge in scene.edges) {
                val dragEdge = preview != null && (edge.parentId == draggingId || edge.childId == draggingId)
                val fromWorld = if (dragEdge && edge.parentId == draggingId) preview else edge.from
                val toWorld = if (dragEdge && edge.childId == draggingId) preview else edge.to
                val edgeSelected = !selectionActive ||
                    (edge.parentId in selectedBranchIds && edge.childId in selectedBranchIds)
                val brush = when {
                    dragEdge -> Brush.linearGradient(
                        colors = listOf(
                            edge.parentColor.copy(alpha = edge.baseAlpha),
                            edge.childColor.copy(alpha = edge.baseAlpha),
                        ),
                        start = fromWorld,
                        end = toWorld,
                    )
                    selectionActive && edgeSelected -> edge.highlightBrush
                    else -> edge.brush
                }
                drawLine(
                    brush = brush,
                    start = fromWorld,
                    end = toWorld,
                    strokeWidth = max(edge.widthPx, minWorldStroke),
                    cap = StrokeCap.Round,
                    alpha = if (selectionActive && !edgeSelected) 0.30f else 1f,
                )
            }
            for (glyph in scene.stars) {
                val isDragging = preview != null && glyph.node.id == draggingId
                val world = if (isDragging) preview else glyph.world
                val emphasis = when {
                    !selectionActive -> 1f
                    glyph.node.id in selectedBranchIds -> 1f
                    else -> 0.30f
                }
                drawStarGlyph(
                    glyph = if (isDragging) movedGlyphAt(glyph, world, density.density) else glyph,
                    world = world,
                    seconds = seconds,
                    motionEnabled = motionEnabled,
                    hairlinePx = hairlinePx,
                    minWorldStroke = minWorldStroke,
                    dashEffect = dashEffect,
                    emphasis = emphasis,
                )
            }
        }

        drawConstellationLabels(
            labels = scene.labels,
            viewport = viewport,
            labelLiftPx = labelLiftPx,
            labelStyle = labelStyle,
            textMeasurer = textMeasurer,
        )

        // S3 landing feedback: one-shot light particles + parent→child light
        // thread. Frozen (not drawn) when the system asks for reduced motion.
        val effect = landingEffect
        if (effect != null && motionEnabled) {
            drawLandingEffect(
                effect = effect,
                origin = landingOrigin,
                scene = scene,
                viewport = viewport,
                hairlinePx = hairlinePx,
                densityPx = density.density,
                nowNanos = motionTimeNanos.value,
            )
        }
    }
}

/**
 * Draws the short "落笔成星" effect in screen space using the same nano clock
 * as the ambient motion. Callers only pass this while motion is enabled; the
 * pure [StarLandingTimeline] is unit-tested separately.
 */
private fun DrawScope.drawLandingEffect(
    effect: StarLandingEffect,
    origin: Offset?,
    scene: StarMapScene,
    viewport: StarMapViewport,
    hairlinePx: Float,
    densityPx: Float,
    nowNanos: Long,
) {
    val elapsed = StarLandingTimeline.elapsedMs(nowNanos, effect.startedAtNanos)
    if (StarLandingTimeline.isFinished(elapsed)) return
    val star = scene.stars.firstOrNull { it.node.id == effect.starId } ?: return
    val target = Offset(
        star.world.x * viewport.scale + viewport.offset.x,
        star.world.y * viewport.scale + viewport.offset.y,
    )
    val growth = StarLandingTimeline.growthProgress(elapsed)
    val travel = StarLandingTimeline.travelProgress(elapsed)
    val hairline = hairlinePx.coerceAtLeast(1f)
    val warm = StarSpectrum.Uncategorized

    when (effect.kind) {
        StarLandingKind.NEW_STAR -> {
            val from = origin
            if (from != null && elapsed < StarLandingTimeline.TRAVEL_MS + 180f) {
                val baseControl = Offset(
                    x = (from.x + target.x) / 2f,
                    y = (from.y + target.y) / 2f - 46f * densityPx,
                )
                if (travel > 0.02f) {
                    val steps = 18
                    var previous: Offset? = null
                    for (index in 0..steps) {
                        val fraction = travel * index / steps
                        val point = StarLandingTimeline.quadraticPoint(from, baseControl, target, fraction)
                        if (previous != null) {
                            drawLine(
                                color = warm.copy(alpha = 0.22f * (1f - 0.55f * travel)),
                                start = previous,
                                end = point,
                                strokeWidth = hairline,
                                cap = StrokeCap.Round,
                            )
                        }
                        previous = point
                    }
                }
                for (index in 0 until 11) {
                    val particleElapsed = elapsed - index * 16f
                    if (particleElapsed <= 0f) continue
                    val particleT = StarLandingTimeline.travelProgress(
                        particleElapsed.coerceAtMost(StarLandingTimeline.TRAVEL_MS),
                    )
                    if (particleT >= 1f) continue
                    val sign = if (index % 2 == 0) 1f else -1f
                    val spread = (12f + 8f * (index / 2)) * densityPx
                    val control = Offset(
                        x = baseControl.x + sign * spread * 0.35f,
                        y = baseControl.y - sign * spread,
                    )
                    val point = StarLandingTimeline.quadraticPoint(from, control, target, particleT)
                    val alpha = (sin(PI * particleT.toDouble()).toFloat().coerceIn(0f, 1f) * 0.92f)
                    drawCircle(
                        color = if (index % 3 == 0) star.coreColor else warm,
                        radius = (1.0f + 0.35f * (index % 3)) * densityPx,
                        center = point,
                        alpha = alpha,
                    )
                }
            }
        }
        StarLandingKind.REIGNITE -> {
            val coreRadiusPx = (star.node.coreRadiusDp * densityPx).coerceAtLeast(1f)
            for (index in 0 until 8) {
                val angle = 2.0 * PI * index / 8.0 + elapsed / 1000.0 * 1.4
                val orbit = (1.8f + 1.9f * travel + 0.16f * index) * coreRadiusPx
                val point = Offset(
                    x = target.x + cos(angle).toFloat() * orbit,
                    y = target.y + sin(angle).toFloat() * orbit,
                )
                drawCircle(
                    color = if (index % 2 == 0) star.coreColor else warm,
                    radius = (1.0f + 0.4f * (index % 2)) * densityPx,
                    center = point,
                    alpha = (0.55f * (1f - travel)).coerceIn(0f, 1f),
                )
            }
        }
    }

    if (growth > 0f) {
        val parent = star.node.parentId?.let { parentId ->
            scene.stars.firstOrNull { it.node.id == parentId }
        }
        if (effect.kind == StarLandingKind.NEW_STAR && parent != null) {
            val parentScreen = Offset(
                parent.world.x * viewport.scale + viewport.offset.x,
                parent.world.y * viewport.scale + viewport.offset.y,
            )
            val tip = Offset(
                x = parentScreen.x + (target.x - parentScreen.x) * growth,
                y = parentScreen.y + (target.y - parentScreen.y) * growth,
            )
            drawLine(
                color = star.coreColor.copy(alpha = 0.62f * growth),
                start = parentScreen,
                end = tip,
                strokeWidth = hairline * 1.25f,
                cap = StrokeCap.Round,
            )
        }
        if (growth < 1f) {
            drawCircle(
                color = star.color.copy(alpha = 0.42f * (1f - growth)),
                radius = (star.node.coreRadiusDp * densityPx).coerceAtLeast(1f) * (1.7f + 1.8f * growth),
                center = target,
                style = Stroke(width = hairline),
            )
        }
    }
}

private fun DrawScope.drawDust(
    dust: List<StarDust>,
    seconds: Float,
    motionEnabled: Boolean,
    dustColor: Color,
) {
    val time = if (motionEnabled) seconds else 0f
    for (star in dust) {
        val alpha = StarMapBackdrop.breathAlpha(star.alpha, time, star).coerceIn(0f, 1f)
        drawCircle(
            color = dustColor,
            radius = star.radiusDp * density,
            center = Offset(star.x * size.width, star.y * size.height),
            alpha = alpha,
        )
    }
}

private fun DrawScope.drawTickRulers(
    raTicks: List<RaTick>,
    decTicks: List<DecTick>,
    viewport: StarMapViewport,
    hairlinePx: Float,
    majorTickLengthPx: Float,
    minorTickLengthPx: Float,
    labelGapPx: Float,
    tickMuted: Color,
    tickStyle: TextStyle,
    textMeasurer: TextMeasurer,
) {
    val scale = viewport.scale
    if (scale <= 0f) return

    for (tick in raTicks) {
        val x = tick.worldX * scale + viewport.offset.x
        if (x < 0f || x > size.width) continue
        val length = if (tick.major) majorTickLengthPx else minorTickLengthPx
        drawLine(
            color = tickMuted.copy(alpha = if (tick.major) 0.11f else 0.08f),
            start = Offset(x, 0f),
            end = Offset(x, length),
            strokeWidth = hairlinePx,
        )
        val label = tick.label ?: continue
        val layout = textMeasurer.measure(label, style = tickStyle)
        val left = x + labelGapPx
        val top = majorTickLengthPx + labelGapPx
        if (left >= 0f && left + layout.size.width <= size.width - labelGapPx) {
            drawText(textLayoutResult = layout, color = tickStyle.color, topLeft = Offset(left, top))
        }
    }

    for (tick in decTicks) {
        val y = tick.worldY * scale + viewport.offset.y
        if (y < 0f || y > size.height) continue
        val length = if (tick.major) majorTickLengthPx else minorTickLengthPx
        drawLine(
            color = tickMuted.copy(alpha = if (tick.major) 0.11f else 0.08f),
            start = Offset(0f, y),
            end = Offset(length, y),
            strokeWidth = hairlinePx,
        )
        val label = tick.label ?: continue
        val layout = textMeasurer.measure(label, style = tickStyle)
        val left = majorTickLengthPx + labelGapPx
        val top = y - layout.size.height / 2f
        if (top >= 0f && top + layout.size.height <= size.height) {
            drawText(textLayoutResult = layout, color = tickStyle.color, topLeft = Offset(left, top))
        }
    }
}

private fun DrawScope.drawStarGlyph(
    glyph: StarGlyph,
    world: Offset,
    seconds: Float,
    motionEnabled: Boolean,
    hairlinePx: Float,
    minWorldStroke: Float,
    dashEffect: PathEffect,
    emphasis: Float,
) {
    val node = glyph.node
    val r = (node.coreRadiusDp * density).coerceAtLeast(1f)
    val dim = if (node.isDimmed) STAR_DIM_BRIGHTNESS else 1f

    // RAW stars breathe on a 2.5–4.5s sine, staggered by their UUID hash.
    // Motion is frozen to the phase-fixed frame when animations are disabled.
    val breathFactor = if (node.status == StarStatus.RAW) {
        val wave = sin(2.0 * PI * (seconds / glyph.breathPeriodSeconds + glyph.breathPhase)).toFloat()
        if (motionEnabled) 0.85f + 0.15f * wave else 0.95f
    } else {
        1f
    }

    // Layer 1: wide outer halo (r×3.2), radial falloff to transparent.
    drawCircle(
        brush = glyph.outerHalo,
        radius = r * 3.2f,
        center = world,
        alpha = (dim * breathFactor * emphasis).coerceIn(0f, 1f),
    )
    // Layer 2: inner halo (r×1.8).
    drawCircle(
        brush = glyph.innerHalo,
        radius = r * 1.8f,
        center = world,
        alpha = (dim * breathFactor * emphasis).coerceIn(0f, 1f),
    )
    // Layer 3: near-white core (r×0.85), softly breathing only for RAW.
    drawCircle(
        color = glyph.coreColor,
        radius = r * 0.85f,
        center = world,
        alpha = (dim * (0.92f + 0.08f * breathFactor) * emphasis).coerceIn(0f, 1f),
    )

    when (node.status.ornament()) {
        StarOrnament.NONE -> Unit
        StarOrnament.DASHED_RING_AND_ORBIT -> {
            val ringRadius = r * 1.55f
            val ringWidth = opticalRingWorldPx(density, minWorldStroke)
            drawCircle(
                color = glyph.color.copy(alpha = 0.70f),
                radius = ringRadius,
                center = world,
                alpha = dim * emphasis,
                style = Stroke(width = ringWidth, pathEffect = dashEffect),
            )
            // One slow orbiting particle (8–12s), static phase when motion is off.
            val orbitAngle = 2.0 * PI * (seconds / glyph.orbitPeriodSeconds + glyph.orbitPhase)
            val orbitRadius = r * 1.85f
            val particle = Offset(
                x = world.x + cos(orbitAngle).toFloat() * orbitRadius,
                y = world.y + sin(orbitAngle).toFloat() * orbitRadius,
            )
            drawCircle(
                color = glyph.coreColor,
                radius = max(0.75f * density, hairlinePx * 0.5f),
                center = particle,
                alpha = dim * emphasis,
            )
        }
        StarOrnament.SOLID_RING_AND_SPIKES -> {
            val ringWidth = opticalRingWorldPx(density, minWorldStroke)
            drawCircle(
                color = glyph.color.copy(alpha = 0.72f),
                radius = r * 1.6f,
                center = world,
                alpha = dim * emphasis,
                style = Stroke(width = ringWidth),
            )
            val spike = r * 2.1f
            val spikeWidth = opticalSpikeWorldPx(density, minWorldStroke)
            drawLine(
                color = glyph.coreColor,
                start = Offset(world.x - spike, world.y),
                end = Offset(world.x + spike, world.y),
                strokeWidth = spikeWidth,
                cap = StrokeCap.Round,
                alpha = dim * emphasis * 0.85f,
            )
            drawLine(
                color = glyph.coreColor,
                start = Offset(world.x, world.y - spike),
                end = Offset(world.x, world.y + spike),
                strokeWidth = spikeWidth,
                cap = StrokeCap.Round,
                alpha = dim * emphasis * 0.85f,
            )
        }
    }
}

/** Re-centres the cached halos when a star is being dragged to a preview position. */
private fun movedGlyphAt(glyph: StarGlyph, world: Offset, densityPx: Float): StarGlyph {
    val density = densityPx.coerceAtLeast(0.1f)
    val r = (glyph.node.coreRadiusDp * density).coerceAtLeast(1f)
    return glyph.copy(
        world = world,
        outerHalo = Brush.radialGradient(
            colors = listOf(glyph.color.copy(alpha = STAR_HALO_OUTER_ALPHA), glyph.color.copy(alpha = 0f)),
            center = world,
            radius = r * STAR_HALO_OUTER_RADIUS_MULTIPLIER,
        ),
        innerHalo = Brush.radialGradient(
            colors = listOf(glyph.color.copy(alpha = STAR_HALO_INNER_ALPHA), glyph.color.copy(alpha = 0f)),
            center = world,
            radius = r * STAR_HALO_INNER_RADIUS_MULTIPLIER,
        ),
    )
}

private fun DrawScope.drawConstellationLabels(
    labels: List<StarMapLabel>,
    viewport: StarMapViewport,
    labelLiftPx: Float,
    labelStyle: TextStyle,
    textMeasurer: TextMeasurer,
) {
    if (labels.isEmpty()) return
    val scale = viewport.scale
    val offset = viewport.offset
    for (label in labels) {
        val centerX = label.world.x * scale + offset.x
        val centerY = label.world.y * scale + offset.y
        val layout = textMeasurer.measure(label.text, style = labelStyle)
        val left = centerX - layout.size.width / 2f
        val top = centerY - labelLiftPx - layout.size.height
        if (left + layout.size.width < 0f || left > size.width) continue
        if (top + layout.size.height < 0f || top > size.height) continue
        drawText(
            textLayoutResult = layout,
            color = labelStyle.color,
            topLeft = Offset(left, top),
        )
    }
}
