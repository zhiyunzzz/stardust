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
    fun formatRaShort_usesPaddedWholeHoursAndWrapsAt24() {
        assertEquals("00h", StarMapTicks.formatRaShort(0))
        assertEquals("06h", StarMapTicks.formatRaShort(6))
        assertEquals("12h", StarMapTicks.formatRaShort(12))
        assertEquals("18h", StarMapTicks.formatRaShort(18))
        assertEquals("00h", StarMapTicks.formatRaShort(24))
        assertEquals("23h", StarMapTicks.formatRaShort(-1))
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
    fun visibleRaTicks_defaultSpacingThinsToWholeHours_zoomRestoresMinutes() {
        // 72dp × 3 = 216px minimum spacing at the default 1× camera: 45px/h
        // forces the 6h step, so only 12h/18h appear and both use short labels.
        val sparse = StarMapTicks.visibleRaTicks(
            StarMapViewport(),
            landscape,
            densityPx = 3f,
            minMajorSpacingPx = 216f,
        )
        // At the default camera the 360dp-wide viewport spans the full 24h
        // (1080px world = 24h at 15dp/h); step 6h therefore yields five
        // majors across the wrapped range.
        assertEquals(25, sparse.size)
        val sparseMajors = sparse.filter { it.major }
        assertEquals(5, sparseMajors.size)
        assertEquals(listOf("12h", "18h", "00h", "06h", "12h"), sparseMajors.map { it.label })
        assertTrue(sparseMajors.none { it.label!!.contains("m") })

        // 2× zoom makes 4h fit the same min spacing; labels regain minutes.
        val zoomed = StarMapTicks.visibleRaTicks(
            StarMapViewport(offset = androidx.compose.ui.geometry.Offset(100f, 0f), scale = 2f),
            landscape,
            densityPx = 3f,
            minMajorSpacingPx = 216f,
        )
        assertEquals(12, zoomed.size)
        assertEquals(3, zoomed.count { it.major })
        assertTrue(zoomed.filter { it.major }.all { it.label!!.endsWith("m") })
        assertTrue(zoomed.filter { it.major }.any { it.label == "12h 00m" })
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

    @Test
    fun rulerGeometryConstants_shareOneSourceForTicksAndLabels() {
        assertEquals(9f, StarMapTicks.RULER_MAJOR_TICK_DP, 0f)
        assertEquals(5f, StarMapTicks.RULER_MINOR_TICK_DP, 0f)
        assertEquals(4f, StarMapTicks.RULER_LABEL_GAP_DP, 0f)
        // RA labels hang only 4dp below the 9dp tick: top = 13dp.
        assertEquals(13f, StarMapTicks.RULER_RA_LABEL_TOP_DP, 0f)
        assertEquals(
            StarMapTicks.RULER_MAJOR_TICK_DP + StarMapTicks.RULER_LABEL_GAP_DP,
            StarMapTicks.RULER_RA_LABEL_TOP_DP,
            0f,
        )
        // Dec labels sit right of the same 9dp tick: left = 13dp.
        assertEquals(13f, StarMapTicks.RULER_DEC_LABEL_LEFT_DP, 0f)
        assertEquals(
            StarMapTicks.RULER_MAJOR_TICK_DP + StarMapTicks.RULER_LABEL_GAP_DP,
            StarMapTicks.RULER_DEC_LABEL_LEFT_DP,
            0f,
        )
        assertEquals(4f, StarMapTicks.RULER_CORNER_CLEARANCE_DP, 0f)
        assertTrue(StarMapTicks.RULER_RA_LABEL_TOP_DP > StarMapTicks.RULER_MINOR_TICK_DP)
        assertTrue(StarMapTicks.RULER_DEC_LABEL_LEFT_DP > StarMapTicks.RULER_MINOR_TICK_DP)
    }

    @Test
    fun labelsOverlap_isStrict2dAabb_andGrowsOnlyTheSecondRectByClearance() {
        // x-overlap only / y-overlap only: not a collision.
        assertFalse(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 5f, 20f, 15f, 30f))
        assertFalse(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 20f, 5f, 30f, 15f))
        // Touching edges are not an overlap.
        assertFalse(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 10f, 0f, 20f, 10f))
        assertFalse(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 0f, 10f, 10f, 20f))
        // One pixel of intrusion on both axes is.
        assertTrue(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 9.5f, 9.5f, 20f, 20f))
        // B sits 4px to the right of A: clearance 4 merely touches, so no overlap;
        // clearance 5 grows B enough to collide.
        assertFalse(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 14f, 0f, 24f, 10f, clearancePx = 4f))
        assertTrue(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 14f, 0f, 24f, 10f, clearancePx = 5f))
        // Negative clearance is clamped to zero.
        assertFalse(StarMapTicks.labelsOverlap(0f, 0f, 10f, 10f, 14f, 0f, 24f, 10f, clearancePx = -50f))
    }

    @Test
    fun defaultZoomCorner_ra00hLabelIsRejectedBesideThePlus90DecLabel_unlessItClearsTheGutter() {
        val density = 3f
        // Observed default 1080px-wide layout: RA label top = 13dp, Dec label left = 13dp.
        val labelTop = StarMapTicks.RULER_RA_LABEL_TOP_DP * density
        val decLeft = StarMapTicks.RULER_DEC_LABEL_LEFT_DP * density
        val labelHeight = 15f * density
        val raWidth = 30f * density
        val decWidth = 34f * density
        val clearance = StarMapTicks.RULER_CORNER_CLEARANCE_DP * density
        val decRight = decLeft + decWidth
        val decBottom = labelTop + labelHeight
        // x=0 (00h at the default viewport): the label starts left of +90° and runs into it.
        assertTrue(
            StarMapTicks.labelsOverlap(
                0f, labelTop, raWidth, labelTop + labelHeight,
                decLeft, labelTop, decRight, decBottom,
                clearancePx = clearance,
            ),
        )
        // At x=0 and even slightly further right the RA label still collides.
        assertTrue(
            StarMapTicks.labelsOverlap(
                20f, labelTop, 20f + raWidth, labelTop + labelHeight,
                decLeft, labelTop, decRight, decBottom,
                clearancePx = clearance,
            ),
        )
        // Only once its left edge clears the +90° label plus the 4dp gutter is it drawn.
        val clearLeft = decRight + clearance
        assertFalse(
            StarMapTicks.labelsOverlap(
                clearLeft, labelTop, clearLeft + raWidth, labelTop + labelHeight,
                decLeft, labelTop, decRight, decBottom,
                clearancePx = clearance,
            ),
        )
        // Without the gutter the label would still be skipped a little earlier.
        assertTrue(
            StarMapTicks.labelsOverlap(
                clearLeft - 1f, labelTop, clearLeft - 1f + raWidth, labelTop + labelHeight,
                decLeft, labelTop, decRight, decBottom,
                clearancePx = clearance,
            ),
        )
    }
}
