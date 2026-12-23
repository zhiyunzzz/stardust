package com.stardust.app.lan

import com.stardust.app.core.export.JsonParseException
import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.export.asBool
import com.stardust.app.core.export.asDouble
import com.stardust.app.core.export.asInt
import com.stardust.app.core.export.asObject
import com.stardust.app.core.export.asString
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.repository.StarDeleteMode

sealed interface DecodeResult<out T> {
    data class Ok<T>(val value: T) : DecodeResult<T>
    data class Error(val code: String, val message: String) : DecodeResult<Nothing>
}

data class LanPinLoginRequest(val pin: String)

data class LanCreateStarRequest(
    val id: String? = null,
    val content: String,
    val categoryId: String? = null,
    val parentId: String? = null,
    val constellationName: String? = null,
    val status: StarStatus = StarStatus.RAW,
    val posX: Double = 0.0,
    val posY: Double = 0.0,
    val isManualPos: Boolean = false,
    val externalRef: String? = null,
)

data class LanUpdateStarRequest(
    val expectedVersion: Int,
    val content: String? = null,
    val hasCategoryId: Boolean = false,
    val categoryId: String? = null,
    val status: StarStatus? = null,
    val hasConstellationName: Boolean = false,
    val constellationName: String? = null,
    val hasPosition: Boolean = false,
    val posX: Double? = null,
    val posY: Double? = null,
    val isManualPos: Boolean? = null,
)

data class LanMoveStarRequest(
    val expectedVersion: Int,
    val parentId: String?,
)

data class LanReigniteRequest(
    val expectedVersion: Int,
)

data class LanDeleteStarRequest(
    val expectedVersion: Int,
    val mode: StarDeleteMode,
)

/**
 * Dependency-free JSON codec for the LAN HTTP API. Reuses [StardustJson] so no
 * extra serialization library enters the APK or pure JVM test classpath.
 */
object LanJsonCodec {
    fun encodeStar(star: StarEntity): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "id" to JsonValue.Str(star.id),
            "content" to JsonValue.Str(star.content),
            "categoryId" to star.categoryId.toJsonOrNull(),
            "parentId" to star.parentId.toJsonOrNull(),
            "constellationName" to star.constellationName.toJsonOrNull(),
            "status" to JsonValue.Str(star.status.name),
            "posX" to JsonValue.Num(star.posX),
            "posY" to JsonValue.Num(star.posY),
            "isManualPos" to JsonValue.Bool(star.isManualPos),
            "version" to JsonValue.Num(star.version.toDouble()),
            "createdAt" to JsonValue.Num(star.createdAt.toDouble()),
            "updatedAt" to JsonValue.Num(star.updatedAt.toDouble()),
            "lastInteractedAt" to JsonValue.Num(star.lastInteractedAt.toDouble()),
            "landedAt" to star.landedAt?.let { JsonValue.Num(it.toDouble()) }.orJsonNull(),
            "attachmentMetaJson" to JsonValue.Str(star.attachmentMetaJson),
            "externalRef" to star.externalRef.toJsonOrNull(),
        ),
    )

    fun encodeCategory(category: CategoryEntity): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "id" to JsonValue.Str(category.id),
            "name" to JsonValue.Str(category.name),
            "colorHex" to JsonValue.Str(category.colorHex),
            "sortOrder" to JsonValue.Num(category.sortOrder.toDouble()),
            "createdAt" to JsonValue.Num(category.createdAt.toDouble()),
        ),
    )

    fun encodeSnapshot(
        stars: List<StarEntity>,
        categories: List<CategoryEntity>,
        serverTime: Long,
    ): String = StardustJson.stringify(
        JsonValue.Obj(
            linkedMapOf(
                "stars" to JsonValue.Arr(stars.map(::encodeStar)),
                "categories" to JsonValue.Arr(categories.map(::encodeCategory)),
                "serverTime" to JsonValue.Num(serverTime.toDouble()),
            ),
        ),
    )

    fun encodeError(code: String, message: String): String = StardustJson.stringify(
        JsonValue.Obj(
            linkedMapOf(
                "error" to JsonValue.Str(code),
                "message" to JsonValue.Str(message),
            ),
        ),
    )

    fun encodeConflict(conflict: LanMutationResult.Conflict): String = StardustJson.stringify(
        JsonValue.Obj(
            linkedMapOf(
                "error" to JsonValue.Str("VERSION_CONFLICT"),
                "message" to JsonValue.Str(
                    "版本冲突：期望版本 ${conflict.expectedVersion}，当前版本 ${conflict.actualVersion ?: "已删除"}",
                ),
                "starId" to JsonValue.Str(conflict.starId),
                "expectedVersion" to JsonValue.Num(conflict.expectedVersion.toDouble()),
                "actualVersion" to conflict.actualVersion?.let { JsonValue.Num(it.toDouble()) }.orJsonNull(),
                "serverSnapshot" to conflict.serverSnapshot?.let(::encodeStar).orJsonNull(),
            ),
        ),
    )

    fun decodePinLogin(body: String): DecodeResult<LanPinLoginRequest> {
        val obj = parseObject(body) ?: return DecodeResult.Error("INVALID_JSON", "请求体必须是合法 JSON 对象")
        val pin = obj["pin"]?.asString()?.trim()
            ?: return DecodeResult.Error("MISSING_PIN", "缺少 pin 字段")
        return DecodeResult.Ok(LanPinLoginRequest(pin))
    }

    fun decodeCreateStar(body: String): DecodeResult<LanCreateStarRequest> {
        val obj = parseObject(body) ?: return DecodeResult.Error("INVALID_JSON", "请求体必须是合法 JSON 对象")
        val content = obj["content"]?.asString()
            ?: return DecodeResult.Error("MISSING_CONTENT", "缺少 content 字段")
        val statusRaw = obj["status"]?.let { value ->
            if (value == JsonValue.Null) null else value.asString() ?: return DecodeResult.Error("INVALID_STATUS", "status 必须是字符串")
        }
        val status = if (statusRaw == null) {
            StarStatus.RAW
        } else {
            runCatching { StarStatus.valueOf(statusRaw.uppercase()) }.getOrNull()
                ?: return DecodeResult.Error("INVALID_STATUS", "未知星体状态：$statusRaw")
        }
        val posX = if (obj.containsKey("posX")) {
            obj["posX"]?.asDouble()?.takeIf { it.isFinite() }
                ?: return DecodeResult.Error("INVALID_POSITION", "坐标必须是有限数值")
        } else {
            0.0
        }
        val posY = if (obj.containsKey("posY")) {
            obj["posY"]?.asDouble()?.takeIf { it.isFinite() }
                ?: return DecodeResult.Error("INVALID_POSITION", "坐标必须是有限数值")
        } else {
            0.0
        }
        val id = optionalNullableString(obj, "id") ?: return DecodeResult.Error("INVALID_ID", "id 必须是字符串或 null")
        val categoryId = optionalNullableString(obj, "categoryId") ?: return DecodeResult.Error("INVALID_CATEGORY_ID", "categoryId 必须是字符串或 null")
        val parentId = optionalNullableString(obj, "parentId") ?: return DecodeResult.Error("INVALID_PARENT_ID", "parentId 必须是字符串或 null")
        val constellationName = optionalNullableString(obj, "constellationName") ?: return DecodeResult.Error("INVALID_CONSTELLATION", "constellationName 必须是字符串或 null")
        val externalRef = optionalNullableString(obj, "externalRef") ?: return DecodeResult.Error("INVALID_EXTERNAL_REF", "externalRef 必须是字符串或 null")
        val isManualPos = obj["isManualPos"]?.let {
            it.asBool() ?: return DecodeResult.Error("INVALID_FLAG", "isManualPos 必须是布尔值")
        } ?: false
        return DecodeResult.Ok(
            LanCreateStarRequest(
                id = id.value,
                content = content,
                categoryId = categoryId.value,
                parentId = parentId.value,
                constellationName = constellationName.value,
                status = status,
                posX = posX,
                posY = posY,
                isManualPos = isManualPos,
                externalRef = externalRef.value,
            ),
        )
    }

    fun decodeUpdateStar(body: String): DecodeResult<LanUpdateStarRequest> {
        val obj = parseObject(body) ?: return DecodeResult.Error("INVALID_JSON", "请求体必须是合法 JSON 对象")
        val expectedVersion = requireExpectedVersion(obj)
            ?: return DecodeResult.Error("MISSING_EXPECTED_VERSION", "所有写接口必须提供正整数 expectedVersion")

        val content = if (obj.containsKey("content")) {
            obj["content"]?.asString() ?: return DecodeResult.Error("INVALID_CONTENT", "content 必须是字符串")
        } else {
            null
        }
        val hasCategoryId = obj.containsKey("categoryId")
        val categoryId = if (hasCategoryId) {
            val parsed = optionalNullableString(obj, "categoryId")
                ?: return DecodeResult.Error("INVALID_CATEGORY_ID", "categoryId 必须是字符串或 null")
            parsed.value
        } else {
            null
        }
        val status = if (obj.containsKey("status")) {
            val raw = obj["status"]?.asString()
                ?: return DecodeResult.Error("INVALID_STATUS", "status 必须是字符串")
            runCatching { StarStatus.valueOf(raw.uppercase()) }.getOrNull()
                ?: return DecodeResult.Error("INVALID_STATUS", "未知星体状态：$raw")
        } else {
            null
        }
        val hasConstellationName = obj.containsKey("constellationName")
        val constellationName = if (hasConstellationName) {
            val parsed = optionalNullableString(obj, "constellationName")
                ?: return DecodeResult.Error("INVALID_CONSTELLATION", "constellationName 必须是字符串或 null")
            parsed.value
        } else {
            null
        }
        val hasPosition = obj.containsKey("posX") || obj.containsKey("posY") || obj.containsKey("isManualPos")
        val posX = if (obj.containsKey("posX")) {
            obj["posX"]?.asDouble()?.takeIf { it.isFinite() }
                ?: return DecodeResult.Error("INVALID_POSITION", "posX 必须是有限数值")
        } else {
            null
        }
        val posY = if (obj.containsKey("posY")) {
            obj["posY"]?.asDouble()?.takeIf { it.isFinite() }
                ?: return DecodeResult.Error("INVALID_POSITION", "posY 必须是有限数值")
        } else {
            null
        }
        val isManualPos = if (obj.containsKey("isManualPos")) {
            obj["isManualPos"]?.asBool()
                ?: return DecodeResult.Error("INVALID_FLAG", "isManualPos 必须是布尔值")
        } else {
            null
        }
        return DecodeResult.Ok(
            LanUpdateStarRequest(
                expectedVersion = expectedVersion,
                content = content,
                hasCategoryId = hasCategoryId,
                categoryId = categoryId,
                status = status,
                hasConstellationName = hasConstellationName,
                constellationName = constellationName,
                hasPosition = hasPosition,
                posX = posX,
                posY = posY,
                isManualPos = isManualPos,
            ),
        )
    }

    fun decodeMoveStar(body: String): DecodeResult<LanMoveStarRequest> {
        val obj = parseObject(body) ?: return DecodeResult.Error("INVALID_JSON", "请求体必须是合法 JSON 对象")
        val expectedVersion = requireExpectedVersion(obj)
            ?: return DecodeResult.Error("MISSING_EXPECTED_VERSION", "所有写接口必须提供正整数 expectedVersion")
        if (!obj.containsKey("parentId")) {
            return DecodeResult.Error("MISSING_PARENT_ID", "缺少 parentId 字段（移至根层级请显式传 null）")
        }
        val parentId = optionalNullableString(obj, "parentId")
            ?: return DecodeResult.Error("INVALID_PARENT_ID", "parentId 必须是字符串或 null")
        return DecodeResult.Ok(LanMoveStarRequest(expectedVersion = expectedVersion, parentId = parentId.value))
    }

    fun decodeReignite(body: String): DecodeResult<LanReigniteRequest> {
        val obj = parseObject(body) ?: return DecodeResult.Error("INVALID_JSON", "请求体必须是合法 JSON 对象")
        val expectedVersion = requireExpectedVersion(obj)
            ?: return DecodeResult.Error("MISSING_EXPECTED_VERSION", "所有写接口必须提供正整数 expectedVersion")
        return DecodeResult.Ok(LanReigniteRequest(expectedVersion = expectedVersion))
    }

    fun decodeDeleteStar(body: String): DecodeResult<LanDeleteStarRequest> {
        val obj = parseObject(body) ?: return DecodeResult.Error("INVALID_JSON", "请求体必须是合法 JSON 对象")
        val expectedVersion = requireExpectedVersion(obj)
            ?: return DecodeResult.Error("MISSING_EXPECTED_VERSION", "所有写接口必须提供正整数 expectedVersion")
        val modeRaw = if (obj.containsKey("mode")) {
            obj["mode"]?.asString()
                ?: return DecodeResult.Error("INVALID_DELETE_MODE", "mode 必须是字符串")
        } else {
            StarDeleteMode.REPARENT_CHILDREN.name
        }
        val mode = runCatching { StarDeleteMode.valueOf(modeRaw.uppercase()) }.getOrNull()
            ?: return DecodeResult.Error("INVALID_DELETE_MODE", "未知删除模式：$modeRaw")
        return DecodeResult.Ok(LanDeleteStarRequest(expectedVersion = expectedVersion, mode = mode))
    }

    private fun parseObject(body: String): Map<String, JsonValue>? = try {
        StardustJson.parse(body).asObject()?.fields
    } catch (_: JsonParseException) {
        null
    }

    private fun requireExpectedVersion(obj: Map<String, JsonValue>): Int? {
        val version = obj["expectedVersion"]?.asInt() ?: return null
        return version.takeIf { it >= 1 }
    }

    private data class NullableString(val value: String?)

    private fun optionalNullableString(obj: Map<String, JsonValue>, key: String): NullableString? {
        val raw = obj[key] ?: return NullableString(null)
        if (raw == JsonValue.Null) return NullableString(null)
        return raw.asString()?.let(::NullableString)
    }

    private fun String?.toJsonOrNull(): JsonValue = this?.let(JsonValue::Str) ?: JsonValue.Null
    private fun JsonValue?.orJsonNull(): JsonValue = this ?: JsonValue.Null
}
