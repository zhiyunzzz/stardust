package com.stardust.app.data.repository

import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import kotlinx.coroutines.flow.Flow

/**
 * Transactional data operations for stars.
 *
 * Every mutation that changes a star's content, category, status, constellation
 * name, parent, or coordinates bumps `version`, `updated_at` and
 * `last_interacted_at` (inside a Room transaction where more than one row is
 * touched). [reignite] is the only write that may touch only
 * `last_interacted_at`.
 */
class StarRepository(private val db: StardustDatabase) {
    private val starDao = db.starDao()

    fun observeAll(): Flow<List<StarEntity>> = starDao.observeAll()

    suspend fun getAll(): List<StarEntity> = starDao.getAll()

    suspend fun getById(id: String): StarEntity? = starDao.getById(id)

    suspend fun getChildren(parentId: String): List<StarEntity> = starDao.getChildren(parentId)

    /**
     * Insert a new v1 star. New stars start at `version = 1`; timestamps are all
     * [now]. Creating directly as `LANDED` records [now] as the first landing.
     */
    suspend fun create(
        id: String,
        content: String,
        now: Long,
        categoryId: String? = null,
        parentId: String? = null,
        constellationName: String? = null,
        status: StarStatus = StarStatus.RAW,
        posX: Double = 0.0,
        posY: Double = 0.0,
        isManualPos: Boolean = false,
        attachmentMetaJson: String = StarEntity.DEFAULT_ATTACHMENT_META_JSON,
        externalRef: String? = null,
        isDebugSeed: Boolean = false,
    ): StarEntity {
        val star = StarEntity(
            id = id,
            content = content,
            categoryId = categoryId,
            parentId = parentId,
            constellationName = constellationName,
            status = status,
            posX = posX,
            posY = posY,
            isManualPos = isManualPos,
            version = 1,
            createdAt = now,
            updatedAt = now,
            lastInteractedAt = now,
            landedAt = if (status == StarStatus.LANDED) now else null,
            attachmentMetaJson = attachmentMetaJson,
            externalRef = externalRef,
            isDebugSeed = isDebugSeed,
        )
        starDao.insert(star)
        return star
    }

    suspend fun updateContent(id: String, content: String, now: Long): StarEntity? =
        bumpThenLoad(starDao.updateContent(id, content, now), id)

    suspend fun setCategory(id: String, categoryId: String?, now: Long): StarEntity? =
        bumpThenLoad(starDao.updateCategory(id, categoryId, now), id)

    suspend fun setStatus(id: String, status: StarStatus, now: Long): StarEntity? =
        bumpThenLoad(starDao.updateStatus(id, status, now), id)

    suspend fun setConstellationName(id: String, name: String?, now: Long): StarEntity? =
        bumpThenLoad(starDao.updateConstellationName(id, name, now), id)

    /**
     * Drag placement (`isManualPos = true`) or restore automatic placement
     * (`isManualPos = false`). A drag Undo is simply another call with the old
     * coordinates and old flag: `version` moves forward twice and never rolls back.
     */
    suspend fun setPosition(
        id: String,
        posX: Double,
        posY: Double,
        isManualPos: Boolean,
        now: Long,
    ): StarEntity? = bumpThenLoad(starDao.updatePosition(id, posX, posY, isManualPos, now), id)

    /**
     * Move a star under [newParentId] (or to a root when null) inside a Room
     * transaction that rejects cycles and missing parents before writing.
     */
    suspend fun moveStar(
        id: String,
        newParentId: String?,
        now: Long,
        expectedVersion: Int? = null,
    ): StarEntity? {
        if (!starDao.moveStar(id, newParentId, expectedVersion, now)) return null
        return starDao.getById(id)
    }

    /** Pure reignite: only `last_interacted_at` changes. */
    suspend fun reignite(id: String, now: Long): Boolean = starDao.reignite(id, now) > 0

    /**
     * Delete with either mode A (re-parent children) or mode B (subtree
     * cascade). Returns the number of deleted star rows; 0 means the star was
     * already absent.
     */
    suspend fun deleteStar(id: String, mode: StarDeleteMode, now: Long): Int = when (mode) {
        StarDeleteMode.REPARENT_CHILDREN -> starDao.deleteStarReparentOnly(id, now)
        StarDeleteMode.CASCADE_SUBTREE -> starDao.deleteStarCascade(id)
    }

    private suspend fun bumpThenLoad(rowCount: Int, id: String): StarEntity? =
        if (rowCount == 0) null else starDao.getById(id)
}
