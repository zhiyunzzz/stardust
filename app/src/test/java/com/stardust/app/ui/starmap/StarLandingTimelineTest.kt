package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarLandingTimelineTest {
    @Test
    fun elapsed_clampsNegativeDeltasToZero() {
        assertEquals(0f, StarLandingTimeline.elapsedMs(nowNanos = 1_000L, startedAtNanos = 5_000L))
        assertEquals(0f, StarLandingTimeline.elapsedMs(nowNanos = 5_000L, startedAtNanos = 5_000L))
        assertEquals(420f, StarLandingTimeline.elapsedMs(nowNanos = 425_000_000L, startedAtNanos = 5_000_000L))
    }

    @Test
    fun travelRunsTo420ms_growthStartsAt380ms_andTotalFinishesAt760ms() {
        assertEquals(0f, StarLandingTimeline.travelProgress(0f))
        assertEquals(1f, StarLandingTimeline.travelProgress(StarLandingTimeline.TRAVEL_MS))
        assertEquals(1f, StarLandingTimeline.travelProgress(800f))
        assertEquals(0f, StarLandingTimeline.growthProgress(StarLandingTimeline.GROWTH_START_MS))
        assertTrue(StarLandingTimeline.growthProgress(420f) in 0.01f..0.99f)
        assertEquals(1f, StarLandingTimeline.growthProgress(StarLandingTimeline.TOTAL_MS))
        assertTrue(StarLandingTimeline.travelProgress(210f) in 0.5f..1f)
        assertFalse(StarLandingTimeline.isFinished(759f))
        assertTrue(StarLandingTimeline.isFinished(StarLandingTimeline.TOTAL_MS))
    }

    @Test
    fun progressIsMonotonicAndClamped() {
        var previous = 0f
        for (elapsed in 0..800 step 20) {
            val travel = StarLandingTimeline.travelProgress(elapsed.toFloat())
            val growth = StarLandingTimeline.growthProgress(elapsed.toFloat())
            assertTrue(travel >= previous - 1e-6f)
            assertTrue(growth >= -1e-6f && growth <= 1f + 1e-6f)
            previous = travel
        }
        assertEquals(0f, StarLandingTimeline.travelProgress(-50f))
        assertEquals(0f, StarLandingTimeline.growthProgress(-50f))
    }

    @Test
    fun quadraticPoint_hitsEndpointsMidpointAndClampsT() {
        val start = Offset(0f, 0f)
        val control = Offset(10f, 20f)
        val end = Offset(20f, 0f)
        assertEquals(start, StarLandingTimeline.quadraticPoint(start, control, end, 0f))
        assertEquals(end, StarLandingTimeline.quadraticPoint(start, control, end, 1f))
        assertEquals(start, StarLandingTimeline.quadraticPoint(start, control, end, -1f))
        assertEquals(end, StarLandingTimeline.quadraticPoint(start, control, end, 2f))
        val mid = StarLandingTimeline.quadraticPoint(start, control, end, 0.5f)
        assertEquals(10f, mid.x, 1e-4f)
        assertEquals(10f, mid.y, 1e-4f)
    }

    @Test
    fun effectDefaultsToNewStar() {
        assertEquals(StarLandingKind.NEW_STAR, StarLandingEffect("s", 10L).kind)
        assertEquals(StarLandingKind.REIGNITE, StarLandingEffect("s", 10L, StarLandingKind.REIGNITE).kind)
    }
}
