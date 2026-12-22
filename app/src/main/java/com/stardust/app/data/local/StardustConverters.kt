package com.stardust.app.data.local

import androidx.room.TypeConverter
import com.stardust.app.data.local.entity.StarStatus

/**
 * Room type converters for the Stardust schema.
 *
 * Enums are stored as their stable [Enum.name] strings so the database stays
 * readable and export/import never depends on ordinal order.
 */
class StardustConverters {
    @TypeConverter
    fun fromStarStatus(value: StarStatus): String = value.name

    @TypeConverter
    fun toStarStatus(value: String): StarStatus =
        StarStatus.entries.firstOrNull { it.name == value }
            ?: throw IllegalArgumentException("Unknown star status: $value")
}
