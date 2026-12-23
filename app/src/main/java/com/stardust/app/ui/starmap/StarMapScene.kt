package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.nightVisionStarColor
import kotlin.math.max

/** 30-day dimming multiplies the whole glyph by this factor (DESIGN_SYSTEM §6.4). */
const val STAR_DIM_BRIGHTNESS: Float = 0.35f

/** Optical budgets from DESIGN_SYSTEM §6.1–6.4; pinned here so tests can enforce them. */
const val STAR_HALO_OUTER_RADIUS_MULTIPLIER: Float = 3.2f
const val STAR_HALO_INNER_RADIUS_MULTIPLIER: Float = 1.8f
const val STAR_HALO_OUTER_ALPHA: Float = 0.075f
const val STAR_HALO_INNER_ALPHA: Float = 0.30f
const val STAR_CORE_RADIUS_MULTIPLIER: Float = 0.85f
const val STAR_CORE_NEAR_WHITE: Long = 0xFFF4F7FC

/** 0.6dp INCUBATING/LANDED ring and 0.55dp LANDED spikes. */
internal const val INCUBATING_RING_WIDTH_DP: Float = 0.6f
internal const val LANDED_SPIKE_WIDTH_DP: Float = 0.55f

const val LINK_BASE_ALPHA: Float = 0.22f
const val LINK_DIMMED_ALPHA: Float = 0.10f
const val LINK_HIGHLIGHT_ALPHA: Float = 0.70f
const val LINK_DIM_HIGHLIGHT_ALPHA: Float = 0.35f

/**
 * Pure status → ornament contract: RAW has no ornament, INCUBATING adds a
 * dashed ring plus one orbiting particle, LANDED adds a solid ring plus spikes.
 */
enum class StarOrnament {
    NONE,
    DASHED_RING_AND_ORBIT,
    SOLID_RING_AND_SPIKES,
}

fun StarStatus.ornament(): StarOrnament = when (this) {
    StarStatus.RAW -> StarOrnament.NONE
    StarStatus.INCUBATING -> StarOrnament.DASHED_RING_AND_ORBIT
    StarStatus.LANDED -> StarOrnament.SOLID_RING_AND_SPIKES
}

/** How far a status's core is mixed toward near-white (#F4F7FC). */
fun coreMixFor(status: StarStatus): Float = when (status) {
    StarStatus.RAW -> 0.58f
    StarStatus.INCUBATING -> 0.66f
    StarStatus.LANDED -> 0.78f
}

/** Edge alpha: dimmed children use the 0.10 budget, normal links 0.22. */
fun linkAlphaFor(dimmed: Boolean): Float = if (dimmed) LINK_DIMMED_ALPHA else LINK_BASE_ALPHA

/**
 * World-space ring / spike widths. The Canvas sits inside `withTransform`
 * where screen width = world width × scale; passing `minWorldStroke = 1px /
 * scale` makes these helpers guarantee a physical >= 1px optical line even at
 * MIN_SCALE (0.4) on 480dpi devices.
 */
internal fun opticalRingWorldPx(densityPx: Float, minWorldStroke: Float): Float =
    max(INCUBATING_RING_WIDTH_DP * densityPx, minWorldStroke)

internal fun opticalSpikeWorldPx(densityPx: Float, minWorldStroke: Float): Float =
    max(LANDED_SPIKE_WIDTH_DP * densityPx, minWorldStroke)

/**
 * Pre-computed render data for one star. Brushes and colours are created once
 * per snapshot instead of per frame; the Canvas only consumes them.
 */
@Immutable
data class StarGlyph(
    val node: StarRenderNode,
    val world: Offset,
    val color: Color,
    val coreColor: Color,
    val outerHalo: Brush,
    val innerHalo: Brush,
    val breathPhase: Float,
    val orbitPhase: Float,
    val orbitPeriodSeconds: Float,
) {
    /** RAW leaves breathe over 2.5–4.5s, staggered by UUID-derived phase. */
    val breathPeriodSeconds: Float get() = 2.5f + 2f * breathPhase
}

/** A constellation link with a parent→child mineral-colour gradient. */
@Immutable
data class StarMapEdge(
    val parentId: String,
    val childId: String,
    val from: Offset,
    val to: Offset,
    val parentColor: Color,
    val childColor: Color,
    val baseAlpha: Float,
    val brush: Brush,
    val highlightBrush: Brush,
    val widthPx: Float,
)

/** A named constellation label anchored above its subtree centroid. */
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

/** Category id → parsed colour map; malformed rows are skipped, never crash. */
fun categoryColorMap(categories: List<CategoryEntity>): Map<String, Color> = buildMap {
    for (category in categories) {
        parseCategoryColorHex(category.colorHex)?.let { put(category.id, it) }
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
    val base = categoryId?.let { categoryColors[it] } ?: StarSpectrum.Uncategorized
    return if (palette.isNightVision) nightVisionStarColor(base) else base
}

/**
 * Builds all derived star-map visuals for a snapshot in one pure pass.
 *
 * @param densityPx device density in px per dp; world positions in the
 *   snapshot (`posX`/`posY` dp, `constellationCentroid` dp) become world px.
 */
fun buildStarMapScene(
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    palette: StardustPalette,
    densityPx: Float,
): StarMapScene {
    val density = densityPx.coerceAtLeast(0.1f)
    val colorMap = categoryColorMap(categories)
    val glyphsById = HashMap<String, StarGlyph>(snapshot.nodes.size)
    val stars = snapshot.nodes.map { node ->
        val color = starColorFor(node.categoryId, colorMap, palette)
        val coreColor = lerp(color, Color(STAR_CORE_NEAR_WHITE), coreMixFor(node.status))
        val world = Offset(node.posX * density, node.posY * density)
        val radius = (node.coreRadiusDp * density).coerceAtLeast(1f)
        val breathPhase = stableUnit("${node.id}:breath")
        val glyph = StarGlyph(
            node = node,
            world = world,
            color = color,
            coreColor = coreColor,
            // Outer halo: r×3.2, alpha 0.06–0.09 fading radially to zero.
            outerHalo = Brush.radialGradient(
                colors = listOf(color.copy(alpha = STAR_HALO_OUTER_ALPHA), color.copy(alpha = 0f)),
                center = world,
                radius = radius * STAR_HALO_OUTER_RADIUS_MULTIPLIER,
            ),
            // Inner halo: r×1.8, alpha 0.24–0.32 fading to zero.
            innerHalo = Brush.radialGradient(
                colors = listOf(color.copy(alpha = STAR_HALO_INNER_ALPHA), color.copy(alpha = 0f)),
                center = world,
                radius = radius * STAR_HALO_INNER_RADIUS_MULTIPLIER,
            ),
            breathPhase = breathPhase,
            orbitPhase = stableUnit("${node.id}:orbit"),
            orbitPeriodSeconds = 8f + 4f * stableUnit("${node.id}:orbit-period"),
        )
        glyphsById[node.id] = glyph
        glyph
    }

    val edgeWidthPx = max(0.75f * density, 1f)
    val edges = snapshot.edges.mapNotNull { edge ->
        val parent = glyphsById[edge.parentId] ?: return@mapNotNull null
        val child = glyphsById[edge.childId] ?: return@mapNotNull null
        val alpha = linkAlphaFor(child.node.isDimmed)
        val highlightAlpha = if (child.node.isDimmed) LINK_DIM_HIGHLIGHT_ALPHA else LINK_HIGHLIGHT_ALPHA
        val normalBrush = Brush.linearGradient(
            colors = listOf(
                parent.color.copy(alpha = alpha),
                child.color.copy(alpha = alpha),
            ),
            start = parent.world,
            end = child.world,
        )
        StarMapEdge(
            parentId = edge.parentId,
            childId = edge.childId,
            from = parent.world,
            to = child.world,
            parentColor = parent.color,
            childColor = child.color,
            baseAlpha = alpha,
            brush = normalBrush,
            highlightBrush = Brush.linearGradient(
                colors = listOf(
                    parent.color.copy(alpha = highlightAlpha),
                    child.color.copy(alpha = highlightAlpha),
                ),
                start = parent.world,
                end = child.world,
            ),
            widthPx = edgeWidthPx,
        )
    }

    val labels = snapshot.nodes.mapNotNull { node ->
        val centroid = node.constellationCentroid ?: return@mapNotNull null
        val text = node.constellationName?.trim().orEmpty()
        if (text.isEmpty()) {
            null
        } else {
            StarMapLabel(
                text = text,
                world = Offset(centroid.x * density, centroid.y * density),
            )
        }
    }

    return StarMapScene(stars = stars, edges = edges, labels = labels)
}

/**
 * Deterministic [0, 1) phase from an arbitrary id. String.hashCode is fixed by
 * the JVM specification, so a star's breathing/orbit rhythm is stable across
 * app restarts without persisting any animation state.
 */
internal fun stableUnit(value: String): Float {
    val hash = value.hashCode().toLong() and 0xFFFFFFFFL
    return (hash % 10_000L).toFloat() / 10_000f
}
