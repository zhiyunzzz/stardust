package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.asObject
import com.stardust.app.core.export.asString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeValidatorTest {
    private val defaults = ThemeTestSupport.defaults()

    @Test fun contrastFailureReturnsPairsAndQuantizedSuggestion() {
        val edited = replace(defaults.baseline.toJson(), "palette", "text", "muted", JsonValue.Str("#555A66"))
        val result = ThemeValidator.validate(edited, defaults)
        assertFalse(result.ok)
        val v = result.violations.single { it.code == "CONTRAST_BELOW_AA" }
        assertEquals("$.palette.text.muted", v.path)
        assertEquals(6, v.pairs.size)
        assertTrue(v.pairs.all { it.ratio < 4.5 })
        val tune = v.autoTune
        assertNotNull(tune)
        assertTrue(tune!!.afterMinContrast >= 4.5)
        assertEquals("#555A66", tune.before)
        assertTrue(tune.after != tune.before)
        assertTrue(tune.quantized)
        assertTrue(tune.guardPassed)
        // Applying the suggestion really produces a valid theme.
        val fixed = replace(edited, "palette", "text", "muted", JsonValue.Str(tune.after))
        assertTrue(ThemeValidator.validate(fixed, defaults).violations.toString(), ThemeValidator.validate(fixed, defaults).ok)
    }

    @Test fun dangerTextIsEditableAndGetsSuggestionWhileStrokeIsLocked() {
        val badText = replace(defaults.baseline.toJson(), "palette", "danger", "text", JsonValue.Str("#703030"))
        val r = ThemeValidator.validate(badText, defaults)
        val v = r.violations.single { it.path == "$.palette.danger.text" }
        assertEquals("CONTRAST_BELOW_AA", v.code)
        assertEquals("$.palette.danger.text", v.autoTune?.path)
        val locked = replace(defaults.baseline.toJson(), "palette", "danger", "stroke", JsonValue.Str("#FF0000"))
        val lr = ThemeValidator.validate(locked, defaults)
        assertTrue(lr.violations.any { it.code == "LOCKED_VALUE" && it.path == "$.palette.danger.stroke" })
        assertFalse(lr.violations.any { it.code == "CONTRAST_BELOW_AA" && it.path == "$.palette.danger.stroke" })
    }

    @Test fun chromaGuardViolationAndManualUnlock() {
        val neon = replace(defaults.baseline.toJson(), "palette", "stars", "minerals", JsonValue.Arr(listOf(
            JsonValue.Str("#FF00FF"), JsonValue.Str("#8AB4C8"), JsonValue.Str("#A699C2"), JsonValue.Str("#C6888A"), JsonValue.Str("#8BAEA2"),
        )))
        val guarded = ThemeValidator.validate(neon, defaults)
        val v = guarded.violations.single()
        assertTrue(v.code == "CHROMA_GUARD_VIOLATION")
        assertEquals("$.palette.stars.minerals[0]", v.path)
        assertTrue(v.chromaGuard == true)
        assertNotNull(v.saturation)
        val unlocked = replace(neon, "guards", "chromaGuard", JsonValue.Bool(false))
        assertTrue(ThemeValidator.validate(unlocked, defaults).ok)
    }

    @Test fun standardThemeForbidsNeonPurpleEvenWithGuardOffStillFailsContrastIfLow() {
        // A purple that has decent luminance is allowed once guard is unlocked and contrast passes.
        val purple = replace(defaults.baseline.toJson(), "palette", "accent", "primary", JsonValue.Str("#8A5CC7"))
        assertTrue(ThemeValidator.validate(purple, defaults).violations.any { it.code == "CHROMA_GUARD_VIOLATION" })
        val guardOff = replace(purple, "guards", "chromaGuard", JsonValue.Bool(false))
        val result = ThemeValidator.validate(guardOff, defaults)
        // onPrimary contrast may still be acceptable or be reported; it must never be a guard code once unlocked.
        assertFalse(result.violations.any { it.code == "CHROMA_GUARD_VIOLATION" })
    }

    @Test fun nightVisionSkipsContrastAndChromaButRetainsStructuralChecks() {
        val nv = defaults.preset("nightVision")!!.spec.toJson()
        val contrastIgnored = replace(nv, "palette", "text", "primary", JsonValue.Str("#050101"))
        assertTrue(ThemeValidator.validate(contrastIgnored, defaults).ok) // standard palette is stored only; NV block applies
        val badStructure = replace(nv, "starGeometry", "RAW", JsonValue.Str("SPARKLE"))
        assertFalse(ThemeValidator.validate(badStructure, defaults).ok)
    }

    @Test fun accentPairFailureIsReportedSeparatelyAndUnresolvableIsExplicit() {
        val low = replace(defaults.baseline.toJson(), "palette", "accent", "onPrimary", JsonValue.Str("#DDDDDD"))
        val r = ThemeValidator.validate(low, defaults)
        val v = r.violations.single { it.path == "$.palette.accent.onPrimary" }
        assertEquals(1, v.pairs.size)
        assertEquals("$.palette.accent.primary", v.pairs[0].background)
        assertNotNull(v.autoTune)
        // Bright neon green clears contrast, so the guard is the only complaint.
        val neon = replace(defaults.baseline.toJson(), "palette", "text", "muted", JsonValue.Str("#00FF00"))
        val nr = ThemeValidator.validate(neon, defaults)
        val nv = nr.violations.single { it.path == "$.palette.text.muted" }
        assertEquals("CHROMA_GUARD_VIOLATION", nv.code)
        // A dark saturated foreground fails contrast, but fixed H/S cannot produce a guarded suggestion.
        val darkNeon = replace(defaults.baseline.toJson(), "palette", "text", "muted", JsonValue.Str("#002200"))
        val dr = ThemeValidator.validate(darkNeon, defaults)
        val dv = dr.violations.single { it.path == "$.palette.text.muted" && it.code == "CONTRAST_BELOW_AA" }
        assertNull(dv.autoTune)
        assertEquals("UNRESOLVABLE_AT_FIXED_HUE", dv.autoTuneReason)
    }

    @Test fun rawContrastJustBelowFourPointFiveIsRejectedEvenWhenRoundedDtoShowsPass() {
        val raw = ThemeColorMath.contrastRatio("#00827F", "#000000")!!
        assertTrue("precondition: raw ratio below 4.5 but it rounds to 4.5", raw < 4.5 && ThemeValidator.round3(raw) == 4.5)
        val edited = replace(
            replace(defaults.baseline.toJson(), "guards", "chromaGuard", JsonValue.Bool(false)),
            "palette", "text", "muted", JsonValue.Str("#00827F"),
        )
        val onBlack = replace(edited, "palette", "background", "canvas", JsonValue.Str("#000000"))
        val result = ThemeValidator.validate(onBlack, defaults)
        assertFalse(result.ok)
        val v = result.violations.single { it.path == "$.palette.text.muted" && it.code == "CONTRAST_BELOW_AA" }
        val boundary = v.pairs.single { it.background == "$.palette.background.canvas" }
        assertEquals(4.5, boundary.ratio, 0.0)
        assertTrue("DTO is rounded but the raw pair is rejected", raw < ThemeColorMath.REQUIRED_TEXT_CONTRAST)

        // The accent pair follows the same raw-ratio rule.
        val accent = replace(defaults.baseline.toJson(), "guards", "chromaGuard", JsonValue.Bool(false))
        val lowAccent = replace(replace(accent, "palette", "accent", "onPrimary", JsonValue.Str("#00827F")), "palette", "accent", "primary", JsonValue.Str("#000000"))
        val accentResult = ThemeValidator.validate(lowAccent, defaults)
        val accentViolation = accentResult.violations.single { it.path == "$.palette.accent.onPrimary" && it.code == "CONTRAST_BELOW_AA" }
        assertEquals(1, accentViolation.pairs.size)
        assertEquals(4.5, accentViolation.pairs.single().ratio, 0.0)
        assertTrue(accentViolation.message.contains("4.4995"))
    }

    @Test fun invalidHtmlInjectionInMetaNameStillPassesStringSchemaButControlCharsFail() {
        val base = defaults.baseline.toJson()
        val ctrl = replace(base, "meta", "name", JsonValue.Str("bad\u0001name"))
        val r = ThemeValidator.validate(ctrl, defaults)
        assertFalse(r.ok)
        assertEquals("$.meta.name", r.violations.single().path)
        val tooLong = replace(base, "meta", "name", JsonValue.Str("x".repeat(49)))
        assertFalse(ThemeValidator.validate(tooLong, defaults).ok)
    }

    @Test fun allThreeStandardPresetsPassAll25PairsWithQuantizedRealContrast() {
        for (preset in defaults.presets.filter { !it.spec.isNightVision }) {
            val spec = preset.spec
            assertTrue("${preset.id} should validate", ThemeValidator.validate(spec.toJson(), defaults).ok)
            val bgs = listOf("background.canvas","background.top","background.mid","background.bottom","surface.sheet","surface.elevated")
                .map { spec.string("palette.$it") }
            for (fg in listOf("text.primary","text.secondary","text.muted","danger.text")) {
                val fgHex = spec.string("palette.$fg")
                for (bg in bgs) assertTrue("${preset.id} $fg on $bg", ThemeColorMath.contrastRatio(fgHex, bg)!! >= 4.5)
            }
            assertTrue(ThemeColorMath.contrastRatio(spec.string("palette.accent.onPrimary"), spec.string("palette.accent.primary"))!! >= 4.5)
        }
    }

    @Test fun chromaGuardCoversEveryPrimaryActionAndSelectionToken() {
        val spec = defaults.baseline
        val tokens = listOf(
            "primaryAction" to listOf(
                "enabledFill", "enabledBorder", "enabledInk", "pressedFill",
                "pressedBorder", "pressedInk", "disabledBorder", "disabledInk",
            ),
            "selection" to listOf("fill", "pressFill", "outline", "indicatorBar", "disabledBorder", "disabledText"),
        ).flatMap { (section, keys) -> keys.map { section to it } }
        val paths = spec.paletteColors().map { it.path }.toSet()
        for ((section, key) in tokens) {
            assertTrue("paletteColors missing $section.$key", "palette.$section.$key" in paths)
            val neon = replace(spec.toJson(), "palette", section, key, JsonValue.Str("#FF00FF"))
            val result = ThemeValidator.validate(neon, defaults)
            val violation = result.violations.single()
            assertEquals("$.palette.$section.$key", violation.path)
            assertEquals("CHROMA_GUARD_VIOLATION", violation.code)
        }
        val unlocked = replace(
            replace(spec.toJson(), "palette", "selection", "indicatorBar", JsonValue.Str("#FF00FF")),
            "guards", "chromaGuard", JsonValue.Bool(false),
        )
        assertTrue(ThemeValidator.validate(unlocked, defaults).ok)
    }

    @Test fun legacyNightVisionDangerTextIsNormalizedOnlyForNightVision() {
        val nv = defaults.preset("nightVision")!!.spec.toJson()
        for (legacy in listOf("#CC625D", "#cc625d", "#Cc625d")) {
            val result = ThemeValidator.validate(replace(nv, "nightVision", "danger", "text", JsonValue.Str(legacy)), defaults)
            assertTrue(result.ok)
            assertEquals("#C77A74", result.spec!!.string("nightVision.danger.text"))
        }
        val invalid = ThemeValidator.validate(replace(nv, "nightVision", "danger", "text", JsonValue.Str("#00FF00")), defaults)
        assertFalse(invalid.ok)
        assertNull(invalid.spec)
        assertTrue(invalid.violations.any { it.path == "$.nightVision.danger.text" })
        val standard = ThemeValidator.validate(
            replace(defaults.baseline.toJson(), "nightVision", "danger", "text", JsonValue.Str("#CC625D")),
            defaults,
        )
        assertFalse(standard.ok)
        assertTrue(standard.violations.any { it.path == "$.nightVision.danger.text" })
    }

    private fun replace(root: JsonValue.Obj, vararg pathAndValue: Any): JsonValue.Obj {
        val path = pathAndValue.dropLast(1).map { it as String }
        val value = pathAndValue.last() as JsonValue
        fun go(node: JsonValue.Obj, depth: Int): JsonValue.Obj {
            val key = path[depth]
            val out = LinkedHashMap(node.fields)
            out[key] = if (depth == path.lastIndex) value else go(node.fields.getValue(key).asObject()!!, depth + 1)
            return JsonValue.Obj(out)
        }
        return go(root, 0)
    }
}
