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

/** 30-day dimming multiplies the whole glyph by this factor (DESIGN_SYSTEM §6.4). */
const val STAR_DIM_BRIGHTNESS: Float = 0.35f

const val LINK_BASE_ALPHA: Float = 0.24f
const val LINK_DIMMED_ALPHA: Float = 0.10f
const val LINK_HIGHLIGHT_ALPHA: Float = 0.72f
const val LINK_DIM_HIGHLIGHT_ALPHA: Float = 0.35f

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

/** A constellation link drawn in the active theme's link colour. */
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
    /** Unclamped world width; the Canvas applies the 1px viewport clamp. */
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
        val radius = max(node.coreRadiusDp * density, 1f)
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
    val edges = snapshot.edges.mapNotNull { edge ->
        val parent = glyphsById[edge.parentId] ?: return@mapNotNull null
        val child = glyphsById[edge.childId] ?: return@mapNotNull null
        val alpha = linkAlphaFor(child.dimBrightness, params.dormancy.floor)
        val highlightAlpha = linkHighlightAlphaFor(child.dimBrightness, params.dormancy.floor)
        val normalBrush = Brush.linearGradient(
            colors = listOf(
                palette.link.copy(alpha = alpha),
                palette.link.copy(alpha = alpha),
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
                    palette.link.copy(alpha = highlightAlpha),
                    palette.link.copy(alpha = highlightAlpha),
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

    return StarMapScene(
        stars = stars,
        edges = edges,
        labels = labels,
        orbitPattern = params.orbitPattern,
        linkPattern = params.linkPattern,
    )
}
