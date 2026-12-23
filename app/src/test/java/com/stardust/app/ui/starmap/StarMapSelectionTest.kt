package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import com.stardust.app.data.local.entity.StarEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for branch highlight, outline order and the 48dp hit target. */
class StarMapSelectionTest {
    private fun star(
        id: String,
        parentId: String? = null,
        x: Double = 0.0,
        y: Double = 0.0,
        createdAt: Long = 1_000L,
    ): StarEntity = StarEntity(
        id = id,
        content = "内容 $id",
        parentId = parentId,
        posX = x,
        posY = y,
        isManualPos = true,
        createdAt = createdAt,
        updatedAt = createdAt,
        lastInteractedAt = createdAt,
    )

    private fun snapshot(vararg stars: StarEntity) =
        StarRenderSnapshot.build(stars.toList(), nowMillis = 10_000L)

    @Test
    fun branchIds_includeAncestorsAndWholeSubtree_butNotSiblings() {
        val snap = snapshot(
            star("root"),
            star("a", "root"),
            star("a1", "a"),
            star("a2", "a"),
            star("a21", "a2"),
            star("b", "root"),
            star("b1", "b"),
            star("other"),
        )
        assertEquals(setOf("root", "a", "a1", "a2", "a21"), snap.branchIdsFor("a"))
        assertEquals(setOf("root", "b", "b1"), snap.branchIdsFor("b"))
        assertEquals(
            "selecting a root highlights its whole tree but not unrelated roots",
            setOf("root", "a", "a1", "a2", "a21", "b", "b1"),
            snap.branchIdsFor("root"),
        )
        assertTrue(snap.branchIdsFor(null).isEmpty())
        assertTrue(snap.branchIdsFor("ghost").isEmpty())
    }

    @Test
    fun branchIds_handleADeepChainIteratively() {
        val stars = (0 until 40).map { i ->
            star("n$i", if (i == 0) null else "n${i - 1}")
        }
        val snap = snapshot(*stars.toTypedArray())
        val expected = stars.map { it.id }.toSet()
        assertEquals(expected, snap.branchIdsFor("n39"))
        assertEquals(expected, snap.branchIdsFor("n0"))
    }

    @Test
    fun outlineRows_arePreOrderAndDepthsAreRelativeToTheRoot() {
        val snap = snapshot(
            star("root"),
            star("a", "root"),
            star("a1", "a"),
            star("a2", "a"),
            star("b", "root"),
            star("b1", "b"),
        )
        val rows = snap.outlineRowsFor("root")
        assertEquals(listOf("root", "a", "a1", "a2", "b", "b1"), rows.map { it.id })
        assertEquals(listOf(0, 1, 2, 2, 1, 2), rows.map { it.depth })
        assertTrue(rows.first { it.id == "a" }.hasChildren)
        assertFalse(rows.first { it.id == "a1" }.hasChildren)

        val subtree = snap.outlineRowsFor("a")
        assertEquals(listOf("a", "a1", "a2"), subtree.map { it.id })
        assertEquals(listOf(0, 1, 1), subtree.map { it.depth })
        assertTrue(snap.outlineRowsFor("ghost").isEmpty())
    }

    @Test
    fun outlineRows_handleA20LevelChainWithoutRecursion() {
        val stars = (0 until 21).map { i ->
            star("n$i", if (i == 0) null else "n${i - 1}")
        }
        val rows = snapshot(*stars.toTypedArray()).outlineRowsFor("n0")
        assertEquals(21, rows.size)
        assertEquals((0..20).toList(), rows.map { it.depth })
        assertEquals("n20", rows.last().id)
    }

    @Test
    fun hitTest_givesEveryStarAtLeastA48dpTarget_andPicksTheNearest() {
        val snap = snapshot(
            star("s", x = 100.0, y = 100.0),
            star("far", x = 300.0, y = 300.0),
        )
        val density = 3f
        val viewport = StarMapViewport()
        val center = Offset(100f * density, 100f * density)

        assertEquals("s", snap.hitTestStar(center, viewport, density))
        // Exactly 24dp from the centre is still inside the 48dp target.
        assertEquals("s", snap.hitTestStar(center + Offset(24f * density, 0f), viewport, density))
        // 24.5dp is just outside the guaranteed target.
        assertNull(snap.hitTestStar(center + Offset(24.5f * density, 0f), viewport, density))
        // A neighbour 200dp away cannot steal the hit.
        assertEquals("s", snap.hitTestStar(center + Offset(10f, 0f), viewport, density))
        assertNull(snap.hitTestStar(Offset(-500f, -500f), viewport, density))
    }

    @Test
    fun hitTest_isScreenSpaceSoViewportTransformsMoveTheHotZone() {
        val snap = snapshot(star("s", x = 100.0, y = 100.0))
        val density = 3f
        val viewport = StarMapViewport(offset = Offset(50f, -20f), scale = 2f)
        val screenCenter = StarMapViewportPolicy.worldToScreen(
            StarRenderPoint(100f * density, 100f * density),
            viewport,
        )
        assertEquals(Offset(650f, 580f), screenCenter)
        assertEquals("s", snap.hitTestStar(screenCenter, viewport, density))
        assertNull(snap.hitTestStar(Offset(300f, 300f), viewport, density))
    }
}
