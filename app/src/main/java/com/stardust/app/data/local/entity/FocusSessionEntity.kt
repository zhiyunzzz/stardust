package com.stardust.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Row of the `focus_sessions` table.
 *
 * `focus_category_id` intentionally has no foreign key: deleting a category
 * scrubs it to NULL inside the category-deletion transaction, while historical
 * focus records must never block deletion or disappear.
 */
@Entity(
    tableName = "focus_sessions",
    indices = [
        Index(value = ["started_at"], name = "index_focus_sessions_started_at"),
    ],
)
data class FocusSessionEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "started_at")
    val startedAt: Long,
    @ColumnInfo(name = "ended_at", defaultValue = "NULL")
    val endedAt: Long? = null,
    @ColumnInfo(name = "planned_minutes")
    val plannedMinutes: Int,
    @ColumnInfo(name = "actual_minutes", defaultValue = "0")
    val actualMinutes: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val completed: Boolean = false,
    @ColumnInfo(name = "focus_category_id", defaultValue = "NULL")
    val focusCategoryId: String? = null,
    @ColumnInfo(name = "stars_created_count", defaultValue = "0")
    val starsCreatedCount: Int = 0,
    @ColumnInfo(name = "airplane_mode_at_start", defaultValue = "0")
    val airplaneModeAtStart: Boolean = false,
)
