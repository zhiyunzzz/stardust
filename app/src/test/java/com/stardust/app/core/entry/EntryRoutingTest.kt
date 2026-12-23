package com.stardust.app.core.entry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryRoutingTest {
    @Test
    fun quickCaptureActionIsExact() {
        assertTrue(EntryRouting.isQuickCaptureAction(EntryRouting.ACTION_QUICK_CAPTURE))
        assertFalse(EntryRouting.isQuickCaptureAction("android.intent.action.MAIN"))
        assertFalse(EntryRouting.isQuickCaptureAction(null))
    }

    @Test
    fun tileRouteSwitchesAtApi34() {
        assertEquals(TileLaunchRoute.LEGACY_INTENT, TileLaunchPolicy.routeFor(26))
        assertEquals(TileLaunchRoute.LEGACY_INTENT, TileLaunchPolicy.routeFor(33))
        assertEquals(TileLaunchRoute.PENDING_INTENT_API_34_PLUS, TileLaunchPolicy.routeFor(34))
        assertEquals(TileLaunchRoute.PENDING_INTENT_API_34_PLUS, TileLaunchPolicy.routeFor(37))
    }

    @Test
    fun lockedPlanUnlocksFirstAndKeepsRoute() {
        assertEquals(
            TileLaunchPlan(TileLaunchRoute.LEGACY_INTENT, unlockFirst = true),
            TileLaunchPolicy.plan(sdkInt = 33, isLocked = true),
        )
        assertEquals(
            TileLaunchPlan(TileLaunchRoute.PENDING_INTENT_API_34_PLUS, unlockFirst = true),
            TileLaunchPolicy.plan(sdkInt = 34, isLocked = true),
        )
        assertEquals(
            TileLaunchPlan(TileLaunchRoute.PENDING_INTENT_API_34_PLUS, unlockFirst = false),
            TileLaunchPolicy.plan(sdkInt = 35, isLocked = false),
        )
    }
}
