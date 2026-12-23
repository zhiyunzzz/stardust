package com.stardust.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.stardust.app.data.local.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sort_order ASC, created_at ASC, id ASC")
    abstract fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sort_order ASC, created_at ASC, id ASC")
    abstract suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    abstract suspend fun getById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(category: CategoryEntity)

    /** Full-row overwrite used only by the S6 import OVERWRITE policy. */
    @Update
    abstract suspend fun updateEntity(category: CategoryEntity): Int

    @Query(
        """
        UPDATE categories
        SET name = :name,
            color_hex = :colorHex,
            sort_order = :sortOrder
        WHERE id = :id
        """,
    )
    abstract suspend fun update(id: String, name: String, colorHex: String, sortOrder: Int): Int

    @Query("DELETE FROM categories WHERE id = :id")
    abstract suspend fun deleteById(id: String): Int

    @Query(
        """
        UPDATE stars
        SET category_id = NULL,
            updated_at = :now,
            version = version + 1
        WHERE category_id = :categoryId
        """,
    )
    abstract suspend fun detachStarsFromCategory(categoryId: String, now: Long): Int

    @Query("UPDATE focus_sessions SET focus_category_id = NULL WHERE focus_category_id = :categoryId")
    abstract suspend fun detachFocusSessionsFromCategory(categoryId: String): Int

    /**
     * Delete a category without deleting a single star: detach its stars
     * (bumping `updated_at` and `version` on every affected row), scrub the
     * historical focus-session reference, then delete the category.
     */
    @Transaction
    open suspend fun deleteCategoryAndDetach(categoryId: String, now: Long): Boolean {
        if (getById(categoryId) == null) return false
        detachStarsFromCategory(categoryId, now)
        detachFocusSessionsFromCategory(categoryId)
        return deleteById(categoryId) > 0
    }
}
