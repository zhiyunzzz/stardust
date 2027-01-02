package com.stardust.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * S1a contract tests for docs/DESIGN_SYSTEM.md §3:
 * type roles, fixed tracking, and `tnum` on every clock/count/tick.
 * `focusWallClock` / `focusTimer` / `focusModeTag` / `focusClockCaption` /
 * `focusDate` cover the S9 running page hierarchy (62sp hero wall clock,
 * 16sp countdown/count-up timer, quiet instrument labels).
 */
class StardustTypeTest {

    private val type = StardustType

    @Test
    fun numericRoles_forceTabularNumerals() {
        val roles = mapOf(
            "focusClock" to type.focusClock,
            "focusWallClock" to type.focusWallClock,
            "focusTimer" to type.focusTimer,
            "focusModeTag" to type.focusModeTag,
            "focusDate" to type.focusDate,
            "numericMeta" to type.numericMeta,
            "celestialTick" to type.celestialTick,
        )
        for ((name, style) in roles) {
            assertTrue("$name must enable tnum", style.fontFeatureSettings?.contains("tnum") == true)
        }
    }

    @Test
    fun allEditorialRoles_enableTabularNumeralsForV104() {
        val roles = mapOf(
            "pageTitle" to type.pageTitle,
            "brandWordmark" to type.brandWordmark,
            "body" to type.body,
            "bodyCompact" to type.bodyCompact,
            "starShortTitle" to type.starShortTitle,
            "constellationLabel" to type.constellationLabel,
            "focusClockCaption" to type.focusClockCaption,
            "focusExitHint" to type.focusExitHint,
        )
        for ((name, style) in roles) {
            assertTrue("$name must enable tnum", style.fontFeatureSettings?.contains("tnum") == true)
        }
    }

    @Test
    fun sizesAndLineHeights_matchTheSpecTable() {
        val specs = listOf(
            Spec("focusClock", type.focusClock, 44f, 48f),
            Spec("focusWallClock", type.focusWallClock, 62f, 72f),
            Spec("focusTimer", type.focusTimer, 16f, 22f),
            Spec("focusModeTag", type.focusModeTag, 10f, 13f),
            Spec("focusClockCaption", type.focusClockCaption, 10f, 13f),
            Spec("focusDate", type.focusDate, 11f, 14f),
            Spec("focusExitHint", type.focusExitHint, 11f, 14f),
            Spec("pageTitle", type.pageTitle, 17f, 24f),
            Spec("brandWordmark", type.brandWordmark, 16f, 20f),
            Spec("body", type.body, 14.5f, 22f),
            Spec("bodyCompact", type.bodyCompact, 13f, 19f),
            Spec("starShortTitle", type.starShortTitle, 11.5f, 14f),
            Spec("numericMeta", type.numericMeta, 11f, 14f),
            Spec("constellationLabel", type.constellationLabel, 11.5f, 14f),
            Spec("celestialTick", type.celestialTick, 9.5f, 11f),
        )
        for (spec in specs) {
            assertTrue(
                "${spec.name} fontSize was ${spec.style.fontSize.value}",
                abs(spec.style.fontSize.value - spec.sizeSp) < 0.001f,
            )
            assertTrue(
                "${spec.name} lineHeight was ${spec.style.lineHeight.value}",
                abs(spec.style.lineHeight.value - spec.lineHeightSp) < 0.001f,
            )
        }
    }

    @Test
    fun weights_matchTheSpecTable() {
        assertEquals(FontWeight.Light, type.focusClock.fontWeight)
        assertEquals(FontWeight.Light, type.focusWallClock.fontWeight)
        assertEquals(FontWeight.Normal, type.focusTimer.fontWeight)
        assertEquals(FontWeight.Normal, type.focusModeTag.fontWeight)
        assertEquals(FontWeight.Normal, type.focusClockCaption.fontWeight)
        assertEquals(FontWeight.Normal, type.focusDate.fontWeight)
        assertEquals(FontWeight.Normal, type.focusExitHint.fontWeight)
        assertEquals(FontWeight.Medium, type.pageTitle.fontWeight)
        assertEquals(FontWeight.Medium, type.brandWordmark.fontWeight)
        assertEquals(FontWeight.Normal, type.body.fontWeight)
        assertEquals(FontWeight.Normal, type.bodyCompact.fontWeight)
        assertEquals(FontWeight.Normal, type.starShortTitle.fontWeight)
        assertEquals(FontWeight.Normal, type.numericMeta.fontWeight)
        assertEquals(FontWeight.Medium, type.constellationLabel.fontWeight)
        assertEquals(FontWeight.Normal, type.celestialTick.fontWeight)
    }

    @Test
    fun trackedRoles_useTheSpecifiedEmTracking() {
        val tracked = mapOf(
            "focusClock" to 0.02f,
            "focusWallClock" to 0f,
            "focusTimer" to 0.05f,
            "focusModeTag" to 0.16f,
            "focusClockCaption" to 0.22f,
            "focusDate" to 0.12f,
            "focusExitHint" to 0.08f,
            "brandWordmark" to 0.06f,
            "starShortTitle" to 0.01f,
            "numericMeta" to 0.04f,
            "constellationLabel" to 0.08f,
            "celestialTick" to 0.08f,
        )
        val styles = mapOf(
            "focusClock" to type.focusClock,
            "focusWallClock" to type.focusWallClock,
            "focusTimer" to type.focusTimer,
            "focusModeTag" to type.focusModeTag,
            "focusClockCaption" to type.focusClockCaption,
            "focusDate" to type.focusDate,
            "focusExitHint" to type.focusExitHint,
            "brandWordmark" to type.brandWordmark,
            "starShortTitle" to type.starShortTitle,
            "numericMeta" to type.numericMeta,
            "constellationLabel" to type.constellationLabel,
            "celestialTick" to type.celestialTick,
        )
        for ((name, expectedEm) in tracked) {
            val style: TextStyle = styles.getValue(name)
            assertTrue(
                "$name tracking was ${style.letterSpacing.value}em",
                abs(style.letterSpacing.value - expectedEm) < 0.0005f,
            )
            assertTrue("$name tracking should be em-based", style.letterSpacing.isEm)
        }
    }

    private data class Spec(
        val name: String,
        val style: TextStyle,
        val sizeSp: Float,
        val lineHeightSp: Float,
    )
}
