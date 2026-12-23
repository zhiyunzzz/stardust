package com.stardust.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S1a contract tests for the night-vision star mapping in DESIGN_SYSTEM.md §2.4:
 * linear luminance is normalized over [0.30, 0.72] and mapped onto the warm
 * red band, so the six mineral colours stay distinguishable (never raw sRGB).
 */
class NightVisionColorTest {

    private val spectrum: Map<String, Color> = linkedMapOf(
        "Uncategorized" to StarSpectrum.Uncategorized,
        "Daily" to StarSpectrum.Daily,
        "Development" to StarSpectrum.Development,
        "Writing" to StarSpectrum.Writing,
        "Video" to StarSpectrum.Video,
        "Reference" to StarSpectrum.Reference,
    )

    private val expectedHex: Map<String, Int> = mapOf(
        "Uncategorized" to 0xCA6E67,
        "Daily" to 0xB25C56,
        "Development" to 0x9E4D47,
        "Writing" to 0x93443F,
        "Video" to 0x8E413C,
        "Reference" to 0x994943,
    )

    @Test
    fun black_mapsToTheBandFloor() {
        val mapped = nightVisionStarColor(Color.Black)
        // Compose stores sRGB channels as 8-bit, so allow one 1/255 step.
        assertEquals(140f / 255f, mapped.red, 0.004f)
        assertEquals(63f / 255f, mapped.green, 0.004f)
        assertEquals(58f / 255f, mapped.blue, 0.004f)
        assertEquals(1f, mapped.alpha, 0f)
        assertRgbHex(0x8C3F3A, mapped, "black")
    }

    @Test
    fun white_mapsToTheBandCeiling() {
        val mapped = nightVisionStarColor(Color.White)
        assertEquals(203f / 255f, mapped.red, 0.004f)
        assertEquals(111f / 255f, mapped.green, 0.004f)
        assertEquals(104f / 255f, mapped.blue, 0.004f)
        assertRgbHex(0xCB6F68, mapped, "white")
    }

    @Test
    fun midGray_clampsToTheFloor() {
        val mapped = nightVisionStarColor(Color(0.5f, 0.5f, 0.5f, 1f))
        assertEquals(140f / 255f, mapped.red, 0.004f)
        assertEquals(63f / 255f, mapped.green, 0.004f)
        assertEquals(58f / 255f, mapped.blue, 0.004f)
    }

    @Test
    fun nightVisionSpectrum_matchesTheDocumentedMapping() {
        for ((name, source) in spectrum) {
            val mapped = nightVisionStarColor(source)
            assertRgbHex(expectedHex.getValue(name), mapped, name)
            assertEquals("$name alpha", 1f, mapped.alpha, 0.0001f)
        }
    }

    @Test
    fun nightVisionSpectrum_staysInsideTheRedBand() {
        for ((name, source) in spectrum) {
            val mapped = nightVisionStarColor(source)
            assertTrue("$name red", mapped.red in (140f / 255f - 0.004f)..(203f / 255f + 0.004f))
            assertTrue("$name green", mapped.green in (63f / 255f - 0.004f)..(111f / 255f + 0.004f))
            assertTrue("$name blue", mapped.blue in (58f / 255f - 0.004f)..(104f / 255f + 0.004f))
        }
    }

    @Test
    fun nightVisionSpectrum_isDistinctAcrossAllSixColors() {
        val entries = spectrum.entries.toList()
        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {
                val a = nightVisionStarColor(entries[i].value)
                val b = nightVisionStarColor(entries[j].value)
                val r = a.red - b.red
                val g = a.green - b.green
                val bl = a.blue - b.blue
                val squaredDistance = r * r + g * g + bl * bl
                assertTrue(
                    "${entries[i].key} vs ${entries[j].key} should stay distinguishable",
                    squaredDistance > 0.0004f,
                )
            }
        }
    }

    @Test
    fun nightVisionSpectrum_preservesLuminanceOrder() {
        val byLuminance = spectrum.values.sortedBy { relativeLuminance(it) }
        val mapped = byLuminance.map(::nightVisionStarColor)
        for ((lower, higher) in mapped.zipWithNext()) {
            assertTrue("red must not invert luminance order", lower.red <= higher.red)
            assertTrue("green must not invert luminance order", lower.green <= higher.green)
            assertTrue("blue must not invert luminance order", lower.blue <= higher.blue)
        }
    }

    @Test
    fun alpha_isPreserved() {
        val mapped = nightVisionStarColor(Color(0.2f, 0.9f, 0.4f, 0.42f))
        assertEquals(0.42f, mapped.alpha, 0.004f)
    }

    @Test
    fun midLuminance_mapsLinearlyAcrossTheDocumentedBand() {
        val source = Color(0.7f, 0.7f, 0.7f, 1f)
        val luminance = relativeLuminance(source)
        assertTrue("test colour must sit inside the normalized range", luminance in 0.30..0.72)
        val t = (luminance - 0.30) / 0.42

        val mapped = nightVisionStarColor(source)

        assertEquals((140.0 + (203.0 - 140.0) * t) / 255.0, mapped.red.toDouble(), 0.005)
        assertEquals((63.0 + (111.0 - 63.0) * t) / 255.0, mapped.green.toDouble(), 0.005)
        assertEquals((58.0 + (104.0 - 58.0) * t) / 255.0, mapped.blue.toDouble(), 0.005)
        assertTrue(mapped.red > 140f / 255f && mapped.red < 203f / 255f)
        assertEquals(1f, mapped.alpha, 0f)
    }
}
