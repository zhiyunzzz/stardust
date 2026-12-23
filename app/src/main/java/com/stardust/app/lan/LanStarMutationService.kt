package com.stardust.app.lan

import androidx.room.withTransaction
import com.stardust.app.data.CycleDetectedException
import com.stardust.app.data.StarNotFoundException
import com.stardust.app.data.VersionConflictException
import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.repository.StarDeleteMode
import java.util.UUID

sealed interface LanMutationResult<out T> {
    data class Success<T>(val value: T) : LanMutationResult<T>
    data class Conflict(
        val starId: String,
        val expectedVersion: Int,
        val actualVersion: Int?,
        val serverSnapshot: StarEntity?,
    ) : LanMutationResult<Nothing>
    data class NotFound(val message: String) : LanMutationResult<Nothing>
    data class BadRequest(val code: String, val message: String) : LanMutationResult<Nothing>
}

data class LanDeleteOutcome(
    val starId: String,
    val mode: StarDeleteMode,
    val deletedCount: Int,
)

/**
 * Storage seam for [LanStarMutationService]. Production uses [RoomLanStarStore]
 * backed by Room transactions; pure JVM unit tests inject an in-memory fake.
 */
interface LanStarStore {
    suspend fun getAllStars(): List<StarEntity>
    suspend fun getStarById(id: String): StarEntity?
    suspend fun getAllCategories(): List<CategoryEntity>
    suspend fun createStar(req: LanCreateStarRequest, id: String, now: Long): LanMutationResult<StarEntity>
    suspend fun updateStar(id: String, req: LanUpdateStarRequest, now: Long): LanMutationResult<StarEntity>
    suspend fun moveStar(id: String, req: LanMoveStarRequest, now: Long): LanMutationResult<StarEntity>
    suspend fun reigniteStar(id: String, req: LanReigniteRequest, now: Long): LanMutationResult<StarEntity>
    suspend fun deleteStar(id: String, req: LanDeleteStarRequest, now: Long): LanMutationResult<LanDeleteOutcome>
}

/**
 * Enforces LAN write invariants across every mutation endpoint:
 * - non-blank content and valid version preconditions (`expectedVersion >= 1`);
 * - optimistic concurrency check returning [LanMutationResult.Conflict] with the
 *   latest server snapshot on version mismatch;
 * - reuse of existing timestamp/`version++`, iterative cycle detection, and
 *   `ON DELETE RESTRICT` deletion semantics.
 */
class LanStarMutationService(
    private val store: LanStarStore,
    private val nowMillis: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend fun listStars(): List<StarEntity> = store.getAllStars()

    suspend fun getStar(id: String): StarEntity? = store.getStarById(id)

    suspend fun listCategories(): List<CategoryEntity> = store.getAllCategories()

    suspend fun createStar(req: LanCreateStarRequest): LanMutationResult<StarEntity> {
        val trimmedContent = req.content.trim()
        if (trimmedContent.isEmpty()) {
            return LanMutationResult.BadRequest("EMPTY_CONTENT", "星体内容不能为空")
        }
        val id = req.id?.trim()?.takeIf { it.isNotEmpty() } ?: newId()
        return store.createStar(req.copy(content = trimmedContent), id, nowMillis())
    }

    suspend fun updateStar(id: String, req: LanUpdateStarRequest): LanMutationResult<StarEntity> {
        if (req.expectedVersion < 1) {
            return LanMutationResult.BadRequest("INVALID_EXPECTED_VERSION", "expectedVersion 必须为正整数")
        }
        val normalizedContent = req.content?.trim()
        if (req.content != null && normalizedContent.isNullOrEmpty()) {
            return LanMutationResult.BadRequest("EMPTY_CONTENT", "星体内容不能为空")
        }
        val hasAnyChange = req.content != null ||
            req.hasCategoryId ||
            req.status != null ||
            req.hasConstellationName ||
            req.hasPosition
        if (!hasAnyChange) {
            return LanMutationResult.BadRequest("EMPTY_PATCH", "未提供任何可更新字段")
        }
        return store.updateStar(id, req.copy(content = normalizedContent), nowMillis())
    }

    suspend fun moveStar(id: String, req: LanMoveStarRequest): LanMutationResult<StarEntity> {
        if (req.expectedVersion < 1) {
            return LanMutationResult.BadRequest("INVALID_EXPECTED_VERSION", "expectedVersion 必须为正整数")
        }
        return store.moveStar(id, req, nowMillis())
    }

    suspend fun reigniteStar(id: String, req: LanReigniteRequest): LanMutationResult<StarEntity> {
        if (req.expectedVersion < 1) {
            return LanMutationResult.BadRequest("INVALID_EXPECTED_VERSION", "expectedVersion 必须为正整数")
        }
        return store.reigniteStar(id, req, nowMillis())
    }

    suspend fun deleteStar(id: String, req: LanDeleteStarRequest): LanMutationResult<LanDeleteOutcome> {
        if (req.expectedVersion < 1) {
            return LanMutationResult.BadRequest("INVALID_EXPECTED_VERSION", "expectedVersion 必须为正整数")
        }
        return store.deleteStar(id, req, nowMillis())
    }
}

/**
 * Room-backed [LanStarStore]. All optimistic-lock checks happen inside a
 * single Room transaction and delegate directly to existing [StarDao]
 * mutations so `version++`, iterative cycle checks, and `ON DELETE RESTRICT`
 * stay in one source of truth.
 */
class RoomLanStarStore(private val db: StardustDatabase) : LanStarStore {
    private val starDao = db.starDao()
    private val categoryDao = db.categoryDao()

    override suspend fun getAllStars(): List<StarEntity> = starDao.getAll()

    override suspend fun getStarById(id: String): StarEntity? = starDao.getById(id)

    override suspend fun getAllCategories(): List<CategoryEntity> = categoryDao.getAll()

    override suspend fun createStar(
        req: LanCreateStarRequest,
        id: String,
        now: Long,
    ): LanMutationResult<StarEntity> = db.withTransaction {
        if (starDao.getById(id) != null) {
            return@withTransaction LanMutationResult.BadRequest("DUPLICATE_ID", "星体 ID 已存在：$id")
        }
        if (req.parentId != null && starDao.getById(req.parentId) == null) {
            return@withTransaction LanMutationResult.NotFound("父星体不存在：${req.parentId}")
        }
        if (req.categoryId != null && categoryDao.getById(req.categoryId) == null) {
            return@withTransaction LanMutationResult.NotFound("分类不存在：${req.categoryId}")
        }
        val star = StarEntity(
            id = id,
            content = req.content,
            categoryId = req.categoryId,
            parentId = req.parentId,
            constellationName = req.constellationName?.trim()?.takeIf { it.isNotEmpty() },
            status = req.status,
            posX = req.posX,
            posY = req.posY,
            isManualPos = req.isManualPos,
            version = 1,
            createdAt = now,
            updatedAt = now,
            lastInteractedAt = now,
            landedAt = if (req.status == com.stardust.app.data.local.entity.StarStatus.LANDED) now else null,
            externalRef = req.externalRef?.trim()?.takeIf { it.isNotEmpty() },
        )
        starDao.insert(star)
        LanMutationResult.Success(star)
    }

    override suspend fun updateStar(
        id: String,
        req: LanUpdateStarRequest,
        now: Long,
    ): LanMutationResult<StarEntity> = db.withTransaction {
        val current = starDao.getById(id)
            ?: return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
        if (current.version != req.expectedVersion) {
            return@withTransaction LanMutationResult.Conflict(
                starId = id,
                expectedVersion = req.expectedVersion,
                actualVersion = current.version,
                serverSnapshot = current,
            )
        }
        if (req.hasCategoryId && req.categoryId != null && categoryDao.getById(req.categoryId) == null) {
            return@withTransaction LanMutationResult.NotFound("分类不存在：${req.categoryId}")
        }
        if (req.content != null) {
            starDao.updateContent(id, req.content, now)
        }
        if (req.hasCategoryId) {
            starDao.updateCategory(id, req.categoryId, now)
        }
        if (req.status != null) {
            starDao.updateStatus(id, req.status, now)
        }
        if (req.hasConstellationName) {
            val normalizedName = req.constellationName?.trim()?.takeIf { it.isNotEmpty() }
            starDao.updateConstellationName(id, normalizedName, now)
        }
        if (req.hasPosition) {
            val latest = starDao.getById(id) ?: current
            starDao.updatePosition(
                id = id,
                posX = req.posX ?: latest.posX,
                posY = req.posY ?: latest.posY,
                isManualPos = req.isManualPos ?: latest.isManualPos,
                now = now,
            )
        }
        val updated = starDao.getById(id)
            ?: return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
        LanMutationResult.Success(updated)
    }

    override suspend fun moveStar(
        id: String,
        req: LanMoveStarRequest,
        now: Long,
    ): LanMutationResult<StarEntity> = try {
        db.withTransaction {
            val moved = starDao.moveStar(
                id = id,
                newParentId = req.parentId,
                expectedVersion = req.expectedVersion,
                now = now,
            )
            if (!moved) {
                return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
            }
            val updated = starDao.getById(id)
                ?: return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
            LanMutationResult.Success(updated)
        }
    } catch (e: VersionConflictException) {
        val latest = starDao.getById(id)
        LanMutationResult.Conflict(
            starId = id,
            expectedVersion = e.expectedVersion,
            actualVersion = latest?.version ?: e.actualVersion,
            serverSnapshot = latest,
        )
    } catch (e: CycleDetectedException) {
        LanMutationResult.BadRequest("CYCLE_DETECTED", e.message ?: "移动操作会造成父子环")
    } catch (e: StarNotFoundException) {
        LanMutationResult.NotFound(e.message ?: "目标父星体不存在")
    }

    override suspend fun reigniteStar(
        id: String,
        req: LanReigniteRequest,
        now: Long,
    ): LanMutationResult<StarEntity> = db.withTransaction {
        val current = starDao.getById(id)
            ?: return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
        if (current.version != req.expectedVersion) {
            return@withTransaction LanMutationResult.Conflict(
                starId = id,
                expectedVersion = req.expectedVersion,
                actualVersion = current.version,
                serverSnapshot = current,
            )
        }
        starDao.reignite(id, now)
        val updated = starDao.getById(id)
            ?: return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
        LanMutationResult.Success(updated)
    }

    override suspend fun deleteStar(
        id: String,
        req: LanDeleteStarRequest,
        now: Long,
    ): LanMutationResult<LanDeleteOutcome> = try {
        db.withTransaction {
            val current = starDao.getById(id)
                ?: return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
            if (current.version != req.expectedVersion) {
                return@withTransaction LanMutationResult.Conflict(
                    starId = id,
                    expectedVersion = req.expectedVersion,
                    actualVersion = current.version,
                    serverSnapshot = current,
                )
            }
            val deletedCount = when (req.mode) {
                StarDeleteMode.REPARENT_CHILDREN -> starDao.deleteStarReparentOnly(id, now)
                StarDeleteMode.CASCADE_SUBTREE -> starDao.deleteStarCascade(id)
            }
            if (deletedCount == 0) {
                return@withTransaction LanMutationResult.NotFound("星体不存在：$id")
            }
            LanMutationResult.Success(LanDeleteOutcome(id, req.mode, deletedCount))
        }
    } catch (e: CycleDetectedException) {
        LanMutationResult.BadRequest("CYCLE_DETECTED", e.message ?: "检测到星树环结构，已中止删除")
    }
}
