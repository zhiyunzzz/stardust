package com.stardust.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Row of the `stars` table.
 *
 * `parent_id` is a self-referencing foreign key locked to `ON DELETE RESTRICT`:
 * every star-tree mutation must explicitly re-parent or delete leaves-first in a
 * transaction. `category_id` is optional and uses `ON DELETE NO ACTION`; deleting
 * a category detaches stars explicitly inside the same transaction.
 */
@Entity(
    tableName = "stars",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onUpdate = ForeignKey.NO_ACTION,
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = StarEntity::class,
            parentColumns = ["id"],
            childColumns = ["parent_id"],
            onUpdate = ForeignKey.NO_ACTION,
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["parent_id"], name = "index_stars_parent_id"),
        Index(value = ["category_id"], name = "index_stars_category_id"),
        Index(value = ["status", "last_interacted_at"], name = "index_stars_status_last_interacted"),
        Index(value = ["created_at"], name = "index_stars_created_at"),
        Index(value = ["is_debug_seed"], name = "index_stars_is_debug_seed"),
    ],
)
data class StarEntity(
    @PrimaryKey
    val id: String,
    val content: String,
    @ColumnInfo(name = "category_id", defaultValue = "NULL")
    val categoryId: String? = null,
    @ColumnInfo(name = "parent_id", defaultValue = "NULL")
    val parentId: String? = null,
    @ColumnInfo(name = "constellation_name", defaultValue = "NULL")
    val constellationName: String? = null,
    @ColumnInfo(defaultValue = "RAW")
    val status: StarStatus = StarStatus.RAW,
    @ColumnInfo(name = "pos_x", defaultValue = "0.0")
    val posX: Double = 0.0,
    @ColumnInfo(name = "pos_y", defaultValue = "0.0")
    val posY: Double = 0.0,
    @ColumnInfo(name = "is_manual_pos", defaultValue = "0")
    val isManualPos: Boolean = false,
    @ColumnInfo(defaultValue = "1")
    val version: Int = 1,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "last_interacted_at")
    val lastInteractedAt: Long,
    @ColumnInfo(name = "landed_at", defaultValue = "NULL")
    val landedAt: Long? = null,
    @ColumnInfo(name = "attachment_meta_json", defaultValue = "{\"schema\":1,\"items\":[]}")
    val attachmentMetaJson: String = DEFAULT_ATTACHMENT_META_JSON,
    @ColumnInfo(name = "external_ref", defaultValue = "NULL")
    val externalRef: String? = null,
    @ColumnInfo(name = "is_debug_seed", defaultValue = "0")
    val isDebugSeed: Boolean = false,
) {
    companion object {
        const val DEFAULT_ATTACHMENT_META_JSON = "{\"schema\":1,\"items\":[]}"
    }
}
