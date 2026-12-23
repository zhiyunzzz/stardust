package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the celestial RA / Dec ruler math and formatting. */
class StarMapTicksTest {
    private val density = 3f
    private val landscape = Rect(0f, 0f, 1080f, 600f)

    @Test
    fun formatRa_wrapsAt24HoursAndRoundsToTheNearestMinute() {
        assertEquals("04h 12m", StarMapTicks.formatRa(4.2f))
        assertEquals("00h 00m", StarMapTicks.formatRa(0f))
        assertEquals("00h 00m", StarMapTicks.formatRa(24f))
        assertEquals("23h 00m", StarMapTicks.formatRa(-1f))
        assertEquals("00h 00m", StarMapTicks.formatRa(23.999f))
        assertEquals("12h 30m", StarMapTicks.formatRa(12.5f))
    }

    @Test
    fun formatDec_signsNonZeroValuesAndClampsToTheCelestialSphere() {
        assertEquals("0°", StarMapTicks.formatDec(0f))
        assertEquals("0°", StarMapTicks.formatDec(-0.4f))
        assertEquals("+18°", StarMapTicks.formatDec(18f))
        assertEquals("-6°", StarMapTicks.formatDec(-6f))
        assertEquals("+90°", StarMapTicks.formatDec(90.4f))
        assertEquals("-90°", StarMapTicks.formatDec(-91f))
    }

    @Test
    fun raAndDecMappings_use15dpPerHourAndQuarterDegreePerDp() {
        assertEquals(12f, StarMapTicks.raHoursAt(0f, density), 0f)
        assertEquals(14f, StarMapTicks.raHoursAt(90f, density), 0f)
        assertEquals(0f, StarMapTicks.raHoursAt(10f, 0f), 0f)
        assertEquals(1f, StarMapTicks.decDegreesAt(-12f, density), 0f)
        assertEquals(-1f, StarMapTicks.decDegreesAt(12f, density), 0f)
        assertEquals(0f, StarMapTicks.decDegreesAt(10f, 0f), 0f)
    }

    @Test
    fun visibleRaTicks_coverTheViewportAndAdaptMajorSpacing() {
        val ticks = StarMapTicks.visibleRaTicks(
            StarMapViewport(),
            landscape,
            densityPx = 3f,
            minMajorSpacingPx = 180f,
        )
        assertEquals(25, ticks.size)
        assertEquals(7, ticks.count { it.major })
        assertEquals(0f, ticks.first().worldX, 0f)
        assertEquals("12h 00m", ticks.first().label)
        assertEquals(540f, ticks[12].worldX, 0f)
        assertEquals("00h 00m", ticks[12].label)
        assertTrue(ticks[12].major)
        assertEquals("12h 00m", ticks.last().label)
        assertTrue(ticks.filter { it.major }.all { it.label != null })
        assertTrue(ticks.filterNot { it.major }.all { it.label == null })
    }

    @Test
    fun visibleRaTicks_followPanAndZoomInWorldCoordinates() {
        val ticks = StarMapTicks.visibleRaTicks(
            StarMapViewport(offset = androidx.compose.ui.geometry.Offset(100f, 0f), scale = 2f),
            landscape,
            densityPx = 3f,
            minMajorSpacingPx = 180f,
        )
        assertEquals(12, ticks.size)
        assertEquals(6, ticks.count { it.major })
        assertEquals(-45f, ticks.first().worldX, 0f)
        assertEquals(450f, ticks.last().worldX, 0f)
        val firstScreenX = ticks.first().worldX * 2f + 100f
        assertTrue(firstScreenX >= 0f && firstScreenX <= landscape.right)
    }

    @Test
    fun visibleDecTicks_areClampedSortedAndSkipLabelsOnMinorRows() {
        val ticks = StarMapTicks.visibleDecTicks(
            StarMapViewport(),
            landscape,
            densityPx = 3f,
            minMajorSpacingPx = 180f,
        )
        assertEquals(9, ticks.size)
        assertEquals(3, ticks.count { it.major })
        assertEquals(listOf("0°", "-18°", "-36°"), ticks.filter { it.major }.map { it.label })
        assertTrue(ticks.zipWithNext().all { (a, b) -> b.worldY > a.worldY })
        assertEquals(576f, ticks.last().worldY, 0f)
        assertTrue(ticks.filterNot { it.major }.all { it.label == null })

        val clamped = StarMapTicks.visibleDecTicks(
            StarMapViewport(),
            Rect(0f, 0f, 1080f, 1400f),
            densityPx = 3f,
            minMajorSpacingPx = 180f,
        )
        assertEquals(16, clamped.size)
        assertEquals(6, clamped.count { it.major })
        assertEquals("-90°", clamped.last().label)
        assertEquals(1080f, clamped.last().worldY, 0f)
    }

    @Test
    fun invalidViewports_yieldEmptyTickLists() {
        assertTrue(StarMapTicks.visibleRaTicks(StarMapViewport(), Rect(0f, 0f, 0f, 600f), 3f, 180f).isEmpty())
        assertTrue(StarMapTicks.visibleDecTicks(StarMapViewport(), Rect(0f, 0f, 1080f, 0f), 3f, 180f).isEmpty())
        assertTrue(StarMapTicks.visibleRaTicks(StarMapViewport(), landscape, 0f, 180f).isEmpty())
        assertTrue(StarMapTicks.visibleRaTicks(StarMapViewport(scale = 2f), landscape, 3f, 180f).isNotEmpty())
        assertNotNull(StarMapTicks.visibleDecTicks(StarMapViewport(), landscape, 3f, 180f).firstOrNull())
        assertNull(StarMapTicks.visibleRaTicks(StarMapViewport(), landscape, 3f, 180f).firstOrNull { !it.major && it.label != null })
    }
}
