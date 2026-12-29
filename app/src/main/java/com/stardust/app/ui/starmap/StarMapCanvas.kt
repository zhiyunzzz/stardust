package com.stardust.app.ui.starmap

import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.stardust.app.core.status.StarStatusIcon
import com.stardust.app.core.theme.StarGlyphShape
import com.stardust.app.core.theme.StarLinePattern
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.core.theme.StarfieldParams
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.LocalStardustStarfieldParams
import com.stardust.app.ui.theme.LocalStardustThemeSpec
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import com.stardust.app.ui.theme.paletteFromThemeSpec
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * S8a single star-map renderer used by the star map, focus stage and timelapse.
 *
 * Draw order: L0 grain + L1 dark stars (fixed-screen, parallax, zoom-damped)
 * → celestial rulers → world-space links → flat maturity glyphs → labels.
 * The world pass uses exactly `translate(offset) → scale(scale, pivot = Zero)`;
 * world coordinates are physical px. No halo, breathing, orbit particles,
 * near-white cores, dust or landing light effects are drawn here.
 *
 * Resources, the scene and dash effects are created in composition and cached
 * by configuration. The draw lambda only issues leaf draw calls and never
 * builds a scene, brush, path or particle list.
 */
@Composable
internal fun StarMapCanvas(
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    viewport: StarMapViewport,
    canvasSize: IntSize,
    modifier: Modifier = Modifier,
    selectedBranchIds: Set<String> = emptySet(),
    selectedStarId: String? = null,
    motifIds: Set<String> = emptySet(),
    peerMotifIds: Set<String> = emptySet(),
    whisperIds: Set<String> = emptySet(),
    idleStarAlpha: Float = 1f,
    idleEdgeAlpha: Float = 1f,
    unselectedStarAlpha: Float = 0.30f,
    unselectedEdgeAlpha: Float = 0.30f,
    peerMotifAlpha: Float = 0.72f,
    draggingId: String? = null,
    dragWorld: Offset? = null,
    dragTarget: StarDragTargetOverlay? = null,
    snapConfirmation: StarSnapConfirmation? = null,
    nightVisionStars: Boolean = false,
    systemMode: StarfieldSystemMode,
    starfieldParams: StarfieldParams? = null,
    viewportState: State<StarMapViewport>? = null,
    develop: StarMapDevelopFlight? = null,
    ambientNanos: State<Long>? = null,
    statusColors: Map<StarStatus, Color> = emptyMap(),
    statusIcons: Map<StarStatus, StarStatusIcon> = emptyMap(),
    customStarVisuals: Map<String, Pair<Color, StarStatusIcon>> = emptyMap(),
) {
    // Live gesture surfaces pass a State so only this canvas invalidates on
    // pan; static callers (focus stage / replay) keep the plain viewport.
    val camera = viewportState?.value ?: viewport
    val colors = StardustTheme.colors
    val themeSpec = LocalStardustThemeSpec.current
    val resolvedParams = starfieldParams ?: LocalStardustStarfieldParams.current ?: StarfieldParams.Default
    val effectiveNightVision = nightVisionStars || colors.isNightVision
    val nightPalette = remember(colors, themeSpec) {
        if (colors.isNightVision) {
            colors
        } else {
            themeSpec?.let { paletteFromThemeSpec(it, nightVision = true) } ?: NightVisionPalette
        }
    }
    // Starting directly in night vision (active session restoration or a
    // night-vision theme) must not replay the fade. Toggles animate 320 ms in
    // and 240 ms out, then settle back on the cached endpoint palette.
    val nightFraction = remember {
        Animatable(if (effectiveNightVision && !colors.isNightVision) 1f else 0f)
    }
    LaunchedEffect(colors.isNightVision, nightVisionStars, systemMode.animatorEnabled) {
        if (colors.isNightVision) {
            nightFraction.snapTo(0f)
            return@LaunchedEffect
        }
        val target = if (nightVisionStars) 1f else 0f
        if (nightFraction.value == target) return@LaunchedEffect
        if (!systemMode.animatorEnabled) {
            nightFraction.snapTo(target)
        } else {
            val duration = if (target > nightFraction.value) {
                StardustMotionSpec.NightVision
            } else {
                StardustMotionSpec.NightVisionOut
            }
            nightFraction.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = duration, easing = StardustMotionSpec.NightFade),
            )
        }
    }
    val nightProgress = if (colors.isNightVision) 1f else nightFraction.value
    // Target ownership ticks are crisp by default. With motion allowed, the
    // frame only fades between owners; reduced-motion snaps it in one frame.
    val targetAlpha = remember { Animatable(0f) }
    LaunchedEffect(dragTarget?.targetId, dragTarget?.valid, systemMode.motionEnabled) {
        if (dragTarget == null) {
            if (systemMode.motionEnabled) {
                targetAlpha.animateTo(0f, tween(durationMillis = 80))
            } else {
                targetAlpha.snapTo(0f)
            }
        } else if (!systemMode.motionEnabled) {
            targetAlpha.snapTo(1f)
        } else if (targetAlpha.value <= 0.001f) {
            targetAlpha.animateTo(1f, tween(durationMillis = 120))
        } else {
            targetAlpha.snapTo(1f)
        }
    }
    // The persisted-attach confirmation is a static tick, not a glow. It holds
    // briefly under reduced motion and otherwise retires by alpha alone.
    val snapAlpha = remember { Animatable(0f) }
    LaunchedEffect(snapConfirmation?.token, systemMode.motionEnabled) {
        if (snapConfirmation == null) return@LaunchedEffect
        snapAlpha.snapTo(1f)
        if (systemMode.motionEnabled) {
            snapAlpha.animateTo(0f, tween(durationMillis = 280))
        } else {
            delay(180L)
            snapAlpha.snapTo(0f)
        }
    }
    val scenePalette = remember(colors, nightPalette, nightProgress) {
        when {
            colors.isNightVision -> colors
            nightProgress <= 0f -> colors
            nightProgress >= 1f -> nightPalette
            else -> nightVisionBlendPalette(colors, nightPalette, nightProgress)
        }
    }
    val density = LocalDensity.current
    val densityPx = density.density
    val normalTuning = remember(resolvedParams, systemMode) {
        StarfieldMath.tuning(
            params = resolvedParams,
            motionEnabled = systemMode.animatorEnabled,
            powerSaveMode = systemMode.powerSaveMode,
            nightVision = false,
        )
    }
    val nightTuning = remember(resolvedParams, systemMode) {
        StarfieldMath.tuning(
            params = resolvedParams,
            motionEnabled = systemMode.animatorEnabled,
            powerSaveMode = systemMode.powerSaveMode,
            nightVision = true,
        )
    }
    val normalResources = rememberStarfieldResources(
        densityPx = densityPx,
        params = resolvedParams,
        tuning = normalTuning,
        normalColor = colors.starUncategorized,
        nightColor = NightVisionStarBase,
    )
    val nightResources = rememberStarfieldResources(
        densityPx = densityPx,
        params = resolvedParams,
        tuning = nightTuning,
        normalColor = colors.starUncategorized,
        nightColor = NightVisionStarBase,
    )
    val textMeasurer = rememberTextMeasurer(cacheSize = 48)

    val scene = remember(
        snapshot,
        categories,
        scenePalette,
        densityPx,
        resolvedParams,
        statusColors,
        motifIds,
        statusIcons,
        customStarVisuals,
        whisperIds,
    ) {
        buildStarMapScene(
            snapshot = snapshot,
            categories = categories,
            palette = scenePalette,
            densityPx = densityPx,
            params = resolvedParams,
            statusColors = statusColors,
            motifIds = motifIds,
            statusIcons = statusIcons,
            customStarVisuals = customStarVisuals,
            whisperIds = whisperIds,
        )
    }
    // Monotonic selection blend so idle-dimmed backdrops (focus stage) brighten
    // the selected star and its linked branch smoothly and restore on dismiss.
    val selectionBlend = remember { Animatable(if (selectedBranchIds.isNotEmpty()) 1f else 0f) }
    var retainedBranchIds by remember { mutableStateOf(selectedBranchIds) }
    var retainedPeerMotifIds by remember { mutableStateOf(peerMotifIds) }
    LaunchedEffect(selectedBranchIds, peerMotifIds, systemMode.motionEnabled) {
        if (selectedBranchIds.isNotEmpty()) {
            retainedBranchIds = selectedBranchIds
            retainedPeerMotifIds = peerMotifIds
            if (!systemMode.motionEnabled) {
                selectionBlend.snapTo(1f)
            } else if (selectionBlend.value < 1f) {
                selectionBlend.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = StardustMotionSpec.TypeSwap,
                        easing = StardustMotionSpec.Detent,
                    ),
                )
            }
        } else {
            if (!systemMode.motionEnabled) {
                selectionBlend.snapTo(0f)
                retainedBranchIds = emptySet()
                retainedPeerMotifIds = emptySet()
            } else if (selectionBlend.value > 0f) {
                selectionBlend.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = StardustMotionSpec.FocusOut,
                        easing = StardustMotionSpec.Detent,
                    ),
                )
                retainedBranchIds = emptySet()
                retainedPeerMotifIds = emptySet()
            } else {
                retainedBranchIds = emptySet()
                retainedPeerMotifIds = emptySet()
            }
        }
    }
    // Monotonic sweep reveal/retract for the lower motif arc on single-star
    // toggles (shared geometry and timing across main map and focus stage).
    val previousMotifIds = remember { mutableStateOf(motifIds) }
    var motifAnimStarId by remember { mutableStateOf<String?>(null) }
    var motifAnimRemoving by remember { mutableStateOf(false) }
    val motifAnimFraction = remember { Animatable(1f) }
    LaunchedEffect(motifIds, systemMode.motionEnabled) {
        if (!systemMode.motionEnabled) {
            // Reduced motion always lands on the settled arc, including when
            // the system setting flips while a sweep is in flight.
            previousMotifIds.value = motifIds
            motifAnimStarId = null
            motifAnimRemoving = false
            motifAnimFraction.snapTo(1f)
            return@LaunchedEffect
        }
        val prev = previousMotifIds.value
        previousMotifIds.value = motifIds
        if (prev == motifIds) return@LaunchedEffect
        val added = motifIds - prev
        val removed = prev - motifIds
        when {
            added.size == 1 && removed.isEmpty() -> {
                val targetId = added.single()
                motifAnimStarId = targetId
                motifAnimRemoving = false
                motifAnimFraction.snapTo(0f)
                motifAnimFraction.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = StardustMotionSpec.OptionTick,
                        easing = StardustMotionSpec.Detent,
                    ),
                )
                if (motifAnimStarId == targetId) motifAnimStarId = null
            }
            removed.size == 1 && added.isEmpty() -> {
                val targetId = removed.single()
                motifAnimStarId = targetId
                motifAnimRemoving = true
                motifAnimFraction.snapTo(1f)
                motifAnimFraction.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = StardustMotionSpec.OptionTick,
                        easing = StardustMotionSpec.Detent,
                    ),
                )
                if (motifAnimStarId == targetId) {
                    motifAnimStarId = null
                    motifAnimRemoving = false
                    motifAnimFraction.snapTo(1f)
                }
            }
            else -> {
                motifAnimStarId = null
                motifAnimRemoving = false
                motifAnimFraction.snapTo(1f)
            }
        }
    }
    val motifArcBaseColor = remember(scenePalette) { StarMarkerArcs.motifColorFor(scenePalette) }
    val labelStyle: TextStyle = remember(scenePalette) {
        StardustType.constellationLabel.copy(color = scenePalette.textSecondary.copy(alpha = 0.58f))
    }
    val tickStyle: TextStyle = remember(scenePalette) {
        StardustType.celestialTick.copy(color = scenePalette.tickMuted)
    }
    // All ruler/constellation text is laid out here, keyed by style/palette and
    // scene content. Pan and pinch frames only call drawText on these results.
    val tickLayouts = remember(tickStyle, textMeasurer, densityPx) {
        buildTickLayouts(textMeasurer, tickStyle)
    }
    val labelLayouts = remember(scene.labels, labelStyle, textMeasurer, densityPx) {
        buildLabelLayouts(textMeasurer, labelStyle, scene.labels)
    }
    // One slot per constellation label plus the selected star's short title.
    val labelScratch = remember(scene.labels.size) {
        LabelAabbScratch(scene.labels.size + 1)
    }

    val viewportRect = remember(canvasSize) {
        Rect(0f, 0f, canvasSize.width.toFloat(), canvasSize.height.toFloat())
    }
    // Sparse at the default camera (whole-hour short labels), denser on zoom.
    val minMajorSpacingPx = with(density) { 72.dp.toPx() }
    val tickScale = camera.scale.takeIf { it > 0f && it.isFinite() } ?: 0f
    val tickDensity = if (tickScale > 0f && densityPx > 0f && densityPx.isFinite()) densityPx else 0f

    // Cache the visible ruler ticks by coarse camera windows instead of by the
    // raw viewport. A slow pan crosses a window boundary only every few hours
    // (RA) or 30 degrees (Dec), so pan frames reuse the same immutable lists.
    var raWindowStart = 1
    var raWindowEnd = 0
    if (tickDensity > 0f && viewportRect.width > 0f) {
        val worldLeft = (viewportRect.left - camera.offset.x) / tickScale
        val worldRight = (viewportRect.right - camera.offset.x) / tickScale
        val hourLeft = StarMapTicks.raHoursAt(worldLeft, tickDensity)
        val hourRight = StarMapTicks.raHoursAt(worldRight, tickDensity)
        if (hourLeft.isFinite() && hourRight.isFinite()) {
            raWindowStart = floor(hourLeft / RA_TICK_WINDOW_HOURS).toInt() * RA_TICK_WINDOW_HOURS
            raWindowEnd = ceil(hourRight / RA_TICK_WINDOW_HOURS).toInt() * RA_TICK_WINDOW_HOURS
        }
    }
    val raTicks = remember(raWindowStart, raWindowEnd, tickScale, tickDensity) {
        if (raWindowStart > raWindowEnd || tickScale <= 0f || tickDensity <= 0f) {
            emptyList()
        } else {
            val windowWidthPx = (raWindowEnd - raWindowStart) *
                StarMapTicks.DP_PER_RA_HOUR * tickDensity * tickScale
            val firstWorldX = (raWindowStart - 12f) * StarMapTicks.DP_PER_RA_HOUR * tickDensity
            StarMapTicks.visibleRaTicks(
                viewport = StarMapViewport(
                    offset = Offset(-firstWorldX * tickScale, 0f),
                    scale = tickScale,
                ),
                viewportRect = Rect(0f, 0f, windowWidthPx.coerceAtLeast(1f), 1f),
                densityPx = tickDensity,
                minMajorSpacingPx = minMajorSpacingPx,
            )
        }
    }

    var decWindowStart = 6
    var decWindowEnd = 0
    if (tickDensity > 0f && viewportRect.height > 0f) {
        val worldTop = (viewportRect.top - camera.offset.y) / tickScale
        val worldBottom = (viewportRect.bottom - camera.offset.y) / tickScale
        val topDeg = StarMapTicks.decDegreesAt(worldTop, tickDensity)
        val bottomDeg = StarMapTicks.decDegreesAt(worldBottom, tickDensity)
        if (topDeg.isFinite() && bottomDeg.isFinite()) {
            val minDeg = maxOf(StarMapTicks.DEC_MIN_DEGREES.toFloat(), minOf(topDeg, bottomDeg))
            val maxDeg = minOf(StarMapTicks.DEC_MAX_DEGREES.toFloat(), maxOf(topDeg, bottomDeg))
            if (minDeg <= maxDeg) {
                decWindowStart = (floor(minDeg / DEC_TICK_WINDOW_DEGREES).toInt() * DEC_TICK_WINDOW_DEGREES)
                    .coerceAtLeast(StarMapTicks.DEC_MIN_DEGREES)
                decWindowEnd = (ceil(maxDeg / DEC_TICK_WINDOW_DEGREES).toInt() * DEC_TICK_WINDOW_DEGREES)
                    .coerceAtMost(StarMapTicks.DEC_MAX_DEGREES)
            }
        }
    }
    val decTicks = remember(decWindowStart, decWindowEnd, tickScale, tickDensity) {
        if (decWindowStart > decWindowEnd || tickScale <= 0f || tickDensity <= 0f) {
            emptyList()
        } else {
            val topWorldY = -(decWindowEnd / StarMapTicks.DEGREES_PER_DP) * tickDensity
            val bottomWorldY = -(decWindowStart / StarMapTicks.DEGREES_PER_DP) * tickDensity
            StarMapTicks.visibleDecTicks(
                viewport = StarMapViewport(
                    offset = Offset(0f, -topWorldY * tickScale),
                    scale = tickScale,
                ),
                viewportRect = Rect(
                    0f,
                    0f,
                    1f,
                    ((bottomWorldY - topWorldY) * tickScale).coerceAtLeast(1f),
                ),
                densityPx = tickDensity,
                minMajorSpacingPx = minMajorSpacingPx,
            )
        }
    }

    val hairlinePx = with(density) { 1f.toDp().toPx() }
    val labelLiftPx = with(density) { 14.dp.toPx() }
    val labelAvoidGapPx = with(density) { LABEL_AVOID_GAP_DP.dp.toPx() }
    val selectedGlyph = remember(scene, selectedStarId) {
        selectedStarId?.let { id -> scene.stars.firstOrNull { it.node.id == id } }
    }
    val selectedLabelStyle = remember(scenePalette) {
        StardustType.starShortTitle.copy(
            color = scenePalette.textPrimary,
            fontFeatureSettings = "tnum",
        )
    }
    val selectedLabelText = selectedGlyph?.let { "${it.node.shortTitle} · n=${it.node.descendantCount}" }
    val selectedLabelLayout = remember(selectedLabelText, selectedLabelStyle, textMeasurer, densityPx) {
        selectedLabelText?.let { textMeasurer.measure(it, style = selectedLabelStyle) }
    }
    val tickLines = remember(hairlinePx, scenePalette.tickMuted, densityPx, canvasSize) {
        TickLineBatch(
            hairlinePx = hairlinePx,
            tickMuted = scenePalette.tickMuted,
            densityPx = densityPx,
            canvasSize = canvasSize,
        )
    }

    val linkLineStyle = remember(resolvedParams.linkPattern, resolvedParams.linkWidthDp, densityPx) {
        CachedLineStyles(
            pattern = resolvedParams.linkPattern,
            nominalWidthPx = max(resolvedParams.linkWidthDp * densityPx, 0.25f),
        )
    }
    val secondaryLinkLineStyle = remember(
        resolvedParams.linkPattern,
        resolvedParams.linkWidthDp,
        densityPx,
    ) {
        CachedLineStyles(
            pattern = resolvedParams.linkPattern,
            nominalWidthPx = max(
                resolvedParams.linkWidthDp * LINK_SECONDARY_WIDTH_FACTOR * densityPx,
                0.25f,
            ),
        )
    }
    val orbitLineStyle = remember(resolvedParams.orbitPattern, resolvedParams.orbitWidthDp, densityPx) {
        CachedLineStyles(
            pattern = resolvedParams.orbitPattern,
            nominalWidthPx = resolvedParams.orbitWidthDp * densityPx,
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawStarfieldBackground(
            normalResources = normalResources,
            nightResources = nightResources,
            normalTuning = normalTuning,
            nightTuning = nightTuning,
            viewport = camera,
            nightFraction = nightProgress,
        )
        drawTickRulers(
            raTicks = raTicks,
            decTicks = decTicks,
            viewport = camera,
            densityPx = densityPx,
            tickLayouts = tickLayouts,
            tickLines = tickLines,
        )

        withTransform({
            translate(left = camera.offset.x, top = camera.offset.y)
            scale(scaleX = camera.scale, scaleY = camera.scale, pivot = Offset.Zero)
        }) {
            val scale = camera.scale.coerceAtLeast(0.01f)
            val dragHairlineWorldPx = StarDragPolicy.overlayHairlineWorldPx(scale)
            val primaryLinkStroke = linkLineStyle.strokeFor(scale)
            val secondaryLinkStroke = secondaryLinkLineStyle.strokeFor(scale)
            val orbitStroke = orbitLineStyle.strokeFor(scale)
            val markerStroke = Stroke(
                width = StarMarkerArcs.strokeWidthWorldPx(hairlinePx, densityPx, scale),
                cap = StrokeCap.Butt,
            )
            val effectiveBranchIds = if (selectedBranchIds.isNotEmpty()) selectedBranchIds else retainedBranchIds
            val effectivePeerMotifIds = if (selectedBranchIds.isNotEmpty()) peerMotifIds else retainedPeerMotifIds
            val currentSelectionProgress = selectionBlend.value
            val selectionActive = effectiveBranchIds.isNotEmpty() && currentSelectionProgress > 0f
            val animMotifId = motifAnimStarId
            val animMotifRemoving = motifAnimRemoving
            val animMotifProgress = motifAnimFraction.value
            val preview = dragWorld?.takeIf { draggingId != null }
            // S9 darkroom develop: while a star is landing, its glyph brightens
            // from a dim ember instead of hard-cutting in. Only the developing
            // star is affected; the ambient frame clock is read only when a
            // flight is actually active, so idle frames never invalidate here.
            val dev = develop
            val devNanos = ambientNanos
            val devAlpha = if (dev != null && devNanos != null) {
                StarMapDevelop.starAlpha(
                    StarMapDevelop.progress(
                        StarMapDevelop.elapsedMs(devNanos.value, dev.startedAtNanos),
                    ),
                )
            } else {
                1f
            }
            for (edge in scene.edges) {
                val dragPreview = preview
                val dragEdge = dragPreview != null &&
                    (edge.parentId == draggingId || edge.childId == draggingId)
                val fromWorld: Offset
                val toWorld: Offset
                var endpointsValid = true
                if (dragPreview != null &&
                    (edge.parentId == draggingId || edge.childId == draggingId)
                ) {
                    // Live drag: re-trim from the raw centres so the moving glyph
                    // never carries its old overhang. Primitive math only.
                    val rawFrom = if (edge.parentId == draggingId) dragPreview else edge.fromCenter
                    val rawTo = if (edge.childId == draggingId) dragPreview else edge.toCenter
                    val dx = rawTo.x - rawFrom.x
                    val dy = rawTo.y - rawFrom.y
                    val distSq = dx * dx + dy * dy
                    val minLength = edge.fromInsetPx + edge.toInsetPx
                    if (distSq > minLength * minLength) {
                        val invDistance = 1f / sqrt(distSq)
                        fromWorld = Offset(
                            rawFrom.x + dx * invDistance * edge.fromInsetPx,
                            rawFrom.y + dy * invDistance * edge.fromInsetPx,
                        )
                        toWorld = Offset(
                            rawTo.x - dx * invDistance * edge.toInsetPx,
                            rawTo.y - dy * invDistance * edge.toInsetPx,
                        )
                    } else {
                        endpointsValid = false
                        fromWorld = edge.from
                        toWorld = edge.to
                    }
                } else {
                    fromWorld = edge.from
                    toWorld = edge.to
                }
                if (endpointsValid) {
                    val edgeStroke = if (edge.tier == StarMapEdgeTier.PRIMARY) {
                        primaryLinkStroke
                    } else {
                        secondaryLinkStroke
                    }
                    val edgeSelected = !selectionActive ||
                        (edge.parentId in effectiveBranchIds && edge.childId in effectiveBranchIds)
                    val emphasis = StarMarkerArcs.resolveEdgeEmphasis(
                        edgeSelected = edgeSelected,
                        hasSelection = selectionActive,
                        selectionProgress = currentSelectionProgress,
                        idleAlpha = idleEdgeAlpha,
                        unselectedAlpha = unselectedEdgeAlpha,
                    )
                    // Pre-bucketed cached stroke: screen thickness is always
                    // >= max(widthDp * density * s, 1 physical px).
                    val worldWidth = edgeStroke.width
                    if (dragEdge) {
                        drawLine(
                            color = edge.parentColor,
                            start = fromWorld,
                            end = toWorld,
                            strokeWidth = worldWidth,
                            cap = StrokeCap.Round,
                            pathEffect = edgeStroke.pathEffect,
                            alpha = (edge.baseAlpha * emphasis).coerceIn(0f, 1f),
                        )
                    } else {
                        val brush = when {
                            selectionActive && edgeSelected -> edge.highlightBrush
                            else -> edge.brush
                        }
                        drawLine(
                            brush = brush,
                            start = fromWorld,
                            end = toWorld,
                            strokeWidth = worldWidth,
                            cap = StrokeCap.Round,
                            pathEffect = edgeStroke.pathEffect,
                            alpha = emphasis,
                        )
                    }
                }
            }
            for (glyph in scene.stars) {
                val isDragging = preview != null && glyph.node.id == draggingId
                val world = if (isDragging) preview else glyph.world
                val emphasis = StarMarkerArcs.resolveStarEmphasis(
                    starId = glyph.node.id,
                    selectedBranchIds = effectiveBranchIds,
                    peerMotifIds = effectivePeerMotifIds,
                    selectionProgress = currentSelectionProgress,
                    idleAlpha = idleStarAlpha,
                    unselectedAlpha = unselectedStarAlpha,
                    peerMotifAlpha = peerMotifAlpha,
                )
                val isAnimatingMotif = animMotifId != null && glyph.node.id == animMotifId
                val motifSweepFraction = if (isAnimatingMotif) animMotifProgress else 1f
                val effectiveMotifColor = when {
                    glyph.motifColor != null -> glyph.motifColor
                    isAnimatingMotif && animMotifRemoving && animMotifProgress > 0f -> motifArcBaseColor
                    else -> null
                }
                drawStarGlyph(
                    glyph = glyph,
                    world = world,
                    orbitStroke = orbitStroke,
                    markerStroke = markerStroke,
                    densityPx = densityPx,
                    markerArcColor = motifArcBaseColor,
                    emphasis = emphasis,
                    revealAlpha = if (dev != null && glyph.node.id == dev.starId) devAlpha else 1f,
                    motifColorOverride = effectiveMotifColor,
                    motifSweepFraction = motifSweepFraction,
                )
            }
            selectedGlyph?.let { selected ->
                val world = if (preview != null && selected.node.id == draggingId) {
                    preview
                } else {
                    selected.world
                }
                val ringRadius = selected.radiusPx + 7f * densityPx
                val ringStroke = Stroke(width = hairlinePx / scale, cap = StrokeCap.Butt)
                for (quarter in 0 until 4) {
                    drawArc(
                        color = scenePalette.accentPrimary.copy(alpha = 0.86f),
                        startAngle = quarter * 90f + 12f,
                        sweepAngle = 66f,
                        useCenter = false,
                        topLeft = Offset(world.x - ringRadius, world.y - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = ringStroke,
                    )
                }
            }
            val overlay = dragTarget
            val overlayAlpha = targetAlpha.value
            if (preview != null && overlay != null && overlayAlpha > 0.001f) {
                // Drag previews are instrument hairlines: one physical pixel at
                // any camera scale, converted back to world units for the layer.
                val targetStroke = Stroke(width = dragHairlineWorldPx, cap = StrokeCap.Butt)
                if (overlay.valid) {
                    drawCircle(
                        color = scenePalette.accentPrimary.copy(alpha = 0.72f * overlayAlpha),
                        radius = overlay.radiusPx,
                        center = overlay.world,
                        style = targetStroke,
                    )
                    val source = scene.stars.firstOrNull { it.node.id == draggingId }
                    if (source != null) {
                        val dx = overlay.world.x - preview.x
                        val dy = overlay.world.y - preview.y
                        val distance = sqrt(dx * dx + dy * dy)
                        val startInset = source.radiusPx + 3f * densityPx
                        val endInset = overlay.radiusPx + 3f * densityPx
                        if (distance > startInset + endInset) {
                            val invDistance = 1f / distance
                            drawLine(
                                color = scenePalette.accentPrimary.copy(alpha = 0.52f * overlayAlpha),
                                start = Offset(
                                    preview.x + dx * invDistance * startInset,
                                    preview.y + dy * invDistance * startInset,
                                ),
                                end = Offset(
                                    overlay.world.x - dx * invDistance * endInset,
                                    overlay.world.y - dy * invDistance * endInset,
                                ),
                                strokeWidth = dragHairlineWorldPx,
                                cap = StrokeCap.Butt,
                            )
                        }
                    }
                } else {
                    for (quarter in 0 until 4) {
                        drawArc(
                            color = scenePalette.textSecondary.copy(alpha = 0.42f * overlayAlpha),
                            startAngle = quarter * 90f + 12f,
                            sweepAngle = 66f,
                            useCenter = false,
                            topLeft = Offset(
                                overlay.world.x - overlay.radiusPx,
                                overlay.world.y - overlay.radiusPx,
                            ),
                            size = Size(overlay.radiusPx * 2f, overlay.radiusPx * 2f),
                            style = targetStroke,
                        )
                    }
                }
            }
            val confirmation = snapConfirmation
            val confirmationAlpha = snapAlpha.value
            if (confirmation != null && confirmationAlpha > 0.001f) {
                drawCircle(
                    color = scenePalette.accentPrimary.copy(alpha = 0.52f * confirmationAlpha),
                    radius = confirmation.radiusPx,
                    center = confirmation.world,
                    style = Stroke(width = dragHairlineWorldPx, cap = StrokeCap.Butt),
                )
            }
        }

        // Selected short title claims its slot first; constellation labels shift
        // upward (at most three times) or hide for this frame when they collide.
        labelScratch.clear()
        val selected = selectedGlyph
        val layout = selectedLabelLayout
        val selectedWorld = selected?.let { glyph ->
            dragWorld
                ?.takeIf { draggingId != null && glyph.node.id == draggingId }
                ?: glyph.world
        }
        var selectedLeft = 0f
        var selectedTop = 0f
        if (selected != null && selectedWorld != null && layout != null) {
            val scale = camera.scale.coerceAtLeast(0.01f)
            val anchorX = selectedWorld.x * scale + camera.offset.x
            val anchorY = selectedWorld.y * scale + camera.offset.y
            val ringPx = selected.radiusPx * scale + 10f * densityPx
            val endX = anchorX + ringPx + 16f * densityPx
            val endY = anchorY - 10f * densityPx
            selectedLeft = (endX + 4f * densityPx)
                .coerceAtMost(size.width - layout.size.width - 4f)
                .coerceAtLeast(4f)
            selectedTop = (endY - layout.size.height / 2f)
                .coerceIn(4f, (size.height - layout.size.height - 4f).coerceAtLeast(4f))
            labelScratch.add(
                selectedLeft,
                selectedTop,
                selectedLeft + layout.size.width,
                selectedTop + layout.size.height,
            )
        }
        drawConstellationLabels(
            labels = scene.labels,
            viewport = camera,
            labelLiftPx = labelLiftPx,
            labelLayouts = labelLayouts,
            occupied = labelScratch,
            avoidGapPx = labelAvoidGapPx,
        )
        if (selected != null && selectedWorld != null && layout != null) {
            val scale = camera.scale.coerceAtLeast(0.01f)
            val anchorX = selectedWorld.x * scale + camera.offset.x
            val anchorY = selectedWorld.y * scale + camera.offset.y
            val ringPx = selected.radiusPx * scale + 10f * densityPx
            val start = Offset(anchorX + ringPx, anchorY)
            val end = Offset(anchorX + ringPx + 16f * densityPx, anchorY - 10f * densityPx)
            drawLine(
                color = scenePalette.accentPrimary.copy(alpha = 0.72f),
                start = start,
                end = end,
                strokeWidth = hairlinePx,
                cap = StrokeCap.Round,
            )
            drawText(textLayoutResult = layout, topLeft = Offset(selectedLeft, selectedTop))
        }
    }
}

private const val WIDTH_BUCKETS_PER_PX = 16f
private const val MAX_CLAMP_WORLD_WIDTH = 1f / StarfieldMath.MIN_ZOOM

/**
 * Finite 1/16-world-px width buckets for one configured line style. Every
 * possible zoom in the viewport policy selects an existing [Stroke] (and its
 * dash [PathEffect]) from this array; zooming never creates native objects.
 * The bucket is rounded up, so the 1 physical px floor is never undershot.
 */
private class CachedLineStyles(
    pattern: StarLinePattern,
    private val nominalWidthPx: Float,
) {
    private val minBucket = ceil(nominalWidthPx.coerceAtLeast(0.01f) * WIDTH_BUCKETS_PER_PX)
        .toInt()
        .coerceAtLeast(1)
    private val maxBucket = maxOf(
        minBucket,
        ceil(MAX_CLAMP_WORLD_WIDTH * WIDTH_BUCKETS_PER_PX).toInt(),
    )
    private val strokes: Array<Stroke> = Array(maxBucket - minBucket + 1) { offset ->
        val bucket = minBucket + offset
        val width = bucket / WIDTH_BUCKETS_PER_PX
        val effect = if (pattern == StarLinePattern.SOLID) {
            null
        } else {
            PathEffect.dashPathEffect(
                intervals = StarfieldMath.linePatternIntervals(pattern, width),
                phase = 0f,
            )
        }
        Stroke(width = width, cap = StrokeCap.Round, pathEffect = effect)
    }

    /** Called from the draw lambda; must stay allocation-free. */
    fun strokeFor(scale: Float): Stroke {
        val requested = max(nominalWidthPx, 1f / scale.coerceAtLeast(StarfieldMath.MIN_ZOOM))
        val bucket = ceil(requested * WIDTH_BUCKETS_PER_PX)
            .toInt()
            .coerceIn(minBucket, maxBucket)
        return strokes[bucket - minBucket]
    }
}

private const val RA_TICK_WINDOW_HOURS = 6
private const val DEC_TICK_WINDOW_DEGREES = 30
private const val MAX_BATCHED_TICK_LINES = 512
private const val MICRO_GRID_SPACING_DP = 56f

/**
 * Measures every label the celestial rulers can emit once per style/palette.
 * The set is finite (24 short RA + 24 full RA + 31 Dec values), so pan and
 * pinch frames only look up an existing layout and never invoke the measurer.
 */
private fun buildTickLayouts(
    textMeasurer: TextMeasurer,
    style: TextStyle,
): Map<String, TextLayoutResult> = buildMap {
    for (hour in 0 until StarMapTicks.HOURS_PER_DAY) {
        val short = StarMapTicks.formatRaShort(hour)
        put(short, textMeasurer.measure(short, style = style))
        val full = StarMapTicks.formatRa(hour.toFloat())
        put(full, textMeasurer.measure(full, style = style))
    }
    var deg = StarMapTicks.DEC_MIN_DEGREES
    while (deg <= StarMapTicks.DEC_MAX_DEGREES) {
        val label = StarMapTicks.formatDec(deg.toFloat())
        put(label, textMeasurer.measure(label, style = style))
        deg += StarMapTicks.DEC_MINOR_STEP_DEGREES
    }
}

/** One layout per distinct constellation label, rebuilt only when the scene changes. */
private fun buildLabelLayouts(
    textMeasurer: TextMeasurer,
    style: TextStyle,
    labels: List<StarMapLabel>,
): Map<String, TextLayoutResult> = buildMap {
    for (label in labels) {
        if (!containsKey(label.text)) {
            put(label.text, textMeasurer.measure(label.text, style = style))
        }
    }
}

/**
 * Reusable native paint and line buffers for the RA/Dec rulers. Filled inside
 * the draw lambda and submitted as two drawLines calls, avoiding one Compose
 * drawLine (and paint setup) per tick.
 */
private class TickLineBatch(
    hairlinePx: Float,
    tickMuted: Color,
    densityPx: Float,
    canvasSize: IntSize,
) {
    private val majorLines = FloatArray(MAX_BATCHED_TICK_LINES * 4)
    private val minorLines = FloatArray(MAX_BATCHED_TICK_LINES * 4)
    private val gridVerticals = FloatArray(64 * 4)
    private val gridHorizontals = FloatArray(64 * 4)
    private val microLines: FloatArray
    private val microLineCount: Int
    private val majorPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeWidth = hairlinePx
        color = tickMuted.copy(alpha = 0.11f).toArgb()
    }
    private val minorPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeWidth = hairlinePx
        color = tickMuted.copy(alpha = 0.08f).toArgb()
    }
    private val gridPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeWidth = hairlinePx
        color = tickMuted.copy(alpha = 0.06f).toArgb()
    }
    private val microPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeWidth = hairlinePx
        color = tickMuted.copy(alpha = 0.09f).toArgb()
    }

    init {
        val step = MICRO_GRID_SPACING_DP * densityPx
        val half = 1.25f * densityPx
        val cols = (ceil(canvasSize.width / step).toInt() + 1).coerceAtLeast(0)
        val rows = (ceil(canvasSize.height / step).toInt() + 1).coerceAtLeast(0)
        val buffer = FloatArray(cols * rows * 8)
        var cursor = 0
        for (row in 0 until rows) {
            val y = step * (row + 0.5f)
            if (y < 0f || y > canvasSize.height) continue
            for (col in 0 until cols) {
                val x = step * (col + 0.5f)
                if (x < 0f || x > canvasSize.width) continue
                buffer[cursor++] = x - half
                buffer[cursor++] = y
                buffer[cursor++] = x + half
                buffer[cursor++] = y
                buffer[cursor++] = x
                buffer[cursor++] = y - half
                buffer[cursor++] = x
                buffer[cursor++] = y + half
            }
        }
        microLines = buffer.copyOf(cursor)
        microLineCount = cursor / 4
    }

    /** Called from the draw lambda; reuses arrays and paints across frames. */
    fun draw(
        scope: DrawScope,
        raTicks: List<RaTick>,
        decTicks: List<DecTick>,
        viewport: StarMapViewport,
        majorTickLengthPx: Float,
        minorTickLengthPx: Float,
    ) {
        val scale = viewport.scale
        if (scale <= 0f) return
        val offset = viewport.offset
        val width = scope.size.width
        val height = scope.size.height
        var majorCount = 0
        var minorCount = 0
        var gridVertCount = 0
        var gridHorizCount = 0

        for (tick in raTicks) {
            val x = tick.worldX * scale + offset.x
            if (x < 0f || x > width) continue
            val length = if (tick.major) majorTickLengthPx else minorTickLengthPx
            if (tick.major) {
                if (gridVertCount < 64) {
                    val base = gridVertCount * 4
                    gridVerticals[base] = x
                    gridVerticals[base + 1] = 0f
                    gridVerticals[base + 2] = x
                    gridVerticals[base + 3] = height
                    gridVertCount++
                }
                if (majorCount < MAX_BATCHED_TICK_LINES) {
                    val base = majorCount * 4
                    majorLines[base] = x
                    majorLines[base + 1] = 0f
                    majorLines[base + 2] = x
                    majorLines[base + 3] = length
                    majorCount++
                }
            } else if (minorCount < MAX_BATCHED_TICK_LINES) {
                val base = minorCount * 4
                minorLines[base] = x
                minorLines[base + 1] = 0f
                minorLines[base + 2] = x
                minorLines[base + 3] = length
                minorCount++
            }
        }
        for (tick in decTicks) {
            val y = tick.worldY * scale + offset.y
            if (y < 0f || y > height) continue
            val length = if (tick.major) majorTickLengthPx else minorTickLengthPx
            if (tick.major) {
                if (gridHorizCount < 64) {
                    val base = gridHorizCount * 4
                    gridHorizontals[base] = 0f
                    gridHorizontals[base + 1] = y
                    gridHorizontals[base + 2] = width
                    gridHorizontals[base + 3] = y
                    gridHorizCount++
                }
                if (majorCount < MAX_BATCHED_TICK_LINES) {
                    val base = majorCount * 4
                    majorLines[base] = 0f
                    majorLines[base + 1] = y
                    majorLines[base + 2] = length
                    majorLines[base + 3] = y
                    majorCount++
                }
            } else if (minorCount < MAX_BATCHED_TICK_LINES) {
                val base = minorCount * 4
                minorLines[base] = 0f
                minorLines[base + 1] = y
                minorLines[base + 2] = length
                minorLines[base + 3] = y
                minorCount++
            }
        }

        val native = scope.drawContext.canvas.nativeCanvas
        if (gridVertCount > 0) native.drawLines(gridVerticals, 0, gridVertCount * 4, gridPaint)
        if (gridHorizCount > 0) native.drawLines(gridHorizontals, 0, gridHorizCount * 4, gridPaint)
        if (microLineCount > 0) native.drawLines(microLines, 0, microLineCount * 4, microPaint)
        if (majorCount > 0) native.drawLines(majorLines, 0, majorCount * 4, majorPaint)
        if (minorCount > 0) native.drawLines(minorLines, 0, minorCount * 4, minorPaint)
    }
}

private fun DrawScope.drawTickRulers(
    raTicks: List<RaTick>,
    decTicks: List<DecTick>,
    viewport: StarMapViewport,
    densityPx: Float,
    tickLayouts: Map<String, TextLayoutResult>,
    tickLines: TickLineBatch,
) {
    val scale = viewport.scale
    if (scale <= 0f) return
    // One dp→px conversion per ruler dimension; ticks, RA top inset and Dec
    // left inset all derive from the same StarMapTicks band constants.
    val majorTickLengthPx = StarMapTicks.RULER_MAJOR_TICK_DP * densityPx
    val minorTickLengthPx = StarMapTicks.RULER_MINOR_TICK_DP * densityPx
    val labelGapPx = StarMapTicks.RULER_LABEL_GAP_DP * densityPx
    val raLabelTopPx = StarMapTicks.RULER_RA_LABEL_TOP_DP * densityPx
    val decLabelLeftPx = StarMapTicks.RULER_DEC_LABEL_LEFT_DP * densityPx
    val cornerClearancePx = StarMapTicks.RULER_CORNER_CLEARANCE_DP * densityPx
    tickLines.draw(
        scope = this,
        raTicks = raTicks,
        decTicks = decTicks,
        viewport = viewport,
        majorTickLengthPx = majorTickLengthPx,
        minorTickLengthPx = minorTickLengthPx,
    )
    val offset = viewport.offset
    // The "+90°" corner label is laid out first. An RA label whose box would
    // enter its clearance ring is dropped for this frame; 00h stays visible
    // whenever the labels are far enough apart.
    val cornerDecLabel = StarMapTicks.DEC_MAX_LABEL
    val cornerLayout = tickLayouts[cornerDecLabel]
    var hasCornerLabel = false
    var cornerLeft = 0f
    var cornerTop = 0f
    var cornerRight = 0f
    var cornerBottom = 0f
    if (cornerLayout != null) {
        for (tick in decTicks) {
            if (tick.label != cornerDecLabel) continue
            val y = tick.worldY * scale + offset.y
            if (y < 0f || y > size.height) break
            val top = y - cornerLayout.size.height / 2f
            if (top >= 0f && top + cornerLayout.size.height <= size.height) {
                cornerLeft = decLabelLeftPx
                cornerTop = top
                cornerRight = decLabelLeftPx + cornerLayout.size.width
                cornerBottom = top + cornerLayout.size.height
                hasCornerLabel = true
            }
            break
        }
    }
    for (tick in raTicks) {
        val x = tick.worldX * scale + offset.x
        if (x < 0f || x > size.width) continue
        val label = tick.label ?: continue
        val layout = tickLayouts[label] ?: continue
        val left = x + labelGapPx
        val top = raLabelTopPx
        val right = left + layout.size.width
        val bottom = top + layout.size.height
        if (left < 0f || right > size.width - labelGapPx) continue
        if (hasCornerLabel && StarMapTicks.labelsOverlap(
                left, top, right, bottom,
                cornerLeft, cornerTop, cornerRight, cornerBottom,
                cornerClearancePx,
            )
        ) {
            continue
        }
        drawText(textLayoutResult = layout, topLeft = Offset(left, top))
    }
    for (tick in decTicks) {
        val y = tick.worldY * scale + offset.y
        if (y < 0f || y > size.height) continue
        val label = tick.label ?: continue
        val layout = tickLayouts[label] ?: continue
        val left = decLabelLeftPx
        val top = y - layout.size.height / 2f
        if (top >= 0f && top + layout.size.height <= size.height) {
            drawText(textLayoutResult = layout, topLeft = Offset(left, top))
        }
    }
}

/**
 * Flat maturity glyphs: DOT = filled circle, RING = hollow survey ring,
 * CROSSHAIR = two orthogonal axes with a centre gap and butt caps. There is no
 * sparkle, diagonal spike, radial gradient or glow in any variant.
 */
private fun DrawScope.drawStarGlyph(
    glyph: StarGlyph,
    world: Offset,
    orbitStroke: Stroke,
    markerStroke: Stroke,
    densityPx: Float,
    markerArcColor: Color,
    emphasis: Float,
    revealAlpha: Float = 1f,
    motifColorOverride: Color? = glyph.motifColor,
    motifSweepFraction: Float = 1f,
) {
    val alpha = StarWhisperVisual.alpha(glyph.dimBrightness * emphasis * revealAlpha, glyph.isWhisper)
    if (alpha <= 0f) return
    val r = glyph.radiusPx
    // Whisper stars thin only their own outlines and marker arcs. Links, selection
    // rings and every other star keep their original strokes.
    val orbitStrokeForGlyph = if (glyph.isWhisper) {
        Stroke(
            width = StarWhisperVisual.strokeWidth(orbitStroke.width, isWhisper = true),
            miter = orbitStroke.miter,
            cap = orbitStroke.cap,
            join = orbitStroke.join,
            pathEffect = orbitStroke.pathEffect,
        )
    } else {
        orbitStroke
    }
    val markerStrokeForGlyph = if (glyph.isWhisper) {
        Stroke(
            width = StarWhisperVisual.strokeWidth(markerStroke.width, isWhisper = true),
            miter = markerStroke.miter,
            cap = markerStroke.cap,
            join = markerStroke.join,
            pathEffect = markerStroke.pathEffect,
        )
    } else {
        markerStroke
    }
    val iconOverride = glyph.iconOverride
    if (iconOverride != null) {
        when (iconOverride) {
            StarStatusIcon.DOT -> {
                drawCircle(color = glyph.color, radius = r, center = world, alpha = alpha)
            }
            StarStatusIcon.RING -> {
                drawCircle(
                    color = glyph.color,
                    radius = r,
                    center = world,
                    alpha = alpha,
                    style = orbitStrokeForGlyph,
                )
            }
            StarStatusIcon.CORE_RING -> {
                drawCircle(
                    color = glyph.color,
                    radius = r,
                    center = world,
                    alpha = alpha,
                    style = orbitStrokeForGlyph,
                )
                drawCircle(
                    color = glyph.color,
                    radius = (r * 0.42f).coerceAtLeast(1f),
                    center = world,
                    alpha = alpha,
                )
            }
        }
    } else when (glyph.shape) {
        StarGlyphShape.DOT -> {
            drawCircle(color = glyph.color, radius = r, center = world, alpha = alpha)
        }
        StarGlyphShape.RING -> {
            drawCircle(
                color = glyph.color,
                radius = r,
                center = world,
                alpha = alpha,
                style = orbitStrokeForGlyph,
            )
        }
        StarGlyphShape.CROSSHAIR -> {
            val arm = r * STAR_CROSSHAIR_ARM_FACTOR
            val gap = r * STAR_CROSSHAIR_GAP_FACTOR
            drawLine(
                color = glyph.color,
                start = Offset(world.x - arm, world.y),
                end = Offset(world.x - gap, world.y),
                strokeWidth = orbitStrokeForGlyph.width,
                cap = StrokeCap.Butt,
                alpha = alpha,
            )
            drawLine(
                color = glyph.color,
                start = Offset(world.x + gap, world.y),
                end = Offset(world.x + arm, world.y),
                strokeWidth = orbitStrokeForGlyph.width,
                cap = StrokeCap.Butt,
                alpha = alpha,
            )
            drawLine(
                color = glyph.color,
                start = Offset(world.x, world.y - arm),
                end = Offset(world.x, world.y - gap),
                strokeWidth = orbitStrokeForGlyph.width,
                cap = StrokeCap.Butt,
                alpha = alpha,
            )
            drawLine(
                color = glyph.color,
                start = Offset(world.x, world.y + gap),
                end = Offset(world.x, world.y + arm),
                strokeWidth = orbitStrokeForGlyph.width,
                cap = StrokeCap.Butt,
                alpha = alpha,
            )
        }
    }
    val hasStatusArc = glyph.statusColor != null
    val hasMotifArc = motifColorOverride != null && motifSweepFraction > 0f
    if (hasStatusArc || hasMotifArc) {
        val markerRadius = StarMarkerArcs.markerRadiusPx(r, densityPx)
        if (glyph.statusColor != null) {
            drawMarkerArc(
                world = world,
                radius = markerRadius,
                startAngle = StarMarkerArcs.UPPER_START_ANGLE_DEG,
                sweepAngle = StarMarkerArcs.UPPER_SWEEP_ANGLE_DEG,
                color = markerArcColor,
                stroke = markerStrokeForGlyph,
                alpha = alpha,
            )
        }
        if (motifColorOverride != null && motifSweepFraction > 0f) {
            val (startAngle, sweepAngle) = StarMarkerArcs.lowerArcAngles(motifSweepFraction)
            if (sweepAngle > 0f) {
                drawMarkerArc(
                    world = world,
                    radius = markerRadius,
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    color = motifColorOverride,
                    stroke = markerStrokeForGlyph,
                    alpha = alpha,
                )
            }
        }
    }
}

/** Shared hairline arc helper for both upper status marks and lower motif marks. */
private fun DrawScope.drawMarkerArc(
    world: Offset,
    radius: Float,
    startAngle: Float,
    sweepAngle: Float,
    color: Color,
    stroke: Stroke,
    alpha: Float,
) {
    drawArc(
        color = color,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(world.x - radius, world.y - radius),
        size = Size(radius * 2f, radius * 2f),
        style = stroke,
        alpha = alpha,
    )
}

private fun DrawScope.drawConstellationLabels(
    labels: List<StarMapLabel>,
    viewport: StarMapViewport,
    labelLiftPx: Float,
    labelLayouts: Map<String, TextLayoutResult>,
    occupied: LabelAabbScratch,
    avoidGapPx: Float,
) {
    if (labels.isEmpty()) return
    val scale = viewport.scale
    val offset = viewport.offset
    for (label in labels) {
        val layout = labelLayouts[label.text] ?: continue
        val centerX = label.world.x * scale + offset.x
        val centerY = label.world.y * scale + offset.y
        val left = centerX - layout.size.width / 2f
        val top = occupied.placeLabel(
            left = left,
            preferredBottom = centerY - labelLiftPx,
            width = layout.size.width.toFloat(),
            height = layout.size.height.toFloat(),
            gap = avoidGapPx,
            viewportWidth = size.width,
            viewportHeight = size.height,
        )
        if (top.isNaN()) continue
        drawText(textLayoutResult = layout, topLeft = Offset(left, top))
    }
}
