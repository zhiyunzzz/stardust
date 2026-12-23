package com.stardust.app.core.debug

import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.starmap.StarRenderSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class DebugSeedPlannerTest {
    private val now = 1_800_000_000_000L

    @Test
    fun plan50_buildsFourLevelForestWithNamedRootsAndDimLeaves() {
        val rows = DebugSeedPlanner.plan(50, now, seed = 7L, categoryIds = listOf("c1", "c2"))
        assertEquals(50, rows.size)
        assertTrue(rows.all { it.isDebugSeed })
        assertEquals(50, rows.map { it.id }.toSet().size)
        assertTrue(rows.all { it.id.startsWith("debug-") })
        assertTrue(rows.all { it.categoryId == "c1" || it.categoryId == "c2" })
        assertTrue(rows.all { it.version == 1 && !it.isManualPos && it.posX == 0.0 && it.posY == 0.0 })

        val depth = HashMap<String, Int>()
        val byId = rows.associateBy { it.id }
        for (row in rows) {
            var cursor = row
            var d = 0
            val seen = HashSet<String>()
            while (cursor.parentId != null) {
                assertTrue("parent must precede child in insertion order", depth.containsKey(cursor.parentId))
                assertTrue(seen.add(cursor.id))
                cursor = byId[cursor.parentId] ?: error("missing parent ${cursor.parentId}")
                d++
                assertTrue("depth must stay within 3", d <= DebugSeedPlanner.MAX_DEPTH)
            }
            depth[row.id] = d
        }
        assertEquals(5, depth.values.count { it == 0 })
        assertEquals(10, depth.values.count { it == 1 })
        assertEquals(15, depth.values.count { it == 2 })
        assertEquals(20, depth.values.count { it == 3 })

        val named = rows.filter { it.constellationName != null }
        assertEquals(2, named.size)
        assertEquals(listOf("造数星群 · 北辰", "造数星群 · 南箕"), named.map { it.constellationName })
        val childIndex = rows.groupBy { it.parentId }
        fun descendantCount(id: String): Int {
            var total = 0
            val queue = ArrayDeque<String>()
            queue.addAll(childIndex[id].orEmpty().map { it.id })
            while (queue.isNotEmpty()) {
                val next = queue.removeFirst()
                total++
                queue.addAll(childIndex[next].orEmpty().map { it.id })
            }
            return total
        }
        assertTrue("named roots must be Lv.2+ (n >= 3)", named.all { descendantCount(it.id) >= 3 })

        assertTrue(rows.filter { depth[it.id] == 3 }.all { it.status == StarStatus.RAW })
        assertTrue(rows.filter { depth[it.id] == 0 }.all { it.status == StarStatus.LANDED && it.landedAt == it.createdAt })
        assertTrue(rows.filter { it.status == StarStatus.LANDED }.all { it.landedAt == it.createdAt })
        assertTrue(rows.filter { it.status != StarStatus.LANDED }.all { it.landedAt == null })

        val dimmed = StarRenderSnapshot.build(rows, now).nodes.count { it.isDimmed }
        val expectedDimmed = rows.count { r ->
            depth[r.id] == 3 && r.status == StarStatus.RAW && now - r.lastInteractedAt > 30L * 24 * 60 * 60 * 1000
        }
        assertEquals(5, expectedDimmed)
        assertEquals(expectedDimmed, dimmed)
    }

    @Test
    fun plan150_hasTenRootsAndEightyLeaves_withTwentyDimLeaves() {
        val rows = DebugSeedPlanner.plan(150, now, seed = 11L, categoryIds = emptyList())
        assertEquals(150, rows.size)
        assertTrue(rows.all { it.isDebugSeed })
        val childCounts = rows.groupingBy { it.parentId }.eachCount()
        val roots = rows.filter { it.parentId == null }
        assertEquals(10, roots.size)
        // Every depth-0/1/2 node received at least one child by construction
        // (10 roots + 20 level-1 + 40 level-2), so only level-3 nodes are leaves.
        assertEquals(70, rows.count { it.id in childCounts && childCounts[it.id]!! >= 1 })
        val leaves = rows.filter { it.id !in childCounts }
        assertEquals(80, leaves.size)
        assertTrue(rows.all { it.categoryId == null })
        val dimmed = StarRenderSnapshot.build(rows, now).nodes.count { it.isDimmed }
        assertEquals(20, dimmed)
        val span = DebugSeedPlanner.SPAN_DAYS * 24L * 60L * 60L * 1000L
        assertTrue(rows.all { it.createdAt in (now - span - 120_000L)..now })
        assertTrue(rows.all { it.updatedAt <= now && it.lastInteractedAt <= now && it.createdAt <= now })
        assertTrue(rows.all { it.createdAt <= it.updatedAt })
    }

    @Test
    fun plan_isDeterministicForSameSeed_andChangesWithAnotherSeed() {
        val a = DebugSeedPlanner.plan(50, now, seed = 99L, categoryIds = listOf("c1"))
        val b = DebugSeedPlanner.plan(50, now, seed = 99L, categoryIds = listOf("c1"))
        assertEquals(a, b)
        val c = DebugSeedPlanner.plan(50, now, seed = 100L, categoryIds = listOf("c1"))
        // Ids embed the seed, so compare the structural parent shape instead.
        assertNotEquals(parentShape(a), parentShape(c))
    }

    private fun parentShape(rows: List<com.stardust.app.data.local.entity.StarEntity>): List<Int?> {
        val index = rows.withIndex().associate { (i, row) -> row.id to i }
        return rows.map { row -> row.parentId?.let { index.getValue(it) } }
    }

    @Test
    fun plan_ignoresBlankCategoriesAndRejectsUnsupportedCounts() {
        val blank = DebugSeedPlanner.plan(50, now, seed = 1L, categoryIds = listOf(" ", ""))
        assertTrue(blank.all { it.categoryId == null })
        val oneCategory = DebugSeedPlanner.plan(50, now, seed = 1L, categoryIds = listOf("c1"))
        assertTrue(oneCategory.all { it.categoryId == "c1" })
        for (count in listOf(0, 1, 49, 51, 100, 151)) {
            assertThrows(IllegalArgumentException::class.java) {
                DebugSeedPlanner.plan(count, now, seed = 1L, categoryIds = emptyList())
            }
        }
        assertNull(blank.first().parentId)
    }
}
