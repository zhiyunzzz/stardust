package com.stardust.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import com.stardust.app.core.status.StarStatusIcon

/**
 * Monochrome 24×24 solid status silhouettes shared by status chips, the status
 * legend, the customizer and the star-map canvas.
 *
 * Every icon is one filled, closed NonZero silhouette in currentColor (the
 * caller's category tint). There are no strokes, outlines, hollow rings or
 * internal cut-outs: the six-point and eight-point stars are solid unions of
 * two same-winding polygons, and the two/three beads are solid overlapping-free
 * ovals. Shape belongs to the status; colour is exclusively the category's.
 */
@Composable
internal fun StatusGlyph(
    icon: StarStatusIcon,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawStatusGlyph(
            icon = icon,
            center = Offset(size.width / 2f, size.height / 2f),
            unit = size.minDimension / 24f,
            color = color,
        )
    }
}

/**
 * Draws [icon] centred on [center] as a solid fill. One viewport unit is 1/24
 * of the intended icon box; [alpha] is forwarded to the fill only (used by
 * status dimming and map fades).
 */
internal fun DrawScope.drawStatusGlyph(
    icon: StarStatusIcon,
    center: Offset,
    unit: Float,
    color: Color,
    alpha: Float = 1f,
) {
    val path = StatusGlyphPaths.pathFor(icon)
    withTransform({
        translate(left = center.x - 12f * unit, top = center.y - 12f * unit)
        scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero)
    }) {
        drawPath(path = path, color = color, alpha = alpha, style = Fill)
    }
}

/**
 * Lazily built 24×24 master paths, shared by every render site so the map's
 * per-frame draw loop only transforms and fills cached paths.
 *
 * Masters follow the product's twelve-symbol optically balanced SVG library
 * 1:1. SVG elliptical arcs were converted to centre parameterisation for
 * [Path.arcTo]; all radii and angles are expressed in the same 24-unit viewport.
 */
internal object StatusGlyphPaths {
    private val paths: Map<StarStatusIcon, Path> =
        StarStatusIcon.entries.associateWith { buildMaster(it) }

    fun pathFor(icon: StarStatusIcon): Path = paths.getValue(icon)

    private fun buildMaster(icon: StarStatusIcon): Path = Path().apply {
        fillType = PathFillType.NonZero
        when (icon) {
            StarStatusIcon.DOT -> addOval(Rect(6.15f, 6.15f, 17.85f, 17.85f))

            StarStatusIcon.SPARK_4 -> {
                moveTo(12.00f, 4.70f)
                quadraticBezierTo(14.15f, 9.85f, 19.30f, 12.00f)
                quadraticBezierTo(14.15f, 14.15f, 12.00f, 19.30f)
                quadraticBezierTo(9.85f, 14.15f, 4.70f, 12.00f)
                quadraticBezierTo(9.85f, 9.85f, 12.00f, 4.70f)
                close()
            }

            StarStatusIcon.HEXAGRAM -> {
                // Two opposing triangles, both clockwise: NonZero fills the union.
                moveTo(12.00f, 4.80f)
                lineTo(18.24f, 15.60f)
                lineTo(5.76f, 15.60f)
                close()
                moveTo(12.00f, 19.20f)
                lineTo(5.76f, 8.40f)
                lineTo(18.24f, 8.40f)
                close()
            }

            StarStatusIcon.PENTAGRAM -> {
                moveTo(12.00f, 5.05f)
                lineTo(14.00f, 9.75f)
                lineTo(19.09f, 10.20f)
                lineTo(15.23f, 13.55f)
                lineTo(16.38f, 18.53f)
                lineTo(12.00f, 15.90f)
                lineTo(7.62f, 18.53f)
                lineTo(8.77f, 13.55f)
                lineTo(4.91f, 10.20f)
                lineTo(10.00f, 9.75f)
                close()
            }

            StarStatusIcon.OCTAGRAM -> {
                // Diamond (square rotated 45°) and square, both clockwise.
                moveTo(12.00f, 5.25f)
                lineTo(18.75f, 12.00f)
                lineTo(12.00f, 18.75f)
                lineTo(5.25f, 12.00f)
                close()
                moveTo(16.77f, 7.23f)
                lineTo(16.77f, 16.77f)
                lineTo(7.23f, 16.77f)
                lineTo(7.23f, 7.23f)
                close()
            }

            StarStatusIcon.CRESCENT -> {
                // Outer limb (r=6.95, large clockwise arc) minus the inner cut
                // (r=5.65, counter-clockwise back to the first tip).
                arcTo(
                    rect = Rect(5.6018f, 4.7596f, 19.5018f, 18.6596f),
                    startAngleDegrees = 19.3294f,
                    sweepAngleDegrees = 251.3156f,
                    forceMoveTo = true,
                )
                arcTo(
                    rect = Rect(10.3716f, 3.6288f, 21.6716f, 14.9288f),
                    startAngleDegrees = -126.8906f,
                    sweepAngleDegrees = -176.2445f,
                    forceMoveTo = false,
                )
                close()
            }

            StarStatusIcon.HALF_DISK -> {
                // Solid left half of the circle centred at (15.01, 12), r=7.10.
                arcTo(
                    rect = Rect(7.91f, 4.90f, 22.11f, 19.10f),
                    startAngleDegrees = -90.00f,
                    sweepAngleDegrees = -180.00f,
                    forceMoveTo = true,
                )
                close()
            }

            StarStatusIcon.HEXAGON -> {
                moveTo(12.00f, 5.55f)
                lineTo(17.59f, 8.78f)
                lineTo(17.59f, 15.22f)
                lineTo(12.00f, 18.45f)
                lineTo(6.41f, 15.22f)
                lineTo(6.41f, 8.77f)
                close()
            }

            StarStatusIcon.TRIANGLE -> {
                moveTo(12.00f, 5.02f)
                lineTo(19.20f, 17.49f)
                lineTo(4.80f, 17.49f)
                close()
            }

            StarStatusIcon.BINARY -> {
                // Two solid beads; clear gap ≈2.35 viewport units.
                addOval(Rect(8.88f - 4.10f, 14.12f - 4.10f, 8.88f + 4.10f, 14.12f + 4.10f))
                addOval(Rect(16.38f - 2.85f, 8.62f - 2.85f, 16.38f + 2.85f, 8.62f + 2.85f))
            }

            StarStatusIcon.CLUSTER -> {
                // Three solid beads; minimum clear gap ≈1.86 viewport units.
                addOval(Rect(8.43f - 3.70f, 14.88f - 3.70f, 8.43f + 3.70f, 14.88f + 3.70f))
                addOval(Rect(16.62f - 2.65f, 15.42f - 2.65f, 16.62f + 2.65f, 15.42f + 2.65f))
                addOval(Rect(13.08f - 2.10f, 7.52f - 2.10f, 13.08f + 2.10f, 7.52f + 2.10f))
            }

            StarStatusIcon.COMET_CORE -> {
                // Solid droplet: round head r=4.55 (large counter-clockwise arc)
                // with its point directed to the upper-right apex (18.86, 5.14).
                arcTo(
                    rect = Rect(5.1220f, 9.7780f, 14.2220f, 18.8780f),
                    startAngleDegrees = -114.5719f,
                    sweepAngleDegrees = -220.8563f,
                    forceMoveTo = true,
                )
                lineTo(18.86f, 5.14f)
                close()
            }
        }
    }
}
