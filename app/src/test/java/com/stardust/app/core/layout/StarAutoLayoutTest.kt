package com.stardust.app.core.layout

import com.stardust.app.data.local.entity.StarEntity
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the deterministic golden-angle auto layout. */
class StarAutoLayoutTest {
    private fun star(
        id: String,
        createdAt: Long,
        manual: Boolean = false,
        x: Double = 0.0,
        y: Double = 0.0,
    ): StarEntity = StarEntity(
        id = id,
        content = "内容 $id",
        posX = x,
        posY = y,
        isManualPos = manual,
        createdAt = createdAt,
        updatedAt = createdAt,
        lastInteractedAt = createdAt,
    )

    @Test
    fun positionFor_zeroIsTheCalmInnerRing_andSlotsSpiralOutDeterministically() {
        val first = StarAutoLayout.positionFor(0)
        assertEquals(26f * kotlin.math.cos(0.6f), first.x, 1e-3f)
        assertEquals(26f * kotlin.math.sin(0.6f), first.y, 1e-3f)

        val points = (0 until 40).map { StarAutoLayout.positionFor(it) }
        val rounded = points.map { "${it.x.toInt()}:${it.y.toInt()}" }
        assertEquals("golden-angle slots must not collide", 40, rounded.toSet().size)
        val radius = kotlin.math.sqrt(first.x * first.x + first.y * first.y)
        assertEquals(StarAutoLayout.INNER_RADIUS_DP, radius, 1e-3f)
        assertTrue(StarAutoLayout.positionFor(39).x != first.x)
    }

    @Test
    fun manualStarsKeepStoredPosition_butStillHoldTheirSlot() {
        val manual = star("manual", createdAt = 1L, manual = true, x = 123.5, y = -45.25)
        val autoA = star("autoA", createdAt = 2L)
        val autoB = star("autoB", createdAt = 3L)
        val layout = StarAutoLayout.layout(listOf(autoB, manual, autoA))

        assertEquals(StarLayoutPoint(123.5f, -45.25f), layout.getValue("manual"))
        assertEquals(StarAutoLayout.positionFor(1), layout.getValue("autoA"))
        assertEquals(StarAutoLayout.positionFor(2), layout.getValue("autoB"))
        assertNotEquals(layout.getValue("manual"), layout.getValue("autoA"))
    }

    @Test
    fun pinningOneStar_doesNotReshuffleOtherAutoStars_andUnpinningRestoresItsSlot() {
        val stars = listOf(
            star("a", createdAt = 1L),
            star("b", createdAt = 2L),
            star("c", createdAt = 3L),
        )
        val before = StarAutoLayout.layout(stars)

        val pinned = StarAutoLayout.layout(
            stars.map { if (it.id == "b") it.copy(isManualPos = true, posX = 77.0, posY = -12.5) else it },
        )
        assertEquals(before.getValue("a"), pinned.getValue("a"))
        assertEquals(before.getValue("c"), pinned.getValue("c"))
        assertEquals(StarLayoutPoint(77f, -12.5f), pinned.getValue("b"))

        val unpinned = StarAutoLayout.layout(
            stars.map { if (it.id == "b") it.copy(isManualPos = false) else it },
        )
        assertEquals(before, unpinned)
        assertEquals(StarAutoLayout.positionFor(1), unpinned.getValue("b"))
    }

    @Test
    fun deletingAStar_removesItsSlot_keepsCreatedOrderDeterministic() {
        val all = listOf(
            star("a", createdAt = 1L),
            star("b", createdAt = 2L),
            star("c", createdAt = 3L),
            star("d", createdAt = 4L),
        )
        val withoutB = StarAutoLayout.layout(all.filter { it.id != "b" })
        assertEquals(StarAutoLayout.positionFor(0), withoutB.getValue("a"))
        assertEquals(StarAutoLayout.positionFor(1), withoutB.getValue("c"))
        assertEquals(StarAutoLayout.positionFor(2), withoutB.getValue("d"))
    }

    @Test
    fun threeHundredStars_haveAHealthyMinimumNeighbourDistance() {
        val points = (0 until 300).map { StarAutoLayout.positionFor(it) }
        var minDistance = Float.MAX_VALUE
        for (i in points.indices) {
            for (j in i + 1 until points.size) {
                val dx = points[i].x - points[j].x
                val dy = points[i].y - points[j].y
                val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                if (distance < minDistance) minDistance = distance
            }
        }
        assertTrue("nearest of 300 golden-angle slots was $minDistance dp", minDistance >= 20f)
    }

    @Test
    fun layout_isInputOrderIndependent_andScalesToHundredsOfStars() {
        val stars = (0 until 300).map { i -> star("s$i", createdAt = 10_000L - i) }
        val forward = StarAutoLayout.layout(stars)
        val shuffled = StarAutoLayout.layout(stars.shuffled(java.util.Random(42)))
        assertEquals(forward, shuffled)
        assertEquals(300, forward.values.toSet().size)

        val last = StarAutoLayout.positionFor(299)
        val expectedRadius = 26f + 24f * kotlin.math.sqrt(299f)
        assertEquals(expectedRadius, kotlin.math.sqrt(last.x * last.x + last.y * last.y), 1e-2f)
        assertTrue(abs(last.x) <= expectedRadius + 1e-2f)
    }

    @Test
    fun nextAutoPosition_isExactlyTheNextFreeSlot() {
        val stars = listOf(
            star("manual", createdAt = 1L, manual = true, x = 10.0, y = 10.0),
            star("a", createdAt = 2L),
            star("b", createdAt = 3L),
        )
        assertEquals(StarAutoLayout.positionFor(3), StarAutoLayout.nextAutoPosition(stars))
    }
}
