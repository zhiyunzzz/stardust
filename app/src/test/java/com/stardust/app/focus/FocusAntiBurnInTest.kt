package com.stardust.app.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** S5 contract tests for the anti-burn-in shift pattern and dimming thresholds. */
class FocusAntiBurnInTest {

    @Test
    fun constants_matchTheDesignContract() {
        assertEquals(2f, FocusAntiBurnIn.MIN_SHIFT_DP, 0f)
        assertEquals(4f, FocusAntiBurnIn.MAX_SHIFT_DP, 0f)
        assertEquals(30_000L, FocusAntiBurnIn.DIM_AFTER_MILLIS)
        assertEquals(45_000L, FocusAntiBurnIn.SHIFT_INTERVAL_MILLIS)
    }

    @Test
    fun pattern_cyclesAndStaysWithinTwoToFourDp() {
        val firstCycle = (0L until FocusAntiBurnIn.patternSize.toLong())
            .map { FocusAntiBurnIn.shiftFor(it, motionEnabled = true) }
            .toSet()
        assertEquals(FocusAntiBurnIn.patternSize, firstCycle.size)
        for (shift in firstCycle) {
            assertTrue("x=${shift.xDp}", abs(shift.xDp) in 2f..4f)
            assertTrue("y=${shift.yDp}", abs(shift.yDp) in 2f..4f)
        }
        assertEquals(
            FocusAntiBurnIn.shiftFor(0L, motionEnabled = true),
            FocusAntiBurnIn.shiftFor(FocusAntiBurnIn.patternSize.toLong(), motionEnabled = true),
        )
    }

    @Test
    fun shiftFor_handlesNegativeTicksWithoutLeavingThePattern() {
        val size = FocusAntiBurnIn.patternSize.toLong()
        for (tick in -2 * size..2 * size) {
            val shift = FocusAntiBurnIn.shiftFor(tick, motionEnabled = true)
            val normalized = Math.floorMod(tick, size)
            assertEquals(
                FocusAntiBurnIn.shiftFor(normalized, motionEnabled = true),
                shift,
            )
            assertTrue(abs(shift.xDp) in 2f..4f)
            assertTrue(abs(shift.yDp) in 2f..4f)
        }
    }

    @Test
    fun clampShift_clampsMagnitudeWhilePreservingSign() {
        assertEquals(FocusShift(2f, -2f), FocusAntiBurnIn.clampShift(0.5f, -1f))
        assertEquals(FocusShift(-4f, 4f), FocusAntiBurnIn.clampShift(-99f, 99f))
        assertEquals(FocusShift(2.5f, -3.5f), FocusAntiBurnIn.clampShift(2.5f, -3.5f))
        assertEquals(FocusShift(4f, -2f), FocusAntiBurnIn.clampShift(4f, -2f))
    }

    @Test
    fun clampShift_keepsZeroAndDropsNonFiniteAxes() {
        assertEquals(FocusShift(0f, 0f), FocusAntiBurnIn.clampShift(0f, 0f))
        assertEquals(FocusShift(0f, 3f), FocusAntiBurnIn.clampShift(Float.NaN, 3f))
        assertEquals(
            FocusShift(0f, 0f),
            FocusAntiBurnIn.clampShift(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY),
        )
        assertEquals(FocusShift(0f, -2f), FocusAntiBurnIn.clampShift(0f, -0.001f))
    }

    @Test
    fun disabledMotion_keepsBurnInShiftForEveryTick() {
        for (tick in -3L..12L) {
            val shift = FocusAntiBurnIn.shiftFor(tick, motionEnabled = false)
            assertEquals(FocusAntiBurnIn.shiftFor(tick, motionEnabled = true), shift)
            assertTrue(abs(shift.xDp) in 2f..4f)
            assertTrue(abs(shift.yDp) in 2f..4f)
        }
        assertEquals(
            FocusShift(4f, -4f),
            FocusAntiBurnIn.clampShift(4f, -4f, motionEnabled = false),
        )
    }

    @Test
    fun shiftForElapsed_holdsThroughAnEnteringNightVisionTransitionAcrossATick() {
        val start = 44_900L
        val duration = 320L
        val before = FocusAntiBurnIn.shiftFor(0L, motionEnabled = true)
        val after = FocusAntiBurnIn.shiftFor(1L, motionEnabled = true)

        assertEquals(
            before,
            FocusAntiBurnIn.shiftForElapsed(45_000L, true, start, duration),
        )
        // Inclusive start, exclusive end: the last frozen millisecond is 45_219.
        assertEquals(
            before,
            FocusAntiBurnIn.shiftForElapsed(45_219L, true, start, duration),
        )
        assertEquals(
            after,
            FocusAntiBurnIn.shiftForElapsed(45_220L, true, start, duration),
        )
    }

    @Test
    fun shiftForElapsed_usesTheLeavingWindowLengthAtTheNextTick() {
        val start = 89_900L
        val duration = 240L
        val previous = FocusAntiBurnIn.shiftFor(1L, motionEnabled = true)
        val next = FocusAntiBurnIn.shiftFor(2L, motionEnabled = true)

        assertEquals(
            previous,
            FocusAntiBurnIn.shiftForElapsed(90_000L, true, start, duration),
        )
        assertEquals(
            previous,
            FocusAntiBurnIn.shiftForElapsed(90_139L, true, start, duration),
        )
        assertEquals(
            next,
            FocusAntiBurnIn.shiftForElapsed(90_140L, true, start, duration),
        )
    }

    @Test
    fun shiftForElapsed_doesNotRewindWhenTheTransitionIsBeforeTheNextTick() {
        val start = 45_500L
        val duration = 320L
        val current = FocusAntiBurnIn.shiftFor(1L, motionEnabled = true)

        assertEquals(current, FocusAntiBurnIn.shiftForElapsed(45_600L, true, start, duration))
        assertEquals(current, FocusAntiBurnIn.shiftForElapsed(45_820L, true, start, duration))
    }

    @Test
    fun shiftForElapsed_keepsBurnInShiftWhenMotionIsDisabledAndIgnoresHoldWindow() {
        val before = FocusAntiBurnIn.shiftFor(0L, motionEnabled = true)
        val after = FocusAntiBurnIn.shiftFor(1L, motionEnabled = true)
        // Hard-cut colour switch: no in-flight transition, so the 45s tick
        // steps immediately even though the old transition window is passed.
        assertEquals(
            before,
            FocusAntiBurnIn.shiftForElapsed(44_900L, false, 44_900L, 320L),
        )
        assertEquals(
            after,
            FocusAntiBurnIn.shiftForElapsed(45_000L, false, 44_900L, 320L),
        )
        assertEquals(
            after,
            FocusAntiBurnIn.shiftForElapsed(45_000L, false, null, 0L),
        )
        assertEquals(
            before,
            FocusAntiBurnIn.shiftForElapsed(45_000L, true, 44_900L, 320L),
        )
        assertEquals(
            FocusAntiBurnIn.shiftFor(2L, motionEnabled = true),
            FocusAntiBurnIn.shiftForElapsed(90_000L, true, 89_700L, 240L),
        )
        assertEquals(
            FocusAntiBurnIn.shiftFor(1L, motionEnabled = true),
            FocusAntiBurnIn.shiftForElapsed(45_000L, true, null, 0L),
        )
    }
}
