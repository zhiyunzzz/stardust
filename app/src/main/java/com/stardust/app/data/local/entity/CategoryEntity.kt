package com.stardust.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Row of the `categories` table. [sortOrder] is the single source of category order. */
@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["sort_order"], name = "index_categories_sort_order"),
    ],
)
data class CategoryEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    @ColumnInfo(name = "color_hex")
    val colorHex: String,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
