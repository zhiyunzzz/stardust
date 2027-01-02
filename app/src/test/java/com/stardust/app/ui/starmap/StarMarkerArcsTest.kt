package com.stardust.app.ui.starmap

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.stardust.app.core.status.StarStatusIcon
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.theme.DeepSpacePalette
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.nightVisionStarColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for dual-page marker arcs, emphasis interpolation and motif divergence. */
class StarMarkerArcsTest {
    private val now = 10L * 24L * 60L * 60L * 1000L

    @Test
    fun upperAndLowerArcs_areExactVerticalMirrorsOnSharedRadius() {
        assertEquals(-134f, StarMarkerArcs.UPPER_START_ANGLE_DEG, 1e-4f)
        assertEquals(88f, StarMarkerArcs.UPPER_SWEEP_ANGLE_DEG, 1e-4f)
        assertEquals(46f, StarMarkerArcs.LOWER_START_ANGLE_DEG, 1e-4f)
        assertEquals(88f, StarMarkerArcs.LOWER_SWEEP_ANGLE_DEG, 1e-4f)

        assertEquals(
            StarMarkerArcs.UPPER_START_ANGLE_DEG + StarMarkerArcs.UPPER_SWEEP_ANGLE_DEG / 2f,
            -90f,
            1e-4f,
        )
        assertEquals(
            StarMarkerArcs.LOWER_START_ANGLE_DEG + StarMarkerArcs.LOWER_SWEEP_ANGLE_DEG / 2f,
            90f,
            1e-4f,
        )
        // Shared radius outside glyph (3.25dp gap on both pages).
        assertEquals(12.5f, StarMarkerArcs.markerRadiusPx(glyphRadiusPx = 6f, densityPx = 2f), 1e-4f)
    }

    @Test
    fun lowerArcAngles_sweepSymmetricallyAndClampToUnitInterval() {
        val (zeroStart, zeroSweep) = StarMarkerArcs.lowerArcAngles(-0.5f)
        assertEquals(90f, zeroStart, 1e-4f)
        assertEquals(0f, zeroSweep, 1e-4f)

        val (halfStart, halfSweep) = StarMarkerArcs.lowerArcAngles(0.5f)
        assertEquals(68f, halfStart, 1e-4f)
        assertEquals(44f, halfSweep, 1e-4f)

        val (fullStart, fullSweep) = StarMarkerArcs.lowerArcAngles(1.4f)
        assertEquals(StarMarkerArcs.LOWER_START_ANGLE_DEG, fullStart, 1e-4f)
        assertEquals(StarMarkerArcs.LOWER_SWEEP_ANGLE_DEG, fullSweep, 1e-4f)
    }

    @Test
    fun strokeWidthWorldPx_respectsHairlineOnePxAndHalfDpFloor() {
        // At 1x density, 1px beats 0.5dp.
        assertEquals(1f, StarMarkerArcs.strokeWidthWorldPx(hairlinePx = 1f, densityPx = 1f, scale = 1f), 1e-4f)
        // At 3x density, 0.5dp (1.5px) beats 1px.
        assertEquals(1.5f, StarMarkerArcs.strokeWidthWorldPx(hairlinePx = 1f, densityPx = 3f, scale = 1f), 1e-4f)
        // Zoomed out to 0.5x, world width doubles to stay 1.5 screen px.
        assertEquals(3f, StarMarkerArcs.strokeWidthWorldPx(hairlinePx = 1f, densityPx = 3f, scale = 0.5f), 1e-4f)
    }

    @Test
    fun motifColorFor_mapsThroughNightVisionWithoutAffectingDayPalette() {
        assertColorEquals(StarMarkerArcs.MOTIF_COLOR, StarMarkerArcs.motifColorFor(DeepSpacePalette))

        val nightMapped = nightVisionStarColor(StarMarkerArcs.MOTIF_COLOR)
        val nightResult = StarMarkerArcs.motifColorFor(NightVisionPalette)
        assertColorEquals(nightMapped, nightResult)
        assertTrue(nightResult.red > nightResult.green && nightResult.red > nightResult.blue)

        val midPalette = DeepSpacePalette.copy(starNightBlend = 0.5f)
        assertColorEquals(
            lerp(StarMarkerArcs.MOTIF_COLOR, nightMapped, 0.5f),
            StarMarkerArcs.motifColorFor(midPalette),
        )
    }

    @Test
    fun emphasisRules_dimAtIdle_brightenSelectedBranch_andResonatePeerMotifs() {
        val branch = setOf("root", "child")
        val peers = setOf("peer-motif")

        // Idle focus backdrop stays dimmed.
        assertEquals(
            0.28f,
            StarMarkerArcs.resolveStarEmphasis("root", branch, peers, 0f, idleAlpha = 0.28f, unselectedAlpha = 0.18f, peerMotifAlpha = 0.76f),
            1e-4f,
        )
        assertEquals(
            0.28f,
            StarMarkerArcs.resolveEdgeEmphasis(edgeSelected = true, hasSelection = true, selectionProgress = 0f, idleAlpha = 0.28f, unselectedAlpha = 0.16f),
            1e-4f,
        )

        // Halfway monotonic reveal.
        assertEquals(
            0.64f,
            StarMarkerArcs.resolveStarEmphasis("root", branch, peers, 0.5f, idleAlpha = 0.28f, unselectedAlpha = 0.18f, peerMotifAlpha = 0.76f),
            1e-4f,
        )

        // Fully selected: branch -> 1.0, peer motif -> 0.76, unrelated -> 0.18, unrelated edge -> 0.16.
        assertEquals(
            1f,
            StarMarkerArcs.resolveStarEmphasis("child", branch, peers, 1f, idleAlpha = 0.28f, unselectedAlpha = 0.18f, peerMotifAlpha = 0.76f),
            1e-4f,
        )
        assertEquals(
            0.76f,
            StarMarkerArcs.resolveStarEmphasis("peer-motif", branch, peers, 1f, idleAlpha = 0.28f, unselectedAlpha = 0.18f, peerMotifAlpha = 0.76f),
            1e-4f,
        )
        assertEquals(
            0.18f,
            StarMarkerArcs.resolveStarEmphasis("other", branch, peers, 1f, idleAlpha = 0.28f, unselectedAlpha = 0.18f, peerMotifAlpha = 0.76f),
            1e-4f,
        )
        assertEquals(
            1f,
            StarMarkerArcs.resolveEdgeEmphasis(edgeSelected = true, hasSelection = true, selectionProgress = 1f, idleAlpha = 0.28f, unselectedAlpha = 0.16f),
            1e-4f,
        )
        assertEquals(
            0.16f,
            StarMarkerArcs.resolveEdgeEmphasis(edgeSelected = false, hasSelection = true, selectionProgress = 1f, idleAlpha = 0.28f, unselectedAlpha = 0.16f),
            1e-4f,
        )
    }

    @Test
    fun buildStarMapScene_andDivergenceIds_wireMotifMarksAndPeerResonance() {
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("m1", 0f, 0f),
                star("c1", 20f, 0f, parent = "m1"),
                star("m2", 50f, 0f),
                star("other", 80f, 0f),
            ),
            now,
        )
        val motifIds = setOf("m1", "m2", "deleted-id")
        val scene = buildStarMapScene(
            snapshot = snapshot,
            categories = emptyList(),
            palette = DeepSpacePalette,
            densityPx = 1f,
            motifIds = motifIds,
        )
        val byId = scene.stars.associateBy { it.node.id }
        assertTrue(byId.getValue("m1").isMotif)
        assertNotNull(byId.getValue("m1").motifColor)
        assertColorEquals(StarMarkerArcs.MOTIF_COLOR, byId.getValue("m1").motifColor!!)
        assertFalse(byId.getValue("c1").isMotif)
        assertNull(byId.getValue("c1").motifColor)

        val motifSel = snapshot.divergenceIdsFor("m1", motifIds)
        assertEquals(setOf("m1", "c1"), motifSel.branchIds)
        assertEquals(setOf("m2"), motifSel.peerMotifIds)

        val nonMotifSel = snapshot.divergenceIdsFor("c1", motifIds)
        assertEquals(setOf("m1", "c1"), nonMotifSel.branchIds)
        assertEquals(emptySet<String>(), nonMotifSel.peerMotifIds)

        val emptySel = snapshot.divergenceIdsFor(null, motifIds)
        assertEquals(emptySet<String>(), emptySel.branchIds)
        assertEquals(emptySet<String>(), emptySel.peerMotifIds)
    }

    @Test
    fun buildStarMapScene_statusArcOptIn_isColourIndependentAndDefaultsOff() {
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("raw", 0f, 0f),
                star("incubating", 20f, 0f, status = StarStatus.INCUBATING),
                star("landed", 40f, 0f, status = StarStatus.LANDED),
            ),
            now,
        )
        val defaultScene = buildStarMapScene(
            snapshot = snapshot,
            categories = emptyList(),
            palette = DeepSpacePalette,
            densityPx = 1f,
            statusIcons = mapOf(
                StarStatus.RAW to StarStatusIcon.DOT,
                StarStatus.INCUBATING to StarStatusIcon.SPARK_4,
                StarStatus.LANDED to StarStatusIcon.HEXAGRAM,
            ),
        )
        assertTrue(defaultScene.stars.all { !it.showStatusArc })
        assertTrue(defaultScene.stars.all { it.statusColor == null })

        val enabledScene = buildStarMapScene(
            snapshot = snapshot,
            categories = emptyList(),
            palette = DeepSpacePalette,
            densityPx = 1f,
            statusIcons = mapOf(
                StarStatus.RAW to StarStatusIcon.DOT,
                StarStatus.INCUBATING to StarStatusIcon.SPARK_4,
                StarStatus.LANDED to StarStatusIcon.HEXAGRAM,
            ),
            showStatusArcs = true,
        )
        assertTrue(enabledScene.stars.all { it.showStatusArc })
        assertTrue(enabledScene.stars.all { it.statusColor == null })
    }

    @Test
    fun buildStarMapScene_motherAndMotifIds_shareTheLowerArc() {
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("motif", 0f, 0f),
                star("mother", 20f, 0f),
                star("plain", 40f, 0f),
            ),
            now,
        )
        val scene = buildStarMapScene(
            snapshot = snapshot,
            categories = emptyList(),
            palette = NightVisionPalette,
            densityPx = 1f,
            motifIds = setOf("motif"),
            motherIds = setOf("mother"),
        )
        val byId = scene.stars.associateBy { it.node.id }
        val nightInk = StarMarkerArcs.motifColorFor(NightVisionPalette)
        for (id in listOf("motif", "mother")) {
            assertTrue(byId.getValue(id).isMotif)
            assertColorEquals(nightInk, byId.getValue(id).motifColor!!)
        }
        assertFalse(byId.getValue("plain").isMotif)
        assertNull(byId.getValue("plain").motifColor)
    }

    @Test
    fun whisperVisual_demotesFillAndMarkerStrokeWithSharedContract() {
        val baseStrokeWidth = 1.5f
        assertEquals(0.55f, StarWhisperVisual.alpha(1f, isWhisper = true), 1e-4f)
        assertEquals(
            baseStrokeWidth * 0.72f,
            StarWhisperVisual.strokeWidth(baseStrokeWidth, isWhisper = true),
            1e-4f,
        )
        assertEquals(1f, StarWhisperVisual.alpha(1f, isWhisper = false), 1e-4f)
        assertEquals(
            baseStrokeWidth,
            StarWhisperVisual.strokeWidth(baseStrokeWidth, isWhisper = false),
            1e-4f,
        )
    }

    private fun star(
        id: String,
        x: Float,
        y: Float,
        parent: String? = null,
        status: StarStatus = StarStatus.RAW,
    ) = StarEntity(
        id = id,
        content = id,
        parentId = parent,
        posX = x.toDouble(),
        posY = y.toDouble(),
        isManualPos = true,
        status = status,
        createdAt = 1L,
        updatedAt = 1L,
        lastInteractedAt = now,
    )

    private fun assertColorEquals(expected: Color, actual: Color, delta: Float = 1e-4f) {
        assertEquals(expected.red, actual.red, delta)
        assertEquals(expected.green, actual.green, delta)
        assertEquals(expected.blue, actual.blue, delta)
        assertEquals(expected.alpha, actual.alpha, delta)
    }
}
