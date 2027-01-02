package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.DormancyParams
import com.stardust.app.core.theme.StarGeometryParams
import com.stardust.app.core.theme.StarGlyphShape
import com.stardust.app.core.status.StarStatusIcon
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
import kotlin.math.sqrt

/** Pure JVM coverage for colour resolution and the S8a flat-glyph scene. */
class StarMapSceneTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 10L * day
    private val blue = Color(0xFF8AB4C8)
    private val customDaily = Color(0xFFC4977C)
    // Deliberately passed unsorted: category resolution follows DAO order
    // (sortOrder), uses a valid Room colorHex when present, and falls back to
    // the active palette's minerals only for missing or malformed values.
    private val categories = listOf(
        CategoryEntity(id = "bad", name = "坏色值", colorHex = "not-a-colour", sortOrder = 2, createdAt = 3),
        CategoryEntity(id = "dev", name = "项目开发", colorHex = "#8AB4C8", sortOrder = 1, createdAt = 2),
        CategoryEntity(id = "daily", name = "日常", colorHex = "#C4977C", sortOrder = 0, createdAt = 1),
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
    fun categoryColorMap_usesValidRoomHex_andFallsBackToMineralsForMissingValues() {
        val map = categoryColorMap(categories, DeepSpacePalette)
        assertEquals(setOf("daily", "dev", "bad"), map.keys)
        assertColorEquals(customDaily, map.getValue("daily"))
        assertColorEquals(blue, map.getValue("dev"))
        assertColorEquals(StarSpectrum.Writing, map.getValue("bad"))
        // Only the malformed value falls back; storage is never rewritten.
        assertEquals("#C4977C", categories.single { it.id == "daily" }.colorHex)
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
    fun buildStarMapScene_paintsValidCategoryHex_andIgnoresThemeMineralsForIt() {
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
        // Picker-valid hex values win over the palette; only the malformed
        // category follows the active palette's minerals.
        assertColorEquals(customDaily, byId.getValue("d").color)
        assertColorEquals(blue, byId.getValue("v").color)
        assertColorEquals(minerals[2], byId.getValue("b").color)
        assertColorEquals(custom.starUncategorized, byId.getValue("u").color)
    }

    @Test
    fun buildStarMapScene_readsMineralsAndUncategorizedFromTheActivePaletteForMissingValues() {
        val minerals = listOf(Color(0xFF202020), Color(0xFF406080), Color(0xFF806040))
        val custom = DeepSpacePalette.copy(
            starUncategorized = Color(0xFF334455),
            starMinerals = minerals,
        )
        val missingColorCategories = listOf(
            CategoryEntity(id = "third", name = "坏色值", colorHex = "not-a-colour", sortOrder = 2, createdAt = 3),
            CategoryEntity(id = "second", name = "空白", colorHex = "", sortOrder = 1, createdAt = 2),
            CategoryEntity(id = "first", name = "缺省", colorHex = "#GGGGGG", sortOrder = 0, createdAt = 1),
        )
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("a", x = 0f, y = 0f, category = "first"),
                star("b", x = 10f, y = 0f, category = "second"),
                star("c", x = 20f, y = 0f, category = "third"),
                star("u", x = 30f, y = 0f),
            ),
            now,
        )
        val scene = buildStarMapScene(snapshot, missingColorCategories, custom, densityPx = 1f)
        val byId = scene.stars.associateBy { it.node.id }
        assertColorEquals(minerals[0], byId.getValue("a").color)
        assertColorEquals(minerals[1], byId.getValue("b").color)
        assertColorEquals(minerals[2], byId.getValue("c").color)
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
        // S10i: the painted radius snaps to the M1..M4 tier while the continuous
        // coreRadiusDp remains available for the selected-ring draw pass.
        assertEquals(root.node.effectiveRadiusDp * 2f, root.radiusPx, 0.001f)
        assertEquals(6.95f * 2f, root.radiusPx, 0.001f)
        assertEquals(3.00f * 2f, byId.getValue("a").radiusPx, 0.001f)
        assertEquals(1f, root.dimBrightness, 0f)
        assertEquals(StarGlyphShape.DOT, root.shape)
        assertTrue(scene.stars.all { it.radiusPx >= 1f })

        // Each edge is clipped against both glyph extents (radius + 3dp gap);
        // its world-space endpoints no longer sit on the star centres.
        val edges = scene.edges.associateBy { it.parentId to it.childId }
        assertEquals(
            setOf(
                "r" to "a",
                "r" to "b",
                "r" to "c",
            ),
            edges.keys,
        )
        assertEquals(StarfieldParams.Default.linkWidthDp * 2f, scene.edges.first().widthPx, 0.001f)
        val ra = edges.getValue("r" to "a")
        assertEquals(StarMapEdgeTier.PRIMARY, ra.tier)
        assertEquals(Offset(39.9f, 40f), ra.from)
        assertEquals(Offset(68f, 40f), ra.to)
        assertEquals(Offset(20f, 40f), ra.fromCenter)
        assertEquals(Offset(80f, 40f), ra.toCenter)
        assertEquals(19.9f, ra.fromInsetPx, 0.001f)
        assertEquals(12f, ra.toInsetPx, 0.001f)
        val rc = edges.getValue("r" to "c")
        assertEquals(Offset(31.94f, 55.92f), rc.from)
        assertEquals(Offset(72.8f, 110.4f), rc.to)
        assertEquals(Offset(20f, 59.9f), edges.getValue("r" to "b").from)
        assertEquals(Offset(20f, 108f), edges.getValue("r" to "b").to)

        val label = scene.labels.single()
        assertEquals("织女座", label.text)
        // S10i: the label hangs above the top of the cluster's 2D AABB.
        assertEquals(Offset(50f, 40f), label.world)
    }

    @Test
    fun edges_useTwoTiers_widthAndAlphaFactors_andClipOnEveryDepth() {
        val density = 1f
        val stars = listOf(
            star("r", 0f, 0f, constellation = "链"),
            star("a", 30f, 0f, parent = "r"),
            star("b", 60f, 0f, parent = "a"),
            star("c", 90f, 0f, parent = "b"),
        )
        val snapshot = StarRenderSnapshot.build(stars, now)
        assertEquals(3, snapshot.byId.getValue("r").descendantCount)
        val scene = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = density)
        val edges = scene.edges.associateBy { it.parentId to it.childId }
        assertEquals(setOf("r" to "a", "a" to "b", "b" to "c"), edges.keys)

        // Root n=3 -> 6.95dp (+3dp gap) ; a,b n=2 -> 4.98dp ; c n=0 -> 3.00dp.
        val midInset = 4.98f + 3f
        val leafInset = 3.00f + 3f
        val primaryWidth = StarfieldParams.Default.linkWidthDp * density
        val secondaryWidth = primaryWidth * LINK_SECONDARY_WIDTH_FACTOR
        assertEquals(0.72f, LINK_SECONDARY_WIDTH_FACTOR, 0f)
        assertEquals(0.66f, LINK_SECONDARY_ALPHA_FACTOR, 0f)
        assertEquals(1f, linkTierWidthFactor(StarMapEdgeTier.PRIMARY), 0f)
        assertEquals(0.72f, linkTierWidthFactor(StarMapEdgeTier.SECONDARY), 0f)
        assertEquals(1f, linkTierAlphaFactor(StarMapEdgeTier.PRIMARY), 0f)
        assertEquals(0.66f, linkTierAlphaFactor(StarMapEdgeTier.SECONDARY), 0f)

        // Direct root children are the primary skeleton; grandchildren and
        // deeper direct parent links are the quieter secondary mesh.
        val ra = edges.getValue("r" to "a")
        assertEquals(StarMapEdgeTier.PRIMARY, ra.tier)
        assertEquals(primaryWidth, ra.widthPx, 1e-5f)
        assertEquals(0.24f, ra.baseAlpha, 1e-5f)
        assertEquals(0.72f, ra.highlightAlpha, 1e-5f)
        assertEquals(9.95f, ra.from.x, 1e-4f)
        assertEquals(30f - midInset, ra.to.x, 1e-4f)

        // Edges deeper than the root layer are the quieter secondary mesh.
        val ab = edges.getValue("a" to "b")
        val bc = edges.getValue("b" to "c")
        for (edge in listOf(ab, bc)) {
            assertEquals(StarMapEdgeTier.SECONDARY, edge.tier)
            assertEquals(secondaryWidth, edge.widthPx, 1e-5f)
            assertEquals(0.24f * 0.66f, edge.baseAlpha, 1e-5f)
            assertEquals(0.72f * 0.66f, edge.highlightAlpha, 1e-5f)
        }
        assertEquals(30f + midInset, ab.from.x, 1e-4f)
        assertEquals(60f - midInset, ab.to.x, 1e-4f)
        assertEquals(60f + midInset, bc.from.x, 1e-4f)
        assertEquals(90f - leafInset, bc.to.x, 1e-4f)

        // Every clipped edge sits exactly inset=radius+gap away from both centres.
        val glyphById = scene.stars.associateBy { it.node.id }
        for (edge in scene.edges) {
            val fromGlyph = glyphById.getValue(edge.parentId)
            val toGlyph = glyphById.getValue(edge.childId)
            val gap = LINK_ENDPOINT_GAP_DP * density
            assertEquals(fromGlyph.radiusPx + gap, edge.fromInsetPx, 1e-4f)
            assertEquals(toGlyph.radiusPx + gap, edge.toInsetPx, 1e-4f)
            val fromDx = edge.from.x - edge.fromCenter.x
            val fromDy = edge.from.y - edge.fromCenter.y
            assertEquals(edge.fromInsetPx, sqrt(fromDx * fromDx + fromDy * fromDy), 1e-3f)
            val toDx = edge.to.x - edge.toCenter.x
            val toDy = edge.to.y - edge.toCenter.y
            assertEquals(edge.toInsetPx, sqrt(toDx * toDx + toDy * toDy), 1e-3f)
        }
    }

    @Test
    fun edges_areSkippedWhenTheTwoClippedStubsWouldOverlap() {
        val density = 1f
        val close = StarRenderSnapshot.build(
            listOf(star("r", 0f, 0f), star("a", 8f, 0f, parent = "r")),
            now,
        )
        // r has n=1 -> 4.98dp + 3dp gap = 7.98px inset; a has 3.00 + 3 = 6.0px.
        // 7.98 + 6.0 > 8px centre distance, so no line is emitted at all.
        val scene = buildStarMapScene(close, categories, DeepSpacePalette, densityPx = density)
        assertEquals(2, scene.stars.size)
        assertTrue(scene.edges.isEmpty())

        // Just past the threshold the same edge is kept and both endpoints keep
        // their inset (the segment is never collapsed to a point).
        val breathable = StarRenderSnapshot.build(
            listOf(star("r", 0f, 0f), star("a", 14f, 0f, parent = "r")),
            now,
        )
        val kept = buildStarMapScene(breathable, categories, DeepSpacePalette, densityPx = density)
        val edge = kept.edges.single()
        assertEquals(7.98f, edge.fromInsetPx, 1e-4f)
        assertEquals(6.0f, edge.toInsetPx, 1e-4f)
        assertEquals(7.98f, edge.from.x, 1e-4f)
        assertEquals(8.0f, edge.to.x, 1e-4f)
    }

    @Test
    fun edges_clipAgainstCrosshairExtents_andSecondaryAlphaFollowsDimRamp() {
        val density = 1f
        val stars = listOf(
            star("r", 0f, 0f, status = StarStatus.LANDED),
            star("a", 60f, 0f, parent = "r"),
            star("b", 0f, 15f, parent = "r"),
            star("c", -15f, 0f, parent = "r"),
        )
        val snapshot = StarRenderSnapshot.build(stars, now)
        val expectedRadiusPx = 6.95f * density // root with n=3 -> M4
        val crosshairInset = expectedRadiusPx * STAR_CROSSHAIR_ARM_FACTOR +
            LINK_ENDPOINT_GAP_DP * density
        assertEquals(1.35f, STAR_CROSSHAIR_ARM_FACTOR, 0f)
        assertEquals(0.35f, STAR_CROSSHAIR_GAP_FACTOR, 0f)
        val scene = buildStarMapScene(snapshot, categories, DeepSpacePalette, densityPx = density)
        val byId = scene.stars.associateBy { it.node.id }
        assertEquals(StarGlyphShape.CROSSHAIR, byId.getValue("r").shape)
        assertEquals(expectedRadiusPx, byId.getValue("r").radiusPx, 1e-4f)
        val ra = scene.edges.single { it.parentId == "r" && it.childId == "a" }
        assertEquals(crosshairInset, ra.fromInsetPx, 1e-4f)
        assertEquals(crosshairInset, ra.from.x, 1e-4f)
        // A DOT child is clipped by its circle radius, not by the crosshair arm.
        assertEquals(3.00f + 3f, ra.toInsetPx, 1e-4f)

        assertEquals(0.24f * 0.66f, linkAlphaFor(1f, StarMapEdgeTier.SECONDARY), 1e-6f)
        assertEquals(0.10f * 0.66f, linkAlphaFor(STAR_DIM_BRIGHTNESS, StarMapEdgeTier.SECONDARY), 1e-6f)
        assertEquals(0.17f * 0.66f, linkAlphaFor(0.675f, StarMapEdgeTier.SECONDARY), 1e-6f)
        assertEquals(0.72f * 0.66f, linkHighlightAlphaFor(1f, StarMapEdgeTier.SECONDARY), 1e-6f)
    }

    @Test
    fun buildStarMapScene_passesSolidStatusShapes_andKeepsCategoryTint() {
        val snapshot = StarRenderSnapshot.build(
            listOf(
                star("rawDev", 0f, 0f, category = "dev", status = StarStatus.RAW),
                star("incubatingDaily", 20f, 0f, category = "daily", status = StarStatus.INCUBATING),
                star("landedUncategorized", 40f, 0f, status = StarStatus.LANDED),
                star("customBound", 60f, 0f, category = "dev", status = StarStatus.RAW),
            ),
            now,
        )
        val icons = mapOf(
            StarStatus.RAW to StarStatusIcon.CLUSTER,
            StarStatus.INCUBATING to StarStatusIcon.SPARK_4,
            StarStatus.LANDED to StarStatusIcon.HEXAGRAM,
        )
        val overrides = mapOf("customBound" to StarStatusIcon.BINARY)
        for (palette in listOf(DeepSpacePalette, NightVisionPalette)) {
            val baseline = buildStarMapScene(snapshot, categories, palette, densityPx = 3f).stars.associateBy { it.node.id }
            val scene = buildStarMapScene(
                snapshot,
                categories,
                palette,
                densityPx = 3f,
                statusIcons = icons,
                statusIconOverrides = overrides,
            )
            val byId = scene.stars.associateBy { it.node.id }
            assertEquals(StarStatusIcon.CLUSTER, byId.getValue("rawDev").iconOverride)
            assertEquals(StarStatusIcon.SPARK_4, byId.getValue("incubatingDaily").iconOverride)
            assertEquals(StarStatusIcon.HEXAGRAM, byId.getValue("landedUncategorized").iconOverride)
            assertEquals(StarStatusIcon.BINARY, byId.getValue("customBound").iconOverride)
            for (id in listOf("rawDev", "incubatingDaily", "landedUncategorized", "customBound")) {
                // Status/custom shapes never carry colour: every glyph keeps its category tint.
                assertEquals("$id tint changed by shape-only overrides", baseline.getValue(id).color, byId.getValue(id).color)
            }
        }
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
                star("c", 20f, 0f, parent = "p", lastInteractedAt = old),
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
                    20f,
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
                star("c", 20f, 0f, parent = "p", lastInteractedAt = now - 30L * day),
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
                star("c", 20f, 0f, parent = "p", lastInteractedAt = now - 30L * day - 1L),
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
