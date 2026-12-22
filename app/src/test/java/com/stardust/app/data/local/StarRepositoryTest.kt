package com.stardust.app.data.local

import android.app.Application
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.newTestDatabase
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.FocusRepository
import com.stardust.app.data.repository.StarDeleteMode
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
class StarRepositoryTest {
    private lateinit var db: StardustDatabase
    private lateinit var stars: StarRepository
    private lateinit var categories: CategoryRepository
    private lateinit var focus: FocusRepository

    @Before
    fun setUp() {
        db = newTestDatabase()
        stars = StarRepository(db)
        categories = CategoryRepository(db)
        focus = FocusRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun emptyDatabase_hasNoRowsInAnyTable() = runBlocking {
        assertTrue(stars.getAll().isEmpty())
        assertTrue(stars.observeAll().first().isEmpty())
        assertTrue(categories.getAll().isEmpty())
        assertTrue(focus.getAll().isEmpty())
    }

    @Test
    fun create_initializesVersionTimestampsAndLandedAt() = runBlocking {
        val raw = stars.create(id = "raw", content = "未落地的星 🌱", now = 100L)
        assertEquals(1, raw.version)
        assertEquals(100L, raw.createdAt)
        assertEquals(100L, raw.updatedAt)
        assertEquals(100L, raw.lastInteractedAt)
        assertNull(raw.landedAt)
        assertEquals(StarStatus.RAW, raw.status)
        assertEquals(StarEntity.DEFAULT_ATTACHMENT_META_JSON, raw.attachmentMetaJson)
        assertEquals(raw, stars.getById("raw"))

        val landed = stars.create(
            id = "landed",
            content = "已落地",
            now = 200L,
            status = StarStatus.LANDED,
        )
        assertEquals(StarStatus.LANDED, landed.status)
        assertEquals(200L, landed.landedAt)
        assertEquals(1, landed.version)
        assertEquals(landed, stars.getById("landed"))
    }

    @Test
    fun edits_bumpVersionUpdatedAtAndLastInteractedAt() = runBlocking {
        categories.create(id = "c1", name = "日常碎想", colorHex = "#DFC088", now = 10L)
        stars.create(id = "literary", content = "alpha", now = 100L)

        val edited = stars.updateContent("literary", "beta", 200L)!!
        assertEquals("beta", edited.content)
        assertEquals(2, edited.version)
        assertEquals(200L, edited.updatedAt)
        assertEquals(200L, edited.lastInteractedAt)
        assertEquals(100L, edited.createdAt)

        val categorized = stars.setCategory("literary", "c1", 300L)!!
        assertEquals("c1", categorized.categoryId)
        assertEquals(3, categorized.version)
        assertEquals(300L, categorized.updatedAt)
        assertEquals(300L, categorized.lastInteractedAt)

        val named = stars.setConstellationName("literary", "织女·\"银\"", 400L)!!
        assertEquals("织女·\"银\"", named.constellationName)
        assertEquals(4, named.version)
        assertEquals(400L, named.updatedAt)
        assertEquals(400L, named.lastInteractedAt)

        val unnamed = stars.setConstellationName("literary", null, 500L)!!
        assertNull(unnamed.constellationName)
        assertEquals(5, unnamed.version)
        assertEquals(500L, unnamed.updatedAt)
        assertEquals(500L, unnamed.lastInteractedAt)

        val dragged = stars.setPosition("literary", 12.5, -4.25, isManualPos = true, now = 600L)!!
        assertEquals(12.5, dragged.posX, 0.0)
        assertEquals(-4.25, dragged.posY, 0.0)
        assertTrue(dragged.isManualPos)
        assertEquals(6, dragged.version)
        assertEquals(600L, dragged.updatedAt)
        assertEquals(600L, dragged.lastInteractedAt)

        val autoPlaced = stars.setPosition("literary", 0.0, 0.0, isManualPos = false, now = 700L)!!
        assertFalse(autoPlaced.isManualPos)
        assertEquals(0.0, autoPlaced.posX, 0.0)
        assertEquals(7, autoPlaced.version)
        assertEquals(700L, autoPlaced.updatedAt)
        assertEquals(700L, autoPlaced.lastInteractedAt)

        val uncategorized = stars.setCategory("literary", null, 800L)!!
        assertNull(uncategorized.categoryId)
        assertEquals(8, uncategorized.version)
        assertEquals(800L, uncategorized.updatedAt)
        assertEquals(100L, uncategorized.createdAt)
    }

    @Test
    fun statusLifecycle_landedAtIsSetOnceAndClearedWhenLeavingLanded() = runBlocking {
        stars.create(id = "s", content = "状态", now = 100L)

        val incubating = stars.setStatus("s", StarStatus.INCUBATING, 200L)!!
        assertEquals(StarStatus.INCUBATING, incubating.status)
        assertEquals(2, incubating.version)
        assertNull(incubating.landedAt)
        assertEquals(200L, incubating.updatedAt)
        assertEquals(200L, incubating.lastInteractedAt)

        val landed = stars.setStatus("s", StarStatus.LANDED, 300L)!!
        assertEquals(StarStatus.LANDED, landed.status)
        assertEquals(3, landed.version)
        assertEquals(300L, landed.landedAt)
        assertEquals(300L, landed.updatedAt)

        val stillLanded = stars.setStatus("s", StarStatus.LANDED, 350L)!!
        assertEquals(4, stillLanded.version)
        assertEquals("First landing timestamp is retained while already LANDED", 300L, stillLanded.landedAt)
        assertEquals(350L, stillLanded.updatedAt)
        assertEquals(350L, stillLanded.lastInteractedAt)

        val rolledBack = stars.setStatus("s", StarStatus.RAW, 400L)!!
        assertEquals(StarStatus.RAW, rolledBack.status)
        assertEquals(5, rolledBack.version)
        assertNull("Leaving LANDED must clear landed_at", rolledBack.landedAt)
        assertEquals(400L, rolledBack.updatedAt)
        assertEquals(400L, rolledBack.lastInteractedAt)

        val landedAgain = stars.setStatus("s", StarStatus.LANDED, 500L)!!
        assertEquals(6, landedAgain.version)
        assertEquals("A fresh landing records a fresh landed_at", 500L, landedAgain.landedAt)
    }

    @Test
    fun pureReignite_onlyTouchesLastInteractedAt() = runBlocking {
        stars.create(id = "s", content = "复燃", now = 100L)
        stars.setStatus("s", StarStatus.INCUBATING, 200L)
        stars.setStatus("s", StarStatus.LANDED, 300L)
        val before = stars.getById("s")!!
        assertEquals(3, before.version)

        assertTrue(stars.reignite("s", 9000L))

        val after = stars.getById("s")!!
        assertEquals(9000L, after.lastInteractedAt)
        assertEquals(before.copy(lastInteractedAt = 9000L), after)
        assertEquals("pure reignite must not move updated_at", 300L, after.updatedAt)
        assertEquals("pure reignite must not move version", 3, after.version)
        assertEquals(300L, after.landedAt)

        assertFalse(stars.reignite("ghost", 9000L))
    }

    @Test
    fun missingStar_writesReportNothingWasChanged() = runBlocking {
        assertNull(stars.updateContent("ghost", "x", 100L))
        assertNull(stars.setCategory("ghost", null, 100L))
        assertNull(stars.setStatus("ghost", StarStatus.LANDED, 100L))
        assertNull(stars.setConstellationName("ghost", "x", 100L))
        assertNull(stars.setPosition("ghost", 1.0, 2.0, true, 100L))
        assertFalse(stars.reignite("ghost", 100L))
        assertNull(stars.moveStar("ghost", null, 100L))
        assertEquals(0, stars.deleteStar("ghost", StarDeleteMode.REPARENT_CHILDREN, 100L))
        assertEquals(0, stars.deleteStar("ghost", StarDeleteMode.CASCADE_SUBTREE, 100L))
        assertTrue(stars.getAll().isEmpty())
    }

    @Test
    fun unicodeEmojiNewlinesQuotesBackslashes_roundTripExactly() = runBlocking {
        val content = "第一行 🌌✨\n第二行：汉字 / かな / 한글 — “弯引号” 'single' \"double\" \\ backslash\n" +
            "👩‍👩‍👧‍👦\t'); DROP TABLE stars; --"
        val created = stars.create(id = "s1", content = content, now = 100L)
        assertEquals(content, created.content)
        assertEquals(content, stars.getById("s1")?.content)

        val updatedText = "更新 ✍️\n\"第二版\" 'x' \\ okay — 末尾"
        val updated = stars.updateContent("s1", updatedText, 200L)!!
        assertEquals(updatedText, updated.content)
        assertEquals(updatedText, stars.getById("s1")?.content)
        assertEquals("the parameterised payload must not drop the stars table", listOf("s1"), stars.getAll().map { it.id })

        val constellation = "北冕·\"星\"🌙\n二号"
        val renamed = stars.setConstellationName("s1", constellation, 300L)!!
        assertEquals(constellation, renamed.constellationName)
        assertEquals(constellation, stars.getById("s1")?.constellationName)
        assertNull(stars.setConstellationName("s1", null, 400L)?.constellationName)
    }

    @Test
    fun observeAll_emitsCurrentRowsAfterWrite() = runBlocking {
        assertTrue(stars.observeAll().first().isEmpty())
        stars.create(id = "s1", content = "一", now = 100L)
        val rows = stars.observeAll().first()
        assertNotNull(rows.singleOrNull())
        assertEquals("s1", rows.single().id)
    }
}
