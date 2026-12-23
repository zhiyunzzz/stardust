package com.stardust.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.stardust.app.data.CycleDetectedException
import com.stardust.app.data.StarNotFoundException
import com.stardust.app.data.VersionConflictException
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import kotlinx.coroutines.flow.Flow

/** Lightweight projection used by the iterative subtree walk. */
data class StarParentLink(
    val id: String,
    val parentId: String?,
)

@Dao
abstract class StarDao {
    @Query("SELECT * FROM stars ORDER BY created_at ASC, id ASC")
    abstract fun observeAll(): Flow<List<StarEntity>>

    @Query("SELECT * FROM stars ORDER BY created_at ASC, id ASC")
    abstract suspend fun getAll(): List<StarEntity>

    @Query("SELECT * FROM stars WHERE id = :id LIMIT 1")
    abstract suspend fun getById(id: String): StarEntity?

    @Query("SELECT * FROM stars WHERE parent_id = :parentId ORDER BY id ASC")
    abstract suspend fun getChildren(parentId: String): List<StarEntity>

    @Query("SELECT id, parent_id AS parentId FROM stars")
    abstract suspend fun getAllParentLinks(): List<StarParentLink>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(star: StarEntity)

    /** Full-row write used only by the two-phase S6 import transaction. */
    @Update
    abstract suspend fun update(star: StarEntity): Int

    @Query(
        """
        UPDATE stars
        SET content = :content,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun updateContent(id: String, content: String, now: Long): Int

    @Query(
        """
        UPDATE stars
        SET category_id = :categoryId,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun updateCategory(id: String, categoryId: String?, now: Long): Int

    @Query(
        """
        UPDATE stars
        SET status = :status,
            landed_at = CASE WHEN :status = 'LANDED' THEN COALESCE(landed_at, :now) ELSE NULL END,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun updateStatus(id: String, status: StarStatus, now: Long): Int

    @Query(
        """
        UPDATE stars
        SET constellation_name = :name,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun updateConstellationName(id: String, name: String?, now: Long): Int

    @Query(
        """
        UPDATE stars
        SET pos_x = :posX,
            pos_y = :posY,
            is_manual_pos = :isManualPos,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun updatePosition(
        id: String,
        posX: Double,
        posY: Double,
        isManualPos: Boolean,
        now: Long,
    ): Int

    /** Pure reignite: deliberately touches only `last_interacted_at`. */
    @Query("UPDATE stars SET last_interacted_at = :now WHERE id = :id")
    abstract suspend fun reignite(id: String, now: Long): Int

    @Query(
        """
        UPDATE stars
        SET parent_id = :newParentId,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun updateParentForMove(id: String, newParentId: String?, now: Long): Int

    /**
     * Cascade-affected child (mode A deletion): the plan requires `updated_at`
     * and `version + 1`; `last_interacted_at` is intentionally left untouched
     * because the child itself was not interacted with.
     */
    @Query(
        """
        UPDATE stars
        SET parent_id = :newParentId,
            updated_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun reparentDirectChild(id: String, newParentId: String?, now: Long): Int

    /**
     * Raw single-row delete. Business deletion must go through the two
     * transaction helpers below; this query exists so foreign-key behaviour can
     * be tested directly and so those helpers have one primitive to call.
     */
    @Query("DELETE FROM stars WHERE id = :id")
    abstract suspend fun deleteById(id: String): Int

    /**
     * Mode A "delete this star only": re-parent direct children onto the
     * deleted star's parent, bumping each child's timestamps and version, then
     * delete the star.
     */
    @Transaction
    open suspend fun deleteStarReparentOnly(id: String, now: Long): Int {
        val star = getById(id) ?: return 0
        val children = getChildren(id)
        for (child in children) {
            check(reparentDirectChild(child.id, star.parentId, now) == 1) {
                "Failed to re-parent child ${child.id} while deleting ${star.id}"
            }
        }
        return deleteById(id)
    }

    /**
     * Mode B: collect the whole subtree with an explicit iterative BFS plus a
     * visited set, recording one layer per depth, then delete deepest-first,
     * one independent DELETE statement per star so SQLite's immediate
     * `ON DELETE RESTRICT` check is satisfied at every step.
     */
    @Transaction
    open suspend fun deleteStarCascade(rootId: String): Int {
        if (getById(rootId) == null) return 0

        val childrenByParent = HashMap<String, MutableList<String>>()
        for (link in getAllParentLinks()) {
            val parentId = link.parentId ?: continue
            childrenByParent.getOrPut(parentId) { ArrayList() }.add(link.id)
        }

        val visited = HashSet<String>()
        val depthById = HashMap<String, Int>()
        val layers = ArrayList<MutableList<String>>()
        val queue = ArrayDeque<String>()

        visited.add(rootId)
        depthById[rootId] = 0
        layers.add(mutableListOf(rootId))
        queue.addLast(rootId)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val depth = depthById.getValue(current)
            for (childId in childrenByParent[current].orEmpty()) {
                if (!visited.add(childId)) {
                    throw CycleDetectedException(
                        "Cycle detected while collecting subtree of $rootId (at $childId)",
                    )
                }
                depthById[childId] = depth + 1
                if (layers.size <= depth + 1) {
                    layers.add(ArrayList())
                }
                layers[depth + 1].add(childId)
                queue.addLast(childId)
            }
        }

        var deleted = 0
        for (depth in layers.indices.reversed()) {
            for (nodeId in layers[depth]) {
                deleted += deleteById(nodeId)
            }
        }
        return deleted
    }

    /**
     * Re-parent with optimistic-version precondition and iterative cycle check.
     * The walk follows `parent_id` upward from the proposed parent with a
     * visited set; hitting the moving star (or a repeated node) aborts and
     * rolls the transaction back.
     */
    @Transaction
    open suspend fun moveStar(
        id: String,
        newParentId: String?,
        expectedVersion: Int?,
        now: Long,
    ): Boolean {
        val star = getById(id) ?: return false
        if (expectedVersion != null && star.version != expectedVersion) {
            throw VersionConflictException(id, expectedVersion, star.version)
        }

        if (newParentId != null) {
            if (getById(newParentId) == null) {
                throw StarNotFoundException(newParentId)
            }
            val visited = HashSet<String>()
            var cursor: String? = newParentId
            while (cursor != null) {
                if (cursor == id) {
                    throw CycleDetectedException(
                        "Moving star $id under $newParentId would create a cycle",
                    )
                }
                if (!visited.add(cursor)) {
                    throw CycleDetectedException(
                        "Existing cycle detected while walking ancestors from $newParentId",
                    )
                }
                cursor = getParentId(cursor)
            }
        }

        return updateParentForMove(id, newParentId, now) > 0
    }

    /**
     * Delete-Undo helper for a child that was re-parented to its grandparent.
     * Restores the original parent and — like every restoring write — moves
     * timestamps and version forward instead of rolling `version` back.
     */
    @Query(
        """
        UPDATE stars
        SET parent_id = :parentId,
            updated_at = :now,
            last_interacted_at = :now,
            version = version + 1
        WHERE id = :id
        """,
    )
    abstract suspend fun restoreParentForUndo(id: String, parentId: String?, now: Long): Int

    @Query("SELECT parent_id FROM stars WHERE id = :id LIMIT 1")
    abstract suspend fun getParentId(id: String): String?
}
