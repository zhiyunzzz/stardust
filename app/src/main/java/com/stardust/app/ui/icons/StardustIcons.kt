package com.stardust.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.unit.dp

/**
 * Stardust's hand-built line icon set.
 *
 * Every icon uses a 24dp viewBox, a uniform 1.25dp stroke, round caps and
 * joins, and no solid fills so it inherits the current tint. This replaces
 * Material's filled/duotone icons and keeps the star-map look consistent.
 * Visual size is ~20-22dp; touch targets are handled by StardustIconButton
 * (48dp minimum).
 */
object StardustIcons {

    /** Top bar: switch between star map and list views. */
    val ViewSwitch: ImageVector = stardustIcon("ViewSwitch") {
        dot(5f, 6f)
        moveTo(9f, 6f); lineTo(20f, 6f)
        dot(5f, 12f)
        moveTo(9f, 12f); lineTo(20f, 12f)
        dot(5f, 18f)
        moveTo(9f, 18f); lineTo(15f, 18f)
    }

    /** Top bar: search stars and memories. */
    val Search: ImageVector = stardustIcon("Search") {
        circle(10.75f, 10.75f, 6.25f)
        moveTo(15.5f, 15.5f); lineTo(20.25f, 20.25f)
    }

    /** Top bar: enter focus mode. A quiet timer ring with two hands. */
    val Focus: ImageVector = stardustIcon("Focus") {
        circle(12f, 12f, 8.25f)
        moveTo(12f, 12f); lineTo(12f, 7.25f)
        moveTo(12f, 12f); lineTo(15.25f, 13.9f)
    }

    /** Top bar: overflow menu. */
    val More: ImageVector = stardustIcon("More") {
        dot(5.5f, 12f)
        dot(12f, 12f)
        dot(18.5f, 12f)
    }

    /** Bottom bar: thin ring + plus. */
    val Plus: ImageVector = stardustIcon("Plus") {
        circle(12f, 12f, 9f)
        moveTo(12f, 7.5f); lineTo(12f, 16.5f)
        moveTo(7.5f, 12f); lineTo(16.5f, 12f)
    }

    /** Recenter and fit the whole constellation: universal map crosshair/locate reticle. */
    val FitAll: ImageVector = stardustIcon("FitAll") {
        circle(12f, 12f, 6f)
        moveTo(12f, 2.75f); lineTo(12f, 6f)
        moveTo(12f, 18f); lineTo(12f, 21.25f)
        moveTo(2.75f, 12f); lineTo(6f, 12f)
        moveTo(18f, 12f); lineTo(21.25f, 12f)
        dot(12f, 12f)
    }

    /** Navigate back. */
    val Back: ImageVector = stardustIcon("Back") {
        moveTo(19.25f, 12f); lineTo(4.75f, 12f)
        moveTo(10.75f, 6f); lineTo(4.75f, 12f); lineTo(10.75f, 18f)
    }

    /** Sky survey: a scope reticle with a still centre. */
    val SkySurvey: ImageVector = stardustIcon("SkySurvey") {
        circle(12f, 12f, 8.25f)
        moveTo(12f, 3.75f); lineTo(12f, 9.25f)
        moveTo(12f, 14.75f); lineTo(12f, 20.25f)
        moveTo(3.75f, 12f); lineTo(9.25f, 12f)
        moveTo(14.75f, 12f); lineTo(20.25f, 12f)
        circle(12f, 12f, 1.25f)
    }

    /** Timelapse replay: play inside a ring. */
    val Timelapse: ImageVector = stardustIcon("Timelapse") {
        circle(12f, 12f, 8.25f)
        moveTo(10.25f, 8.25f); lineTo(16f, 12f); lineTo(10.25f, 15.75f); close()
    }

    /** LAN workbench: three connected nodes. */
    val Lan: ImageVector = stardustIcon("Lan") {
        circle(5.5f, 6f, 2f)
        circle(18.5f, 6f, 2f)
        circle(12f, 18.5f, 2f)
        moveTo(7.25f, 6.9f); lineTo(10.4f, 16.7f)
        moveTo(16.75f, 6.9f); lineTo(13.6f, 16.7f)
        moveTo(7.5f, 6f); lineTo(16.5f, 6f)
    }

    /** Import / export: one arrow up, one arrow down. */
    val ImportExport: ImageVector = stardustIcon("ImportExport") {
        moveTo(8.5f, 19.5f); lineTo(8.5f, 4.5f)
        moveTo(4.75f, 8.25f); lineTo(8.5f, 4.5f); lineTo(12.25f, 8.25f)
        moveTo(15.5f, 4.5f); lineTo(15.5f, 19.5f)
        moveTo(11.75f, 15.75f); lineTo(15.5f, 19.5f); lineTo(19.25f, 15.75f)
    }

    /** Category palette: a planet with four mineral dots. */
    val Palette: ImageVector = stardustIcon("Palette") {
        circle(12f, 12f, 8.25f)
        dot(8.75f, 9.5f)
        dot(13.25f, 8f)
        dot(15.25f, 12.25f)
        dot(9.75f, 14.75f)
    }

    /** Settings: three calibration sliders. */
    val Settings: ImageVector = stardustIcon("Settings") {
        moveTo(3.75f, 6f); lineTo(7f, 6f)
        moveTo(11f, 6f); lineTo(20.25f, 6f)
        circle(9f, 6f, 1.5f)

        moveTo(3.75f, 12f); lineTo(13f, 12f)
        moveTo(17f, 12f); lineTo(20.25f, 12f)
        circle(15f, 12f, 1.5f)

        moveTo(3.75f, 18f); lineTo(5.5f, 18f)
        moveTo(9.5f, 18f); lineTo(20.25f, 18f)
        circle(7.5f, 18f, 1.5f)
    }

    /** Delete star: a thin outlined bin. */
    val Delete: ImageVector = stardustIcon("Delete") {
        moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f)
        moveTo(9.25f, 6.5f); lineTo(9.25f, 4.5f); lineTo(14.75f, 4.5f); lineTo(14.75f, 6.5f)
        moveTo(6f, 6.5f); lineTo(7.1f, 19.5f); lineTo(16.9f, 19.5f); lineTo(18f, 6.5f)
        moveTo(10f, 10.25f); lineTo(10.4f, 16f)
        moveTo(14f, 10.25f); lineTo(13.6f, 16f)
    }

    /** Reignite a fallen star: a four-point ember with a small new spark. */
    val Reignite: ImageVector = stardustIcon("Reignite") {
        moveTo(11f, 4.5f)
        curveTo(11.8f, 8.2f, 13.9f, 10.3f, 17.6f, 11f)
        curveTo(13.9f, 11.7f, 11.8f, 13.8f, 11f, 17.5f)
        curveTo(10.2f, 13.8f, 8.1f, 11.7f, 4.4f, 11f)
        curveTo(8.1f, 10.3f, 10.2f, 8.2f, 11f, 4.5f)
        close()
        moveTo(18f, 15.5f); lineTo(18f, 20.5f)
        moveTo(15.5f, 18f); lineTo(20.5f, 18f)
    }

    /** All 15 icons, useful for icon-sheet previews and design-token tests. */
    val all: List<ImageVector> = listOf(
        ViewSwitch, Search, Focus, More, Plus, FitAll, Back,
        SkySurvey, Timelapse, Lan, ImportExport, Palette, Settings, Delete, Reignite,
    )
}

private const val ICON_VIEWPORT = 24f
private const val ICON_STROKE_WIDTH = 1.25f

private fun stardustIcon(
    name: String,
    block: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = ICON_VIEWPORT,
    viewportHeight = ICON_VIEWPORT,
).apply {
    addPath(
        pathData = PathData { block() },
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = ICON_STROKE_WIDTH,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}.build()

/**
 * A round-capped near-zero segment. With a 1.25dp round cap it reads as a
 * quiet dot at the given centre while staying part of the same stroked path.
 */
private fun PathBuilder.dot(x: Float, y: Float) {
    moveTo(x - 0.2f, y)
    lineTo(x + 0.2f, y)
}

/** Adds a stroked circle using two semicircular relative arcs. */
private fun PathBuilder.circle(cx: Float, cy: Float, radius: Float) {
    moveTo(cx - radius, cy)
    arcToRelative(
        a = radius,
        b = radius,
        theta = 0f,
        isMoreThanHalf = true,
        isPositiveArc = true,
        dx1 = radius * 2f,
        dy1 = 0f,
    )
    arcToRelative(
        a = radius,
        b = radius,
        theta = 0f,
        isMoreThanHalf = true,
        isPositiveArc = true,
        dx1 = -radius * 2f,
        dy1 = 0f,
    )
    close()
}
