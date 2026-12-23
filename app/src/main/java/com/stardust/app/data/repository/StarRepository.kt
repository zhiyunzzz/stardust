package com.stardust.app.data.repository

import androidx.room.withTransaction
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

    /**
     * S2b delete with a single-step Undo token. Captures the rows a delete
     * would remove (mode A also captures which direct children were hoisted)
     * inside one transaction, then returns the exact compensation data.
     * Returns null when the star was already absent (nothing to undo).
     */
    suspend fun deleteStarWithUndo(
        id: String,
        mode: StarDeleteMode,
        now: Long,
    ): StarDeleteUndo? = db.withTransaction {
        val before = starDao.getAll()
        if (before.none { it.id == id }) return@withTransaction null
        val reparented = if (mode == StarDeleteMode.REPARENT_CHILDREN) {
            before.filter { it.parentId == id }.map { it.id to it.parentId }
        } else {
            emptyList()
        }
        val count = if (mode == StarDeleteMode.REPARENT_CHILDREN) {
            starDao.deleteStarReparentOnly(id, now)
        } else {
            starDao.deleteStarCascade(id)
        }
        if (count == 0) return@withTransaction null
        val remainingIds = starDao.getAll().mapTo(HashSet()) { it.id }
        val deleted = before.filter { it.id !in remainingIds }
        StarDeleteUndo(
            mode = mode,
            deletedStars = deleted,
            reparentedChildren = reparented,
        )
    }

    /**
     * Undo a [deleteStarWithUndo] in one transaction. Deleted stars are
     * re-inserted parent-first with `version + 1`, fresh `updated_at` and
     * `last_interacted_at`; hoisted children get their original parent back
     * with the same forward-only version bump. All preconditions are checked
     * before the first write so a failed Undo leaves no half-restored tree.
     */
    suspend fun undoDelete(undo: StarDeleteUndo, now: Long): Boolean = db.withTransaction {
        if (undo.deletedStars.isEmpty()) return@withTransaction false
        val current = starDao.getAll().associateBy { it.id }
        if (undo.deletedStars.any { it.id in current }) return@withTransaction false
        if (undo.reparentedChildren.any { (childId, _) -> childId !in current }) {
            return@withTransaction false
        }
        val deletedIds = undo.deletedStars.mapTo(HashSet()) { it.id }
        val childrenByParent = HashMap<String, MutableList<StarEntity>>()
        val roots = ArrayList<StarEntity>()
        for (star in undo.deletedStars) {
            val parentId = star.parentId
            if (parentId != null && parentId in deletedIds) {
                childrenByParent.getOrPut(parentId) { ArrayList() }.add(star)
            } else {
                roots.add(star)
            }
        }
        val ordered = ArrayList<StarEntity>(undo.deletedStars.size)
        val queue = ArrayDeque<StarEntity>()
        roots.forEach(queue::addLast)
        while (queue.isNotEmpty()) {
            val star = queue.removeFirst()
            ordered.add(star)
            childrenByParent[star.id]?.forEach(queue::addLast)
        }
        if (ordered.size != undo.deletedStars.size) return@withTransaction false
        for (star in ordered) {
            starDao.insert(
                star.copy(
                    version = star.version + 1,
                    updatedAt = now,
                    lastInteractedAt = now,
                ),
            )
        }
        for ((childId, originalParentId) in undo.reparentedChildren) {
            starDao.restoreParentForUndo(childId, originalParentId, now)
        }
        true
    }

    private suspend fun bumpThenLoad(rowCount: Int, id: String): StarEntity? =
        if (rowCount == 0) null else starDao.getById(id)
}

/** Compensation token for one S2b delete; holding it is enough to Undo once. */
data class StarDeleteUndo(
    val mode: StarDeleteMode,
    val deletedStars: List<StarEntity>,
    /** child id -> parent id it had before the delete (mode A only). */
    val reparentedChildren: List<Pair<String, String?>>,
)
