package com.stardust.app.ui.starmap

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.stardust.app.core.category.CategoryRules
import com.stardust.app.core.theme.ThemeTestSupport
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.displaySwatchColor
import com.stardust.app.ui.theme.nightVisionStarColor
import com.stardust.app.ui.theme.paletteFromThemeSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards stored category colours against every built-in theme preset and its night curve. */
class CategoryColorThemeCompatibilityTest {
    private val defaults = ThemeTestSupport.defaults()
    private val customHex = "#C4977C"
    private val custom = Color(0xFFC4977C)

    private val mixedCategories = listOf(
        CategoryEntity(id = "missing", name = "缺色", colorHex = "not-a-colour", sortOrder = 1, createdAt = 2),
        CategoryEntity(id = "custom", name = "自定义色", colorHex = customHex, sortOrder = 0, createdAt = 1),
    )

    @Test
    fun daytimePresets_keepStoredHex_andMissingValuesFollowEachPresetPalette() {
        for (id in listOf("obsidian", "silverGelatin", "amberObservatory")) {
            val spec = defaults.preset(id)!!.spec
            val palette = paletteFromThemeSpec(spec, nightVision = false)
            assertFalse("$id must stay out of night vision", palette.isNightVision)
            assertEquals("$id must not blend stars in daylight", 0f, palette.starNightBlend, 0f)
            assertTrue("$id needs mineral tokens", palette.starMinerals.size >= 2)

            val colors = categoryColorMap(mixedCategories, palette)
            assertColorEquals("$id stored category hex", custom, colors.getValue("custom"))
            assertColorEquals(
                "$id missing-value mineral fallback",
                palette.starMinerals[1],
                colors.getValue("missing"),
            )
            assertColorEquals("$id custom star", custom, starColorFor("custom", colors, palette))
            assertColorEquals(
                "$id uncategorized star",
                palette.starUncategorized,
                starColorFor(null, colors, palette),
            )
            assertEquals(customHex, mixedCategories.single { it.id == "custom" }.colorHex)
        }
    }

    @Test
    fun nightVisionPreset_mapsStoredAndFallbackColorsOnceThroughTheRedCurve() {
        val spec = defaults.preset("nightVision")!!.spec
        val palette = paletteFromThemeSpec(spec, nightVision = true)
        assertTrue(palette.isNightVision)
        assertEquals(1f, palette.starNightBlend, 0f)
        assertTrue(palette.starMinerals.size >= 2)

        val colors = categoryColorMap(mixedCategories, palette)
        // The map keeps raw stored values at night; starColorFor is the one
        // place that applies the red curve, so no colour is mapped twice.
        assertColorEquals(custom, colors.getValue("custom"))
        assertColorEquals(palette.starMinerals[1], colors.getValue("missing"))
        assertColorEquals(nightVisionStarColor(custom), starColorFor("custom", colors, palette))
        assertColorEquals(
            nightVisionStarColor(palette.starMinerals[1]),
            starColorFor("missing", colors, palette),
        )
        assertColorEquals(
            nightVisionStarColor(palette.starUncategorized),
            starColorFor(null, colors, palette),
        )
    }

    @Test
    fun midpointTransition_interpolatesStoredAndMissingColorsContinuously() {
        val spec = defaults.preset("obsidian")!!.spec
        val day = paletteFromThemeSpec(spec, nightVision = false)
        val night = paletteFromThemeSpec(spec, nightVision = true)
        val mid = nightVisionBlendPalette(day, night, 0.5f)
        assertFalse(mid.isNightVision)
        assertEquals(0.5f, mid.starNightBlend, 1e-6f)
        assertTrue(day.starMinerals.size >= 2)

        val colors = categoryColorMap(mixedCategories, mid)
        val expectedStored = lerp(custom, nightVisionStarColor(custom), 0.5f)
        assertColorEquals(expectedStored, colors.getValue("custom"))
        assertColorEquals(expectedStored, starColorFor("custom", colors, mid))

        val expectedFallback = lerp(
            day.starMinerals[1],
            nightVisionStarColor(day.starMinerals[1]),
            0.5f,
        )
        assertColorEquals(expectedFallback, colors.getValue("missing"))
        assertColorEquals(expectedFallback, starColorFor("missing", colors, mid))

        // The night endpoint lands on the same mapped colours without a jump.
        val nightColors = categoryColorMap(mixedCategories, night)
        assertColorEquals(
            nightVisionStarColor(custom),
            starColorFor("custom", nightColors, night),
        )
        assertColorEquals(
            nightVisionStarColor(day.starMinerals[1]),
            starColorFor("missing", nightColors, night),
        )
    }

    @Test
    fun paletteFromThemeSpec_setsStarBlendFlagsForBothModes() {
        for (preset in defaults.presets) {
            val day: StardustPalette = paletteFromThemeSpec(preset.spec, nightVision = false)
            val night: StardustPalette = paletteFromThemeSpec(preset.spec, nightVision = true)
            assertFalse("${preset.id} day mode", day.isNightVision)
            assertEquals("${preset.id} day blend", 0f, day.starNightBlend, 0f)
            assertTrue("${preset.id} night mode", night.isNightVision)
            assertEquals("${preset.id} night blend", 1f, night.starNightBlend, 0f)
        }
    }

    @Test
    fun swatchPreviews_mapEveryMineralToNightBand_onlyInNightVision() {
        val rawColors = CategoryRules.PRESET_COLORS.map { parseCategoryColorHex(it)!! }
        for (id in listOf("obsidian", "silverGelatin", "amberObservatory")) {
            val day = paletteFromThemeSpec(defaults.preset(id)!!.spec, nightVision = false)
            for (raw in rawColors) {
                assertColorEquals("$id preview $raw", raw, day.displaySwatchColor(raw))
            }
        }
        val night = paletteFromThemeSpec(defaults.preset("nightVision")!!.spec, nightVision = true)
        for ((index, raw) in rawColors.withIndex()) {
            val shown = night.displaySwatchColor(raw)
            assertColorEquals("night preview ${CategoryRules.PRESET_COLORS[index]}", nightVisionStarColor(raw), shown)
            assertTrue("night preview must stay in the red band", shown.red > shown.green && shown.red > shown.blue)
        }
    }

    private fun assertColorEquals(message: String, expected: Color, actual: Color) {
        assertEquals("$message red", expected.red, actual.red, 0.004f)
        assertEquals("$message green", expected.green, actual.green, 0.004f)
        assertEquals("$message blue", expected.blue, actual.blue, 0.004f)
        assertEquals("$message alpha", expected.alpha, actual.alpha, 0.004f)
    }

    private fun assertColorEquals(expected: Color, actual: Color) {
        assertColorEquals("color", expected, actual)
    }
}
