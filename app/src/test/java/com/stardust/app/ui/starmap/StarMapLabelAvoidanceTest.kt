package com.stardust.app.ui.starmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the S10i constellation-label 2D AABB avoidance scratch. */
class StarMapLabelAvoidanceTest {
    @Test
    fun placeLabel_prefersThePreferredSlot_andRecordsItsRect() {
        val scratch = LabelAabbScratch(maxOccupied = 4)
        val top = scratch.placeLabel(left = 10f, preferredBottom = 100f, width = 50f, height = 20f, gap = 6f, viewportWidth = 500f, viewportHeight = 800f)
        assertEquals(80f, top, 0f)
        assertEquals(1, scratch.count)
        assertTrue(scratch.overlaps(10f, 80f, 60f, 100f))
        // Merely touching edges are not an overlap.
        assertFalse(scratch.overlaps(0f, 80f, 10f, 100f))
        assertFalse(scratch.overlaps(10f, 100f, 60f, 120f))
        // A tiny intrusion on either axis does count.
        assertTrue(scratch.overlaps(59.5f, 99.5f, 90f, 130f))
    }

    @Test
    fun placeLabel_shiftsUpByHeightPlusGapWhenThePreferredSlotCollides() {
        val scratch = LabelAabbScratch(maxOccupied = 4)
        scratch.add(10f, 80f, 60f, 100f)
        val top = scratch.placeLabel(left = 10f, preferredBottom = 100f, width = 50f, height = 20f, gap = 6f, viewportWidth = 500f, viewportHeight = 800f)
        // Preferred top 80 collides; next bottom = 100 - (20 + 6) = 74 -> top 54.
        assertEquals(54f, top, 0f)
        assertEquals(2, scratch.count)
        assertTrue(scratch.overlaps(10f, 54f, 60f, 74f))
        // The 6px air gap between the stacked labels stays free.
        assertFalse(scratch.overlaps(10f, 74f, 60f, 80f))
    }

    @Test
    fun placeLabel_usesAtMostThreeUpwardShiftsAfterThePreferredSlot() {
        val scratch = LabelAabbScratch(maxOccupied = 6)
        // Occupy the preferred slot (top 180) and generations 1..3 (154, 128, 102).
        scratch.add(10f, 180f, 60f, 200f)
        scratch.add(10f, 154f, 60f, 174f)
        scratch.add(10f, 128f, 60f, 148f)
        scratch.add(10f, 102f, 60f, 122f)
        // A fifth free slot (top 76, bottom 96) must NOT be used: only 3 shifts are allowed.
        assertEquals(
            Float.NaN,
            scratch.placeLabel(left = 10f, preferredBottom = 200f, width = 50f, height = 20f, gap = 6f, viewportWidth = 500f, viewportHeight = 800f),
            0f,
        )
        assertEquals(4, scratch.count)
        // With a fourth shift allowed the very same call lands on top 76.
        val deeper = scratch.placeLabel(
            left = 10f,
            preferredBottom = 200f,
            width = 50f,
            height = 20f,
            gap = 6f,
            viewportWidth = 500f,
            viewportHeight = 800f,
            maxShifts = 4,
        )
        assertEquals(76f, deeper, 0f)
        assertEquals(5, scratch.count)
    }

    @Test
    fun placeLabel_zeroShiftsOnlyTriesThePreferredSlot() {
        val scratch = LabelAabbScratch(maxOccupied = 2)
        scratch.add(10f, 80f, 60f, 100f)
        assertEquals(
            Float.NaN,
            scratch.placeLabel(10f, 100f, 50f, 20f, 6f, 500f, 800f, maxShifts = 0),
            0f,
        )
        assertEquals(1, scratch.count)
        // Free slot with zero shifts still succeeds.
        assertEquals(80f, scratch.placeLabel(100f, 100f, 50f, 20f, 6f, 500f, 800f, maxShifts = 0), 0f)
        assertEquals(2, scratch.count)
    }

    @Test
    fun placeLabel_returnsNaNWhenShiftingWouldLeaveTheViewportTop() {
        val scratch = LabelAabbScratch(maxOccupied = 3)
        // Preferred slot is occupied; the only shift would put bottom at -16.
        scratch.add(10f, -10f, 60f, 10f)
        assertEquals(
            Float.NaN,
            scratch.placeLabel(10f, 10f, 50f, 20f, 6f, 500f, 800f),
            0f,
        )
        assertEquals(1, scratch.count)
        assertEquals(Float.NaN, scratch.placeLabel(10f, 0f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(Float.NaN, scratch.placeLabel(10f, -30f, 50f, 20f, 6f, 500f, 800f), 0f)
    }

    @Test
    fun placeLabel_skipsASlotStartingBelowTheViewport_butAcceptsTopEdgeOverlap() {
        val scratch = LabelAabbScratch(maxOccupied = 3)
        // Preferred top 70 >= viewportHeight 60: off-screen, so try the next slot.
        val top = scratch.placeLabel(10f, 90f, 50f, 20f, 6f, 500f, 60f)
        assertEquals(44f, top, 0f)
        // A label that still has visible pixels above y=0 is accepted.
        val partiallyVisible = LabelAabbScratch(maxOccupied = 2)
        assertEquals(-12f, partiallyVisible.placeLabel(10f, 8f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(1, partiallyVisible.count)
    }

    @Test
    fun placeLabel_rejectsUnusableSizesAndHorizontallyOffscreenRects() {
        val scratch = LabelAabbScratch(maxOccupied = 3)
        assertEquals(Float.NaN, scratch.placeLabel(10f, 100f, 0f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(Float.NaN, scratch.placeLabel(10f, 100f, 50f, 0f, 6f, 500f, 800f), 0f)
        assertEquals(Float.NaN, scratch.placeLabel(-50f, 100f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(Float.NaN, scratch.placeLabel(500f, 100f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(0, scratch.count)
        // Partially visible labels are fine; negative gaps are treated as zero.
        scratch.add(10f, 80f, 60f, 100f)
        assertEquals(80f, scratch.placeLabel(490f, 100f, 50f, 20f, -10f, 500f, 800f), 0f)
        assertEquals(60f, scratch.placeLabel(10f, 100f, 50f, 20f, -10f, 500f, 800f), 0f)
        assertEquals(3, scratch.count)
    }

    @Test
    fun labelsAtDifferentHorizontalBandsCanShareTheSameTop() {
        val scratch = LabelAabbScratch(maxOccupied = 4)
        assertEquals(80f, scratch.placeLabel(10f, 100f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(80f, scratch.placeLabel(70f, 100f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(2, scratch.count)
        // A third label overlapping the first horizontally is pushed one slot up.
        assertEquals(54f, scratch.placeLabel(20f, 100f, 50f, 20f, 6f, 500f, 800f), 0f)
    }

    @Test
    fun scratch_clearAndCapacityGuard_keepCountConsistent() {
        val scratch = LabelAabbScratch(maxOccupied = 1)
        scratch.add(0f, 0f, 10f, 10f)
        scratch.add(20f, 20f, 30f, 30f) // beyond capacity: silently ignored
        assertEquals(1, scratch.count)
        assertFalse(scratch.overlaps(20f, 20f, 30f, 30f))
        assertTrue(scratch.overlaps(5f, 5f, 6f, 6f))
        scratch.clear()
        assertEquals(0, scratch.count)
        assertFalse(scratch.overlaps(5f, 5f, 6f, 6f))
        // The same backing buffer is reused after clear().
        assertEquals(80f, scratch.placeLabel(10f, 100f, 50f, 20f, 6f, 500f, 800f), 0f)
        assertEquals(1, scratch.count)
        // Internal layout constants are part of the measured spec.
        assertEquals(3, MAX_CONSTELLATION_LABEL_SHIFTS)
        assertEquals(3f, LABEL_AVOID_GAP_DP, 0f)
    }
}
