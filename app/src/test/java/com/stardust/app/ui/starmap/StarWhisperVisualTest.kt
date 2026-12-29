package com.stardust.app.ui.starmap

import androidx.compose.ui.graphics.Color
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.ui.theme.DeepSpacePalette
import com.stardust.app.ui.theme.NightVisionPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for whisper role visuals: flag, alpha, stroke weight, no colour/link changes. */
class StarWhisperVisualTest {
    private val now = 10L * 24L * 60L * 60L * 1000L
    private val whisper = "whisper"
    private val mother = "mother"
    private val normal = "normal"

    private fun star(id: String, parent: String? = null): StarEntity = StarEntity(
        id = id,
        content = id,
        parentId = parent,
        posX = if (id == whisper) 0.0 else 40.0,
        posY = if (id == whisper) 0.0 else 20.0,
        isManualPos = true,
        createdAt = 1L,
        updatedAt = 1L,
        lastInteractedAt = 1L,
    )

    private fun snapshot() = StarRenderSnapshot.build(
        listOf(
            star(whisper),
            star(mother, parent = whisper),
            star(normal, parent = mother),
        ),
        now,
    )

    @Test
    fun whisperFactors_areFlatMultipliersWithinBounds() {
        assertEquals(0.55f, StarWhisperVisual.ALPHA_FACTOR, 0f)
        assertEquals(0.72f, StarWhisperVisual.STROKE_FACTOR, 0f)
        assertEquals(0.55f, StarWhisperVisual.alpha(1f, isWhisper = true), 1e-5f)
        assertEquals(0.44f, StarWhisperVisual.alpha(0.8f, isWhisper = true), 1e-5f)
        assertEquals(1f, StarWhisperVisual.alpha(3f, isWhisper = false), 0f)
        assertEquals(0.55f, StarWhisperVisual.alpha(5f, isWhisper = true), 0f)
        assertEquals(1.44f, StarWhisperVisual.strokeWidth(2f, isWhisper = true), 1e-5f)
        assertEquals(2f, StarWhisperVisual.strokeWidth(2f, isWhisper = false), 0f)
    }

    @Test
    fun scene_marksOnlyWhisperStars_andKeepsColourAndLinksUnchanged() {
        val snap = snapshot()
        for (palette in listOf(DeepSpacePalette, NightVisionPalette)) {
            val base = buildStarMapScene(
                snapshot = snap,
                categories = emptyList(),
                palette = palette,
                densityPx = 2f,
                statusColors = mapOf(com.stardust.app.data.local.entity.StarStatus.RAW to Color(0xFF8AB4C8)),
                motifIds = setOf(mother, whisper),
            )
            val demoted = buildStarMapScene(
                snapshot = snap,
                categories = emptyList(),
                palette = palette,
                densityPx = 2f,
                statusColors = mapOf(com.stardust.app.data.local.entity.StarStatus.RAW to Color(0xFF8AB4C8)),
                motifIds = setOf(mother, whisper),
                whisperIds = setOf(whisper),
            )
            val baseById = base.stars.associateBy { it.node.id }
            val demotedById = demoted.stars.associateBy { it.node.id }
            assertTrue(demotedById.getValue(whisper).isWhisper)
            assertFalse(demotedById.getValue(mother).isWhisper)
            assertFalse(demotedById.getValue(normal).isWhisper)
            // The flag is the only glyph change: colour (including night mapping), radius,
            // motif arc and status colour are all preserved for drawStarGlyph to demote.
            assertEquals(baseById.getValue(whisper), demotedById.getValue(whisper).copy(isWhisper = false))
            assertEquals(baseById.getValue(mother), demotedById.getValue(mother))
            assertEquals(baseById.getValue(normal), demotedById.getValue(normal))
            if (palette === NightVisionPalette) {
                val color = demotedById.getValue(whisper).color
                assertTrue("night vision remains red-dominant", color.red > color.green && color.red > color.blue)
            }
            // Constellation links are never dimmed or thinned by the whisper role.
            assertEquals(base.edges.size, demoted.edges.size)
            base.edges.zip(demoted.edges).forEach { (before, after) ->
                assertEquals(before.parentId, after.parentId)
                assertEquals(before.childId, after.childId)
                assertEquals(before.widthPx, after.widthPx, 0f)
                assertEquals(before.baseAlpha, after.baseAlpha, 0f)
                assertEquals(before.highlightAlpha, after.highlightAlpha, 0f)
                assertEquals(before.from, after.from)
                assertEquals(before.to, after.to)
            }
        }
    }

    @Test
    fun nightVisionColour_isTheSameMappingWithOrWithoutWhisperRole() {
        val snap = snapshot()
        val without = buildStarMapScene(snap, emptyList(), NightVisionPalette, densityPx = 1f)
            .stars.associateBy { it.node.id }.getValue(whisper)
        val with = buildStarMapScene(
            snap,
            emptyList(),
            NightVisionPalette,
            densityPx = 1f,
            whisperIds = setOf(whisper),
        ).stars.associateBy { it.node.id }.getValue(whisper)
        assertEquals(without.color, with.color)
        assertTrue(with.isWhisper)
        // No new colours or glow-like state are introduced: the glyph keeps its exact palette.
        assertEquals(without.copy(isWhisper = true), with)
    }
}
