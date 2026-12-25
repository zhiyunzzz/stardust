package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.DormancyParams
import com.stardust.app.core.theme.StarGeometryParams
import com.stardust.app.core.theme.StarGlyphShape
import com.stardust.app.core.theme.StarLinePattern
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.core.theme.StarfieldParams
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

/** Pure JVM coverage for colour resolution and the S8a flat-glyph scene. */
class StarMapSceneTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 10L * day
    private val blue = Color(0xFF8AB4C8)
    // Deliberately passed unsorted: colour mapping uses DAO order (sortOrder),
    // and the Room colorHex values are stale storage-only swatches.
    private val categories = listOf(
        CategoryEntity(id = "bad", name = "坏色值", colorHex = "not-a-colour", sortOrder = 2, createdAt = 3),
        CategoryEntity(id = "dev", name = "项目开发", colorHex = "#123456", sortOrder = 1, createdAt = 2),
        CategoryEntity(id = "daily", name = "日常", colorHex = "#FF00FF", sortOrder = 0, createdAt = 1),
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
    fun categoryColorMap_followsPaletteMineralsInsteadOfRoomColorHex() {
        val map = categoryColorMap(categories, DeepSpacePalette)
        assertEquals(setOf("daily", "dev", "bad"), map.keys)
        assertColorEquals(StarSpectrum.Daily, map.getValue("daily"))
        assertColorEquals(StarSpectrum.Development, map.getValue("dev"))
        assertColorEquals(StarSpectrum.Writing, map.getValue("bad"))
        // Neither the malformed nor the stale hex is consulted for star colour.
        assertEquals("not-a-colour", categories.single { it.id == "bad" }.colorHex)
    }

    @Test
    fun starColorFor_fallsBackToSilverThenMapsThroughRedVision() {
        val map = categoryColorMap(categories, DeepSpacePalette)
        assertColorEquals(StarSpectrum.Uncategorized, starColorFor(null, map, DeepSpacePalette))
        assertColorEquals(StarSpectrum.Uncategorized, starColorFor("missing", map, DeepSpacePalette))
        assertColorEquals(blue, starColorFor("dev", map, DeepSpacePalette))

        val night = starColorFor("dev", map, NightVisionPalette)
        assertColorEquals(nightVisionStarColor(blue), night)
        assertTrue("night vision must be a red-dominant palette", night.red > night.green && night.red > night.blue)
    }

    @Test
    fun buildStarMapScene_readsMineralsAndUncategorizedFromTheActivePalette() {
        val minerals = listOf(Color(0xFF202020), Color(0xFF406080), Color(0xFF806040))
        val custom = DeepSpacePalette.copy(
            starUncategorized = Color(0xFF334455),
            starMinerals = minerals,
        )
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("d", x = 0f, y = 0f, category = "daily"),
                star("v", x = 10f, y = 0f, category = "dev"),
                star("b", x = 20f, y = 0f, category = "bad"),
                star("u", x = 30f, y = 0f),
            ),
            now,
        )
        val scene = buildStarMapScene(snapshot, categories, custom, densityPx = 1f)
        val byId = scene.stars.associateBy { it.node.id }
        assertColorEquals(minerals[0], byId.getValue("d").color)
        assertColorEquals(minerals[1], byId.getValue("v").color)
        assertColorEquals(minerals[2], byId.getValue("b").color)
        assertColorEquals(custom.starUncategorized, byId.getValue("u").color)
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
    fun buildStarMapScene_scalesPositionsAndBuildsFlatGlyphsEdgesAndLabels() {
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
        val root = byId.getValue("r")
        assertEquals(Offset(20f, 40f), root.world)
        assertEquals(Offset(80f, 40f), byId.getValue("a").world)
        assertEquals(Offset(20f, 120f), byId.getValue("b").world)
        assertEquals(Offset(80f, 120f), byId.getValue("c").world)

        // S8a paints each star with its resolved mineral/silver hue, never a
        // near-white core or halo.
        assertColorEquals(blue, root.color)
        assertColorEquals(StarSpectrum.Uncategorized, byId.getValue("a").color)
        assertEquals(root.node.coreRadiusDp * 2f, root.radiusPx, 0.001f)
        assertEquals(1f, root.dimBrightness, 0f)
        assertEquals(StarGlyphShape.DOT, root.shape)
        assertTrue(scene.stars.all { it.radiusPx >= 1f })

        assertEquals(
            setOf(
                Offset(20f, 40f) to Offset(80f, 40f),
                Offset(20f, 40f) to Offset(20f, 120f),
                Offset(20f, 40f) to Offset(80f, 120f),
            ),
            scene.edges.map { it.from to it.to }.toSet(),
        )
        assertEquals(StarfieldParams.Default.linkWidthDp * 2f, scene.edges.first().widthPx, 0.001f)

        val label = scene.labels.single()
        assertEquals("织女座", label.text)
        assertEquals(Offset(50f, 80f), label.world)
    }

    @Test
    fun buildStarMapScene_mapsMaturityToConfiguredGeometryAndPatterns() {
        val geometry = StarGeometryParams(
            raw = StarGlyphShape.RING,
            incubating = StarGlyphShape.CROSSHAIR,
            landed = StarGlyphShape.DOT,
        )
        val params = StarfieldParams.Default.copy(
            geometry = geometry,
            orbitPattern = StarLinePattern.DASH_DOT,
            linkPattern = StarLinePattern.DASHED,
        )
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("raw", 0f, 0f, status = StarStatus.RAW),
                star("incubating", 10f, 0f, parent = "raw", status = StarStatus.INCUBATING),
                star("landed", 20f, 0f, parent = "raw", status = StarStatus.LANDED),
            ),
            now,
        )
        val scene = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = 3f, params = params)
        val byId = scene.stars.associateBy { it.node.id }
        assertEquals(StarGlyphShape.RING, byId.getValue("raw").shape)
        assertEquals(StarGlyphShape.CROSSHAIR, byId.getValue("incubating").shape)
        assertEquals(StarGlyphShape.DOT, byId.getValue("landed").shape)
        assertEquals(StarLinePattern.DASH_DOT, scene.orbitPattern)
        assertEquals(StarLinePattern.DASHED, scene.linkPattern)

        val defaults = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = 1f)
        val defaultById = defaults.stars.associateBy { it.node.id }
        assertEquals(StarGlyphShape.DOT, defaultById.getValue("raw").shape)
        assertEquals(StarGlyphShape.RING, defaultById.getValue("incubating").shape)
        assertEquals(StarGlyphShape.CROSSHAIR, defaultById.getValue("landed").shape)
        assertEquals(StarLinePattern.SOLID, defaults.orbitPattern)
        assertEquals(StarLinePattern.SOLID, defaults.linkPattern)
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
    fun lineWidthClamp_keepsAtLeastOneScreenPixelInLowZoomWorldSpace() {
        val density = 2.625f
        val scale = StarMapViewportPolicy.MIN_SCALE
        val params = StarfieldParams.Default
        val scene = buildStarMapScene(
            StarRenderSnapshot.build(
                listOf(star("p", 0f, 0f), star("c", 20f, 0f, parent = "p")),
                now,
            ),
            categories,
            DeepSpacePalette,
            densityPx = density,
            params = params,
        )
        val worldWidth = maxOf(scene.edges.single().widthPx, 1f / scale)
        assertEquals(1f, worldWidth * scale, 1e-5f)
        val orbitWidth = StarfieldMath.lineWorldWidthPx(params.orbitWidthDp, density, scale)
        assertEquals(1f, orbitWidth * scale, 1e-5f)
        // At 1x the nominal dp widths are used (no artificial thickening).
        assertEquals(params.linkWidthDp * density, StarfieldMath.lineWorldWidthPx(params.linkWidthDp, density, 1f), 1e-5f)
        assertEquals(params.orbitWidthDp * density * 4f, StarfieldMath.lineScreenWidthPx(params.orbitWidthDp, density, 4f), 1e-4f)
    }

    @Test
    fun dimmedChild_linkAlphaAndGlyphBrightness_followThresholdAndRamp() {
        val old = now - StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS - 1L
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("p", 0f, 0f, lastInteractedAt = now),
                star("c", 12f, 0f, parent = "p", lastInteractedAt = old),
            ),
            now,
        )
        assertTrue(snapshot.byId.getValue("c").isDimmed)
        assertEquals(LINK_DIMMED_ALPHA, linkAlphaFor(true), 0f)
        assertEquals(LINK_BASE_ALPHA, linkAlphaFor(false), 0f)
        val scene = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = 1f)
        val byId = scene.stars.associateBy { it.node.id }
        assertEquals(1f, byId.getValue("p").dimBrightness, 0f)
        assertEquals(STAR_DIM_BRIGHTNESS, byId.getValue("c").dimBrightness, 0.0001f)
        assertEquals(LINK_DIMMED_ALPHA, scene.edges.single().baseAlpha, 0f)

        val ramp = DormancyParams(mode = DormancyMode.RAMP, floor = 0.35f, exponent = 1f, windowDays = 30)
        val rampSnapshot = StarRenderSnapshot.build(
            listOf(
                star("p", 0f, 0f, lastInteractedAt = now),
                star(
                    "c",
                    12f,
                    0f,
                    parent = "p",
                    lastInteractedAt = now - 15L * day,
                ),
            ),
            now,
            dormancy = ramp,
        )
        val rampScene = buildStarMapScene(rampSnapshot, categories, DeepSpacePalette, densityPx = 1f)
        val rampById = rampScene.stars.associateBy { it.node.id }
        assertEquals(0.675f, rampById.getValue("c").dimBrightness, 0.0001f)
        assertEquals(1f, rampById.getValue("p").dimBrightness, 0f)
        // RAMP links/edges follow the continuous child brightness; they must
        // not stay at the undimmed 0.22 budget just because isDimmed is a
        // binary "strictly after 30 days" flag.
        assertEquals((LINK_BASE_ALPHA + LINK_DIMMED_ALPHA) / 2f, rampScene.edges.single().baseAlpha, 0.0001f)
        assertEquals((LINK_HIGHLIGHT_ALPHA + LINK_DIM_HIGHLIGHT_ALPHA) / 2f, linkHighlightAlphaFor(0.675f), 0.0001f)

        val atDue = StarRenderSnapshot.build(
            listOf(
                star("p", 0f, 0f, lastInteractedAt = now),
                star("c", 12f, 0f, parent = "p", lastInteractedAt = now - 30L * day),
            ),
            now,
            dormancy = ramp,
        )
        assertFalse("isDimmed keeps its strict-after-30-days meaning", atDue.byId.getValue("c").isDimmed)
        val atDueScene = buildStarMapScene(atDue, categories, DeepSpacePalette, densityPx = 1f)
        assertEquals(LINK_DIMMED_ALPHA, atDueScene.edges.single().baseAlpha, 0.0001f)
        val pastDue = StarRenderSnapshot.build(
            listOf(
                star("p", 0f, 0f, lastInteractedAt = now),
                star("c", 12f, 0f, parent = "p", lastInteractedAt = now - 30L * day - 1L),
            ),
            now,
            dormancy = ramp,
        )
        assertTrue(pastDue.byId.getValue("c").isDimmed)
        assertEquals(
            LINK_DIMMED_ALPHA,
            buildStarMapScene(pastDue, categories, DeepSpacePalette, densityPx = 1f).edges.single().baseAlpha,
            0.0001f,
        )
        assertEquals(LINK_HIGHLIGHT_ALPHA, linkHighlightAlphaFor(1f), 0f)
        assertEquals(LINK_DIM_HIGHLIGHT_ALPHA, linkHighlightAlphaFor(STAR_DIM_BRIGHTNESS), 0f)
    }

    @Test
    fun linkAlphaConstants_alignWithThemeAnchorRangeAndDimBudgets() {
        assertEquals(0.24f, LINK_BASE_ALPHA, 0f)
        assertEquals(0.72f, LINK_HIGHLIGHT_ALPHA, 0f)
        assertTrue(LINK_BASE_ALPHA in 0.24f..0.72f)
        assertTrue(LINK_HIGHLIGHT_ALPHA in 0.24f..0.72f)
        assertTrue(LINK_DIMMED_ALPHA <= LINK_BASE_ALPHA)
        assertTrue(LINK_DIM_HIGHLIGHT_ALPHA <= LINK_HIGHLIGHT_ALPHA)
        assertEquals(0.24f, linkAlphaFor(false), 0f)
        assertEquals(0.72f, linkHighlightAlphaFor(1f), 0f)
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
