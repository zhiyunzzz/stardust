package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/** Shared by glyph drawing and endpoint trimming so the crosshair bounds agree. */
const val STAR_CROSSHAIR_ARM_FACTOR: Float = 1.35f
const val STAR_CROSSHAIR_GAP_FACTOR: Float = 0.35f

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
 * Category id → themed mineral colour. Categories follow the same canonical
 * order as the DAO (sortOrder, createdAt, id) and consume
 * [StardustPalette.starMinerals] in sequence, cycling for extra categories.
 * The Room `colorHex` stays a category-picker swatch only; it never colours
 * star-map glyphs, so every theme preset recolours the constellation.
 */
fun categoryColorMap(
    categories: List<CategoryEntity>,
    palette: StardustPalette,
): Map<String, Color> {
    val minerals = palette.starMinerals
    if (minerals.isEmpty()) return emptyMap()
    val ordered = categories.sortedWith(
        compareBy<CategoryEntity>({ it.sortOrder }, { it.createdAt }, { it.id }),
    )
    return buildMap {
        ordered.forEachIndexed { index, category ->
            put(category.id, minerals[index % minerals.size])
        }
    }
}

/**
 * Resolves one star's colour: its category mineral tint, or uncategorised
 * silver (#D8DCE4) when the id is null/unknown. Night vision maps the result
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
): StarMapScene {
    val density = densityPx.coerceAtLeast(0.1f)
    val colorMap = categoryColorMap(categories, palette)
    val glyphsById = HashMap<String, StarGlyph>(snapshot.nodes.size)
    val stars = snapshot.nodes.map { node ->
        val color = starColorFor(node.categoryId, colorMap, palette)
        val world = Offset(node.posX * density, node.posY * density)
        val radius = max(node.effectiveRadiusDp * density, 1f)
        val glyph = StarGlyph(
            node = node,
            world = world,
            color = color,
            shape = node.status.glyphShape(params.geometry),
            radiusPx = radius,
            dimBrightness = node.dimBrightness.coerceIn(0f, 1f),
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
    val extent = if (glyph.shape == StarGlyphShape.CROSSHAIR) {
        glyph.radiusPx * STAR_CROSSHAIR_ARM_FACTOR
    } else {
        glyph.radiusPx
    }
    return extent + gapPx
}
