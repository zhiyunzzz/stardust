package com.stardust.app.data.local

import android.app.Application
import com.stardust.app.data.newTestDatabase
import com.stardust.app.data.repository.CategoryRepository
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

/**
 * Debug-only seeded sandbox against real SQLite: 50/150 stars are inserted as
 * one replaceable set, clearing never touches user stars/categories, and a
 * user star parented under a debug star is re-attached to the nearest
 * non-debug ancestor without violating the RESTRICT parent FK.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StarDebugSeedTest {
    private lateinit var db: StardustDatabase
    private lateinit var stars: StarRepository
    private lateinit var categories: CategoryRepository

    @Before
    fun setUp() {
        db = newTestDatabase()
        stars = StarRepository(db)
        categories = CategoryRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun seed50_thenClear_removesOnlyDebugRows_andKeepsCategory() = runBlocking {
        categories.create("c1", "项目开发", "#8AB4C8", now = 100L)
        stars.create("user-star", "用户自己的星", now = 200L)

        val seeded = stars.seedDebugStars(
            count = 50,
            now = 1_000_000L,
            seed = 42L,
            categoryIds = listOf("c1"),
        )
        assertEquals(50, seeded.size)
        assertTrue(seeded.all { it.isDebugSeed })
        assertEquals(51, stars.getAll().size)
        assertEquals(50, stars.getAll().count { it.categoryId == "c1" })
        assertEquals(2, stars.getAll().count { it.constellationName != null })

        val cleared = stars.clearDebugSeedStars(now = 2_000_000L)
        assertEquals(50, cleared)
        assertEquals(listOf("user-star"), stars.getAll().map { it.id })
        assertEquals("clearing debug rows never deletes categories", 1, categories.getAll().size)
        assertNotNull(stars.getById("user-star"))
        assertEquals("second clear is a no-op", 0, stars.clearDebugSeedStars(now = 3_000_000L))
    }

    @Test
    fun seedingAgain_replacesThePreviousDebugSet() = runBlocking {
        stars.seedDebugStars(50, now = 1_000_000L, seed = 1L, categoryIds = emptyList())
        val second = stars.seedDebugStars(150, now = 2_000_000L, seed = 2L, categoryIds = emptyList())
        val all = stars.getAll()
        assertEquals(150, all.size)
        assertEquals(150, second.map { it.id }.toSet().size)
        assertEquals(second.map { it.id }.toSet(), all.map { it.id }.toSet())
        assertTrue(all.all { it.isDebugSeed && it.id.startsWith("debug-") })
        assertEquals(150, stars.clearDebugSeedStars(now = 3_000_000L))
        assertTrue(stars.getAll().isEmpty())
    }

    @Test
    fun clearDebugSeed_reattachesUserChildToNearestNonDebugAncestor() = runBlocking {
        stars.create("u-root", "用户根", now = 100L)
        val seeded = stars.seedDebugStars(
            count = 50,
            now = 1_000_000L,
            seed = 7L,
            categoryIds = emptyList(),
        )
        val debugRoot = seeded.first { it.parentId == null }
        val childrenByParent = seeded.groupBy { it.parentId }
        val debugLeaf = seeded.first { r -> childrenByParent[r.id].isNullOrEmpty() }

        // Put a debug root under the user's root, then hang a user star from a
        // debug leaf; the user star must survive and land on the user root.
        stars.moveStar(debugRoot.id, "u-root", now = 1_100_000L)
        stars.create("u-child", "用户子星", now = 1_200_000L, parentId = debugLeaf.id)
        val before = stars.getById("u-child")!!
        assertEquals(debugLeaf.id, before.parentId)

        val cleared = stars.clearDebugSeedStars(now = 2_000_000L)
        assertEquals(50, cleared)
        assertEquals(setOf("u-root", "u-child"), stars.getAll().map { it.id }.toSet())
        val child = stars.getById("u-child")!!
        assertEquals("re-attached to nearest non-debug ancestor", "u-root", child.parentId)
        assertEquals("re-attach goes through the regular forward-only bump", before.version + 1, child.version)
        assertEquals(2_000_000L, child.updatedAt)
        assertEquals("content survives untouched", "用户子星", child.content)
        val root = stars.getById("u-root")!!
        assertNull(root.parentId)
        assertEquals("root itself was not a child of a debug row", 1, root.version)
    }
}
