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
        "Uncategorized" to 0xCB6F68,
        "Daily" to 0xB15C55,
        "Development" to 0x9D4C46,
        "Writing" to 0x91433E,
        "Video" to 0x8C3F3A,
        "Reference" to 0x974742,
    )

    @Test
    fun black_mapsToTheBandFloor() {
        val mapped = nightVisionStarColor(Color.Black)
        // Compose stores sRGB channels as 8-bit, so allow one 1/255 step.
        assertEquals(0.54f, mapped.red, 0.004f)
        assertEquals(0.24f, mapped.green, 0.004f)
        assertEquals(0.22f, mapped.blue, 0.004f)
        assertEquals(1f, mapped.alpha, 0f)
        assertRgbHex(0x8A3D38, mapped, "black")
    }

    @Test
    fun white_mapsToTheBandCeiling() {
        val mapped = nightVisionStarColor(Color.White)
        assertEquals(0.80f, mapped.red, 0.004f)
        assertEquals(0.44f, mapped.green, 0.004f)
        assertEquals(0.41f, mapped.blue, 0.004f)
        assertRgbHex(0xCC7069, mapped, "white")
    }

    @Test
    fun midGray_clampsToTheFloor() {
        val mapped = nightVisionStarColor(Color(0.5f, 0.5f, 0.5f, 1f))
        assertEquals(0.54f, mapped.red, 0.004f)
        assertEquals(0.24f, mapped.green, 0.004f)
        assertEquals(0.22f, mapped.blue, 0.004f)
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
            assertTrue("$name red", mapped.red in 0.54f..0.80f)
            assertTrue("$name green", mapped.green in 0.24f..0.44f)
            assertTrue("$name blue", mapped.blue in 0.22f..0.41f)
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
}
