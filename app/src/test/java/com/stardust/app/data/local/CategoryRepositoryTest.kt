package com.stardust.app.data.local

import android.app.Application
import com.stardust.app.data.isForeignKeyViolation
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.newTestDatabase
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.FocusRepository
import com.stardust.app.data.repository.StarRepository
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CategoryRepositoryTest {
    private lateinit var db: StardustDatabase
    private lateinit var categories: CategoryRepository
    private lateinit var stars: StarRepository
    private lateinit var focus: FocusRepository

    @Before
    fun setUp() {
        db = newTestDatabase()
        categories = CategoryRepository(db)
        stars = StarRepository(db)
        focus = FocusRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun categoryCrud_ordersBySortOrderThenCreationAndUpdatesFields() = runBlocking {
        categories.create(id = "c2", name = "B", colorHex = "#8AB4C8", now = 200L, sortOrder = 2)
        categories.create(id = "c1", name = "A", colorHex = "#DFC088", now = 100L, sortOrder = 1)
        categories.create(id = "c3", name = "C", colorHex = "#A699C2", now = 300L, sortOrder = 1)
        assertEquals(listOf("c1", "c3", "c2"), categories.getAll().map { it.id })

        assertTrue(categories.update("c1", name = "A2", colorHex = "#8BAEA2", sortOrder = 3))
        val c1 = categories.getById("c1")!!
        assertEquals("A2", c1.name)
        assertEquals("#8BAEA2", c1.colorHex)
        assertEquals(3, c1.sortOrder)
        assertEquals(100L, c1.createdAt)
        assertEquals(listOf("c3", "c2", "c1"), categories.getAll().map { it.id })
        assertFalse(categories.update("ghost", "x", "#000000", 0))
    }

    @Test
    fun deleteCategory_detachesStarsAndScrubsFocusSessions_withoutDeletingStars() = runBlocking {
        categories.create(id = "c1", name = "日常碎想", colorHex = "#DFC088", now = 10L, sortOrder = 1)
        categories.create(id = "c2", name = "项目开发", colorHex = "#8AB4C8", now = 20L, sortOrder = 2)
        val parent = stars.create(id = "a", content = "父星", now = 100L, categoryId = "c1")
        val child = stars.create(id = "b", content = "子星", now = 101L, parentId = "a", categoryId = "c1")
        val otherCategoryStar = stars.create(id = "d", content = "别类星", now = 102L, categoryId = "c2")
        val uncategorizedStar = stars.create(id = "e", content = "无类星", now = 103L)

        val f1 = FocusSessionEntity(
            id = "f1",
            startedAt = 1000L,
            endedAt = 1600L,
            plannedMinutes = 25,
            actualMinutes = 25,
            completed = true,
            focusCategoryId = "c1",
            starsCreatedCount = 2,
            airplaneModeAtStart = true,
        )
        val f2 = FocusSessionEntity(
            id = "f2",
            startedAt = 2000L,
            plannedMinutes = 15,
            focusCategoryId = "c2",
        )
        val f3 = FocusSessionEntity(id = "f3", startedAt = 3000L, plannedMinutes = 45)
        focus.insert(f1)
        focus.insert(f2)
        focus.insert(f3)

        assertTrue(categories.deleteCategory("c1", now = 5000L))
        assertNull(categories.getById("c1"))
        assertNotNull(categories.getById("c2"))

        val parentAfter = stars.getById("a")!!
        assertNull(parentAfter.categoryId)
        assertEquals(2, parentAfter.version)
        assertEquals(5000L, parentAfter.updatedAt)
        assertEquals(100L, parentAfter.createdAt)
        assertEquals("cascade detach must not touch last_interacted_at", 100L, parentAfter.lastInteractedAt)
        assertEquals("父星", parentAfter.content)
        assertEquals(parent.copy(categoryId = null, updatedAt = 5000L, version = 2), parentAfter)

        val childAfter = stars.getById("b")!!
        assertNull(childAfter.categoryId)
        assertEquals("a", childAfter.parentId)
        assertEquals(2, childAfter.version)
        assertEquals(5000L, childAfter.updatedAt)
        assertEquals(101L, childAfter.lastInteractedAt)
        assertEquals(child.copy(categoryId = null, updatedAt = 5000L, version = 2), childAfter)

        assertEquals(otherCategoryStar, stars.getById("d"))
        assertEquals(uncategorizedStar, stars.getById("e"))
        assertEquals(4, stars.getAll().size)

        assertEquals(f1.copy(focusCategoryId = null), focus.getById("f1"))
        assertNull("focus_sessions.focus_category_id must be scrubbed", focus.getById("f1")?.focusCategoryId)
        assertEquals(f2, focus.getById("f2"))
        assertEquals(f3, focus.getById("f3"))
        assertEquals(3, focus.getAll().size)

        assertFalse("deleting an already absent category is a no-op", categories.deleteCategory("c1", 6000L))
        assertFalse(categories.deleteCategory("ghost", 6000L))
        assertEquals(4, stars.getAll().size)
    }

    @Test
    fun rawCategoryDelete_withReferencingStar_isRejectedUntilExplicitDetach() = runBlocking {
        categories.create(id = "c1", name = "分类", colorHex = "#DFC088", now = 10L)
        stars.create(id = "s1", content = "星", now = 100L, categoryId = "c1")

        val failure = runCatching { db.categoryDao().deleteById("c1") }.exceptionOrNull()
        assertNotNull("Raw category DELETE must hit NO ACTION while a star references it", failure)
        assertTrue("Expected SQLite FK violation, got $failure", failure!!.isForeignKeyViolation())
        assertNotNull(categories.getById("c1"))
        assertEquals("c1", stars.getById("s1")?.categoryId)

        assertTrue(categories.deleteCategory("c1", now = 500L))
        assertNull(stars.getById("s1")?.categoryId)
        assertEquals(2, stars.getById("s1")?.version)
    }

    @Test
    fun focusSessions_roundTripAllFieldsAndOrderNewestFirst() = runBlocking {
        val first = FocusSessionEntity(
            id = "f1",
            startedAt = 1000L,
            endedAt = 1600L,
            plannedMinutes = 25,
            actualMinutes = 24,
            completed = true,
            focusCategoryId = "c1",
            starsCreatedCount = 3,
            airplaneModeAtStart = true,
        )
        val second = FocusSessionEntity(
            id = "f2",
            startedAt = 2000L,
            plannedMinutes = 15,
        )
        focus.insert(first)
        focus.insert(second)

        assertEquals(first, focus.getById("f1"))
        assertEquals(second, focus.getById("f2"))
        assertEquals(listOf("f2", "f1"), focus.getAll().map { it.id })
        assertEquals(2, focus.observeAll().first().size)
    }
}
