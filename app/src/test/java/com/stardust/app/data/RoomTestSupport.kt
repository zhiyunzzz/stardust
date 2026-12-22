package com.stardust.app.data

import android.content.Context
import androidx.room.Room
import com.stardust.app.data.local.StardustDatabase
import org.robolectric.RuntimeEnvironment

/** Real in-memory SQLite through Robolectric + Room; no DAO mocks. */
internal fun newTestDatabase(): StardustDatabase {
    val context: Context = RuntimeEnvironment.getApplication()
    return Room.inMemoryDatabaseBuilder(context, StardustDatabase::class.java)
        .allowMainThreadQueries()
        .build()
}

/** Accepts both the framework exception and any platform-specific subclass/wrapper. */
internal fun Throwable.isForeignKeyViolation(): Boolean =
    generateSequence(this) { it.cause }.any { throwable ->
        throwable is android.database.sqlite.SQLiteConstraintException ||
            throwable.javaClass.simpleName.contains("SQLiteConstraintException") ||
            throwable.message?.contains("FOREIGN KEY constraint failed", ignoreCase = true) == true
    }
