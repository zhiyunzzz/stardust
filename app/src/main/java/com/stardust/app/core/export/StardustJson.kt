package com.stardust.app.core.export

/**
 * Dependency-free JSON AST, parser and writer. The export/import slice runs in
 * pure JVM tests and on API 26 devices, so it deliberately avoids adding a
 * serialization library for this small, versioned backup format.
 */
sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val value: Double) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

class JsonParseException(message: String) : Exception(message)

object StardustJson {
    fun parse(text: String): JsonValue = Parser(text).parseDocument()

    fun stringify(value: JsonValue, pretty: Boolean = false): String = buildString {
        Writer(this, pretty).write(value, 0)
    }

    private class Parser(private val source: String) {
        private var index = 0
        private var depth = 0

        fun parseDocument(): JsonValue {
            skipWhitespace()
            val value = readValue()
            skipWhitespace()
            if (index != source.length) fail("JSON 末尾有多余内容")
            return value
        }

        private fun readValue(): JsonValue {
            skipWhitespace()
            if (index >= source.length) fail("JSON 意外结束")
            return when (val ch = source[index]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> JsonValue.Str(readString())
                't' -> { expectLiteral("true"); JsonValue.Bool(true) }
                'f' -> { expectLiteral("false"); JsonValue.Bool(false) }
                'n' -> { expectLiteral("null"); JsonValue.Null }
                else -> if (ch == '-' || ch in '0'..'9') readNumber() else fail("非法字符 '$ch'")
            }
        }

        private fun readObject(): JsonValue {
            enter()
            index++
            skipWhitespace()
            val fields = LinkedHashMap<String, JsonValue>()
            if (peek() == '}') {
                index++
                leave()
                return JsonValue.Obj(fields)
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') fail("对象键必须是字符串")
                val key = readString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                val value = readValue()
                if (fields.containsKey(key)) fail("对象键重复：$key")
                fields[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> index++
                    '}' -> { index++; leave(); return JsonValue.Obj(fields) }
                    else -> fail("对象缺少逗号或右花括号")
                }
            }
        }

        private fun readArray(): JsonValue {
            enter()
            index++
            skipWhitespace()
            val items = ArrayList<JsonValue>()
            if (peek() == ']') {
                index++
                leave()
                return JsonValue.Arr(items)
            }
            while (true) {
                skipWhitespace()
                items += readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> index++
                    ']' -> { index++; leave(); return JsonValue.Arr(items) }
                    else -> fail("数组缺少逗号或右方括号")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (index < source.length) {
                val ch = source[index++]
                when {
                    ch == '"' -> return out.toString()
                    ch == '\\' -> {
                        if (index >= source.length) fail("转义序列不完整")
                        when (val escaped = source[index++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (index + 4 > source.length) fail("\\u 转义不完整")
                                val hex = source.substring(index, index + 4)
                                val code = hex.toIntOrNull(16) ?: fail("非法 \\u 转义：$hex")
                                out.append(code.toChar())
                                index += 4
                            }
                            else -> fail("未知转义：\\$escaped")
                        }
                    }
                    ch.code < 0x20 -> fail("字符串中有未转义控制字符")
                    else -> out.append(ch)
                }
            }
            fail("字符串没有闭合")
        }

        private fun readNumber(): JsonValue.Num {
            val start = index
            if (peek() == '-') index++
            if (peek() == '0') {
                index++
            } else {
                if (peek() !in '1'..'9') fail("非法数字")
                while (peek() in '0'..'9') index++
            }
            if (peek() == '.') {
                index++
                if (peek() !in '0'..'9') fail("小数点后需要数字")
                while (peek() in '0'..'9') index++
            }
            if (peek() == 'e' || peek() == 'E') {
                index++
                if (peek() == '+' || peek() == '-') index++
                if (peek() !in '0'..'9') fail("指数需要数字")
                while (peek() in '0'..'9') index++
            }
            val raw = source.substring(start, index)
            val number = raw.toDoubleOrNull() ?: fail("非法数字：$raw")
            if (!number.isFinite()) fail("数字超出范围")
            return JsonValue.Num(number)
        }

        private fun expectLiteral(literal: String) {
            if (!source.startsWith(literal, index)) fail("非法字面量")
            index += literal.length
        }

        private fun expect(ch: Char) {
            if (index >= source.length || source[index] != ch) fail("期望 '$ch'")
            index++
        }

        private fun peek(): Char = if (index < source.length) source[index] else '\u0000'

        private fun skipWhitespace() {
            while (index < source.length && source[index].let { it == ' ' || it == '\n' || it == '\r' || it == '\t' }) {
                index++
            }
        }

        private fun enter() {
            depth++
            if (depth > MAX_DEPTH) fail("JSON 嵌套过深")
        }

        private fun leave() {
            depth--
        }

        private fun fail(message: String): Nothing = throw JsonParseException("$message（位置 $index）")

        private companion object {
            const val MAX_DEPTH = 64
        }
    }

    private class Writer(private val out: StringBuilder, private val pretty: Boolean) {
        fun write(value: JsonValue, level: Int) {
            when (value) {
                is JsonValue.Obj -> writeObject(value.fields, level)
                is JsonValue.Arr -> writeArray(value.items, level)
                is JsonValue.Str -> writeString(value.value)
                is JsonValue.Num -> writeNumber(value.value)
                is JsonValue.Bool -> out.append(if (value.value) "true" else "false")
                JsonValue.Null -> out.append("null")
            }
        }

        private fun writeObject(fields: Map<String, JsonValue>, level: Int) {
            if (fields.isEmpty()) {
                out.append("{}")
                return
            }
            out.append('{')
            var first = true
            for ((key, value) in fields) {
                if (!first) out.append(',')
                first = false
                newline(level + 1)
                writeString(key)
                out.append(if (pretty) ": " else ":")
                write(value, level + 1)
            }
            newline(level)
            out.append('}')
        }

        private fun writeArray(items: List<JsonValue>, level: Int) {
            if (items.isEmpty()) {
                out.append("[]")
                return
            }
            out.append('[')
            var first = true
            for (item in items) {
                if (!first) out.append(',')
                first = false
                newline(level + 1)
                write(item, level + 1)
            }
            newline(level)
            out.append(']')
        }

        private fun newline(level: Int) {
            if (!pretty) return
            out.append('\n')
            repeat(level) { out.append("  ") }
        }

        private fun writeString(value: String) {
            out.append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\b' -> out.append("\\b")
                    '\u000C' -> out.append("\\f")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    else -> if (ch.code < 0x20) {
                        out.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(ch)
                    }
                }
            }
            out.append('"')
        }

        private fun writeNumber(value: Double) {
            require(value.isFinite()) { "JSON cannot encode non-finite numbers" }
            if (value == 0.0 && 1.0 / value < 0) {
                out.append("-0")
            } else if (value == Math.rint(value) && kotlin.math.abs(value) < 9.0E15) {
                out.append(value.toLong())
            } else {
                out.append(value.toString())
            }
        }
    }
}

internal fun JsonValue.asObject(): JsonValue.Obj? = this as? JsonValue.Obj
internal fun JsonValue.asArray(): JsonValue.Arr? = this as? JsonValue.Arr
internal fun JsonValue.asString(): String? = (this as? JsonValue.Str)?.value
internal fun JsonValue.asLong(): Long? = (this as? JsonValue.Num)?.value?.let {
    if (it.isFinite() && it == Math.rint(it)) it.toLong() else null
}
internal fun JsonValue.asInt(): Int? = asLong()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
internal fun JsonValue.asDouble(): Double? = (this as? JsonValue.Num)?.value
internal fun JsonValue.asBool(): Boolean? = (this as? JsonValue.Bool)?.value
