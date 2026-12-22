package com.stardust.app.ui.theme

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DESIGN_SYSTEM.md §4: hairlines are one physical pixel, not one dp.
 * The composable wrapper reads LocalDensity and delegates to this conversion.
 */
class HairlineTest {

    @Test
    fun onePhysicalPixel_tracksDensity() {
        assertEquals(1f, physicalPixelToDp(Density(1f)).value, 0.0001f)
        assertEquals(0.5f, physicalPixelToDp(Density(2f)).value, 0.0001f)
        assertEquals(1f / 3f, physicalPixelToDp(Density(3f)).value, 0.0001f)
        assertEquals(1f / 2.75f, physicalPixelToDp(Density(2.75f)).value, 0.0001f)
        assertEquals(1f / 2.625f, physicalPixelToDp(Density(2.625f)).value, 0.0001f)
    }

    @Test
    fun higherDensity_meansFewerDpPerPhysicalPixel() {
        val at1x = physicalPixelToDp(Density(1f))
        val at3x = physicalPixelToDp(Density(3f))
        assertEquals(1f, at1x.value, 0.0001f)
        assertEquals(1f / 3f, at3x.value, 0.0001f)
        assertEquals(3f, at1x.value / at3x.value, 0.0001f)
    }
}
