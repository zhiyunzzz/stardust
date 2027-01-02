package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.asObject
import com.stardust.app.core.export.asString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSchemaTest {
    private val defaults = ThemeTestSupport.defaults()

    @Test fun defaultsAndFourLockedPresetsValidate() {
        assertEquals(listOf("obsidian", "silverGelatin", "amberObservatory", "nightVision"), defaults.presets.map { it.id })
        assertTrue(defaults.presets.all { it.baseline == (it.id == "obsidian") })
        for (preset in defaults.presets) {
            assertTrue(preset.label, preset.label.contains("星记"))
            val result = ThemeValidator.validate(preset.spec.toJson(), defaults)
            assertTrue("${preset.id}: ${result.violations}", result.ok)
        }
        assertTrue(ThemeValidator.validate(defaults.baseline.toJson(), defaults).ok)
    }

    @Test fun presetAnchorsMatchUserApprovedPalette() {
        fun spec(id: String) = defaults.preset(id)!!.spec
        assertEquals("#040507", spec("obsidian").string("palette.background.canvas"))
        assertEquals("#050608", spec("obsidian").string("palette.background.top"))
        assertEquals("#06080B", spec("obsidian").string("palette.background.mid"))
        assertEquals("#080A0D", spec("obsidian").string("palette.background.bottom"))
        assertEquals("#0E1015", spec("obsidian").string("palette.surface.sheet"))
        assertEquals("#14171E", spec("obsidian").string("palette.surface.elevated"))
        assertEquals("#090B0F", spec("obsidian").string("palette.surface.recessed"))
        assertEquals("#1D2129", spec("obsidian").string("palette.line.hairline"))
        assertEquals("#2A303B", spec("obsidian").string("palette.line.hairlineStrong"))
        assertEquals("#DCE1EA", spec("obsidian").string("palette.text.primary"))
        assertEquals("#8F98A8", spec("obsidian").string("palette.text.secondary"))
        assertEquals("#788296", spec("obsidian").string("palette.text.muted"))
        assertEquals("#CC625D", spec("obsidian").string("palette.danger.text"))
        assertEquals("#475567", spec("obsidian").string("palette.primaryAction.enabledFill"))
        assertEquals("#3E4A5A", spec("obsidian").string("palette.primaryAction.pressedFill"))
        assertEquals("#252B35", spec("obsidian").string("palette.primaryAction.disabledBorder"))
        assertEquals("#626B7A", spec("obsidian").string("palette.primaryAction.disabledInk"))
        assertEquals("#D8DCE4", spec("obsidian").string("palette.line.link"))
        assertEquals("#1A2029", spec("obsidian").string("palette.selection.fill"))
        assertEquals("#212834", spec("obsidian").string("palette.selection.pressFill"))
        assertEquals("#7D8AA0", spec("obsidian").string("palette.selection.outline"))
        assertEquals("#8EA4C8", spec("obsidian").string("palette.selection.indicatorBar"))
        assertEquals("#080B0F", spec("silverGelatin").string("palette.background.top"))
        assertEquals("#0C1116", spec("silverGelatin").string("palette.background.bottom"))
        assertEquals("#11161D", spec("silverGelatin").string("palette.surface.sheet"))
        assertEquals("#181F28", spec("silverGelatin").string("palette.surface.elevated"))
        assertEquals("#0B0F15", spec("silverGelatin").string("palette.surface.recessed"))
        assertEquals("#1C2530", spec("silverGelatin").string("palette.line.hairline"))
        assertEquals("#E3EBF1", spec("silverGelatin").string("palette.text.primary"))
        assertEquals("#8797A6", spec("silverGelatin").string("palette.text.muted"))
        assertEquals("#4B5B6E", spec("silverGelatin").string("palette.primaryAction.enabledFill"))
        assertEquals("#425061", spec("silverGelatin").string("palette.primaryAction.pressedFill"))
        assertEquals("#2B3644", spec("silverGelatin").string("palette.primaryAction.disabledBorder"))
        assertEquals("#6E7C8B", spec("silverGelatin").string("palette.primaryAction.disabledInk"))
        assertEquals("#93A9C6", spec("silverGelatin").string("palette.line.link"))
        assertEquals("#1A222C", spec("silverGelatin").string("palette.selection.fill"))
        assertEquals("#7F95AC", spec("silverGelatin").string("palette.selection.outline"))
        assertEquals("#9FBBD6", spec("silverGelatin").string("palette.selection.indicatorBar"))
        assertEquals("#070504", spec("amberObservatory").string("palette.background.top"))
        assertEquals("#0B0806", spec("amberObservatory").string("palette.background.bottom"))
        assertEquals("#110D0A", spec("amberObservatory").string("palette.surface.sheet"))
        assertEquals("#18130F", spec("amberObservatory").string("palette.surface.elevated"))
        assertEquals("#0B0806", spec("amberObservatory").string("palette.surface.recessed"))
        assertEquals("#6B5A45", spec("amberObservatory").string("palette.primaryAction.enabledFill"))
        assertEquals("#5E4F3C", spec("amberObservatory").string("palette.primaryAction.pressedFill"))
        assertEquals("#352C23", spec("amberObservatory").string("palette.primaryAction.disabledBorder"))
        assertEquals("#7C6E5B", spec("amberObservatory").string("palette.primaryAction.disabledInk"))
        assertEquals("#CDA97A", spec("amberObservatory").string("palette.line.link"))
        assertEquals("#231C16", spec("amberObservatory").string("palette.selection.fill"))
        assertEquals("#B79A76", spec("amberObservatory").string("palette.selection.outline"))
        assertEquals("#C8A882", spec("amberObservatory").string("palette.selection.indicatorBar"))
        assertEquals("nightVision", spec("nightVision").appearance)
        assertEquals("#D8DCE4", spec("nightVision").string("palette.line.link")) // Obsidian stored palette retained
    }

    @Test fun nightVisionBlockIsLockedAndIncludesApprovedConstants() {
        val nv = defaults.preset("nightVision")!!.spec
        assertEquals("#834B47", nv.string("nightVision.text.muted"))
        assertEquals("#B85E58", nv.string("nightVision.accent.primary"))
        assertEquals("#120606", nv.string("nightVision.accent.onPrimary"))
        assertEquals("#A84440", nv.string("nightVision.danger.stroke"))
        assertEquals("#C77A74", nv.string("nightVision.text.primary"))
        assertEquals("#C77A74", nv.string("nightVision.danger.text"))
        val edited = replace(nv.toJson(), "nightVision", "text", "muted", JsonValue.Str("#FF0000"))
        val result = ThemeValidator.validate(edited, defaults)
        assertFalse(result.ok)
        assertTrue(result.violations.any { it.code == "LOCKED_VALUE" && it.path == "$.nightVision.text.muted" })
    }

    @Test fun olderSpecsWithoutOptionalRecessedAndPrimaryActionStillValidate() {
        val base = defaults.baseline.toJson()
        val legacy = replace(base, "palette", "surface", JsonValue.Obj(
            base.fields.getValue("palette").asObject()!!.fields.getValue("surface").asObject()!!.fields - "recessed",
        ))
        val legacyPalette = legacy.fields.getValue("palette").asObject()!!
        val withoutAction = JsonValue.Obj(
            legacy.fields + ("palette" to JsonValue.Obj(legacyPalette.fields - "primaryAction")),
        )
        val result = ThemeValidator.validate(withoutAction, defaults)
        assertTrue("legacy spec must stay importable: ${result.violations}", result.ok)
        assertEquals(null, result.spec!!.stringOrNull("palette.surface.recessed"))
        assertEquals(null, result.spec!!.stringOrNull("palette.primaryAction.enabledFill"))
        // The strict structural baseline still requires the canonical keys on preset output.
        assertFalse(
            ThemeValidator.validate(
                replace(base, "palette", "primaryAction", "enabledFill", JsonValue.Str("not-a-colour")),
                defaults,
            ).ok,
        )
    }

    @Test fun schemaRejectsMissingUnknownWrongTypeAndBadVersion() {
        val base = defaults.baseline.toJson()
        val missing = JsonValue.Obj(base.fields - "palette")
        assertTrue(ThemeValidator.validate(missing, defaults).violations.any { it.path == "$.palette" && it.code == "SCHEMA_INVALID" })
        val unknown = replace(base, "starfield", "extra", JsonValue.Num(1.0))
        assertTrue(ThemeValidator.validate(unknown, defaults).violations.any { it.path == "$.starfield.extra" })
        val wrongType = replace(base, "guards", "chromaGuard", JsonValue.Str("yes"))
        assertTrue(ThemeValidator.validate(wrongType, defaults).violations.any { it.path == "$.guards.chromaGuard" && it.message == "应为 boolean" })
        val v2 = replace(base, "schemaVersion", JsonValue.Num(2.0))
        assertTrue(ThemeValidator.validate(v2, defaults).violations.any { it.code == "SCHEMA_VERSION_UNSUPPORTED" })
        val badHex = replace(base, "palette", "text", "primary", JsonValue.Str("#GGGGGG"))
        assertTrue(ThemeValidator.validate(badHex, defaults).violations.any { it.path == "$.palette.text.primary" })
        val unknownEnum = replace(base, "starGeometry", "RAW", JsonValue.Str("SPARKLE"))
        assertTrue(ThemeValidator.validate(unknownEnum, defaults).violations.any { it.path == "$.starGeometry.RAW" })
        val outOfRange = replace(base, "starfield", "grain", "opacity", JsonValue.Num(0.5))
        assertTrue(ThemeValidator.validate(outOfRange, defaults).violations.any { it.path == "$.starfield.grain.opacity" })
    }

    @Test fun canonicalizationUppercasesHexAndPreservesValues() {
        val base = defaults.baseline.toJson()
        val lower = replace(base, "palette", "text", "primary", JsonValue.Str("#abcdef"))
        val result = ThemeValidator.validate(lower, defaults)
        assertTrue(result.ok)
        assertEquals("#ABCDEF", result.spec!!.string("palette.text.primary"))
        assertTrue(result.spec!!.canonicalJson().contains("\"#ABCDEF\""))
    }

    @Test fun duplicateKeysAndMalformedJsonAreRejected() {
        val dup = """{"schemaVersion":1,"schemaVersion":1}"""
        val r = ThemeValidator.validateJson(dup, defaults)
        assertFalse(r.ok)
        assertTrue(r.violations.single().message.contains("对象键重复"))
        val trailing = "{}{}"
        assertTrue(!ThemeValidator.validateJson(trailing, defaults).ok)
        assertTrue(!ThemeValidator.validateJson("not json", defaults).ok)
    }

    @Test fun starfieldAndGeometryMapToExistingS8aTypes() {
        val spec = defaults.baseline
        val params = spec.starfieldParams()
        assertEquals(0.025f, params.grainOpacity, 0.0001f)
        assertEquals(0.22f, params.l1Density, 0.0001f)
        assertEquals(2.85f, params.starSize.logCoefficient, 0.0001f)
        assertEquals(DormancyMode.THRESHOLD, params.dormancy.mode)
        assertEquals(30, params.dormancy.windowDays)
        assertEquals(StarGlyphShape.DOT, params.geometry.raw)
        assertEquals(StarGlyphShape.RING, params.geometry.incubating)
        assertEquals(StarGlyphShape.CROSSHAIR, params.geometry.landed)
        val edited = replace(spec.toJson(), "starGeometry", "RAW", JsonValue.Str("CROSSHAIR"))
        val mapped = ThemeSpec.fromJson(edited).starfieldParams()
        assertEquals(StarGlyphShape.CROSSHAIR, mapped.geometry.raw)
        assertNotNull(params)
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
