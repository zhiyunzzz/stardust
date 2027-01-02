package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonParseException
import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.export.asDouble
import com.stardust.app.core.export.asString

data class ContrastPair(
    val foreground: String,
    val background: String,
    val ratio: Double,
    val required: Double = ThemeColorMath.REQUIRED_TEXT_CONTRAST,
) {
    fun toJson(): JsonValue.Obj = JsonValue.Obj(linkedMapOf(
        "foreground" to JsonValue.Str(foreground),
        "background" to JsonValue.Str(background),
        "ratio" to JsonValue.Num(ratio),
        "required" to JsonValue.Num(required),
    ))
}

data class ThemeViolation(
    val path: String,
    val code: String,
    val message: String,
    val pairs: List<ContrastPair> = emptyList(),
    val autoTune: AutoTuneSuggestion? = null,
    val autoTuneReason: String? = null,
    val hue: Double? = null,
    val saturation: Double? = null,
    val chromaGuard: Boolean? = null,
) {
    fun toJson(): JsonValue.Obj {
        val fields = LinkedHashMap<String, JsonValue>()
        fields["path"] = JsonValue.Str(path)
        fields["code"] = JsonValue.Str(code)
        fields["message"] = JsonValue.Str(message)
        if (pairs.isNotEmpty()) fields["pairs"] = JsonValue.Arr(pairs.map { it.toJson() })
        if (autoTune != null) fields["autoTune"] = autoTune.toJson()
        if (autoTuneReason != null) fields["autoTuneReason"] = JsonValue.Str(autoTuneReason)
        if (hue != null) fields["hue"] = JsonValue.Num(hue)
        if (saturation != null) fields["saturation"] = JsonValue.Num(saturation)
        if (chromaGuard != null) fields["chromaGuard"] = JsonValue.Bool(chromaGuard)
        return JsonValue.Obj(fields)
    }
}

fun AutoTuneSuggestion.toJson(): JsonValue.Obj = JsonValue.Obj(linkedMapOf(
    "path" to JsonValue.Str(path),
    "before" to JsonValue.Str(before),
    "after" to JsonValue.Str(after),
    "beforeMinContrast" to JsonValue.Num(beforeMinContrast),
    "afterMinContrast" to JsonValue.Num(afterMinContrast),
    "requiredRatio" to JsonValue.Num(requiredRatio),
    "hueBefore" to JsonValue.Num(hueBefore),
    "hueAfter" to JsonValue.Num(hueAfter),
    "hueDeltaDeg" to (hueDeltaDeg?.let { JsonValue.Num(it) } ?: JsonValue.Null),
    "saturationBefore" to JsonValue.Num(saturationBefore),
    "saturationAfter" to JsonValue.Num(saturationAfter),
    "deltaLightness" to JsonValue.Num(deltaLightness),
    "quantized" to JsonValue.Bool(quantized),
    "guardPassed" to JsonValue.Bool(guardPassed),
))

data class ThemeValidationResult(val spec: ThemeSpec?, val violations: List<ThemeViolation>) {
    val ok: Boolean get() = violations.isEmpty() && spec != null
}

/**
 * Validation pipeline: structural schema → locked values (schema const) →
 * standard-only Chroma Guard → WCAG AA on the exact 25 pairs. Night Vision is
 * structurally checked but explicitly exempt from all automatic color gates.
 * A persisted or imported Night Vision theme from before the danger-text
 * lock change is normalized to the current lock before schema validation.
 */
object ThemeValidator {
    private const val LEGACY_NV_DANGER_TEXT = "#CC625D"
    private const val NV_DANGER_TEXT = "#C77A74"
    private val TEXT_FOREGROUNDS = listOf("text.primary", "text.secondary", "text.muted", "danger.text")
    private val BACKGROUNDS = listOf(
        "background.canvas", "background.top", "background.mid", "background.bottom",
        "surface.sheet", "surface.elevated",
    )

    fun validateJson(text: String, defaults: ThemeDefaults): ThemeValidationResult = try {
        validate(StardustJson.parse(text), defaults)
    } catch (e: JsonParseException) {
        ThemeValidationResult(null, listOf(ThemeViolation("$", "SCHEMA_INVALID", "JSON 语法错误：${e.message}")))
    }

    fun validate(raw: JsonValue, defaults: ThemeDefaults): ThemeValidationResult {
        val normalized = normalizeLegacyNightVisionDangerText(raw)
        val schema = defaults.schema
        val schemaIssues = schema.validate(normalized)
        if (schemaIssues.isNotEmpty()) {
            return ThemeValidationResult(
                null,
                schemaIssues.map { issue ->
                    val code = when {
                        issue.path == "$.schemaVersion" -> "SCHEMA_VERSION_UNSUPPORTED"
                        issue.message.startsWith("值已锁定") -> "LOCKED_VALUE"
                        else -> "SCHEMA_INVALID"
                    }
                    ThemeViolation(issue.path, code, issue.message)
                },
            )
        }
        val canonical = ThemeSpec.fromJson(normalized as JsonValue.Obj)
        if (canonical.isNightVision) return ThemeValidationResult(canonical, emptyList())

        val violations = ArrayList<ThemeViolation>()
        val paletteColors = canonical.paletteColors()
        if (canonical.chromaGuardEnabled) {
            for (token in paletteColors) {
                if (token.path == "palette.danger.stroke") continue
                val rgb = ThemeColorMath.rgb(token.hex) ?: continue
                val bad = ThemeColorMath.chromaViolation(rgb) ?: continue
                violations += ThemeViolation(
                    path = "$.${token.path}",
                    code = "CHROMA_GUARD_VIOLATION",
                    message = "饱和度 ${(bad.saturation * 100).toInt()}% / 色相 ${bad.hue.toInt()}° 超出矿石色域；可调低饱和度或手动关闭色域锁",
                    hue = bad.hue,
                    saturation = bad.saturation,
                    chromaGuard = true,
                )
            }
        }

        fun hex(path: String): String = canonical.string("palette.$path")
        val backgroundPairs = BACKGROUNDS.map { bg -> bg to hex(bg) }
        for (fgPath in TEXT_FOREGROUNDS) {
            val fgHex = hex(fgPath)
            val rawPairs = backgroundPairs.map { (bgPath, bgHex) ->
                ContrastPair("$.palette.$fgPath", "$.palette.$bgPath", ThemeColorMath.contrastRatio(fgHex, bgHex) ?: 1.0)
            }
            val badRawPairs = rawPairs.filter { it.ratio < ThemeColorMath.REQUIRED_TEXT_CONTRAST }
            if (badRawPairs.isNotEmpty()) {
                val badPairs = badRawPairs.map { it.copy(ratio = round3(it.ratio)) }
                var suggestion: AutoTuneSuggestion? = null
                var reason: String? = null
                when (val r = ThemeColorMath.autoTune("$.palette.$fgPath", fgHex, backgroundPairs.map { it.second }, canonical.chromaGuardEnabled)) {
                    is AutoTuneResult.Suggestion -> suggestion = r.value
                    is AutoTuneResult.Unresolvable -> reason = r.reason
                }
                violations += ThemeViolation(
                    path = "$.palette.$fgPath",
                    code = "CONTRAST_BELOW_AA",
                    message = "文字对比度不足：最低 ${badRawPairs.minOf { it.ratio }}:1，需要 ${ThemeColorMath.REQUIRED_TEXT_CONTRAST}:1",
                    pairs = badPairs,
                    autoTune = suggestion,
                    autoTuneReason = reason,
                )
            }
        }
        val onPrimary = hex("accent.onPrimary")
        val accent = hex("accent.primary")
        val accentRatio = ThemeColorMath.contrastRatio(onPrimary, accent) ?: 1.0
        if (accentRatio < ThemeColorMath.REQUIRED_TEXT_CONTRAST) {
            val accentPair = ContrastPair("$.palette.accent.onPrimary", "$.palette.accent.primary", round3(accentRatio))
            var suggestion: AutoTuneSuggestion? = null
            var reason: String? = null
            when (val r = ThemeColorMath.autoTune("$.palette.accent.onPrimary", onPrimary, listOf(accent), canonical.chromaGuardEnabled)) {
                is AutoTuneResult.Suggestion -> suggestion = r.value
                is AutoTuneResult.Unresolvable -> reason = r.reason
            }
            violations += ThemeViolation(
                path = "$.palette.accent.onPrimary",
                code = "CONTRAST_BELOW_AA",
                message = "强调色上的文字对比度不足：${accentRatio}:1，需要 ${ThemeColorMath.REQUIRED_TEXT_CONTRAST}:1",
                pairs = listOf(accentPair),
                autoTune = suggestion,
                autoTuneReason = reason,
            )
        }
        return ThemeValidationResult(canonical.takeIf { violations.isEmpty() }, violations)
    }

    private fun normalizeLegacyNightVisionDangerText(raw: JsonValue): JsonValue {
        val spec = raw as? JsonValue.Obj ?: return raw
        if ((spec.fields["appearance"] as? JsonValue.Str)?.value != "nightVision") return spec
        val nightVision = spec.fields["nightVision"] as? JsonValue.Obj ?: return spec
        val danger = nightVision.fields["danger"] as? JsonValue.Obj ?: return spec
        val text = danger.fields["text"] as? JsonValue.Str ?: return spec
        if (!text.value.equals(LEGACY_NV_DANGER_TEXT, ignoreCase = true)) return spec
        val migratedDanger = JsonValue.Obj(LinkedHashMap(danger.fields).also {
            it["text"] = JsonValue.Str(NV_DANGER_TEXT)
        })
        val migratedNightVision = JsonValue.Obj(LinkedHashMap(nightVision.fields).also {
            it["danger"] = migratedDanger
        })
        return JsonValue.Obj(LinkedHashMap(spec.fields).also {
            it["nightVision"] = migratedNightVision
        })
    }

    public fun round3(value: Double): Double = Math.round(value * 1000.0) / 1000.0
}
