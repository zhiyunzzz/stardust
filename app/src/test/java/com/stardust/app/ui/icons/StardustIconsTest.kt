package com.stardust.app.ui.icons

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.components.StardustIconVisualSize
import com.stardust.app.ui.components.StardustTouchTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * S1a contract tests for the hand-built line icon set:
 * 15 icons, 24dp viewBox, 1.25dp uniform round stroke, no solid fills,
 * visual size 20-22dp inside a >= 48dp touch target.
 */
class StardustIconsTest {

    private val icons = StardustIcons.all

    @Test
    fun catalog_containsAllFifteenIcons_withUniqueNames() {
        val expectedNames = listOf(
            "ViewSwitch", "Search", "Focus", "More", "Plus", "FitAll", "Back",
            "SkySurvey", "Timelapse", "Lan", "ImportExport", "Palette",
            "Settings", "Delete", "Reignite",
        )
        assertEquals(15, icons.size)
        assertEquals(expectedNames, icons.map { it.name })
        assertEquals(15, icons.map { it.name }.toSet().size)
    }

    @Test
    fun everyIcon_usesTheStandard24ViewBox() {
        for (icon in icons) {
            assertEquals(24.dp, icon.defaultWidth)
            assertEquals(24.dp, icon.defaultHeight)
            assertEquals(24f, icon.viewportWidth, 0f)
            assertEquals(24f, icon.viewportHeight, 0f)
        }
    }

    @Test
    fun everyPath_isA125RoundStrokeWithNoSolidFill() {
        for (icon in icons) {
            val paths = icon.root.filterIsInstance<VectorPath>()
            assertTrue("${icon.name} must draw at least one path", paths.isNotEmpty())
            for (path in paths) {
                assertNull("${icon.name} must not use a solid fill", path.fill)
                assertNotNull("${icon.name} must be stroked", path.stroke)
                assertTrue(
                    "${icon.name} stroke width was ${path.strokeLineWidth}",
                    abs(path.strokeLineWidth - 1.25f) < 0.0001f,
                )
                assertEquals(StrokeCap.Round, path.strokeLineCap)
                assertEquals(StrokeJoin.Round, path.strokeLineJoin)
                assertTrue("${icon.name} path is empty", path.pathData.isNotEmpty())
            }
        }
    }

    @Test
    fun iconVisualSize_andTouchTarget_matchTheRedLines() {
        assertTrue(StardustIconVisualSize.value in 20f..22f)
        assertTrue(StardustTouchTarget.value >= 48f)
        assertEquals(22f, StardustIconVisualSize.value, 0f)
        assertEquals(48f, StardustTouchTarget.value, 0f)
    }
}
