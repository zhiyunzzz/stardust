package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonParseException
import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.export.asArray
import com.stardust.app.core.export.asBool
import com.stardust.app.core.export.asDouble
import com.stardust.app.core.export.asObject
import com.stardust.app.core.export.asString
import java.util.regex.Pattern

/** Structural error reported with a JSONPath-like location such as `$.palette.text.muted`. */
data class SchemaIssue(val path: String, val code: String, val message: String)

/**
 * Tiny dependency-free JSON Schema (draft 2020-12 subset) validator and default
 * instantiator. It intentionally implements only the keywords used by the
 * bundled ThemeSpec schema, and fails closed on any unsupported validation
 * keyword so a future schema edit cannot silently weaken the gate.
 */
class JsonSchemaLite(val schema: JsonValue.Obj) {
    fun validate(value: JsonValue): List<SchemaIssue> = buildList {
        validateAt(schema, value, "$", this)
    }

    /** Instantiate the canonical baseline from every `default` in schema order. */
    fun instantiateDefaults(): JsonValue = defaultsFor(schema)

    fun resolve(node: JsonValue.Obj): JsonValue.Obj {
        val ref = node.fields["\$ref"]?.asString() ?: return node
        require(ref.startsWith("#/")) { "Unsupported schema ref: $ref" }
        var current: JsonValue = schema
        for (raw in ref.removePrefix("#/").split('/')) {
            val key = raw.replace("~1", "/").replace("~0", "~")
            current = current.asObject()?.fields?.get(key)
                ?: error("Unresolved schema ref: $ref")
        }
        val target = current.asObject() ?: error("Schema ref is not an object: $ref")
        return if (node.fields.size == 1) target else {
            // Draft 2020-12 allows siblings next to $ref (title/default/etc).
            JsonValue.Obj(LinkedHashMap(target.fields).apply {
                for ((key, value) in node.fields) if (key != "\$ref") put(key, value)
            })
        }
    }

    private fun defaultsFor(raw: JsonValue.Obj): JsonValue {
        val node = resolve(raw)
        node.fields["default"]?.let { return it }
        node.fields["const"]?.let { return it }
        return when (node.fields["type"]?.asString()) {
            "object" -> {
                val props = node.fields["properties"]?.asObject()?.fields.orEmpty()
                val out = LinkedHashMap<String, JsonValue>()
                for ((key, child) in props) {
                    val childObj = child.asObject() ?: continue
                    out[key] = defaultsFor(childObj)
                }
                JsonValue.Obj(out)
            }
            else -> error("Schema node has no default: ${node.fields["title"]?.asString() ?: node}")
        }
    }

    private fun validateAt(raw: JsonValue.Obj, value: JsonValue, path: String, out: MutableList<SchemaIssue>) {
        val node = resolve(raw)
        for (key in node.fields.keys) {
            if (key !in SUPPORTED_KEYWORDS) {
                out += SchemaIssue(path, "SCHEMA_INVALID", "Schema 使用了未支持的约束：$key")
                return
            }
        }
        val expectedType = node.fields["type"]?.asString()
        if (expectedType != null && !matchesType(value, expectedType)) {
            out += SchemaIssue(path, "SCHEMA_INVALID", "应为 $expectedType")
            return
        }
        node.fields["const"]?.let { constant ->
            if (!jsonEquals(constant, value)) {
                val code = if (path == "$.schemaVersion") "SCHEMA_VERSION_UNSUPPORTED" else "LOCKED_VALUE"
                out += SchemaIssue(path, code, "值已锁定，必须为 ${describe(constant)}")
            }
        }
        node.fields["enum"]?.asArray()?.items?.let { allowed ->
            if (allowed.none { jsonEquals(it, value) }) {
                out += SchemaIssue(path, "SCHEMA_INVALID", "不在允许枚举内：${describe(value)}")
            }
        }
        when (value) {
            is JsonValue.Num -> validateNumber(node, value.value, path, out)
            is JsonValue.Str -> validateString(node, value.value, path, out)
            is JsonValue.Arr -> validateArray(node, value, path, out)
            is JsonValue.Obj -> validateObject(node, value, path, out)
            else -> Unit
        }
    }

    private fun validateNumber(node: JsonValue.Obj, value: Double, path: String, out: MutableList<SchemaIssue>) {
        if (node.fields["type"]?.asString() == "integer" && value != Math.rint(value)) {
            out += SchemaIssue(path, "SCHEMA_INVALID", "应为整数")
        }
        node.fields["minimum"]?.asDouble()?.let { min ->
            if (value < min) out += SchemaIssue(path, "SCHEMA_INVALID", "低于最小值 $min")
        }
        node.fields["maximum"]?.asDouble()?.let { max ->
            if (value > max) out += SchemaIssue(path, "SCHEMA_INVALID", "高于最大值 $max")
        }
    }

    private fun validateString(node: JsonValue.Obj, value: String, path: String, out: MutableList<SchemaIssue>) {
        node.fields["minLength"]?.asDouble()?.let { min ->
            if (value.length < min) out += SchemaIssue(path, "SCHEMA_INVALID", "长度不足 $min")
        }
        node.fields["maxLength"]?.asDouble()?.let { max ->
            if (value.length > max) out += SchemaIssue(path, "SCHEMA_INVALID", "长度超过 $max")
        }
        node.fields["pattern"]?.asString()?.let { pattern ->
            if (!Pattern.compile(pattern).matcher(value).find()) {
                out += SchemaIssue(path, "SCHEMA_INVALID", "格式不符合要求")
            }
        }
    }

    private fun validateArray(node: JsonValue.Obj, value: JsonValue.Arr, path: String, out: MutableList<SchemaIssue>) {
        node.fields["minItems"]?.asDouble()?.let { min ->
            if (value.items.size < min) out += SchemaIssue(path, "SCHEMA_INVALID", "至少需要 ${min.toInt()} 项")
        }
        node.fields["maxItems"]?.asDouble()?.let { max ->
            if (value.items.size > max) out += SchemaIssue(path, "SCHEMA_INVALID", "最多允许 ${max.toInt()} 项")
        }
        val itemSchema = node.fields["items"]?.asObject() ?: return
        value.items.forEachIndexed { index, item -> validateAt(itemSchema, item, "$path[$index]", out) }
    }

    private fun validateObject(node: JsonValue.Obj, value: JsonValue.Obj, path: String, out: MutableList<SchemaIssue>) {
        val required = node.fields["required"]?.asArray()?.items.orEmpty().mapNotNull { it.asString() }
        for (key in required) {
            if (!value.fields.containsKey(key)) {
                out += SchemaIssue("$path.$key", "SCHEMA_INVALID", "缺少必填字段")
            }
        }
        val props = node.fields["properties"]?.asObject()?.fields.orEmpty()
        val addl = node.fields["additionalProperties"]
        for ((key, child) in value.fields) {
            val propSchema = props[key]?.asObject()
            if (propSchema != null) {
                validateAt(propSchema, child, "$path.$key", out)
            } else if (addl is JsonValue.Bool && !addl.value) {
                out += SchemaIssue("$path.$key", "SCHEMA_INVALID", "未知字段")
            } else if (addl is JsonValue.Obj) {
                validateAt(addl, child, "$path.$key", out)
            }
        }
    }

    private fun matchesType(value: JsonValue, type: String): Boolean = when (type) {
        "object" -> value is JsonValue.Obj
        "array" -> value is JsonValue.Arr
        "string" -> value is JsonValue.Str
        "number" -> value is JsonValue.Num
        "integer" -> value is JsonValue.Num && value.value == Math.rint(value.value)
        "boolean" -> value is JsonValue.Bool
        "null" -> value === JsonValue.Null
        else -> false
    }

    private fun jsonEquals(a: JsonValue, b: JsonValue): Boolean = when {
        a is JsonValue.Num && b is JsonValue.Num -> a.value == b.value
        a is JsonValue.Obj && b is JsonValue.Obj ->
            a.fields.keys == b.fields.keys && a.fields.all { (k, v) -> jsonEquals(v, b.fields.getValue(k)) }
        a is JsonValue.Arr && b is JsonValue.Arr ->
            a.items.size == b.items.size && a.items.indices.all { jsonEquals(a.items[it], b.items[it]) }
        else -> a == b
    }

    private fun describe(value: JsonValue): String = when (value) {
        is JsonValue.Str -> "\"${value.value}\""
        is JsonValue.Num -> if (value.value == Math.rint(value.value)) value.value.toLong().toString() else value.value.toString()
        is JsonValue.Bool -> value.value.toString()
        else -> StardustJson.stringify(value)
    }

    companion object {
        private val SUPPORTED_KEYWORDS = setOf(
            "\$schema", "\$id", "\$defs", "\$ref", "title", "description", "type",
            "additionalProperties", "required", "properties", "items", "const", "enum",
            "minimum", "maximum", "minLength", "maxLength", "pattern", "minItems", "maxItems",
            "default", "x-step", "x-presets", "order",
        )

        fun parse(schemaText: String): JsonSchemaLite = try {
            val root = StardustJson.parse(schemaText).asObject()
                ?: error("ThemeSpec schema root must be an object")
            JsonSchemaLite(root)
        } catch (e: JsonParseException) {
            throw IllegalArgumentException("ThemeSpec schema is not valid JSON: ${e.message}", e)
        }
    }
}
