package com.stardust.app.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * S9 running-page exit gesture contract: a long press (0.8–1.2s) or a clearly
 * vertical swipe up (96dp+) opens the escape confirmation; a short tap, a
 * sideways drag or a shallow diagonal does not.
 */
class FocusExitGestureTest {

    @Test
    fun constants_matchTheDocumentedThresholds() {
        assertEquals(900L, FocusExitGesture.LONG_PRESS_MS)
        assertTrue(
            "long press must stay inside the 800–1200ms window",
            FocusExitGesture.LONG_PRESS_MS in 800L..1200L,
        )
        assertEquals(96f, FocusExitGesture.SWIPE_UP_DP, 0f)
        assertEquals(1.25f, FocusExitGesture.VERTICAL_DOMINANCE_RATIO, 0f)
        assertEquals(12f, FocusExitGesture.LONG_PRESS_DRIFT_DP, 0f)
        assertEquals(180L, FocusExitGesture.SHORT_TAP_MAX_MS)
    }

    @Test
    fun swipeUp_commitsOnlyAfter96dp() {
        val density = 3f
        assertTrue(FocusExitGesture.swipeUpReached(0f, -96f * density, density))
        assertTrue(FocusExitGesture.swipeUpReached(0f, -200f * density, density))
        assertFalse(FocusExitGesture.swipeUpReached(0f, -96f * density + 0.5f, density))
        assertFalse(FocusExitGesture.swipeUpReached(0f, -95f * density, density))
        assertFalse(FocusExitGesture.swipeUpReached(0f, 0f, density))
        assertFalse(FocusExitGesture.swipeUpReached(0f, 80f * density, density))
        assertFalse(FocusExitGesture.swipeUpReached(Float.NaN, -96f * density, density))
        assertFalse(FocusExitGesture.swipeUpReached(0f, Float.NaN, density))
        assertFalse(FocusExitGesture.swipeUpReached(Float.POSITIVE_INFINITY, -96f * density, density))
        assertFalse(FocusExitGesture.swipeUpReached(0f, -100f, 0f))
        assertFalse(FocusExitGesture.swipeUpReached(0f, -100f, Float.NaN))
    }

    @Test
    fun swipeUp_mustBeVerticallyDominant() {
        val density = 3f
        // Mostly vertical: a little sideways wobble is fine.
        assertTrue(FocusExitGesture.swipeUpReached(20f * density, -96f * density, density))
        assertTrue(FocusExitGesture.swipeUpReached(-20f * density, -96f * density, density))
        assertTrue(FocusExitGesture.swipeUpReached(60f * density, -96f * density, density))
        // Exactly at the dominance boundary (96 = 1.25 × 76.8): still vertical enough.
        assertTrue(FocusExitGesture.swipeUpReached(76.8f * density, -96f * density, density))
        // Diagonal 80dp sideways / 96dp up: upward threshold met, but too flat.
        assertFalse(FocusExitGesture.swipeUpReached(80f * density, -96f * density, density))
        // Diagonal 120dp sideways / 120dp up: 45°, not a clear upward swipe.
        assertFalse(FocusExitGesture.swipeUpReached(120f * density, -120f * density, density))
        // The perpendicular direction does not matter.
        assertTrue(FocusExitGesture.swipeUpReached(-96f * density, -120f * density, density))
    }

    @Test
    fun longPress_cancelsWhenPointerDriftsBeyond12dp() {
        val density = 3f
        val tolerance = 12f * density
        // Inside the tolerance: tiny finger wobble keeps the timer alive.
        assertFalse(FocusExitGesture.longPressCancelledByDrift(0f, 0f, density))
        assertFalse(FocusExitGesture.longPressCancelledByDrift(hypot(10f, 10f), 0f, density))
        assertFalse(
            FocusExitGesture.longPressCancelledByDrift(0f, -(tolerance - 0.5f), density),
        )
        // Beyond it: the pending long press is cancelled.
        assertTrue(FocusExitGesture.longPressCancelledByDrift(tolerance + 0.5f, 0f, density))
        assertTrue(FocusExitGesture.longPressCancelledByDrift(30f, 30f, density)) // 42.4 > 36
        assertTrue(FocusExitGesture.longPressCancelledByDrift(Float.NaN, 0f, density))
        assertTrue(FocusExitGesture.longPressCancelledByDrift(0f, 0f, 0f))
    }

    @Test
    fun shortTapIsIgnoredWhileLongPressOrSwipeIsHonouredOnRelease() {
        val density = 3f
        // Short tap, no upward travel: ignored by design.
        assertTrue(FocusExitGesture.shouldIgnoreRelease(100L, 0f, 0f, density))
        assertTrue(FocusExitGesture.shouldIgnoreRelease(479L, 0f, -10f, density))
        // Just under the new 96dp upward threshold: still a tap.
        assertTrue(FocusExitGesture.shouldIgnoreRelease(899L, 0f, -95f * density, density))
        // Held long enough (900ms): no longer a tap; the long-press timer fires.
        assertFalse(FocusExitGesture.shouldIgnoreRelease(900L, 0f, 0f, density))
        assertFalse(FocusExitGesture.shouldIgnoreRelease(1000L, 0f, 0f, density))
        // A qualifying vertical swipe up is honoured even on a quick release.
        assertFalse(FocusExitGesture.shouldIgnoreRelease(50L, 0f, -96f * density, density))
        assertFalse(FocusExitGesture.shouldIgnoreRelease(200L, 0f, -96f * density, density))
        assertTrue(FocusExitGesture.shouldIgnoreRelease(200L, 0f, -95f * density, density))
        // Sideways-dominant diagonal: upward distance met but not vertical enough.
        assertTrue(FocusExitGesture.shouldIgnoreRelease(200L, 80f * density, -96f * density, density))
    }

    @Test
    fun tracker_firesLongPressOnceWhenThePointerStaysStill() {
        val tracker = FocusExitGestureTracker()
        assertFalse(tracker.onPointer(0f, 0f, 3f, pressed = true))
        assertTrue(tracker.onLongPressElapsed())
        assertTrue(tracker.triggered)
        assertFalse(tracker.longPressActive)
        // Releasing afterwards must not open the dialog a second time.
        assertFalse(tracker.onPointer(0f, 0f, 3f, pressed = false))
        assertFalse(tracker.onLongPressElapsed())
    }

    @Test
    fun tracker_shortTapNeverFires() {
        val tracker = FocusExitGestureTracker()
        assertFalse(tracker.onPointer(2f, 4f, 3f, pressed = true))
        assertFalse(tracker.onPointer(2f, 4f, 3f, pressed = false))
        // The timer is cancelled on release, so a late timeout is a no-op.
        assertFalse(tracker.onLongPressElapsed())
        assertFalse(tracker.triggered)
    }

    @Test
    fun tracker_driftCancelsLongPressButStillAllowsSwipeUpBeforeRelease() {
        val density = 3f
        val tracker = FocusExitGestureTracker()
        // Moving 20dp sideways cancels the pending long press...
        assertFalse(tracker.onPointer(20f * density, 0f, density, pressed = true))
        assertFalse(tracker.longPressActive)
        assertFalse(tracker.onLongPressElapsed())
        assertFalse(tracker.triggered)
        // ...but continuing the same gesture clearly upward still commits (96dp up, 20dp side).
        assertFalse(tracker.onPointer(20f * density, -95f * density, density, pressed = true))
        assertTrue(tracker.onPointer(20f * density, -96f * density, density, pressed = true))
        assertTrue(tracker.triggered)
        assertFalse(tracker.onPointer(20f * density, -200f * density, density, pressed = true))
        assertFalse(tracker.onPointer(0f, 0f, density, pressed = false))
    }

    @Test
    fun tracker_upwardSwipeCommitsBeforeTheLongPressTimeout() {
        val density = 3f
        val tracker = FocusExitGestureTracker()
        // The first step already travels far enough upward (a fast fling-like
        // swipe): it commits immediately, cancels the timer and never re-fires.
        assertTrue(tracker.onPointer(0f, -120f * density, density, pressed = true))
        assertTrue(tracker.triggered)
        assertFalse(tracker.longPressActive)
        assertFalse(tracker.onLongPressElapsed())
        assertFalse(tracker.onPointer(0f, -120f * density, density, pressed = false))
    }

    @Test
    fun tracker_shallowDiagonalNeverCommits() {
        val density = 3f
        val tracker = FocusExitGestureTracker()
        // 120dp sideways with 96dp up: upward distance is met but the gesture
        // is a 45° diagonal, so neither long press nor swipe-up fires.
        assertFalse(tracker.onPointer(120f * density, -96f * density, density, pressed = true))
        assertFalse(tracker.longPressActive)
        assertFalse(tracker.onLongPressElapsed())
        assertFalse(tracker.triggered)
        assertFalse(tracker.onPointer(120f * density, -96f * density, density, pressed = false))
        assertFalse(tracker.triggered)
    }
}
