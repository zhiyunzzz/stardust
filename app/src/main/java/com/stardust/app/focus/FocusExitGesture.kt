package com.stardust.app.focus

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure timing / geometry rules for leaving the focus running page.
 *
 * S9 replaces the old single-tap exit (too easy to trigger by accident on a
 * dimmed, pinned screen) with two deliberate gestures:
 *
 * - **Long press**: hold anywhere on the running page for [LONG_PRESS_MS]
 *   while staying within [LONG_PRESS_DRIFT_DP] of the down point. Moving
 *   further cancels the pending long press, so a drag never exits by accident.
 * - **Swipe up**: drag clearly upward by at least [SWIPE_UP_DP], either before
 *   or after the long-press delay elapses; the travel must be vertical rather
 *   than sideways ([VERTICAL_DOMINANCE_RATIO]).
 *
 * A short tap (released before [LONG_PRESS_MS] without a qualifying upward
 * swipe) is ignored: the page stays in focus, and any in-progress long-press
 * timer is cancelled on release.
 */
object FocusExitGesture {
    /** Hold duration before the escape confirmation opens (0.8–1.2s window). */
    const val LONG_PRESS_MS = 900L

    /** Quiet lead-in of the hold hint before its brightness sweep begins. */
    const val LONG_PRESS_SILENT_MS = 340L

    /** Exit-hint alpha while no hold is in progress (and after it settles). */
    const val LONG_PRESS_HINT_REST = 0.62f

    /** Exit-hint alpha after the 500ms sweep and through the 60ms lock. */
    const val LONG_PRESS_HINT_PEAK = 0.90f

    /** Upward travel that commits the swipe gesture. */
    const val SWIPE_UP_DP = 96f

    /** The swipe must be mostly vertical: |dy| >= 1.25 × |dx|. */
    const val VERTICAL_DOMINANCE_RATIO = 1.25f

    /** Movement away from the down point that cancels a pending long press. */
    const val LONG_PRESS_DRIFT_DP = 12f

    /** Tap duration below which a release without an upward swipe is ignored. */
    const val SHORT_TAP_MAX_MS = 180L

    /**
     * True once the pointer has drifted beyond the long-press tolerance from
     * where it went down. A large upward swipe is allowed to satisfy the
     * gesture on its own, so drift only matters while the pointer stays
     * roughly in place.
     */
    fun longPressCancelledByDrift(dxPx: Float, dyPx: Float, densityPx: Float): Boolean {
        if (!densityPx.isFinite() || densityPx <= 0f) return true
        if (!dxPx.isFinite() || !dyPx.isFinite()) return true
        return hypot(dxPx, dyPx) > LONG_PRESS_DRIFT_DP * densityPx
    }

    /**
     * True when the pointer has travelled far enough clearly upward to commit
     * exit: at least [SWIPE_UP_DP] upward and vertically dominant.
     */
    fun swipeUpReached(dxPx: Float, dyPx: Float, densityPx: Float): Boolean {
        if (!densityPx.isFinite() || densityPx <= 0f) return false
        if (!dxPx.isFinite() || !dyPx.isFinite()) return false
        if (dyPx > -SWIPE_UP_DP * densityPx) return false
        return abs(dyPx) >= abs(dxPx) * VERTICAL_DOMINANCE_RATIO
    }

    /**
     * True when releasing at this point should leave focus untouched: the
     * press was shorter than the long-press threshold and never swiped up.
     */
    fun shouldIgnoreRelease(
        elapsedMs: Long,
        dxPx: Float,
        dyPx: Float,
        densityPx: Float,
    ): Boolean =
        elapsedMs < LONG_PRESS_MS && !swipeUpReached(dxPx, dyPx, densityPx)
}

/**
 * State machine for one pointer gesture on the running page.
 *
 * Kept pure so the interaction can be unit-tested without Compose: feed it
 * every pointer update plus the long-press timeout, and it decides when the
 * escape confirmation should open. Drift cancels only the pending long press;
 * the same gesture may still commit by swiping up far enough before release.
 */
class FocusExitGestureTracker {
    /** True while the long-press timer may still fire. */
    var longPressActive: Boolean = true
        private set

    /** True once this gesture has opened the escape confirmation. */
    var triggered: Boolean = false
        private set

    /**
     * Feeds one pointer update. Returns true on the single call that commits
     * the gesture through a qualifying upward swipe.
     */
    fun onPointer(dxPx: Float, dyPx: Float, densityPx: Float, pressed: Boolean): Boolean {
        if (triggered) return false
        if (FocusExitGesture.swipeUpReached(dxPx, dyPx, densityPx)) {
            triggered = true
            longPressActive = false
            return true
        }
        if (!pressed) {
            // Releasing ends the gesture: the pending long press can no longer
            // fire, and a release that never travelled upward is ignored.
            longPressActive = false
            return false
        }
        if (longPressActive && FocusExitGesture.longPressCancelledByDrift(dxPx, dyPx, densityPx)) {
            longPressActive = false
        }
        return false
    }

    /**
     * Feeds the long-press timeout. Returns true when the timeout is the one
     * that commits the gesture: the pointer has not drifted too far and the
     * gesture has not already been committed by a swipe.
     */
    fun onLongPressElapsed(): Boolean {
        if (triggered || !longPressActive) return false
        triggered = true
        longPressActive = false
        return true
    }
}
