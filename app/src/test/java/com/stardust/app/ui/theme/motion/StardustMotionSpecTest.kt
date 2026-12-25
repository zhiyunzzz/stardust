package com.stardust.app.ui.theme.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S9.5 contract tests for [StardustMotionSpec]: every duration and easing
 * control point is pinned to the visual director's table, and every curve must
 * stay monotonic inside [0, 1] (no overshoot, no spring bounce).
 */
class StardustMotionSpecTest {

    @Test
    fun durations_matchTheMotionTable() {
        assertEquals(0, StardustMotionSpec.HardCut)

        // Scene 1 — reticle / star core.
        assertEquals(70, StardustMotionSpec.ReticleExpand)
        assertEquals(80, StardustMotionSpec.RingHold)
        assertEquals(230, StardustMotionSpec.RingFade)
        assertEquals(110, StardustMotionSpec.ReticleClose)
        assertEquals(60, StardustMotionSpec.StarCore)
        assertEquals(80, StardustMotionSpec.StarAnchorRing)

        // Scene 2 — focus / darkroom.
        assertEquals(150, StardustMotionSpec.DwellSilent)
        assertEquals(500, StardustMotionSpec.DwellSweep)
        assertEquals(60, StardustMotionSpec.SweepLock)
        assertEquals(80, StardustMotionSpec.AbortOut)
        assertEquals(160, StardustMotionSpec.SheetShift)
        assertEquals(120, StardustMotionSpec.OptionTick)
        assertEquals(320, StardustMotionSpec.NightVision)
        assertEquals(180, StardustMotionSpec.TypeSwap)
        assertEquals(120, StardustMotionSpec.TimerIn)
        assertEquals(160, StardustMotionSpec.FocusOut)
        assertEquals(240, StardustMotionSpec.NightVisionOut)

        // Scene 3 — instrument press feedback.
        assertEquals(90, StardustMotionSpec.PressIn)
        assertEquals(160, StardustMotionSpec.PressOut)

        // Scene 4 — edge vernier.
        assertEquals(140, StardustMotionSpec.VernierIn)
        assertEquals(320, StardustMotionSpec.VernierOut)
    }

    @Test
    fun easings_matchTheSpecifiedCubicBezierControlPoints() {
        assertEquals(CubicBezierEasing(0.05f, 0.70f, 0.10f, 1.00f), StardustMotionSpec.ShutterOpen)
        assertEquals(CubicBezierEasing(0.20f, 0.00f, 0.00f, 1.00f), StardustMotionSpec.Detent)
        assertEquals(CubicBezierEasing(0.55f, 0.00f, 1.00f, 0.45f), StardustMotionSpec.CloseIn)
        assertEquals(CubicBezierEasing(0.00f, 0.00f, 1.00f, 1.00f), StardustMotionSpec.Escapement)
        assertEquals(CubicBezierEasing(0.40f, 0.00f, 0.20f, 1.00f), StardustMotionSpec.NightFade)

        // Guard against an accidental all-equal table: different curves differ.
        assertNotEquals(StardustMotionSpec.ShutterOpen, StardustMotionSpec.CloseIn)
        assertNotEquals(StardustMotionSpec.Detent, StardustMotionSpec.Escapement)
    }

    @Test
    fun easings_areMonotonic_bounded_andHitBothEndpoints() {
        val curves = listOf(
            "ShutterOpen" to StardustMotionSpec.ShutterOpen,
            "Detent" to StardustMotionSpec.Detent,
            "CloseIn" to StardustMotionSpec.CloseIn,
            "Escapement" to StardustMotionSpec.Escapement,
            "NightFade" to StardustMotionSpec.NightFade,
        )
        for ((name, curve) in curves) {
            assertEndpoints(name, curve)
            assertMonotonicBounded(name, curve)
        }
    }

    private fun assertEndpoints(name: String, curve: Easing) {
        assertEquals("$name at t=0", 0f, curve.transform(0f), 1e-4f)
        assertEquals("$name at t=1", 1f, curve.transform(1f), 1e-4f)
    }

    private fun assertMonotonicBounded(name: String, curve: Easing) {
        var previous = curve.transform(0f)
        assertTrue("$name starts inside [0,1] but was $previous", previous in 0f..1f)
        for (step in 1..1000) {
            val t = step / 1000f
            val value = curve.transform(t)
            assertTrue("$name overshot at t=$t: $value", value in 0f..1f)
            assertTrue(
                "$name moved backwards at t=$t: $previous -> $value",
                value >= previous - 1e-5f,
            )
            previous = value
        }
    }
}
