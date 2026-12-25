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
        assertEquals("#050607", spec("obsidian").string("palette.background.top"))
        assertEquals("#0B0D11", spec("obsidian").string("palette.background.bottom"))
        assertEquals("#101216", spec("obsidian").string("palette.surface.sheet"))
        assertEquals("#16181E", spec("obsidian").string("palette.surface.elevated"))
        assertEquals("#D8DCE4", spec("obsidian").string("palette.line.link"))
        assertEquals("#0A0D11", spec("silverGelatin").string("palette.background.top"))
        assertEquals("#10151B", spec("silverGelatin").string("palette.background.bottom"))
        assertEquals("#161B22", spec("silverGelatin").string("palette.surface.sheet"))
        assertEquals("#1C222B", spec("silverGelatin").string("palette.surface.elevated"))
        assertEquals("#93A9C6", spec("silverGelatin").string("palette.line.link"))
        assertEquals("#090705", spec("amberObservatory").string("palette.background.top"))
        assertEquals("#0F0B08", spec("amberObservatory").string("palette.background.bottom"))
        assertEquals("#17120E", spec("amberObservatory").string("palette.surface.sheet"))
        assertEquals("#1F1813", spec("amberObservatory").string("palette.surface.elevated"))
        assertEquals("#CDA97A", spec("amberObservatory").string("palette.line.link"))
        assertEquals("nightVision", spec("nightVision").appearance)
        assertEquals("#D8DCE4", spec("nightVision").string("palette.line.link")) // Obsidian stored palette retained
    }

    @Test fun nightVisionBlockIsLockedAndIncludesApprovedConstants() {
        val nv = defaults.preset("nightVision")!!.spec
        assertEquals("#834B47", nv.string("nightVision.text.muted"))
        assertEquals("#B85E58", nv.string("nightVision.accent.primary"))
        assertEquals("#120606", nv.string("nightVision.accent.onPrimary"))
        assertEquals("#A84440", nv.string("nightVision.danger.stroke"))
        val edited = replace(nv.toJson(), "nightVision", "text", "muted", JsonValue.Str("#FF0000"))
        val result = ThemeValidator.validate(edited, defaults)
        assertFalse(result.ok)
        assertTrue(result.violations.any { it.code == "LOCKED_VALUE" && it.path == "$.nightVision.text.muted" })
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
