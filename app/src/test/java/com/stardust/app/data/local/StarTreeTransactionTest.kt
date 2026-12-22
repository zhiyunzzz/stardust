package com.stardust.app.data.local

import android.app.Application
import com.stardust.app.data.CycleDetectedException
import com.stardust.app.data.StarNotFoundException
import com.stardust.app.data.VersionConflictException
import com.stardust.app.data.newTestDatabase
import com.stardust.app.data.repository.StarDeleteMode
import com.stardust.app.data.repository.StarRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StarTreeTransactionTest {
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

    /** Creates n0 -> n1 -> ... -> n[depth] and returns the ids in root-to-leaf order. */
    private suspend fun chain(depth: Int): List<String> {
        val ids = (0..depth).map { "n$it" }
        for (index in ids.indices) {
            stars.create(
                id = ids[index],
                content = "depth $index",
                now = 1000L + index,
                parentId = ids.getOrNull(index - 1),
            )
        }
        return ids
    }

    @Test
    fun deepTree_20Levels_moveRootUnderLeaf_isRejectedWithoutMutation() = runBlocking {
        val ids = chain(20)
        assertEquals(21, ids.size)
        assertEquals("n20", ids.last())
        val beforeRoot = stars.getById("n0")!!
        val beforeLeaf = stars.getById("n20")!!

        val failure = runCatching { stars.moveStar("n0", "n20", now = 5000L) }.exceptionOrNull()
        assertTrue("Expected CycleDetectedException but got $failure", failure is CycleDetectedException)
        assertEquals(beforeRoot, stars.getById("n0"))
        assertEquals(beforeLeaf, stars.getById("n20"))
        assertEquals("n0", stars.getById("n1")?.parentId)

        val selfFailure = runCatching { stars.moveStar("n10", "n10", now = 5001L) }.exceptionOrNull()
        assertTrue("Expected CycleDetectedException but got $selfFailure", selfFailure is CycleDetectedException)

        val descendantFailure = runCatching { stars.moveStar("n5", "n15", now = 5002L) }.exceptionOrNull()
        assertTrue("Expected CycleDetectedException but got $descendantFailure", descendantFailure is CycleDetectedException)
        assertEquals("n5", stars.getById("n6")?.parentId)
        assertNull(stars.getById("n0")?.parentId)
    }

    @Test
    fun moveStar_validReparentAndDetach_updatesOnlyMovedNode() = runBlocking {
        chain(3)
        stars.create(id = "other", content = "other root", now = 900L)

        val moved = stars.moveStar("n3", "other", 500L)!!
        assertEquals("other", moved.parentId)
        assertEquals(2, moved.version)
        assertEquals(500L, moved.updatedAt)
        assertEquals(500L, moved.lastInteractedAt)

        val oldParent = stars.getById("n2")!!
        assertEquals("the old parent is not a cascade-affected row", 1, oldParent.version)
        assertEquals(1002L, oldParent.updatedAt)
        assertEquals(emptyList<String>(), stars.getChildren("n2").map { it.id })
        assertEquals(listOf("n3"), stars.getChildren("other").map { it.id })

        val rooted = stars.moveStar("n3", null, 600L)!!
        assertNull(rooted.parentId)
        assertEquals(3, rooted.version)
        assertEquals(600L, rooted.updatedAt)
        assertEquals(600L, rooted.lastInteractedAt)
        assertTrue("moving to root must detach the node from its previous parent", stars.getChildren("other").isEmpty())
    }

    @Test
    fun moveStar_versionConflictMissingStarOrParent_isRejectedCleanly() = runBlocking {
        chain(1)

        val conflict = runCatching { stars.moveStar("n1", null, 500L, expectedVersion = 99) }.exceptionOrNull()
        assertTrue("Expected VersionConflictException but got $conflict", conflict is VersionConflictException)
        val n1 = stars.getById("n1")!!
        assertEquals(1, n1.version)
        assertEquals("n0", n1.parentId)
        assertEquals(1001L, n1.updatedAt)

        val missingParent = runCatching { stars.moveStar("n1", "ghost", 501L) }.exceptionOrNull()
        assertTrue("Expected StarNotFoundException but got $missingParent", missingParent is StarNotFoundException)
        assertEquals("n0", stars.getById("n1")?.parentId)
        assertEquals(1, stars.getById("n1")?.version)

        assertNull(stars.moveStar("ghost", null, 502L))
        assertNull(stars.getById("ghost"))
    }

    @Test
    fun corruptedCycle_isDetectedByIterativeVisitedGuard() = runBlocking {
        chain(3)
        // Corrupt the tree into a real cycle without invoking moveStar's guard:
        // n0 -> n3 -> n2 -> n1 -> n0 (names are child -> parent links).
        db.starDao().updateParentForMove("n0", "n3", 900L)

        val moving = runCatching { stars.moveStar("n1", "n0", 901L) }.exceptionOrNull()
        assertTrue("Ancestor walk must stop on an existing cycle, got $moving", moving is CycleDetectedException)

        val deleting = runCatching { stars.deleteStar("n0", StarDeleteMode.CASCADE_SUBTREE, 902L) }.exceptionOrNull()
        assertTrue("Subtree BFS must stop on an existing cycle, got $deleting", deleting is CycleDetectedException)
        assertEquals("Neither failed walk may delete anything", 4, stars.getAll().size)
    }

    @Test
    fun deleteOnlyThisStar_reparentsDirectChildrenToGrandparent_andBumpsThem() = runBlocking {
        stars.create(id = "g", content = "grandparent", now = 100L)
        stars.create(id = "p", content = "parent to delete", now = 100L, parentId = "g")
        stars.create(id = "c1", content = "child 1", now = 100L, parentId = "p")
        stars.create(id = "c2", content = "child 2", now = 100L, parentId = "p")
        stars.create(id = "gc", content = "grandchild", now = 100L, parentId = "c1")
        stars.create(id = "x", content = "sibling", now = 100L, parentId = "g")

        assertEquals(1, stars.deleteStar("p", StarDeleteMode.REPARENT_CHILDREN, 500L))
        assertNull(stars.getById("p"))

        val expectedContent = mapOf("c1" to "child 1", "c2" to "child 2")
        for ((childId, content) in expectedContent) {
            val child = stars.getById(childId)!!
            assertEquals("g", child.parentId)
            assertEquals(2, child.version)
            assertEquals(500L, child.updatedAt)
            assertEquals("last_interacted_at must not be touched by cascade reparenting", 100L, child.lastInteractedAt)
            assertEquals(100L, child.createdAt)
            assertEquals(content, child.content)
        }
        val grandchild = stars.getById("gc")!!
        assertEquals("c1", grandchild.parentId)
        assertEquals(1, grandchild.version)
        assertEquals(100L, grandchild.updatedAt)
        assertEquals(1, stars.getById("g")!!.version)
        assertEquals("g", stars.getById("x")!!.parentId)
        assertEquals(setOf("c1", "c2", "x"), stars.getChildren("g").map { it.id }.toSet())
        assertEquals(listOf("gc"), stars.getChildren("c1").map { it.id })
    }

    @Test
    fun deleteOnlyThisStar_whenStarIsRoot_reparentsChildrenToNull() = runBlocking {
        stars.create(id = "g", content = "root to delete", now = 100L)
        stars.create(id = "a", content = "child a", now = 100L, parentId = "g")
        stars.create(id = "b", content = "child b", now = 100L, parentId = "g")

        assertEquals(1, stars.deleteStar("g", StarDeleteMode.REPARENT_CHILDREN, 500L))
        assertNull(stars.getById("g"))
        for (childId in listOf("a", "b")) {
            val child = stars.getById(childId)!!
            assertNull(child.parentId)
            assertEquals(2, child.version)
            assertEquals(500L, child.updatedAt)
            assertEquals(100L, child.lastInteractedAt)
        }
    }

    @Test
    fun deleteCascade_deletesDeepestLayerFirst_andKeepsOutsiders() = runBlocking {
        val ids = chain(20)
        stars.create(id = "b5a", content = "branch at depth 6", now = 2000L, parentId = "n5")
        stars.create(id = "b5a1", content = "branch at depth 7", now = 2001L, parentId = "b5a")
        stars.create(id = "other", content = "unrelated root", now = 2002L)

        val depthById = buildMap {
            ids.forEachIndexed { index, id -> put(id, index) }
            put("b5a", 6)
            put("b5a1", 7)
        }
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE TABLE _delete_order (seq INTEGER PRIMARY KEY AUTOINCREMENT, star_id TEXT NOT NULL)",
        )
        sqlite.execSQL(
            "CREATE TRIGGER _log_star_delete AFTER DELETE ON stars " +
                "BEGIN INSERT INTO _delete_order(star_id) VALUES (OLD.id); END",
        )

        assertEquals(23, stars.deleteStar("n0", StarDeleteMode.CASCADE_SUBTREE, 9000L))

        val order = sqlite.query("SELECT star_id FROM _delete_order ORDER BY seq").use { c ->
            buildList {
                while (c.moveToNext()) add(c.getString(0))
            }
        }
        assertEquals(depthById.keys, order.toSet())
        assertEquals("n20", order.first())
        assertEquals("n0", order.last())
        val depths = order.map { depthById.getValue(it) }
        for (index in 1 until depths.size) {
            assertTrue("Delete depths must be non-increasing, got $depths", depths[index] <= depths[index - 1])
            assertTrue("Layers must be deleted completely one layer at a time, got $depths", depths[index] >= depths[index - 1] - 1)
        }
        val position = order.withIndex().associate { it.value to it.index }
        val parentAfterChild = listOf(
            "n1" to "n0",
            "n5" to "n4",
            "n20" to "n19",
            "b5a" to "n5",
            "b5a1" to "b5a",
        )
        for ((childId, parentId) in parentAfterChild) {
            assertTrue(
                "Parent $parentId must be deleted after child $childId; order=$order",
                position.getValue(parentId) > position.getValue(childId),
            )
        }

        assertNotNull(stars.getById("other"))
        assertEquals(listOf("other"), stars.getAll().map { it.id })
    }

    @Test
    fun deleteCascade_fromMiddleSubtree_removesOnlyDescendants() = runBlocking {
        chain(4)
        assertEquals(3, stars.deleteStar("n2", StarDeleteMode.CASCADE_SUBTREE, 7000L))
        assertEquals(listOf("n0", "n1"), stars.getAll().map { it.id })
        val n1 = stars.getById("n1")!!
        assertEquals("n0", n1.parentId)
        assertEquals(1, n1.version)
        assertEquals(1001L, n1.updatedAt)
        assertNull(stars.getById("n2"))
        assertNull(stars.getById("n3"))
        assertNull(stars.getById("n4"))
    }

    @Test
    fun moveStar_existingCycleNotContainingMovedStar_isRejectedBeforeAnyWrite() = runBlocking {
        stars.create(id = "x", content = "mover", now = 100L)
        stars.create(id = "a", content = "cycle a", now = 101L)
        stars.create(id = "b", content = "cycle b", now = 102L)
        // Pre-existing cycle a <-> b that does not include x. Walking ancestors
        // of the target must stop on the second visit to `a` (visited-set branch).
        db.starDao().updateParentForMove("a", "b", 200L)
        db.starDao().updateParentForMove("b", "a", 201L)
        val beforeX = stars.getById("x")!!

        val failure = runCatching { stars.moveStar("x", "a", 500L) }.exceptionOrNull()
        assertTrue("Expected CycleDetectedException from pre-existing cycle, got $failure", failure is CycleDetectedException)
        assertEquals(beforeX, stars.getById("x"))
        assertNull(stars.getById("x")?.parentId)
        assertEquals("b", stars.getById("a")?.parentId)
        assertEquals("a", stars.getById("b")?.parentId)
    }

    @Test
    fun deleteCascade_midwayFailure_rollsBackEveryDelete() = runBlocking {
        val ids = chain(5)
        stars.create(id = "other", content = "unrelated", now = 900L)
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE TRIGGER _abort_delete_n3 BEFORE DELETE ON stars " +
                "WHEN OLD.id = 'n3' BEGIN SELECT RAISE(ABORT, 'injected mid-cascade failure'); END",
        )

        val failure = runCatching { stars.deleteStar("n0", StarDeleteMode.CASCADE_SUBTREE, 9000L) }.exceptionOrNull()
        val error: Throwable = failure ?: error("Expected the injected SQLite abort to surface")
        assertTrue(
            "Expected injected message in $error",
            generateSequence(error) { it.cause }.any { it.message?.contains("injected mid-cascade failure") == true },
        )

        // The trigger aborts while deleting n3, after n5 and n4 had already been
        // deleted by earlier statements. @Transaction must roll the whole set back.
        assertEquals((ids + "other").toSet(), stars.getAll().map { it.id }.toSet())
        ids.forEachIndexed { index, id ->
            val star = stars.getById(id)!!
            assertEquals("row $id must survive with its original content", "depth $index", star.content)
            assertEquals("row $id must roll back its version", 1, star.version)
            assertEquals("row $id must roll back updated_at", 1000L + index, star.updatedAt)
        }
        assertEquals("other", stars.getById("other")?.id)
        assertEquals(1, stars.getById("other")?.version)
    }
}
