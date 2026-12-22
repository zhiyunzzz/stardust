package com.stardust.app.data.repository

import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.local.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

/** Category CRUD plus the explicit category-deletion transaction. */
class CategoryRepository(private val db: StardustDatabase) {
    private val categoryDao = db.categoryDao()

    fun observeAll(): Flow<List<CategoryEntity>> = categoryDao.observeAll()

    suspend fun getAll(): List<CategoryEntity> = categoryDao.getAll()

    suspend fun getById(id: String): CategoryEntity? = categoryDao.getById(id)

    suspend fun create(
        id: String,
        name: String,
        colorHex: String,
        now: Long,
        sortOrder: Int = 0,
    ): CategoryEntity {
        val category = CategoryEntity(
            id = id,
            name = name,
            colorHex = colorHex,
            sortOrder = sortOrder,
            createdAt = now,
        )
        categoryDao.insert(category)
        return category
    }

    suspend fun update(id: String, name: String, colorHex: String, sortOrder: Int): Boolean =
        categoryDao.update(id, name, colorHex, sortOrder) > 0

    /**
     * Delete a category without losing any star: stars lose only their
     * `category_id` (with `updated_at`/`version + 1`), focus history is
     * scrubbed, and the category row disappears — all in one transaction.
     */
    suspend fun deleteCategory(id: String, now: Long): Boolean =
        categoryDao.deleteCategoryAndDetach(id, now)
}
