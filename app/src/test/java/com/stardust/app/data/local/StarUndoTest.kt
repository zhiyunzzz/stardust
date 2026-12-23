package com.stardust.app.data.local

import android.app.Application
import com.stardust.app.data.newTestDatabase
import com.stardust.app.data.repository.StarDeleteMode
import com.stardust.app.data.repository.StarRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S2b delete-Undo on real SQLite: one compensation token, forward-only
 * versions, legal parent links on restoration, and atomic refusal when the
 * world changed in between.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StarUndoTest {
    private lateinit var db: StardustDatabase
    private lateinit var stars: StarRepository

    @Before
    fun setUp() {
        db = newTestDatabase()
        stars = StarRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun reparentDeleteUndo_restoresTree_andVersionsOnlyMoveForward() = runBlocking {
        stars.create(id = "g", content = "根", now = 100L)
        stars.create(id = "p", content = "父", now = 110L, parentId = "g")
        stars.create(id = "c1", content = "子一", now = 120L, parentId = "p")
        stars.create(id = "c2", content = "子二", now = 130L, parentId = "p")
        stars.create(id = "gc", content = "孙", now = 140L, parentId = "c1")
        val gBefore = stars.getById("g")!!
        val gcBefore = stars.getById("gc")!!

        val undo = stars.deleteStarWithUndo("p", StarDeleteMode.REPARENT_CHILDREN, 500L)!!
        assertNull(stars.getById("p"))
        assertEquals("g", stars.getById("c1")?.parentId)

        assertTrue(stars.undoDelete(undo, 900L))
        val p = stars.getById("p")!!
        assertEquals("g", p.parentId)
        assertEquals(2, p.version)
        assertEquals(900L, p.updatedAt)
        assertEquals(900L, p.lastInteractedAt)

        for (id in listOf("c1", "c2")) {
            val child = stars.getById(id)!!
            assertEquals("p", child.parentId)
            assertEquals("delete + undo both bump, never roll back", 3, child.version)
            assertEquals(900L, child.updatedAt)
            assertEquals(900L, child.lastInteractedAt)
        }
        assertEquals(gBefore, stars.getById("g"))
        assertEquals("untouched grandchild keeps its row", gcBefore, stars.getById("gc"))
        assertEquals(5, stars.getAll().size)

        assertFalse("an Undo token is single-use", stars.undoDelete(undo, 1000L))
        assertEquals(900L, stars.getById("p")?.updatedAt)
        assertEquals(2, stars.getById("p")?.version)
    }

    @Test
    fun cascadeDeleteUndo_restoresEveryNodeWithValidLinks() = runBlocking {
        val ids = (0..20).map { "n$it" }
        for (index in ids.indices) {
            stars.create(
                id = ids[index],
                content = "层级 $index",
                now = 1000L + index,
                parentId = ids.getOrNull(index - 1),
            )
        }
        stars.create(id = "b", content = "旁支", now = 5000L, parentId = "n5")
        val survivor = stars.create(id = "keep", content = "不动", now = 5001L)

        val undo = stars.deleteStarWithUndo("n0", StarDeleteMode.CASCADE_SUBTREE, 7000L)!!
        assertEquals(listOf("keep"), stars.getAll().map { it.id })
        assertTrue(stars.undoDelete(undo, 9000L))

        assertEquals(23, stars.getAll().size)
        assertNull(stars.getById("n0")?.parentId)
        for (index in 1..20) {
            val row = stars.getById("n$index")!!
            assertEquals("n${index - 1}", row.parentId)
            assertEquals("every restored row advances version", 2, row.version)
            assertEquals(9000L, row.updatedAt)
            assertEquals(9000L, row.lastInteractedAt)
        }
        assertEquals("n5", stars.getById("b")?.parentId)
        assertEquals(2, stars.getById("b")?.version)
        assertEquals(survivor, stars.getById("keep"))

        // Real SQLite must agree that every restored parent_id resolves.
        val fkViolations = db.openHelper.writableDatabase
            .query("PRAGMA foreign_key_check")
            .use { cursor -> cursor.count }
        assertEquals(0, fkViolations)
    }

    @Test
    fun undo_isRejectedAtomicallyWhenAStarIdWasReusedInTheMeantime() = runBlocking {
        stars.create(id = "g", content = "根", now = 100L)
        stars.create(id = "p", content = "父", now = 110L, parentId = "g")
        stars.create(id = "c", content = "子", now = 120L, parentId = "p")
        val undo = stars.deleteStarWithUndo("p", StarDeleteMode.REPARENT_CHILDREN, 500L)!!
        stars.create(id = "p", content = "新星占用了同一个 id", now = 600L)
        val replacement = stars.getById("p")!!

        assertFalse(stars.undoDelete(undo, 900L))
        assertEquals(replacement, stars.getById("p"))
        assertEquals("g", stars.getById("c")?.parentId)
        assertEquals(2, stars.getById("c")?.version)
    }

    @Test
    fun undo_isRejectedWhenAHoistedChildWasDeletedInTheMeantime() = runBlocking {
        stars.create(id = "g", content = "根", now = 100L)
        stars.create(id = "p", content = "父", now = 110L, parentId = "g")
        stars.create(id = "c", content = "子", now = 120L, parentId = "p")
        val undo = stars.deleteStarWithUndo("p", StarDeleteMode.REPARENT_CHILDREN, 500L)!!
        stars.deleteStar("c", StarDeleteMode.REPARENT_CHILDREN, 600L)

        assertFalse(stars.undoDelete(undo, 900L))
        assertNull("nothing may be half-restored", stars.getById("p"))
        assertEquals(listOf("g"), stars.getAll().map { it.id })
    }

    @Test
    fun missingStar_returnsNoUndoToken() = runBlocking {
        assertNull(stars.deleteStarWithUndo("ghost", StarDeleteMode.REPARENT_CHILDREN, 100L))
        assertNull(stars.deleteStarWithUndo("ghost", StarDeleteMode.CASCADE_SUBTREE, 100L))
        assertNotNull(stars.getAll().isEmpty().takeIf { it })
    }
}
