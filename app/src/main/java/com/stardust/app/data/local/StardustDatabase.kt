package com.stardust.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.stardust.app.data.local.dao.CategoryDao
import com.stardust.app.data.local.dao.FocusSessionDao
import com.stardust.app.data.local.dao.StarDao
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.local.entity.StarEntity

/**
 * Stardust's only database (schema v1).
 *
 * Schema JSON is exported by KSP to `app/schemas/` and tracked in git. There is
 * deliberately no destructive-migration fallback: any future version bump must
 * ship a real migration.
 */
@Database(
    entities = [CategoryEntity::class, StarEntity::class, FocusSessionEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(StardustConverters::class)
abstract class StardustDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao

    abstract fun starDao(): StarDao

    abstract fun focusSessionDao(): FocusSessionDao

    companion object {
        const val DATABASE_NAME = "stardust.db"

        fun create(context: Context): StardustDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                StardustDatabase::class.java,
                DATABASE_NAME,
            ).build()
    }
}
