package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonParseException
import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson

data class ThemePack(val spec: ThemeSpec, val exportedAt: Long?)

sealed interface ThemePackDecodeResult {
    data class Ok(val pack: ThemePack) : ThemePackDecodeResult
    data class Invalid(
        val message: String,
        val violations: List<ThemeViolation> = emptyList(),
    ) : ThemePackDecodeResult
}

/**
 * Portable `.stardust-theme.json` envelope. Accepts either the exported
 * envelope or a bare ThemeSpec, with strict JSON parsing and full semantic
 * validation; importer never writes to disk.
 */
object ThemePackCodec {
    const val KIND = "stardust-theme"
    const val SCHEMA_VERSION = 1
    const val MAX_BYTES = 32 * 1024
    private val ENVELOPE_KEYS = setOf("kind", "schemaVersion", "exportedAt", "spec")

    fun encode(spec: ThemeSpec, exportedAt: Long): String = StardustJson.stringify(
        JsonValue.Obj(
            linkedMapOf(
                "kind" to JsonValue.Str(KIND),
                "schemaVersion" to JsonValue.Num(SCHEMA_VERSION.toDouble()),
                "exportedAt" to JsonValue.Num(exportedAt.toDouble()),
                "spec" to spec.toJson(),
            ),
        ),
        pretty = true,
    ) + "\n"

    fun decode(text: String, defaults: ThemeDefaults): ThemePackDecodeResult {
        if (text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return ThemePackDecodeResult.Invalid("主题包超过 32 KiB 上限")
        }
        val root = try {
            StardustJson.parse(text) as? JsonValue.Obj
                ?: return ThemePackDecodeResult.Invalid("主题包顶层必须是 JSON 对象")
        } catch (e: JsonParseException) {
            return ThemePackDecodeResult.Invalid("JSON 语法错误：${e.message}")
        }
        if (root.fields.containsKey("kind")) return decodeEnvelope(root, defaults)
        val validated = ThemeValidator.validate(root, defaults)
        val spec = validated.spec
        if (!validated.ok || spec == null) {
            return ThemePackDecodeResult.Invalid("主题包校验失败", validated.violations)
        }
        return ThemePackDecodeResult.Ok(ThemePack(spec, null))
    }

    private fun decodeEnvelope(root: JsonValue.Obj, defaults: ThemeDefaults): ThemePackDecodeResult {
        if (root.fields.keys != ENVELOPE_KEYS) {
            return ThemePackDecodeResult.Invalid("主题包信封字段必须恰为 kind、schemaVersion、exportedAt、spec")
        }
        val kind = (root.fields["kind"] as? JsonValue.Str)?.value
        if (kind != KIND) return ThemePackDecodeResult.Invalid("kind 必须为 $KIND")
        val version = (root.fields["schemaVersion"] as? JsonValue.Num)?.value
        if (version != SCHEMA_VERSION.toDouble()) {
            return ThemePackDecodeResult.Invalid("不支持的主题包版本")
        }
        val exportedAt = (root.fields["exportedAt"] as? JsonValue.Num)?.value
        if (exportedAt == null || !exportedAt.isFinite() || exportedAt < 0 || exportedAt % 1.0 != 0.0) {
            return ThemePackDecodeResult.Invalid("exportedAt 必须是非负整数毫秒")
        }
        val rawSpec = root.fields["spec"] as? JsonValue.Obj
            ?: return ThemePackDecodeResult.Invalid("spec 必须是 ThemeSpec 对象")
        val validated = ThemeValidator.validate(rawSpec, defaults)
        val spec = validated.spec
        if (!validated.ok || spec == null) {
            return ThemePackDecodeResult.Invalid("主题包校验失败", validated.violations)
        }
        return ThemePackDecodeResult.Ok(ThemePack(spec, exportedAt.toLong()))
    }
}
