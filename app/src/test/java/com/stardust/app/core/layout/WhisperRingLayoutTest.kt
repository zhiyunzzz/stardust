package com.stardust.app.core.layout

import com.stardust.app.data.local.entity.StarEntity
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the whisper outer-ring auto layout. */
class WhisperRingLayoutTest {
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

    private fun corePoints(n: Int): List<StarLayoutPoint> =
        (0 until n).map { StarLayoutPoint(40f + it * 3f, -20f + it * 2f) }

    @Test
    fun bounds_areDerivedFromNonWhisperCentroidAndCoreRadius() {
        val core = listOf(
            StarLayoutPoint(-10f, 0f),
            StarLayoutPoint(30f, 0f),
            StarLayoutPoint(10f, 20f),
        )
        val b = WhisperRingLayout.bounds(core)!!
        assertEquals(10f, b.centroidX, 1e-4f)
        assertEquals(20f / 3f, b.centroidY, 1e-4f)
        val maxDist = core.maxOf { hypot((it.x - b.centroidX).toDouble(), (it.y - b.centroidY).toDouble()) }
        assertEquals((maxDist + WhisperRingLayout.CORE_GLYPH_RADIUS_DP).toFloat(), b.coreRadiusDp, 1e-4f)
        assertEquals(
            maxOf(b.coreRadiusDp + WhisperRingLayout.MIN_CLEARANCE_DP, b.coreRadiusDp * WhisperRingLayout.INNER_FACTOR),
            b.innerRadiusDp,
            1e-4f,
        )
        assertEquals(
            maxOf(b.innerRadiusDp + WhisperRingLayout.MIN_BAND_DP, b.coreRadiusDp * WhisperRingLayout.OUTER_FACTOR),
            b.outerRadiusDp,
            1e-4f,
        )
        assertTrue(b.innerRadiusDp > b.coreRadiusDp)
        assertTrue(b.outerRadiusDp > b.innerRadiusDp)
    }

    @Test
    fun autoWhispers_landInsideRingAroundCentroid_andAvoidTheCentre() {
        val core = corePoints(6)
        val b = WhisperRingLayout.bounds(core)!!
        val ids = (0 until 20).map { "w$it" }
        val placed = WhisperRingLayout.place(core, emptyList(), ids)
        assertEquals(ids.toSet(), placed.keys)
        assertEquals(ids.size, placed.values.toSet().size)
        for (p in placed.values) {
            val d = hypot((p.x - b.centroidX).toDouble(), (p.y - b.centroidY).toDouble()).toFloat()
            assertTrue("radius $d out of [${b.innerRadiusDp}, ${b.outerRadiusDp}]", d >= b.innerRadiusDp - 1e-2f && d <= b.outerRadiusDp + 1e-2f)
            assertTrue(d > b.coreRadiusDp)
        }
    }

    @Test
    fun emptyCore_fallsBackToOrigin() {
        val placed = WhisperRingLayout.place(emptyList(), emptyList(), listOf("a", "b"))
        assertEquals(StarLayoutPoint(0f, 0f), placed["a"])
        assertEquals(StarLayoutPoint(0f, 0f), placed["b"])
        assertEquals(null, WhisperRingLayout.bounds(emptyList()))
    }

    @Test
    fun prefersLowDensitySectors() {
        // Ten core stars stacked along the +X ray of the centroid (centroid
        // sits at y=0, stars share the same y) so the first angular sector
        // (0..30°) is saturated; the first automatic whispers must not land
        // in that dense sector.
        val core = (1..10).map { StarLayoutPoint(100f + it * 6f, 0f) }
        val b = WhisperRingLayout.bounds(core)!!
        val placed = WhisperRingLayout.place(core, emptyList(), listOf("w0", "w1", "w2"))
        val span = 2.0 * Math.PI / WhisperRingLayout.SECTOR_COUNT
        for (p in placed.values) {
            var angle = Math.atan2((p.y - b.centroidY).toDouble(), (p.x - b.centroidX).toDouble())
            if (angle < 0) angle += 2.0 * Math.PI
            val sector = kotlin.math.floor(angle / span).toInt()
            assertNotEquals("whisper $p landed in the saturated east sector", 0, sector)
        }
    }

    @Test
    fun manualWhispers_areCountedAsDensityButNeverMoved() {
        val core = listOf(StarLayoutPoint(0f, 0f), StarLayoutPoint(40f, 0f), StarLayoutPoint(0f, 40f))
        val manual = StarLayoutPoint(300f, 300f)
        val placed = WhisperRingLayout.place(core, listOf(manual), listOf("w0"))
        assertTrue(placed.containsKey("w0"))
        assertEquals(1, placed.size)
    }

    @Test
    fun farCentroid_isClampedIntoVisibleWorld() {
        // Huge manual pins push the core far beyond the visible box.
        val core = listOf(StarLayoutPoint(-2000f, 0f), StarLayoutPoint(3000f, 0f))
        val placed = WhisperRingLayout.place(core, emptyList(), (0 until 24).map { "w$it" })
        for (p in placed.values) {
            assertTrue(kotlin.math.abs(p.x) <= WhisperRingLayout.VISIBLE_WORLD_HALF_WIDTH_DP + 1e-3f)
            assertTrue(kotlin.math.abs(p.y) <= WhisperRingLayout.VISIBLE_WORLD_HALF_HEIGHT_DP + 1e-3f)
        }
    }

    @Test
    fun layout_movesOnlyAutoWhispers_andStrictlyRespectsManualPositions() {
        val stars = listOf(
            star("a", 1L),
            star("b", 2L),
            star("wAuto", 3L),
            star("wManual", 4L, manual = true, x = 77.0, y = -33.0),
            star("mNormal", 5L, manual = true, x = -50.0, y = 15.0),
        )
        val plain = StarAutoLayout.layout(stars)
        val withWhisper = StarAutoLayout.layout(stars, whisperIds = setOf("wAuto", "wManual"))

        // Non-whisper positions are unchanged; manual whisper keeps its stored position.
        assertEquals(plain["a"], withWhisper["a"])
        assertEquals(plain["b"], withWhisper["b"])
        assertEquals(plain["mNormal"], withWhisper["mNormal"])
        assertEquals(StarLayoutPoint(77f, -33f), withWhisper["wManual"])
        // The auto whisper leaves its old core slot and lands on the ring.
        assertNotEquals(plain["wAuto"], withWhisper["wAuto"])
        val b = WhisperRingLayout.bounds(listOf(plain.getValue("a"), plain.getValue("b"), plain.getValue("mNormal")))!!
        val p = withWhisper.getValue("wAuto")
        val d = hypot((p.x - b.centroidX).toDouble(), (p.y - b.centroidY).toDouble()).toFloat()
        assertTrue("auto whisper radius $d outside [${b.innerRadiusDp}, ${b.outerRadiusDp}]", d >= b.innerRadiusDp - 1e-2f && d <= b.outerRadiusDp + 1e-2f)
        // Deterministic regardless of input order.
        assertEquals(withWhisper, StarAutoLayout.layout(stars.reversed(), whisperIds = setOf("wAuto", "wManual")))
    }

    @Test
    fun autoWhisper_withOnlyWhispersInLibrary_fallsBackToOrigin() {
        val stars = listOf(star("w1", 1L), star("w2", 2L))
        val layout = StarAutoLayout.layout(stars, whisperIds = setOf("w1", "w2"))
        assertEquals(StarLayoutPoint(0f, 0f), layout["w1"])
        assertEquals(StarLayoutPoint(0f, 0f), layout["w2"])
    }

    @Test
    fun manualOnlyWhisper_isNeverReplacedByFallback() {
        val stars = listOf(star("w1", 1L, manual = true, x = 12.0, y = -8.0))
        val layout = StarAutoLayout.layout(stars, whisperIds = setOf("w1"))
        assertEquals(StarLayoutPoint(12f, -8f), layout["w1"])
    }
}
