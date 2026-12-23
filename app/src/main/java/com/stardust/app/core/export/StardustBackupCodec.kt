package com.stardust.app.core.export

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus

object StardustBackupSchema {
    const val FORMAT = "stardust.backup"
    const val VERSION = 1
}

data class BackupPayload(
    val exportedAtMillis: Long,
    val stars: List<StarEntity>,
    val categories: List<CategoryEntity>,
    val focusSessions: List<FocusSessionEntity> = emptyList(),
)

sealed interface BackupDecodeResult {
    data class Success(val payload: BackupPayload) : BackupDecodeResult
    data class Failure(val errors: List<String>) : BackupDecodeResult
}

/**
 * Versioned JSON backup. The schema is explicit and validated before any row is
 * touched; unknown/unsupported versions are rejected rather than guessed.
 */
object StardustBackupCodec {
    fun encode(payload: BackupPayload): String =
        StardustJson.stringify(toJson(payload), pretty = true) + "\n"

    fun decode(json: String): BackupDecodeResult {
        val root = try {
            StardustJson.parse(json)
        } catch (e: JsonParseException) {
            return BackupDecodeResult.Failure(listOf("JSON 解析失败：${e.message}"))
        }
        return try {
            val payload = fromJson(root)
            val errors = validate(payload)
            if (errors.isEmpty()) BackupDecodeResult.Success(payload) else BackupDecodeResult.Failure(errors)
        } catch (e: BackupFormatException) {
            BackupDecodeResult.Failure(listOf(e.message ?: "备份格式无效"))
        }
    }

    private fun toJson(payload: BackupPayload): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "schema" to JsonValue.Str(StardustBackupSchema.FORMAT),
            "schemaVersion" to JsonValue.Num(StardustBackupSchema.VERSION.toDouble()),
            "exportedAt" to JsonValue.Num(payload.exportedAtMillis.toDouble()),
            "stars" to JsonValue.Arr(payload.stars.map(::starToJson)),
            "categories" to JsonValue.Arr(payload.categories.map(::categoryToJson)),
            "focusSessions" to JsonValue.Arr(payload.focusSessions.map(::focusSessionToJson)),
        ),
    )

    private fun starToJson(star: StarEntity): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "id" to JsonValue.Str(star.id),
            "content" to JsonValue.Str(star.content),
            "categoryId" to nullableString(star.categoryId),
            "parentId" to nullableString(star.parentId),
            "constellationName" to nullableString(star.constellationName),
            "status" to JsonValue.Str(star.status.name),
            "posX" to JsonValue.Num(star.posX),
            "posY" to JsonValue.Num(star.posY),
            "isManualPos" to JsonValue.Bool(star.isManualPos),
            "version" to JsonValue.Num(star.version.toDouble()),
            "createdAt" to JsonValue.Num(star.createdAt.toDouble()),
            "updatedAt" to JsonValue.Num(star.updatedAt.toDouble()),
            "lastInteractedAt" to JsonValue.Num(star.lastInteractedAt.toDouble()),
            "landedAt" to nullableLong(star.landedAt),
            "attachmentMetaJson" to JsonValue.Str(star.attachmentMetaJson),
            "externalRef" to nullableString(star.externalRef),
            "isDebugSeed" to JsonValue.Bool(star.isDebugSeed),
        ),
    )

    private fun categoryToJson(category: CategoryEntity): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "id" to JsonValue.Str(category.id),
            "name" to JsonValue.Str(category.name),
            "colorHex" to JsonValue.Str(category.colorHex),
            "sortOrder" to JsonValue.Num(category.sortOrder.toDouble()),
            "createdAt" to JsonValue.Num(category.createdAt.toDouble()),
        ),
    )

    private fun focusSessionToJson(session: FocusSessionEntity): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "id" to JsonValue.Str(session.id),
            "startedAt" to JsonValue.Num(session.startedAt.toDouble()),
            "endedAt" to nullableLong(session.endedAt),
            "plannedMinutes" to JsonValue.Num(session.plannedMinutes.toDouble()),
            "actualMinutes" to JsonValue.Num(session.actualMinutes.toDouble()),
            "completed" to JsonValue.Bool(session.completed),
            "focusCategoryId" to nullableString(session.focusCategoryId),
            "starsCreatedCount" to JsonValue.Num(session.starsCreatedCount.toDouble()),
            "airplaneModeAtStart" to JsonValue.Bool(session.airplaneModeAtStart),
        ),
    )

    private fun nullableString(value: String?): JsonValue = value?.let(JsonValue::Str) ?: JsonValue.Null
    private fun nullableLong(value: Long?): JsonValue = value?.let { JsonValue.Num(it.toDouble()) } ?: JsonValue.Null

    private fun fromJson(root: JsonValue): BackupPayload {
        val obj = root.asObject() ?: invalid("根节点必须是对象")
        val schema = obj.requiredString("schema")
        if (schema != StardustBackupSchema.FORMAT) invalid("不支持的备份格式：$schema")
        val version = obj.requiredInt("schemaVersion", "schemaVersion")
        if (version != StardustBackupSchema.VERSION) invalid("不支持的备份版本：$version")
        val exportedAt = obj.requiredLong("exportedAt")
        val stars = obj.requiredArray("stars").items.mapIndexed { index, item ->
            starFromJson(item, "stars[$index]")
        }
        val categories = obj.requiredArray("categories").items.mapIndexed { index, item ->
            categoryFromJson(item, "categories[$index]")
        }
        val sessions = obj.optionalArray("focusSessions")?.items?.mapIndexed { index, item ->
            focusSessionFromJson(item, "focusSessions[$index]")
        }.orEmpty()
        return BackupPayload(exportedAt, stars, categories, sessions)
    }

    private fun starFromJson(value: JsonValue, path: String): StarEntity {
        val o = value.asObject() ?: invalid("$path 必须是对象")
        val statusName = o.requiredString("status")
        val status = StarStatus.entries.firstOrNull { it.name == statusName }
            ?: invalid("$path.status 非法：$statusName")
        return StarEntity(
            id = o.requiredString("id", path),
            content = o.requiredString("content", path),
            categoryId = o.optionalNullableString("categoryId", path),
            parentId = o.optionalNullableString("parentId", path),
            constellationName = o.optionalNullableString("constellationName", path),
            status = status,
            posX = o.optionalDouble("posX", path) ?: 0.0,
            posY = o.optionalDouble("posY", path) ?: 0.0,
            isManualPos = o.optionalBool("isManualPos", path) ?: false,
            version = o.optionalInt("version", path) ?: 1,
            createdAt = o.requiredLong("createdAt", path),
            updatedAt = o.requiredLong("updatedAt", path),
            lastInteractedAt = o.requiredLong("lastInteractedAt", path),
            landedAt = o.optionalNullableLong("landedAt", path),
            attachmentMetaJson = o.optionalString("attachmentMetaJson", path)
                ?: StarEntity.DEFAULT_ATTACHMENT_META_JSON,
            externalRef = o.optionalNullableString("externalRef", path),
            isDebugSeed = o.optionalBool("isDebugSeed", path) ?: false,
        )
    }

    private fun categoryFromJson(value: JsonValue, path: String): CategoryEntity {
        val o = value.asObject() ?: invalid("$path 必须是对象")
        return CategoryEntity(
            id = o.requiredString("id", path),
            name = o.requiredString("name", path),
            colorHex = o.requiredString("colorHex", path),
            sortOrder = o.optionalInt("sortOrder", path) ?: 0,
            createdAt = o.requiredLong("createdAt", path),
        )
    }

    private fun focusSessionFromJson(value: JsonValue, path: String): FocusSessionEntity {
        val o = value.asObject() ?: invalid("$path 必须是对象")
        return FocusSessionEntity(
            id = o.requiredString("id", path),
            startedAt = o.requiredLong("startedAt", path),
            endedAt = o.optionalNullableLong("endedAt", path),
            plannedMinutes = o.requiredInt("plannedMinutes", path),
            actualMinutes = o.optionalInt("actualMinutes", path) ?: 0,
            completed = o.optionalBool("completed", path) ?: false,
            focusCategoryId = o.optionalNullableString("focusCategoryId", path),
            starsCreatedCount = o.optionalInt("starsCreatedCount", path) ?: 0,
            airplaneModeAtStart = o.optionalBool("airplaneModeAtStart", path) ?: false,
        )
    }

    private fun validate(payload: BackupPayload): List<String> {
        val errors = ArrayList<String>()
        val starIds = HashSet<String>()
        payload.stars.forEachIndexed { index, star ->
            if (star.id.isBlank()) errors += "stars[$index].id 不能为空"
            if (!starIds.add(star.id)) errors += "stars[$index].id 重复：${star.id}"
            if (!star.posX.isFinite() || !star.posY.isFinite()) errors += "stars[$index] 坐标不是有限数值"
            if (star.version < 1) errors += "stars[$index].version 必须 >= 1"
        }
        val categoryIds = HashSet<String>()
        payload.categories.forEachIndexed { index, category ->
            if (category.id.isBlank()) errors += "categories[$index].id 不能为空"
            if (!categoryIds.add(category.id)) errors += "categories[$index].id 重复：${category.id}"
            if (category.name.isBlank()) errors += "categories[$index].name 不能为空"
        }
        val sessionIds = HashSet<String>()
        payload.focusSessions.forEachIndexed { index, session ->
            if (session.id.isBlank()) errors += "focusSessions[$index].id 不能为空"
            if (!sessionIds.add(session.id)) errors += "focusSessions[$index].id 重复：${session.id}"
            if (session.plannedMinutes < 0) errors += "focusSessions[$index].plannedMinutes 不能为负"
        }
        return errors
    }

    private class BackupFormatException(message: String) : Exception(message)

    private fun invalid(message: String): Nothing = throw BackupFormatException(message)

    private fun JsonValue.Obj.requiredString(key: String, path: String = "根节点"): String =
        (fields[key] as? JsonValue.Str)?.value ?: invalid("$path.$key 缺失或不是字符串")

    private fun JsonValue.Obj.optionalString(key: String, path: String): String? {
        val value = fields[key] ?: return null
        if (value is JsonValue.Null) return null
        return (value as? JsonValue.Str)?.value ?: invalid("$path.$key 必须是字符串或 null")
    }

    private fun JsonValue.Obj.optionalNullableString(key: String, path: String): String? {
        if (!fields.containsKey(key)) return null
        val value = fields[key]
        return when (value) {
            null, JsonValue.Null -> null
            is JsonValue.Str -> value.value
            else -> invalid("$path.$key 必须是字符串或 null")
        }
    }

    private fun JsonValue.Obj.requiredLong(key: String, path: String = "根节点"): Long =
        (fields[key] as? JsonValue.Num)?.let { number ->
            if (number.value.isFinite() && number.value == Math.rint(number.value)) number.value.toLong() else null
        } ?: invalid("$path.$key 缺失或不是整数")

    private fun JsonValue.Obj.requiredInt(key: String, path: String): Int {
        val value = requiredLong(key, path)
        return if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else invalid("$path.$key 超出整数范围")
    }

    private fun JsonValue.Obj.optionalInt(key: String, path: String): Int? {
        if (!fields.containsKey(key)) return null
        if (fields[key] is JsonValue.Null) return null
        return requiredInt(key, path)
    }

    private fun JsonValue.Obj.optionalLong(key: String, path: String): Long? {
        if (!fields.containsKey(key)) return null
        if (fields[key] is JsonValue.Null) return null
        return requiredLong(key, path)
    }

    private fun JsonValue.Obj.optionalNullableLong(key: String, path: String): Long? {
        if (!fields.containsKey(key)) return null
        val value = fields[key]
        return when (value) {
            null, JsonValue.Null -> null
            is JsonValue.Num -> if (value.value.isFinite() && value.value == Math.rint(value.value)) {
                value.value.toLong()
            } else {
                invalid("$path.$key 必须是整数或 null")
            }
            else -> invalid("$path.$key 必须是整数或 null")
        }
    }

    private fun JsonValue.Obj.optionalDouble(key: String, path: String): Double? {
        if (!fields.containsKey(key)) return null
        if (fields[key] is JsonValue.Null) return null
        return (fields[key] as? JsonValue.Num)?.value ?: invalid("$path.$key 必须是数字")
    }

    private fun JsonValue.Obj.optionalBool(key: String, path: String): Boolean? {
        if (!fields.containsKey(key)) return null
        if (fields[key] is JsonValue.Null) return null
        return (fields[key] as? JsonValue.Bool)?.value ?: invalid("$path.$key 必须是布尔值")
    }

    private fun JsonValue.Obj.requiredArray(key: String): JsonValue.Arr =
        fields[key] as? JsonValue.Arr ?: invalid("根节点.$key 缺失或不是数组")

    private fun JsonValue.Obj.optionalArray(key: String): JsonValue.Arr? {
        if (!fields.containsKey(key)) return null
        return fields[key] as? JsonValue.Arr ?: invalid("根节点.$key 必须是数组")
    }
}
