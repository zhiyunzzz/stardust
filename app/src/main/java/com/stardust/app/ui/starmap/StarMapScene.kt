package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.stardust.app.core.status.StarStatusIcon
import com.stardust.app.core.theme.StarGlyphShape
import com.stardust.app.core.theme.StarLinePattern
import com.stardust.app.core.theme.StarfieldParams
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.nightVisionStarColor
import kotlin.math.max
import kotlin.math.sqrt

/** 30-day dimming multiplies the whole glyph by this factor (DESIGN_SYSTEM §6.4). */
const val STAR_DIM_BRIGHTNESS: Float = 0.35f

const val LINK_BASE_ALPHA: Float = 0.24f
const val LINK_DIMMED_ALPHA: Float = 0.10f
const val LINK_HIGHLIGHT_ALPHA: Float = 0.72f
const val LINK_DIM_HIGHLIGHT_ALPHA: Float = 0.35f

/** S10i two-tier links: root-direct edges keep 1× weight, deeper edges are lighter. */
const val LINK_SECONDARY_WIDTH_FACTOR: Float = 0.72f
const val LINK_SECONDARY_ALPHA_FACTOR: Float = 0.66f

/** Gap in dp kept between a link's trimmed end and its glyph extent. */
const val LINK_ENDPOINT_GAP_DP: Float = 3f

/** Whisper stars are demoted with these flat multipliers (alpha / stroke width). */
const val WHISPER_ALPHA_FACTOR: Float = 0.55f
const val WHISPER_STROKE_FACTOR: Float = 0.72f

/** Shared by glyph drawing and endpoint trimming so the crosshair bounds agree. */
const val STAR_CROSSHAIR_ARM_FACTOR: Float = 1.35f
const val STAR_CROSSHAIR_GAP_FACTOR: Float = 0.35f

/**
 * Shared marker-arc geometry and colour/emphasis rules for both the main star
 * map and the focus stage.
 *
 * - Upper arc (`-134°.. -46°`, centred at `-90°`): shown for every star that has a
 *   persisted maturity status; both arcs now share the cold silver-white ink.
 * - Lower arc (`+46°.. +134°`, centred at `+90°`): motif mark.
 *
 * Both arcs sit on the exact same radius outside the glyph and use the same
 * hairline width (max of 1 physical px and 0.5dp), Butt caps and zero bounce.
 */
object StarMarkerArcs {
    const val MARKER_GAP_DP: Float = 3.25f
    const val HAIRLINE_MIN_DP: Float = 0.5f

    const val UPPER_CENTER_ANGLE_DEG: Float = -90f
    const val UPPER_SWEEP_ANGLE_DEG: Float = 88f
    const val UPPER_START_ANGLE_DEG: Float = UPPER_CENTER_ANGLE_DEG - UPPER_SWEEP_ANGLE_DEG / 2f

    const val LOWER_CENTER_ANGLE_DEG: Float = 90f
    const val LOWER_SWEEP_ANGLE_DEG: Float = 88f
    const val LOWER_START_ANGLE_DEG: Float = LOWER_CENTER_ANGLE_DEG - LOWER_SWEEP_ANGLE_DEG / 2f

    /** Cold silver-white marker ink shared by both arcs; night vision still maps it into the red band. */
    val MOTIF_COLOR: Color = StarSpectrum.Uncategorized

    fun markerRadiusPx(glyphRadiusPx: Float, densityPx: Float): Float =
        glyphRadiusPx + MARKER_GAP_DP * densityPx

    fun strokeWidthWorldPx(hairlinePx: Float, densityPx: Float, scale: Float): Float {
        val safeScale = scale.coerceAtLeast(0.01f)
        val screenWidth = max(hairlinePx, HAIRLINE_MIN_DP * densityPx)
        return screenWidth / safeScale
    }

    /** Symmetric start/sweep for the lower motif arc during monotonic reveal/retract. */
    fun lowerArcAngles(fraction: Float): Pair<Float, Float> {
        val f = fraction.coerceIn(0f, 1f)
        val sweep = LOWER_SWEEP_ANGLE_DEG * f
        return (LOWER_CENTER_ANGLE_DEG - sweep / 2f) to sweep
    }

    /** Maps the motif arc colour through the night-vision curve without tinting page chrome. */
    fun motifColorFor(palette: StardustPalette): Color {
        val nightBlend = palette.starNightBlend.coerceIn(0f, 1f)
        return when {
            palette.isNightVision -> nightVisionStarColor(MOTIF_COLOR)
            nightBlend > 0f -> lerp(MOTIF_COLOR, nightVisionStarColor(MOTIF_COLOR), nightBlend)
            else -> MOTIF_COLOR
        }
    }

    /**
     * Computes a star's visual alpha multiplier across idle (e.g. dimmed focus
     * backdrop) and active selection states, interpolating monotonically by
     * [selectionProgress] (0 = idle, 1 = selected).
     */
    fun resolveStarEmphasis(
        starId: String,
        selectedBranchIds: Set<String>,
        peerMotifIds: Set<String>,
        selectionProgress: Float,
        idleAlpha: Float,
        unselectedAlpha: Float,
        peerMotifAlpha: Float = 0.72f,
    ): Float {
        val idle = idleAlpha.coerceIn(0f, 1f)
        val p = selectionProgress.coerceIn(0f, 1f)
        if (selectedBranchIds.isEmpty() || p <= 0f) return idle
        val target = when (starId) {
            in selectedBranchIds -> 1f
            in peerMotifIds -> peerMotifAlpha.coerceIn(0f, 1f)
            else -> unselectedAlpha.coerceIn(0f, 1f)
        }
        return (idle + (target - idle) * p).coerceIn(0f, 1f)
    }

    /** Computes a tree link's visual alpha multiplier matching [resolveStarEmphasis]. */
    fun resolveEdgeEmphasis(
        edgeSelected: Boolean,
        hasSelection: Boolean,
        selectionProgress: Float,
        idleAlpha: Float,
        unselectedAlpha: Float,
    ): Float {
        val idle = idleAlpha.coerceIn(0f, 1f)
        val p = selectionProgress.coerceIn(0f, 1f)
        if (!hasSelection || p <= 0f) return idle
        val target = if (edgeSelected) 1f else unselectedAlpha.coerceIn(0f, 1f)
        return (idle + (target - idle) * p).coerceIn(0f, 1f)
    }
}

/** Primary = direct child of a root; every deeper parent link is secondary. */
enum class StarMapEdgeTier { PRIMARY, SECONDARY }

/**
 * S8a maturity glyph mapping. No sparkle/star variant exists in the public
 * enum: RAW = dot, INCUBATING = survey ring, LANDED = crosshair by default.
 */
fun StarStatus.glyphShape(geometry: com.stardust.app.core.theme.StarGeometryParams): StarGlyphShape = when (this) {
    StarStatus.RAW -> geometry.raw
    StarStatus.INCUBATING -> geometry.incubating
    StarStatus.LANDED -> geometry.landed
}

/** Edge alpha: dimmed children use the 0.10 budget, normal links 0.24. */
fun linkAlphaFor(dimmed: Boolean): Float = if (dimmed) LINK_DIMMED_ALPHA else LINK_BASE_ALPHA

/**
 * Continuous edge alpha for RAMP dormancy. At full brightness the link uses
 * [LINK_BASE_ALPHA]; as the child reaches `floor` it reaches the same
 * [LINK_DIMMED_ALPHA] budget as the binary THRESHOLD mode. THRESHOLD stars
 * only take the brightness values 1 and floor, so this is identical there.
 */
fun linkAlphaFor(brightness: Float, floor: Float = STAR_DIM_BRIGHTNESS): Float {
    val low = floor.coerceIn(0f, 1f)
    if (brightness >= 1f || low >= 1f) return LINK_BASE_ALPHA
    if (brightness <= low) return LINK_DIMMED_ALPHA
    return LINK_BASE_ALPHA + (LINK_DIMMED_ALPHA - LINK_BASE_ALPHA) * dimFraction(brightness, floor)
}

/** Highlight counterpart of [linkAlphaFor], using the 0.72 → 0.35 budget. */
fun linkHighlightAlphaFor(brightness: Float, floor: Float = STAR_DIM_BRIGHTNESS): Float {
    val low = floor.coerceIn(0f, 1f)
    if (brightness >= 1f || low >= 1f) return LINK_HIGHLIGHT_ALPHA
    if (brightness <= low) return LINK_DIM_HIGHLIGHT_ALPHA
    return LINK_HIGHLIGHT_ALPHA + (LINK_DIM_HIGHLIGHT_ALPHA - LINK_HIGHLIGHT_ALPHA) * dimFraction(brightness, floor)
}

fun linkTierWidthFactor(tier: StarMapEdgeTier): Float =
    if (tier == StarMapEdgeTier.SECONDARY) LINK_SECONDARY_WIDTH_FACTOR else 1f

fun linkTierAlphaFactor(tier: StarMapEdgeTier): Float =
    if (tier == StarMapEdgeTier.SECONDARY) LINK_SECONDARY_ALPHA_FACTOR else 1f

/** Tier-aware edge alpha; dormancy brightness is resolved before the tier factor. */
fun linkAlphaFor(
    brightness: Float,
    tier: StarMapEdgeTier,
    floor: Float = STAR_DIM_BRIGHTNESS,
): Float = linkAlphaFor(brightness, floor) * linkTierAlphaFactor(tier)

/** Tier-aware highlighted edge alpha (branch selection / hover). */
fun linkHighlightAlphaFor(
    brightness: Float,
    tier: StarMapEdgeTier,
    floor: Float = STAR_DIM_BRIGHTNESS,
): Float = linkHighlightAlphaFor(brightness, floor) * linkTierAlphaFactor(tier)

private fun dimFraction(brightness: Float, floor: Float): Float {
    val low = floor.coerceIn(0f, 1f)
    if (brightness >= 1f || low >= 1f) return 0f
    return ((1f - brightness) / (1f - low)).coerceIn(0f, 1f)
}

/** Quiet-demotion factors for whisper stars; pure so tests can pin the visual contract. */
object StarWhisperVisual {
    /** Whole-glyph alpha multiplier (body, dot, and both marker arcs). */
    const val ALPHA_FACTOR = WHISPER_ALPHA_FACTOR

    /** Stroke-width multiplier for outlines and marker arcs; dots and links are untouched. */
    const val STROKE_FACTOR = WHISPER_STROKE_FACTOR

    fun alpha(baseAlpha: Float, isWhisper: Boolean): Float {
        val clamped = baseAlpha.coerceIn(0f, 1f)
        return if (isWhisper) clamped * ALPHA_FACTOR else clamped
    }

    fun strokeWidth(baseWidth: Float, isWhisper: Boolean): Float =
        if (isWhisper) baseWidth * STROKE_FACTOR else baseWidth
}

/**
 * Pre-computed render data for one star. Colours are resolved once per
 * snapshot; the Canvas only draws flat glyphs, never radial glows or particles.
 */
@Immutable
data class StarGlyph(
    val node: StarRenderNode,
    val world: Offset,
    val color: Color,
    val shape: StarGlyphShape,
    /** Screen-world radius in physical px (before the viewport scale). */
    val radiusPx: Float,
    /** Multiplies the whole glyph's alpha (1 = full, floor = dormant). */
    val dimBrightness: Float,
    /**
     * Flat status colour mark in the main star map. Null keeps the shared
     * renderer (focus stage / replay) unchanged; shape still encodes status.
     */
    val statusColor: Color? = null,
    /** Whether this star carries a motif mark (shared lower arc on both pages). */
    val isMotif: Boolean = false,
    /** Resolved lower-arc colour for motif stars, already mapped for night vision. */
    val motifColor: Color? = null,
    /** Optional icon override from status preferences (`DOT` / `RING` / `CORE_RING`). */
    val iconOverride: StarStatusIcon? = null,
    /** Colour-independent opt-in for the upper maturity arc on this star. */
    val showStatusArc: Boolean = false,
    /** Whisper stars are demoted in alpha/stroke while keeping their resolved colour. */
    val isWhisper: Boolean = false,
)

/**
 * A constellation link drawn in the active theme's link colour. [fromCenter] /
 * [toCenter] are raw glyph centres for live drag re-trimming; [from] / [to] are
 * the pre-trimmed world segment between the two glyph extents.
 */
@Immutable
data class StarMapEdge(
    val parentId: String,
    val childId: String,
    val fromCenter: Offset,
    val toCenter: Offset,
    val from: Offset,
    val to: Offset,
    val fromInsetPx: Float,
    val toInsetPx: Float,
    val tier: StarMapEdgeTier,
    val parentColor: Color,
    val childColor: Color,
    val baseAlpha: Float,
    val highlightAlpha: Float,
    val brush: Brush,
    val highlightBrush: Brush,
    /** Unclamped world width; the Canvas applies the 1px viewport clamp. */
    val widthPx: Float,
)

/** A named constellation label anchored above the top-centre of its subtree bounds. */
@Immutable
data class StarMapLabel(
    val text: String,
    val world: Offset,
)

@Immutable
data class StarMapScene(
    val stars: List<StarGlyph>,
    val edges: List<StarMapEdge>,
    val labels: List<StarMapLabel>,
    val orbitPattern: StarLinePattern = StarLinePattern.SOLID,
    val linkPattern: StarLinePattern = StarLinePattern.SOLID,
)

/**
 * Parses a category colour stored as `#RRGGBB` or `#AARRGGBB`. Invalid values
 * return null so the caller can fall back to uncategorised silver.
 */
fun parseCategoryColorHex(hex: String): Color? {
    val raw = hex.trim().removePrefix("#")
    val normalized = when (raw.length) {
        6 -> "FF$raw"
        8 -> raw
        else -> return null
    }
    if (normalized.any { it.digitToIntOrNull(16) == null }) return null
    val value = normalized.toLong(16)
    return Color(
        red = ((value shr 16) and 0xFF).toInt() / 255f,
        green = ((value shr 8) and 0xFF).toInt() / 255f,
        blue = (value and 0xFF).toInt() / 255f,
        alpha = ((value shr 24) and 0xFF).toInt() / 255f,
    )
}

/**
 * Category id → star colour. A valid Room `colorHex` is the first choice so
 * the picker swatch and the star always agree. Missing or malformed values
 * follow the DAO order (sortOrder, createdAt, id) through
 * [StardustPalette.starMinerals], cycling for extra categories.
 *
 * During a night-vision transition the stored colour is interpolated toward
 * its red-spectrum mapping; [starColorFor] then applies the final curve once
 * when [StardustPalette.isNightVision] is true.
 */
fun categoryColorMap(
    categories: List<CategoryEntity>,
    palette: StardustPalette,
): Map<String, Color> {
    val minerals = palette.starMinerals
    val nightBlend = palette.starNightBlend.coerceIn(0f, 1f)
    val ordered = categories.sortedWith(
        compareBy<CategoryEntity>({ it.sortOrder }, { it.createdAt }, { it.id }),
    )
    return buildMap {
        ordered.forEachIndexed { index, category ->
            val stored = parseCategoryColorHex(category.colorHex)
            val resolved = when {
                stored == null -> minerals.takeIf { it.isNotEmpty() }?.let { it[index % it.size] }
                palette.isNightVision -> stored
                nightBlend > 0f -> lerp(stored, nightVisionStarColor(stored), nightBlend)
                else -> stored
            }
            if (resolved != null) put(category.id, resolved)
        }
    }
}

/**
 * Resolves one star's colour: its category tint, or uncategorised
 * silver (#D8DCE4) when the id is null/unknown. Night vision maps the final
 * through the documented red-vision luminance curve.
 */
fun starColorFor(
    categoryId: String?,
    categoryColors: Map<String, Color>,
    palette: StardustPalette,
): Color {
    val base = categoryId?.let { categoryColors[it] } ?: palette.starUncategorized
    return if (palette.isNightVision) nightVisionStarColor(base) else base
}

/**
 * Builds all derived star-map visuals for a snapshot in one pure pass.
 *
 * @param densityPx device density in px per dp; world positions in the
 *   snapshot (`posX`/`posY` dp, `constellationCentroid` dp) become world px.
 * @param params S8a starfield parameters (glyph mapping, widths, patterns).
 */
fun buildStarMapScene(
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    palette: StardustPalette,
    densityPx: Float,
    params: StarfieldParams = StarfieldParams.Default,
    statusColors: Map<StarStatus, Color> = emptyMap(),
    motifIds: Set<String> = emptySet(),
    statusIcons: Map<StarStatus, StarStatusIcon> = emptyMap(),
    statusIconOverrides: Map<String, StarStatusIcon> = emptyMap(),
    customStarVisuals: Map<String, Pair<Color, StarStatusIcon>> = emptyMap(),
    whisperIds: Set<String> = emptySet(),
    motherIds: Set<String> = emptySet(),
    showStatusArcs: Boolean = false,
): StarMapScene {
    val density = densityPx.coerceAtLeast(0.1f)
    val colorMap = categoryColorMap(categories, palette)
    val lowerArcIds = if (motherIds.isEmpty()) motifIds else motifIds + motherIds
    val motifArcColor = if (lowerArcIds.isEmpty()) null else StarMarkerArcs.motifColorFor(palette)
    val glyphsById = HashMap<String, StarGlyph>(snapshot.nodes.size)
    val stars = snapshot.nodes.map { node ->
        val color = starColorFor(node.categoryId, colorMap, palette)
        val world = Offset(node.posX * density, node.posY * density)
        val radius = max(node.effectiveRadiusDp * density, 1f)
        val isMotif = node.id in lowerArcIds
        val customVisual = customStarVisuals[node.id]
        val glyph = StarGlyph(
            node = node,
            world = world,
            color = color,
            shape = node.status.glyphShape(params.geometry),
            radiusPx = radius,
            dimBrightness = node.dimBrightness.coerceIn(0f, 1f),
            statusColor = customVisual?.first ?: statusColors[node.status],
            isMotif = isMotif,
            motifColor = if (isMotif) motifArcColor else null,
            // Shape key only: a per-star custom-status binding wins over the
            // built-in status picker; colour below always stays category-owned.
            iconOverride = customVisual?.second ?: statusIconOverrides[node.id] ?: statusIcons[node.status],
            showStatusArc = showStatusArcs,
            isWhisper = node.id in whisperIds,
        )
        glyphsById[node.id] = glyph
        glyph
    }

    val edgeWidthPx = max(params.linkWidthDp * density, 0.25f)
    val endpointGapPx = LINK_ENDPOINT_GAP_DP * density
    val edges = snapshot.edges.mapNotNull { edge ->
        val parent = glyphsById[edge.parentId] ?: return@mapNotNull null
        val child = glyphsById[edge.childId] ?: return@mapNotNull null
        val dx = child.world.x - parent.world.x
        val dy = child.world.y - parent.world.y
        val distance = sqrt(dx * dx + dy * dy)
        if (distance <= 0f) return@mapNotNull null
        val fromInset = linkEndpointInsetPx(parent, endpointGapPx)
        val toInset = linkEndpointInsetPx(child, endpointGapPx)
        // A segment shorter than both trims would draw backwards across the glyphs.
        if (distance <= fromInset + toInset) return@mapNotNull null
        val ux = dx / distance
        val uy = dy / distance
        val from = Offset(parent.world.x + ux * fromInset, parent.world.y + uy * fromInset)
        val to = Offset(child.world.x - ux * toInset, child.world.y - uy * toInset)
        val tier = if (parent.node.depth == 0) StarMapEdgeTier.PRIMARY else StarMapEdgeTier.SECONDARY
        val alpha = linkAlphaFor(child.dimBrightness, tier, params.dormancy.floor)
        val highlightAlpha = linkHighlightAlphaFor(child.dimBrightness, tier, params.dormancy.floor)
        val normalBrush = Brush.linearGradient(
            colors = listOf(
                palette.link.copy(alpha = alpha),
                palette.link.copy(alpha = alpha),
            ),
            start = from,
            end = to,
        )
        StarMapEdge(
            parentId = edge.parentId,
            childId = edge.childId,
            fromCenter = parent.world,
            toCenter = child.world,
            from = from,
            to = to,
            fromInsetPx = fromInset,
            toInsetPx = toInset,
            tier = tier,
            parentColor = parent.color,
            childColor = child.color,
            baseAlpha = alpha,
            highlightAlpha = highlightAlpha,
            brush = normalBrush,
            highlightBrush = Brush.linearGradient(
                colors = listOf(
                    palette.link.copy(alpha = highlightAlpha),
                    palette.link.copy(alpha = highlightAlpha),
                ),
                start = from,
                end = to,
            ),
            widthPx = edgeWidthPx * linkTierWidthFactor(tier),
        )
    }

    val labels = snapshot.nodes.mapNotNull { node ->
        val text = node.constellationName?.trim().orEmpty()
        if (text.isEmpty()) return@mapNotNull null
        val bounds = node.constellationBounds
        val world = if (bounds != null) {
            Offset(
                x = (bounds.minX + bounds.maxX) * 0.5f * density,
                y = bounds.minY * density,
            )
        } else {
            val centroid = node.constellationCentroid ?: return@mapNotNull null
            Offset(centroid.x * density, centroid.y * density)
        }
        StarMapLabel(text = text, world = world)
    }

    return StarMapScene(
        stars = stars,
        edges = edges,
        labels = labels,
        orbitPattern = params.orbitPattern,
        linkPattern = params.linkPattern,
    )
}

/** Radius from the glyph centre to its outer drawn extent, plus the link gap. */
private fun linkEndpointInsetPx(glyph: StarGlyph, gapPx: Float): Float {
    val extent = if (glyph.iconOverride == null && glyph.shape == StarGlyphShape.CROSSHAIR) {
        glyph.radiusPx * STAR_CROSSHAIR_ARM_FACTOR
    } else {
        glyph.radiusPx
    }
    return extent + gapPx
}
