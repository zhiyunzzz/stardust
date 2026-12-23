package com.stardust.app.ui.list

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarExplorerPolicyTest {
    private fun star(
        id: String,
        created: Long,
        content: String = id,
        last: Long = created,
        parent: String? = null,
        category: String? = null,
        status: StarStatus = StarStatus.RAW,
        constellation: String? = null,
    ) = StarEntity(
        id = id,
        content = content,
        categoryId = category,
        parentId = parent,
        constellationName = constellation,
        status = status,
        createdAt = created,
        updatedAt = created,
        lastInteractedAt = last,
    )

    private val categories = listOf(
        CategoryEntity(id = "c1", name = "工作", colorHex = "#DFC088", sortOrder = 0, createdAt = 1),
        CategoryEntity(id = "c2", name = "生活", colorHex = "#B8A1FF", sortOrder = 1, createdAt = 2),
    )

    private val stars = listOf(
        star("s1", 10, "Alpha 星云", category = "c1", constellation = "猎户"),
        star("s2", 20, "beta", category = "c2", status = StarStatus.INCUBATING),
        star("s3", 30, "gamma", status = StarStatus.LANDED),
        star("s4", 40, "delta", category = "c1", constellation = "alpha-锚点"),
        star("s5", 50, "x", category = "c2"),
    )

    @Test
    fun filter_coversSearchCategoryStatusAndHideLanded() {
        fun ids(query: StarExplorerQuery) =
            StarExplorerPolicy.filter(stars, categories, query).map { it.id }

        assertEquals(listOf("s1", "s4"), ids(StarExplorerQuery(search = "  alpha ")))
        assertEquals(listOf("s1", "s4"), ids(StarExplorerQuery(search = "工作")))
        assertEquals(listOf("s2", "s5"), ids(StarExplorerQuery(search = "生活")))
        assertEquals(listOf("s3"), ids(StarExplorerQuery(category = StarCategoryFilter.Uncategorized)))
        assertEquals(listOf("s2", "s5"), ids(StarExplorerQuery(category = StarCategoryFilter.One("c2"))))
        assertEquals(listOf("s1", "s4", "s5"), ids(StarExplorerQuery(statuses = setOf(StarStatus.RAW))))
        assertEquals(
            listOf("s2", "s3"),
            ids(StarExplorerQuery(statuses = setOf(StarStatus.INCUBATING, StarStatus.LANDED))),
        )
        assertEquals(listOf("s1", "s2", "s4", "s5"), ids(StarExplorerQuery(hideLanded = true)))
        assertTrue(ids(StarExplorerQuery(search = "no-such-star")).isEmpty())
    }

    @Test
    fun timeline_ordersByLastInteracted_thenCreatedDesc_thenIdAsc() {
        val rows = StarExplorerPolicy.timeline(
            stars = listOf(
                star("b", created = 50, last = 100),
                star("a", created = 50, last = 100),
                star("c", created = 60, last = 100),
                star("d", created = 10, last = 200),
                star("old", created = 90, last = 1),
            ),
            categories = emptyList(),
            query = StarExplorerQuery(),
        )
        assertEquals(listOf("d", "c", "a", "b", "old"), rows.map { it.star.id })
        assertTrue(rows.all { it.depth == 0 && !it.hasChildren && !it.collapsed })
    }

    @Test
    fun forest_keepsChronologicalSiblingOrder_andOnlyCollapsesDescendants() {
        val tree = listOf(
            star("r2", 2),
            star("r1", 1),
            star("c2", 4, parent = "r1"),
            star("g1", 5, parent = "c1"),
            star("c1", 3, parent = "r1"),
        )
        fun rows(collapsed: Set<String>) = StarExplorerPolicy.forest(
            stars = tree,
            categories = emptyList(),
            query = StarExplorerQuery(),
            collapsed = collapsed,
        )

        val expanded = rows(emptySet())
        assertEquals(listOf("r1", "c1", "g1", "c2", "r2"), expanded.map { it.star.id })
        assertEquals(listOf(0, 1, 2, 1, 0), expanded.map { it.depth })
        assertEquals(listOf(true, true, false, false, false), expanded.map { it.hasChildren })

        val rootFolded = rows(setOf("r1"))
        assertEquals(listOf("r1", "r2"), rootFolded.map { it.star.id })
        assertEquals(listOf(0, 0), rootFolded.map { it.depth })
        assertTrue(rootFolded.first().collapsed)
        assertFalse(rootFolded.last().hasChildren)

        val childFolded = rows(setOf("c1"))
        assertEquals(listOf("r1", "c1", "c2", "r2"), childFolded.map { it.star.id })
        assertTrue(childFolded[1].collapsed)
        assertTrue(childFolded[1].hasChildren)
    }

    @Test
    fun forest_promotesOrphansAndEscapesLegacyCyclesWithoutDuplicates() {
        val weird = listOf(
            star("orphan", 1, parent = "missing"),
            star("self", 2, parent = "self"),
            star("a", 3, parent = "b"),
            star("b", 4, parent = "a"),
            star("child", 5, parent = "a"),
        )
        val rows = StarExplorerPolicy.forest(weird, emptyList(), StarExplorerQuery(), emptySet())
        assertEquals(setOf("orphan", "self", "a", "b", "child"), rows.map { it.star.id }.toSet())
        assertEquals(weird.size, rows.size)
        assertEquals(0, rows.first { it.star.id == "orphan" }.depth)
        assertEquals(0, rows.first { it.star.id == "self" }.depth)
        assertTrue(rows.first { it.star.id == "child" }.depth >= 1)
    }

    @Test
    fun forest_filteredOutParentBecomesRoot() {
        val rows = StarExplorerPolicy.forest(
            stars = listOf(
                star("root", 1, category = "c1"),
                star("child", 2, parent = "root", category = "c2"),
            ),
            categories = emptyList(),
            query = StarExplorerQuery(category = StarCategoryFilter.One("c2")),
            collapsed = emptySet(),
        )
        assertEquals(listOf("child"), rows.map { it.star.id })
        assertEquals(0, rows.single().depth)
        assertFalse(rows.single().hasChildren)
    }

    @Test
    fun pickRandom_isNullForEmpty_andAlwaysPicksFromInput() {
        assertNull(StarExplorerPolicy.pickRandom(emptyList()))
        val random = Random(7)
        val ids = stars.map { it.id }.toSet()
        repeat(20) {
            val picked = StarExplorerPolicy.pickRandom(stars, random)
            assertTrue(picked != null && picked.id in ids)
        }
    }
}
