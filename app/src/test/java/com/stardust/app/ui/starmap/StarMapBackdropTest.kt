package com.stardust.app.ui.starmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for fixed-seed dust, breathing budget and motion policy. */
class StarMapBackdropTest {
    @Test
    fun generateStarDust_isDeterministic_andWithinDesignBounds() {
        val dust = StarMapBackdrop.generateStarDust()
        assertEquals(108, dust.size)
        assertEquals(dust, StarMapBackdrop.generateStarDust())

        val allowedAlphas = setOf(0.12f, 0.22f, 0.36f)
        for (star in dust) {
            assertTrue(star.x in 0f..1f)
            assertTrue(star.y in 0f..1f)
            assertTrue(star.radiusDp in 0.5f..1.5f)
            assertTrue(star.alpha in allowedAlphas)
            assertTrue(star.phase >= 0f && star.phase < 1f)
            assertTrue(star.periodSeconds in 3f..7f)
        }
        assertEquals(setOf(0.12f, 0.22f, 0.36f), dust.map { it.alpha }.toSet())
    }

    @Test
    fun generateStarDust_respectsCountAndSeed() {
        assertTrue(StarMapBackdrop.generateStarDust(0).isEmpty())
        assertEquals(3, StarMapBackdrop.generateStarDust(3, 7L).size)
        assertNotEquals(
            StarMapBackdrop.generateStarDust(3, 7L),
            StarMapBackdrop.generateStarDust(3, 8L),
        )
    }

    @Test
    fun shouldAnimate_obeysReducedMotionAndPowerSave() {
        assertTrue(StarMapBackdrop.shouldAnimate(animatorDurationScale = 1f, powerSaveMode = false))
        assertTrue(StarMapBackdrop.shouldAnimate(animatorDurationScale = 0.5f, powerSaveMode = false))
        assertFalse(StarMapBackdrop.shouldAnimate(animatorDurationScale = 0f, powerSaveMode = false))
        assertFalse(StarMapBackdrop.shouldAnimate(animatorDurationScale = 1f, powerSaveMode = true))
        assertFalse(StarMapBackdrop.shouldAnimate(animatorDurationScale = 0f, powerSaveMode = true))
    }

    @Test
    fun breathAlpha_staysWithinTheHalfToFullTokenBudget() {
        val dust = StarDust(x = 0.5f, y = 0.5f, radiusDp = 1f, alpha = 0.36f, phase = 0f, periodSeconds = 4f)
        assertEquals(0.36f * 0.75f, StarMapBackdrop.breathAlpha(0.36f, 0f, dust), 1e-4f)
        assertEquals(0.36f, StarMapBackdrop.breathAlpha(0.36f, 1f, dust), 1e-4f)
        assertEquals(0.36f * 0.5f, StarMapBackdrop.breathAlpha(0.36f, 3f, dust), 1e-4f)
        for (step in 0..40) {
            val value = StarMapBackdrop.breathAlpha(0.36f, step * 0.25f, dust)
            assertTrue("breath out of bounds at step $step: $value", value >= 0.18f - 1e-4f && value <= 0.36f + 1e-4f)
        }
    }
}
