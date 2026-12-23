package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.theme.DeepSpacePalette
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.nightVisionStarColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for colour resolution and density-scaled scene building. */
class StarMapSceneTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 10L * day
    private val blueHex = "#8AB4C8"
    private val blue = Color(0xFF8AB4C8)
    private val categories = listOf(
        CategoryEntity(id = "dev", name = "项目开发", colorHex = blueHex, createdAt = 1),
        CategoryEntity(id = "bad", name = "坏色值", colorHex = "not-a-colour", createdAt = 2),
    )

    @Test
    fun parseCategoryColorHex_acceptsRgbAndArgb_andRejectsMalformedInput() {
        assertColorEquals(Color(0xFFDFC088), parseCategoryColorHex("#DFC088")!!)
        assertColorEquals(Color(0xFFDFC088), parseCategoryColorHex("  DFC088 ")!!)
        assertColorEquals(Color(0xFFDFC088), parseCategoryColorHex("#dfc088")!!)
        val translucent = parseCategoryColorHex("#80DFC088")
        assertNotNull(translucent)
        assertEquals(0x80 / 255f, translucent!!.alpha, 1e-4f)
        assertColorEquals(Color(0x80DFC088), translucent)

        assertNull(parseCategoryColorHex("#abc"))
        assertNull(parseCategoryColorHex("#GGGGGG"))
        assertNull(parseCategoryColorHex("#1234567"))
        assertNull(parseCategoryColorHex(""))
    }

    @Test
    fun categoryColorMap_skipsMalformedRowsAndKeepsGoodOnes() {
        val map = categoryColorMap(categories)
        assertEquals(setOf("dev"), map.keys)
        assertColorEquals(blue, map.getValue("dev"))
    }

    @Test
    fun starColorFor_fallsBackToSilverThenMapsThroughRedVision() {
        val map = categoryColorMap(categories)
        assertColorEquals(StarSpectrum.Uncategorized, starColorFor(null, map, DeepSpacePalette))
        assertColorEquals(StarSpectrum.Uncategorized, starColorFor("missing", map, DeepSpacePalette))
        assertColorEquals(blue, starColorFor("dev", map, DeepSpacePalette))

        val night = starColorFor("dev", map, NightVisionPalette)
        assertColorEquals(nightVisionStarColor(blue), night)
        assertTrue("night vision must be a red-dominant palette", night.red > night.green && night.red > night.blue)
    }

    @Test
    fun emptySnapshot_buildsAnEmptyScene() {
        val scene = buildStarMapScene(
            StarRenderSnapshot.build(emptyList(), now),
            categories,
            DeepSpacePalette,
            densityPx = 3f,
        )
        assertTrue(scene.stars.isEmpty())
        assertTrue(scene.edges.isEmpty())
        assertTrue(scene.labels.isEmpty())
    }

    @Test
    fun buildStarMapScene_scalesWorldPositionsAndBuildsEdgesAndLabels() {
        val stars = listOf(
            star("r", x = 10f, y = 20f, category = "dev", constellation = "织女座"),
            star("a", x = 40f, y = 20f, parent = "r"),
            star("b", x = 10f, y = 60f, parent = "r"),
            star("c", x = 40f, y = 60f, parent = "r"),
        )
        val snapshot = StarRenderSnapshot.build(stars, now)
        assertEquals(3, snapshot.byId.getValue("r").descendantCount)
        assertEquals(StarRenderSnapshot.coreRadiusDpFor(3), snapshot.byId.getValue("r").coreRadiusDp, 1e-6f)

        val scene = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = 2f)
        assertEquals(snapshot.nodes.map { it.id }, scene.stars.map { it.node.id })
        val byId = scene.stars.associateBy { it.node.id }
        assertEquals(Offset(20f, 40f), byId.getValue("r").world)
        assertEquals(Offset(80f, 40f), byId.getValue("a").world)
        assertEquals(Offset(20f, 120f), byId.getValue("b").world)
        assertEquals(Offset(80f, 120f), byId.getValue("c").world)

        assertColorEquals(blue, byId.getValue("r").color)
        assertColorEquals(StarSpectrum.Uncategorized, byId.getValue("a").color)
        assertColorEquals(lerp(blue, Color(0xFFF4F7FC), 0.58f), byId.getValue("r").coreColor)

        assertNotNull(byId.getValue("r").outerHalo)
        assertNotNull(byId.getValue("r").innerHalo)
        assertTrue(byId.getValue("r").breathPeriodSeconds in 2.5f..4.5f)
        assertTrue(byId.getValue("r").orbitPeriodSeconds in 8f..12f)

        assertEquals(
            setOf(
                Offset(20f, 40f) to Offset(80f, 40f),
                Offset(20f, 40f) to Offset(20f, 120f),
                Offset(20f, 40f) to Offset(80f, 120f),
            ),
            scene.edges.map { it.from to it.to }.toSet(),
        )
        assertTrue(scene.edges.all { it.widthPx >= 1f })
        assertEquals(1.5f, scene.edges.first().widthPx, 1e-3f)

        val label = scene.labels.single()
        assertEquals("织女座", label.text)
        assertEquals(Offset(50f, 80f), label.world)
    }

    @Test
    fun buildStarMapScene_usesRedVisionColoursForEveryGlyph() {
        val snapshot = StarRenderSnapshot.build(
            listOf(star("r", x = 0f, y = 0f, category = "dev")),
            now,
        )
        val scene = buildStarMapScene(snapshot, categories, NightVisionPalette, densityPx = 1f)
        assertColorEquals(nightVisionStarColor(blue), scene.stars.single().color)
    }

    @Test
    fun stableUnit_isDeterministicAndBounded() {
        assertEquals(stableUnit("r:breath"), stableUnit("r:breath"))
        for (key in listOf("r:breath", "a:orbit-phase", "b:orbit-period", "")) {
            val value = stableUnit(key)
            assertTrue("stableUnit($key) = $value", value >= 0f && value < 1f)
        }
        assertFalse(stableUnit("r:breath") == stableUnit("r:orbit-phase") && stableUnit("r:breath") == 0f)
    }

    @Test
    fun statusOrnaments_coreMixesAndAlphaBudgets_matchDesignSystem() {
        assertEquals(StarOrnament.NONE, StarStatus.RAW.ornament())
        assertEquals(StarOrnament.DASHED_RING_AND_ORBIT, StarStatus.INCUBATING.ornament())
        assertEquals(StarOrnament.SOLID_RING_AND_SPIKES, StarStatus.LANDED.ornament())
        assertEquals(0.58f, coreMixFor(StarStatus.RAW), 0f)
        assertEquals(0.66f, coreMixFor(StarStatus.INCUBATING), 0f)
        assertEquals(0.78f, coreMixFor(StarStatus.LANDED), 0f)
        assertEquals(3.2f, STAR_HALO_OUTER_RADIUS_MULTIPLIER, 0f)
        assertEquals(1.8f, STAR_HALO_INNER_RADIUS_MULTIPLIER, 0f)
        assertEquals(0.075f, STAR_HALO_OUTER_ALPHA, 0f)
        assertEquals(0.30f, STAR_HALO_INNER_ALPHA, 0f)
        assertEquals(0.22f, LINK_BASE_ALPHA, 0f)
        assertEquals(0.10f, LINK_DIMMED_ALPHA, 0f)
        assertTrue(LINK_DIMMED_ALPHA < LINK_BASE_ALPHA)

        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("raw", 0f, 0f, status = StarStatus.RAW),
                star("incubating", 10f, 0f, status = StarStatus.INCUBATING),
                star("landed", 20f, 0f, status = StarStatus.LANDED),
            ),
            now,
        )
        val scene = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = 3f)
        val byId = scene.stars.associateBy { it.node.id }
        val silver = StarSpectrum.Uncategorized
        assertColorEquals(lerp(silver, Color(0xFFF4F7FC), 0.58f), byId.getValue("raw").coreColor)
        assertColorEquals(lerp(silver, Color(0xFFF4F7FC), 0.66f), byId.getValue("incubating").coreColor)
        assertColorEquals(lerp(silver, Color(0xFFF4F7FC), 0.78f), byId.getValue("landed").coreColor)
        assertNotNull(byId.getValue("incubating").outerHalo)
        assertNotNull(byId.getValue("landed").innerHalo)
    }

    @Test
    fun opticalStrokeBudget_keepsRingsAndSpikesAtLeastOnePixelAtMinScale() {
        val density = 3f
        val minScale = StarMapViewportPolicy.MIN_SCALE
        val minWorldStroke = 1f / minScale // what StarMapCanvas passes at MIN_SCALE

        val ringWorld = opticalRingWorldPx(density, minWorldStroke)
        val spikeWorld = opticalSpikeWorldPx(density, minWorldStroke)
        assertTrue("INCUBATING ring must be >= 1px on screen at MIN_SCALE", ringWorld * minScale >= 1f)
        assertTrue("LANDED spike must be >= 1px on screen at MIN_SCALE", spikeWorld * minScale >= 1f)
        assertEquals(1f, ringWorld * minScale, 1e-5f)
        assertEquals(1f, spikeWorld * minScale, 1e-5f)

        // At 1x the nominal dp widths are already above 1 physical px.
        assertEquals(0.6f * density, opticalRingWorldPx(density, 1f), 1e-6f)
        assertEquals(0.55f * density, opticalSpikeWorldPx(density, 1f), 1e-6f)
        // On a 1x screen the 1px guard wins over the 0.6dp / 0.55dp nominal.
        assertEquals(1f, opticalRingWorldPx(1f, 1f), 0f)
        assertEquals(1f, opticalSpikeWorldPx(1f, 1f), 0f)
    }

    @Test
    fun dimmedChild_linkAlphaUsesDimBudget_andParentRemainsBright() {
        val old = now - StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS - 1L
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("p", 0f, 0f, lastInteractedAt = now),
                star("c", 12f, 0f, parent = "p", lastInteractedAt = old),
            ),
            now,
        )
        assertFalse(snapshot.byId.getValue("p").isDimmed)
        assertTrue(snapshot.byId.getValue("c").isDimmed)
        assertEquals(LINK_DIMMED_ALPHA, linkAlphaFor(true), 0f)
        assertEquals(LINK_BASE_ALPHA, linkAlphaFor(false), 0f)
        assertTrue(linkAlphaFor(true) < linkAlphaFor(false))
    }

    private fun star(
        id: String,
        x: Float,
        y: Float,
        parent: String? = null,
        category: String? = null,
        constellation: String? = null,
        status: StarStatus = StarStatus.RAW,
        lastInteractedAt: Long = 1L,
    ): StarEntity = StarEntity(
        id = id,
        content = id,
        categoryId = category,
        parentId = parent,
        constellationName = constellation,
        posX = x.toDouble(),
        posY = y.toDouble(),
        isManualPos = true,
        status = status,
        createdAt = 1L,
        updatedAt = 1L,
        lastInteractedAt = lastInteractedAt,
    )

    private fun assertColorEquals(expected: Color, actual: Color, delta: Float = 1e-4f) {
        assertEquals(expected.red, actual.red, delta)
        assertEquals(expected.green, actual.green, delta)
        assertEquals(expected.blue, actual.blue, delta)
        assertEquals(expected.alpha, actual.alpha, delta)
    }
}
