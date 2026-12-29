package com.stardust.app.core.update

import java.util.Locale

/** User-presentable failure for the manual update flow (always a complete Chinese sentence). */
class UpdateException(message: String) : Exception(message)

/** The GitHub release payload is missing or contains a malformed field. */
class ReleaseFormatException(message: String) : Exception(message)

data class UpdateAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long?,
    val digest: String?,
)

data class UpdateRelease(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val assets: List<UpdateAsset>,
)

data class SemanticVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        val majorDiff = major.compareTo(other.major)
        if (majorDiff != 0) return majorDiff
        val minorDiff = minor.compareTo(other.minor)
        if (minorDiff != 0) return minorDiff
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"
}

enum class VersionVerdict { UPDATE_AVAILABLE, UP_TO_DATE, UNRECOGNIZED }

/**
 * GitHub's "latest release" payload has no versionCode. The release tag is the
 * only remote version source, so only strict three-part numeric tags are
 * compared against the local VERSION_NAME.
 */
object ReleaseVersion {
    private val TAG = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")

    fun parseTag(tag: String): SemanticVersion? {
        val match = TAG.matchEntire(tag.trim()) ?: return null
        return SemanticVersion(
            major = match.groupValues[1].toIntOrNull() ?: return null,
            minor = match.groupValues[2].toIntOrNull() ?: return null,
            patch = match.groupValues[3].toIntOrNull() ?: return null,
        )
    }

    fun verdict(currentVersionName: String, remoteTag: String): VersionVerdict {
        val current = parseTag(currentVersionName) ?: return VersionVerdict.UNRECOGNIZED
        val remote = parseTag(remoteTag) ?: return VersionVerdict.UNRECOGNIZED
        return if (remote > current) VersionVerdict.UPDATE_AVAILABLE else VersionVerdict.UP_TO_DATE
    }
}

/**
 * Strict, dependency-free JSON reader for the public GitHub release endpoint.
 * Keeping it in pure Kotlin lets the whole parser run as a plain JVM unit test
 * without android.jar's stubbed org.json.
 */
private object ReleaseJson {
    private const val MAX_DEPTH = 32

    fun parse(text: String): Any? = Reader(text).readDocument()

    private class Reader(private val source: String) {
        private var index = 0
        private var depth = 0

        fun readDocument(): Any? {
            val value = readValue()
            skipWhitespace()
            if (index != source.length) fail()
            return value
        }

        private fun readValue(): Any? {
            skipWhitespace()
            if (index >= source.length) fail()
            return when (val c = source[index]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> { expectLiteral("true"); true }
                'f' -> { expectLiteral("false"); false }
                'n' -> { expectLiteral("null"); null }
                '-', in '0'..'9' -> readNumber()
                else -> fail("Unexpected character '$c'")
            }
        }

        private fun readObject(): Map<String, Any?> {
            enter()
            index += 1
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                index += 1
                depth -= 1
                return result
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') fail("Object key must be a string")
                val key = readString()
                skipWhitespace()
                if (peek() != ':') fail("Missing ':' after object key")
                index += 1
                result[key] = readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> index += 1
                    '}' -> {
                        index += 1
                        depth -= 1
                        return result
                    }
                    else -> fail("Expected ',' or '}' in object")
                }
            }
        }

        private fun readArray(): List<Any?> {
            enter()
            index += 1
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                index += 1
                depth -= 1
                return result
            }
            while (true) {
                result.add(readValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> index += 1
                    ']' -> {
                        index += 1
                        depth -= 1
                        return result
                    }
                    else -> fail("Expected ',' or ']' in array")
                }
            }
        }

        private fun readString(): String {
            if (peek() != '"') fail("Expected a string")
            index += 1
            val builder = StringBuilder()
            while (index < source.length) {
                val c = source[index++]
                when {
                    c == '"' -> return builder.toString()
                    c == '\\' -> {
                        if (index >= source.length) fail("Unterminated escape")
                        when (val escape = source[index++]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (index + 4 > source.length) fail("Short unicode escape")
                                val hex = source.substring(index, index + 4)
                                if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                                    fail("Invalid unicode escape")
                                }
                                builder.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> fail("Invalid escape \\$escape")
                        }
                    }
                    c.code < 0x20 -> fail("Control character in string")
                    else -> builder.append(c)
                }
            }
            fail("Unterminated string")
        }

        private fun readNumber(): Any {
            val start = index
            if (peek() == '-') index += 1
            if (index >= source.length) fail("Incomplete number")
            if (source[index] == '0') {
                index += 1
                if (index < source.length && source[index] in '0'..'9') fail("Leading zero in number")
            } else {
                if (source[index] !in '1'..'9') fail("Invalid number")
                while (index < source.length && source[index] in '0'..'9') index += 1
            }
            var integral = true
            if (index < source.length && source[index] == '.') {
                integral = false
                index += 1
                val fractionStart = index
                while (index < source.length && source[index] in '0'..'9') index += 1
                if (index == fractionStart) fail("Missing fraction digits")
            }
            if (index < source.length && (source[index] == 'e' || source[index] == 'E')) {
                integral = false
                index += 1
                if (index < source.length && (source[index] == '+' || source[index] == '-')) index += 1
                val exponentStart = index
                while (index < source.length && source[index] in '0'..'9') index += 1
                if (index == exponentStart) fail("Missing exponent digits")
            }
            val token = source.substring(start, index)
            if (integral) return token.toLongOrNull() ?: fail("Integer out of range")
            return token.toDoubleOrNull() ?: fail("Invalid number")
        }

        private fun expectLiteral(literal: String) {
            if (!source.startsWith(literal, index)) fail("Invalid literal")
            index += literal.length
        }

        private fun enter() {
            depth += 1
            if (depth > MAX_DEPTH) fail("JSON nesting is too deep")
        }

        private fun skipWhitespace() {
            while (index < source.length && source[index] in " \t\r\n") index += 1
        }

        private fun peek(): Char? = if (index < source.length) source[index] else null

        private fun fail(detail: String = "Unexpected end of JSON"): Nothing {
            throw ReleaseFormatException("发布数据不是有效的 JSON（$detail）")
        }
    }
}

object ReleaseParser {
    fun parse(json: String): UpdateRelease {
        val root = ReleaseJson.parse(json) as? Map<*, *>
            ?: throw ReleaseFormatException("发布数据格式异常：根节点不是对象")
        val tag = root.stringOrNull("tag_name")?.takeIf { it.isNotBlank() }
            ?: throw ReleaseFormatException("发布数据缺少 tag_name，无法判断版本")
        val title = root.stringOrNull("name")?.takeIf { it.isNotBlank() } ?: tag
        val notes = root.stringOrNull("body") ?: ""
        val htmlUrl = root.stringOrNull("html_url")?.takeIf { it.isNotBlank() }
            ?: throw ReleaseFormatException("发布数据缺少 html_url")
        val rawAssets = root["assets"] as? List<*>
            ?: throw ReleaseFormatException("发布数据缺少 assets 列表")
        val assets = rawAssets.mapIndexed { index, raw ->
            val item = raw as? Map<*, *>
                ?: throw ReleaseFormatException("发布资产 #${index + 1} 格式异常")
            val name = item.stringOrNull("name")?.takeIf { it.isNotBlank() }
                ?: throw ReleaseFormatException("发布资产 #${index + 1} 缺少名称")
            val url = item.stringOrNull("browser_download_url")?.takeIf { it.isNotBlank() }
                ?: throw ReleaseFormatException("发布资产「$name」缺少下载地址")
            val size = when (val rawSize = item["size"]) {
                null -> null
                is Long -> {
                    if (rawSize < 0) throw ReleaseFormatException("发布资产「$name」的大小异常")
                    rawSize
                }
                is Double -> {
                    if (rawSize < 0 || rawSize % 1.0 != 0.0 || rawSize > Long.MAX_VALUE.toDouble()) {
                        throw ReleaseFormatException("发布资产「$name」的大小异常")
                    }
                    rawSize.toLong()
                }
                else -> throw ReleaseFormatException("发布资产「$name」的大小格式异常")
            }
            val digest = when (val rawDigest = item["digest"]) {
                null -> null
                is String -> rawDigest.ifBlank { null }
                else -> throw ReleaseFormatException("发布资产「$name」的 digest 格式异常")
            }
            UpdateAsset(name = name, downloadUrl = url, sizeBytes = size, digest = digest)
        }
        return UpdateRelease(
            tagName = tag.trim(),
            title = title,
            notes = notes,
            htmlUrl = htmlUrl,
            assets = assets,
        )
    }

    private fun Map<*, *>.stringOrNull(key: String): String? = when (val value = this[key]) {
        null -> null
        is String -> value
        else -> throw ReleaseFormatException("发布数据字段 $key 不是字符串")
    }
}

sealed interface ApkAssetSelection {
    data class Selected(val asset: UpdateAsset) : ApkAssetSelection
    data object NoApk : ApkAssetSelection
    data class Ambiguous(val names: List<String>) : ApkAssetSelection
}

object ReleasePlanner {
    const val PREFERRED_APK_NAME = "app-release-signed.apk"
    private val HEX_64 = Regex("^[0-9a-fA-F]{64}$")
    private const val HEX_GROUP = "([0-9a-fA-F]{64})(?![0-9a-fA-F])"
    private val LABELLED_SHA = Regex("(?i)(?<![0-9a-f])sha-?256\\s*[:=：]?\\s*$HEX_GROUP")

    fun selectApkAsset(assets: List<UpdateAsset>): ApkAssetSelection {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return ApkAssetSelection.NoApk
        if (apks.size == 1) return ApkAssetSelection.Selected(apks.single())
        val preferred = apks.filter { it.name == PREFERRED_APK_NAME }
        if (preferred.size == 1) return ApkAssetSelection.Selected(preferred.single())
        return ApkAssetSelection.Ambiguous(apks.map { it.name })
    }

    /**
     * Returns the single expected SHA-256 (lower-case hex) for [asset], or null
     * when neither the asset digest nor the release notes supply one.
     * A malformed digest or conflicting notes values fail closed.
     */
    fun expectedSha256(release: UpdateRelease, asset: UpdateAsset): String? {
        val rawDigest = asset.digest?.trim().orEmpty()
        if (rawDigest.isNotEmpty()) {
            if (!rawDigest.startsWith("sha256:", ignoreCase = true)) {
                throw ReleaseFormatException("发布资产的 digest 不是 SHA-256，无法核验安装包")
            }
            val hex = rawDigest.substringAfter(':').trim()
            if (!HEX_64.matches(hex)) {
                throw ReleaseFormatException("发布资产的 SHA-256 digest 格式异常，无法核验安装包")
            }
            return hex.lowercase(Locale.ROOT)
        }

        val values = linkedSetOf<String>()
        LABELLED_SHA.findAll(release.notes).forEach { match ->
            values += match.groupValues[1].lowercase(Locale.ROOT)
        }
        // Also accept "<asset-name> … <64 hex>" within a short distance without a label.
        val adjacent = Regex(
            "(?i)(?<![A-Za-z0-9._-])" + Regex.escape(asset.name) + ".{0,160}?" +
                "(?<![0-9a-fA-F])$HEX_GROUP",
            RegexOption.DOT_MATCHES_ALL,
        )
        adjacent.findAll(release.notes).forEach { match ->
            values += match.groupValues[1].lowercase(Locale.ROOT)
        }
        if (values.size > 1) {
            throw ReleaseFormatException("发布说明中的 SHA-256 相互冲突，无法确定校验值")
        }
        return values.singleOrNull()
    }
}
