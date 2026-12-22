package com.stardust.app.data.local

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import com.stardust.app.data.isForeignKeyViolation
import com.stardust.app.data.local.dao.StarParentLink
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.newTestDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Schema / foreign-key guardrails exercised against real SQLite (Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StardustDatabaseSchemaTest {
    private lateinit var db: StardustDatabase
    private lateinit var sqlite: SupportSQLiteDatabase

    @Before
    fun setUp() {
        db = newTestDatabase()
        sqlite = db.openHelper.writableDatabase
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun pragmaForeignKeys_isEnabledForEveryConnection() {
        val enabled = sqlite.query("PRAGMA foreign_keys").use { c ->
            assertTrue(c.moveToFirst())
            c.getInt(0)
        }
        assertEquals(1, enabled)
    }

    @Test
    fun schema_hasV1TablesIndicesDefaultsAndRequiredForeignKeys() {
        val tables = sqlite.query(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(c.getString(0))
            }
        }.toSet()
        assertTrue(tables.containsAll(setOf("categories", "stars", "focus_sessions")))

        val indexNames = sqlite.query(
            "SELECT name FROM sqlite_master WHERE type='index' AND name LIKE 'index_%'",
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(c.getString(0))
            }
        }.toSet()
        assertEquals(
            setOf(
                "index_categories_sort_order",
                "index_stars_parent_id",
                "index_stars_category_id",
                "index_stars_status_last_interacted",
                "index_stars_created_at",
                "index_stars_is_debug_seed",
                "index_focus_sessions_started_at",
            ),
            indexNames,
        )

        val starsSql = tableSql("stars")
        assertTrue("parent FK must be RESTRICT: $starsSql", starsSql.contains("ON DELETE RESTRICT"))
        assertFalse("CASCADE is forbidden: $starsSql", starsSql.contains("ON DELETE CASCADE", ignoreCase = true))
        assertFalse("SET NULL is forbidden: $starsSql", starsSql.contains("ON DELETE SET NULL", ignoreCase = true))
        assertTrue("category FK must be NO ACTION: $starsSql", starsSql.contains("ON DELETE NO ACTION"))

        val foreignKeys = sqlite.query("PRAGMA foreign_key_list(`stars`)").use { c ->
            buildList {
                val table = c.getColumnIndexOrThrow("table")
                val from = c.getColumnIndexOrThrow("from")
                val to = c.getColumnIndexOrThrow("to")
                val onDelete = c.getColumnIndexOrThrow("on_delete")
                while (c.moveToNext()) {
                    add(ForeignKeyRow(c.getString(table), c.getString(from), c.getString(to), c.getString(onDelete)))
                }
            }
        }
        val parentFk = foreignKeys.single { it.from == "parent_id" }
        assertEquals("stars", parentFk.table)
        assertEquals("id", parentFk.to)
        assertEquals("RESTRICT", parentFk.onDelete.uppercase())
        val categoryFk = foreignKeys.single { it.from == "category_id" }
        assertEquals("categories", categoryFk.table)
        assertEquals("id", categoryFk.to)
        assertEquals("NO ACTION", categoryFk.onDelete.uppercase())

        val columnDefaults = sqlite.query("PRAGMA table_info(`stars`)").use { c ->
            buildMap {
                val name = c.getColumnIndexOrThrow("name")
                val dflt = c.getColumnIndexOrThrow("dflt_value")
                while (c.moveToNext()) {
                    put(c.getString(name), if (c.isNull(dflt)) null else c.getString(dflt))
                }
            }
        }
        assertEquals("'RAW'", columnDefaults["status"])
        assertEquals("1", columnDefaults["version"])
        assertEquals("0", columnDefaults["is_manual_pos"])
        assertEquals("0.0", columnDefaults["pos_x"])
        assertEquals("'{\"schema\":1,\"items\":[]}'", columnDefaults["attachment_meta_json"])
        assertEquals("NULL", columnDefaults["parent_id"])
        assertEquals("NULL", columnDefaults["category_id"])
        assertEquals("NULL", columnDefaults["landed_at"])
    }

    @Test
    fun rawDeleteOfParentWithChildren_throwsRestrict_andKeepsRows() = runBlocking {
        val dao = db.starDao()
        dao.insert(StarEntity(id = "root", content = "root", createdAt = 1, updatedAt = 1, lastInteractedAt = 1))
        dao.insert(
            StarEntity(
                id = "child",
                content = "child",
                parentId = "root",
                createdAt = 2,
                updatedAt = 2,
                lastInteractedAt = 2,
            ),
        )

        val failure = runCatching { dao.deleteById("root") }.exceptionOrNull()
        assertNotNull("Direct DELETE of a parent with children must fail RESTRICT", failure)
        assertTrue("Expected SQLite FK violation, got $failure", failure!!.isForeignKeyViolation())

        assertNotNull(dao.getById("root"))
        assertEquals("root", dao.getById("child")?.parentId)
        assertEquals(setOf("root", "child"), dao.getAllParentLinks().map(StarParentLink::id).toSet())
    }

    @Test
    fun rawDeleteOfReferencedCategory_isRejectedByNoAction() = runBlocking {
        db.categoryDao().insert(CategoryEntity(id = "c1", name = "日常", colorHex = "#DFC088", createdAt = 1))
        db.starDao().insert(
            StarEntity(id = "s1", content = "star", categoryId = "c1", createdAt = 1, updatedAt = 1, lastInteractedAt = 1),
        )

        val failure = runCatching { db.categoryDao().deleteById("c1") }.exceptionOrNull()
        assertNotNull("Raw category DELETE must be rejected while a star references it", failure)
        assertTrue("Expected SQLite FK violation, got $failure", failure!!.isForeignKeyViolation())

        assertNotNull(db.categoryDao().getById("c1"))
        assertEquals("c1", db.starDao().getById("s1")?.categoryId)
    }

    private fun tableSql(table: String): String = sqlite.query(
        "SELECT sql FROM sqlite_master WHERE type='table' AND name=?",
        arrayOf(table),
    ).use { c ->
        assertTrue("missing table $table", c.moveToFirst())
        c.getString(0)
    }

    private data class ForeignKeyRow(
        val table: String,
        val from: String,
        val to: String,
        val onDelete: String,
    )
}
