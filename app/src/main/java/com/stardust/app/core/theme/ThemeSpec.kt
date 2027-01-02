package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.export.asArray
import com.stardust.app.core.export.asBool
import com.stardust.app.core.export.asDouble
import com.stardust.app.core.export.asLong
import com.stardust.app.core.export.asObject
import com.stardust.app.core.export.asString

/**
 * JSON-backed ThemeSpec. Structural validity/defaults are defined by the
 * bundled schema asset; this wrapper exposes typed reads without duplicating
 * the schema's constants in Kotlin.
 */
data class ThemeSpec(val root: JsonValue.Obj) {
    fun toJson(): JsonValue.Obj = root
    fun canonicalJson(pretty: Boolean = false): String = StardustJson.stringify(root, pretty)

    fun string(path: String): String = valueAt(path).asString() ?: error("ThemeSpec path is not a string: $path")
    fun number(path: String): Double = valueAt(path).asDouble() ?: error("ThemeSpec path is not a number: $path")
    fun int(path: String): Int = number(path).toInt()
    fun boolean(path: String): Boolean = valueAt(path).asBool() ?: error("ThemeSpec path is not a boolean: $path")
    fun stringList(path: String): List<String> =
        valueAt(path).asArray()?.items?.map { it.asString() ?: error("Not a string array: $path") }
            ?: error("ThemeSpec path is not an array: $path")

    fun valueAt(path: String): JsonValue {
        var current: JsonValue = root
        for (part in path.split('.')) {
            current = current.asObject()?.fields?.get(part) ?: error("Missing ThemeSpec path: $path")
        }
        return current
    }

    /** Optional read used for keys added after v1 (older exported specs omit them). */
    fun stringOrNull(path: String): String? {
        var current: JsonValue = root
        for (part in path.split('.')) {
            current = current.asObject()?.fields?.get(part) ?: return null
        }
        return current.asString()
    }

    val name: String get() = string("meta.name")
    val origin: String get() = string("meta.origin")
    val appearance: String get() = string("appearance")
    val chromaGuardEnabled: Boolean get() = boolean("guards.chromaGuard")
    val isNightVision: Boolean get() = appearance == "nightVision"

    /** Standard palette colors in canonical order; used by Chroma Guard and suggestions. */
    fun paletteColors(): List<PaletteColor> {
        val palette = root.fields.getValue("palette").asObject()!!
        val p = palette.fields
        fun hex(section: String, key: String) = p.getValue(section).asObject()!!.fields.getValue(key).asString()!!
        val out = ArrayList<PaletteColor>(24)
        for (key in listOf("canvas", "top", "mid", "bottom")) out += PaletteColor("palette.background.$key", hex("background", key))
        for (key in listOf("sheet", "elevated", "scrim")) out += PaletteColor("palette.surface.$key", hex("surface", key))
        p.getValue("surface").asObject()!!.fields["recessed"]?.asString()?.let { hex ->
            out += PaletteColor("palette.surface.recessed", hex)
        }
        for (key in listOf("hairline", "hairlineStrong", "link")) out += PaletteColor("palette.line.$key", hex("line", key))
        for (key in listOf("primary", "secondary", "muted", "tick")) out += PaletteColor("palette.text.$key", hex("text", key))
        for (key in listOf("primary", "onPrimary")) out += PaletteColor("palette.accent.$key", hex("accent", key))
        for (key in listOf("stroke", "text", "surface")) out += PaletteColor("palette.danger.$key", hex("danger", key))
        out += PaletteColor("palette.stars.uncategorized", hex("stars", "uncategorized"))
        val minerals = p.getValue("stars").asObject()!!.fields.getValue("minerals").asArray()!!.items
        minerals.forEachIndexed { i, v -> out += PaletteColor("palette.stars.minerals[$i]", v.asString()!!) }
        for ((section, keys) in listOf(
            "primaryAction" to listOf(
                "enabledFill", "enabledBorder", "enabledInk", "pressedFill",
                "pressedBorder", "pressedInk", "disabledBorder", "disabledInk",
            ),
            "selection" to listOf("fill", "pressFill", "outline", "indicatorBar", "disabledBorder", "disabledText"),
        )) {
            val fields = p[section]?.asObject()?.fields ?: continue
            for (key in keys) {
                fields[key]?.asString()?.let { out += PaletteColor("palette.$section.$key", it) }
            }
        }
        return out
    }

    fun starfieldParams(): StarfieldParams = StarfieldParams(
        grainOpacity = number("starfield.grain.opacity").toFloat(),
        grainSeed = int("starfield.grain.seed"),
        l1Density = number("starfield.l1.density").toFloat(),
        l1Uniformity = number("starfield.l1.uniformity").toFloat(),
        l1Opacity = number("starfield.l1.opacity").toFloat(),
        l1Seed = int("starfield.l1.seed"),
        parallaxL0 = number("starfield.parallax.l0").toFloat(),
        parallaxL1 = number("starfield.parallax.l1").toFloat(),
        zoomDampingL0 = number("starfield.zoomDamping.l0").toFloat(),
        zoomDampingL1 = number("starfield.zoomDamping.l1").toFloat(),
        starSize = StarSizeParams(
            baseDp = number("starfield.starSize.baseDp").toFloat(),
            logCoefficient = number("starfield.starSize.logCoefficient").toFloat(),
            maxDp = number("starfield.starSize.maxDp").toFloat(),
        ),
        dormancy = DormancyParams(
            mode = DormancyMode.valueOf(string("starfield.dormancy.mode")),
            windowDays = int("starfield.dormancy.windowDays"),
            floor = number("starfield.dormancy.floor").toFloat(),
            exponent = number("starfield.dormancy.exponent").toFloat(),
        ),
        orbitWidthDp = number("starfield.orbit.widthDp").toFloat(),
        orbitPattern = StarLinePattern.valueOf(string("starfield.orbit.pattern")),
        linkWidthDp = number("starfield.link.widthDp").toFloat(),
        linkPattern = StarLinePattern.valueOf(string("starfield.link.pattern")),
        geometry = StarGeometryParams(
            raw = StarGlyphShape.valueOf(string("starGeometry.RAW")),
            incubating = StarGlyphShape.valueOf(string("starGeometry.INCUBATING")),
            landed = StarGlyphShape.valueOf(string("starGeometry.LANDED")),
        ),
    )

    companion object {
        fun fromJson(root: JsonValue.Obj): ThemeSpec = ThemeSpec(canonicalize(root) as JsonValue.Obj)

        private fun canonicalize(value: JsonValue): JsonValue = when (value) {
            is JsonValue.Obj -> JsonValue.Obj(value.fields.mapValues { canonicalize(it.value) })
            is JsonValue.Arr -> JsonValue.Arr(value.items.map(::canonicalize))
            is JsonValue.Str -> {
                val canonical = if (value.value.startsWith("#") && value.value.length in setOf(7, 9)) {
                    ThemeColorMath.canonicalHex(value.value) ?: value.value
                } else value.value
                JsonValue.Str(canonical)
            }
            else -> value
        }
    }
}

data class PaletteColor(val path: String, val hex: String)

data class ThemePreset(
    val id: String,
    val label: String,
    val summary: String,
    val order: Int,
    val baseline: Boolean,
    val spec: ThemeSpec,
)

/** Parsed Schema + baseline + presets instantiated from `default` and `x-presets`. */
class ThemeDefaults private constructor(
    val schema: JsonSchemaLite,
    val presets: List<ThemePreset>,
    val baseline: ThemeSpec,
    val defaultSpecForBuiltIn: ThemeSpec,
) {
    fun preset(id: String): ThemePreset? = presets.firstOrNull { it.id == id }

    companion object {
        fun load(schemaText: String): ThemeDefaults {
            val schema = JsonSchemaLite.parse(schemaText)
            val root = schema.schema
            val defaultRoot = schema.instantiateDefaults().asObject()
                ?: error("Theme schema defaults must produce an object")
            val presetNode = root.fields["x-presets"]?.asObject() ?: error("Theme schema lacks x-presets")
            val parsed = ArrayList<ThemePreset>()
            for ((id, raw) in presetNode.fields) {
                val node = raw.asObject() ?: error("Preset $id must be an object")
                val label = node.fields["label"]?.asString() ?: error("Preset $id lacks label")
                val summary = node.fields["summary"]?.asString() ?: ""
                val order = node.fields["order"]?.asDouble()?.toInt() ?: parsed.size
                val isBaseline = node.fields["baseline"]?.asBool() ?: false
                val appearance = node.fields["appearance"]?.asString() ?: "standard"
                var specRoot = defaultRoot
                val meta = specRoot.fields.getValue("meta").asObject()!!.fields.toMutableMap()
                meta["name"] = JsonValue.Str(label)
                meta["origin"] = JsonValue.Str(id)
                specRoot = withField(specRoot, "meta", JsonValue.Obj(meta))
                specRoot = withField(specRoot, "appearance", JsonValue.Str(appearance))
                node.fields["paletteOverrides"]?.asObject()?.let { overrides ->
                    val palette = deepMerge(specRoot.fields.getValue("palette").asObject()!!, overrides)
                    specRoot = withField(specRoot, "palette", palette)
                }
                val spec = ThemeSpec.fromJson(specRoot)
                val issues = schema.validate(spec.toJson())
                require(issues.isEmpty()) { "Preset $id violates schema: ${issues.joinToString { "${it.path}:${it.message}" }}" }
                parsed += ThemePreset(id, label, summary, order, isBaseline, spec)
            }
            val ordered = parsed.sortedWith(compareBy<ThemePreset> { !it.baseline }.thenBy { it.order })
            require(ordered.map { it.id } == listOf("obsidian", "silverGelatin", "amberObservatory", "nightVision")) {
                "Preset list is locked to the four approved ids in order"
            }
            val baseline = ordered.first { it.baseline }.spec
            return ThemeDefaults(schema, ordered, baseline, ThemeSpec.fromJson(defaultRoot))
        }

        private fun withField(root: JsonValue.Obj, key: String, value: JsonValue): JsonValue.Obj =
            JsonValue.Obj(LinkedHashMap(root.fields).also { it[key] = value })

        private fun deepMerge(base: JsonValue.Obj, overrides: JsonValue.Obj): JsonValue.Obj {
            val out = LinkedHashMap(base.fields)
            for ((key, value) in overrides.fields) {
                val old = out[key]
                out[key] = if (old is JsonValue.Obj && value is JsonValue.Obj) deepMerge(old, value) else value
            }
            return JsonValue.Obj(out)
        }
    }
}
