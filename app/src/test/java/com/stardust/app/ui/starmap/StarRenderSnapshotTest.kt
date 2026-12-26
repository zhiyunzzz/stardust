package com.stardust.app.ui.starmap

import com.stardust.app.core.layout.StarAutoLayout
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.DormancyParams
import com.stardust.app.core.theme.StarSizeParams
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln
import kotlin.math.min

/**
 * Pure JVM tests for the S1c render snapshot (no Robolectric, no Android).
 * A real 20+ level chain plus a 5001-node chain guard the iterative algorithms.
 */
class StarRenderSnapshotTest {
    private fun star(
        id: String,
        parentId: String? = null,
        content: String = "content-$id",
        categoryId: String? = null,
        constellationName: String? = null,
        status: StarStatus = StarStatus.RAW,
        posX: Double = 0.0,
        posY: Double = 0.0,
        isManualPos: Boolean = false,
        lastInteractedAt: Long = 1_000L,
    ): StarEntity = StarEntity(
        id = id,
        content = content,
        categoryId = categoryId,
        parentId = parentId,
        constellationName = constellationName,
        status = status,
        posX = posX,
        posY = posY,
        isManualPos = isManualPos,
        createdAt = 1_000L,
        updatedAt = 1_000L,
        lastInteractedAt = lastInteractedAt,
    )

    @Test
    fun emptyInput_returnsEmptySnapshot() {
        val snapshot = StarRenderSnapshot.build(emptyList(), nowMillis = 5_000L)

        assertTrue(snapshot.isEmpty)
        assertEquals(0, snapshot.totalCount)
        assertTrue(snapshot.nodes.isEmpty())
        assertTrue(snapshot.edges.isEmpty())
        assertTrue(snapshot.byId.isEmpty())
        assertTrue(snapshot.brokenLinkChildIds.isEmpty())
        assertFalse(snapshot.hasBrokenLinks)
        assertEquals(5_000L, snapshot.generatedAtMillis)
    }

    @Test
    fun deepChainOf26_isIterativeWithExactDepthCountsRadiiAndEdges() {
        val depth = 25
        val entities = (0..depth).map { index ->
            star(
                id = "n$index",
                parentId = if (index == 0) null else "n${index - 1}",
                content = "node $index",
            )
        }

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 100_000L)

        assertEquals(26, snapshot.totalCount)
        assertEquals(25, snapshot.edges.size)
        assertTrue(snapshot.brokenLinkChildIds.isEmpty())
        assertEquals((0..depth).map { "n$it" }, snapshot.nodes.map { it.id })

        for (index in 0..depth) {
            val node = snapshot.byId.getValue("n$index")
            val descendants = depth - index
            assertEquals(index, node.depth)
            assertEquals(descendants, node.descendantCount)
            assertEquals(StarRenderSnapshot.shortTitleOf("node $index"), node.shortTitle)
            val expectedRadius = min(
                StarRenderSnapshot.MAX_CORE_RADIUS_DP.toDouble(),
                3.0 + 2.85 * ln(1.0 + descendants),
            ).toFloat()
            assertEquals(expectedRadius, node.coreRadiusDp, 0.0001f)
        }
        assertEquals(3.0f, snapshot.byId.getValue("n25").coreRadiusDp, 0.0001f)
        assertEquals(StarRenderSnapshot.MAX_CORE_RADIUS_DP, snapshot.byId.getValue("n0").coreRadiusDp, 0.0001f)
        assertEquals(3, snapshot.byId.getValue("n0").sizeLevel)
        assertEquals(0, snapshot.byId.getValue("n25").sizeLevel)

        for (index in 1..depth) {
            assertEquals(
                StarRenderEdge(parentId = "n${index - 1}", childId = "n$index"),
                snapshot.edges[index - 1],
            )
        }
    }

    @Test
    fun deepChainOf5001_isHandledWithoutRecursionOrStackOverflow() {
        val depth = 5_000
        val entities = ArrayList<StarEntity>(depth + 1)
        var parentId: String? = null
        for (index in 0..depth) {
            val id = "n$index"
            entities.add(star(id = id, parentId = parentId))
            parentId = id
        }

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 200_000L)

        assertEquals(5_001, snapshot.totalCount)
        assertEquals(5_000, snapshot.edges.size)
        assertTrue(snapshot.brokenLinkChildIds.isEmpty())
        assertEquals(depth, snapshot.byId.getValue("n0").descendantCount)
        assertEquals(0, snapshot.byId.getValue("n0").depth)
        assertEquals(depth, snapshot.byId.getValue("n$depth").depth)
        assertEquals(0, snapshot.byId.getValue("n$depth").descendantCount)
        assertEquals(StarRenderSnapshot.MAX_CORE_RADIUS_DP, snapshot.byId.getValue("n0").coreRadiusDp, 0.0f)
    }

    @Test
    fun wideTree_aggregatesDescendantCountsDepthAndLevels() {
        val entities = listOf(
            star("r"),
            star("a", parentId = "r"),
            star("b", parentId = "r"),
            star("a1", parentId = "a"),
            star("a2", parentId = "a"),
            star("b1", parentId = "b"),
            star("b2", parentId = "b"),
            star("b2a", parentId = "b2"),
        )

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 10_000L)
        val expected = mapOf(
            "r" to (0 to 7),
            "a" to (1 to 2),
            "b" to (1 to 3),
            "a1" to (2 to 0),
            "a2" to (2 to 0),
            "b1" to (2 to 0),
            "b2" to (2 to 1),
            "b2a" to (3 to 0),
        )
        for ((id, pair) in expected) {
            val node = snapshot.byId.getValue(id)
            assertEquals("depth of $id", pair.first, node.depth)
            assertEquals("descendants of $id", pair.second, node.descendantCount)
        }
        assertEquals(7, snapshot.edges.size)
        assertEquals(3, snapshot.byId.getValue("r").sizeLevel) // 7 descendants
        assertEquals(1, snapshot.byId.getValue("a").sizeLevel) // 2 descendants -> Lv.1
        assertEquals(2, snapshot.byId.getValue("b").sizeLevel) // 3 descendants -> Lv.2
        assertEquals(1, snapshot.byId.getValue("b2").sizeLevel) // 1 descendant
        assertEquals(0, snapshot.byId.getValue("a1").sizeLevel)
    }

    @Test
    fun threeNodeCycle_isBrokenAtClosingEdgeAndReported() {
        // a -> c -> b -> a (parent pointers), plus a tail hanging off a.
        val entities = listOf(
            star("a", parentId = "c"),
            star("b", parentId = "a"),
            star("c", parentId = "b"),
            star("tail", parentId = "a"),
        )

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 1_000L)

        assertEquals(4, snapshot.totalCount)
        assertTrue(snapshot.hasBrokenLinks)
        assertEquals(setOf("b"), snapshot.brokenLinkChildIds)
        assertNull(snapshot.byId.getValue("b").parentId)
        assertEquals(0, snapshot.byId.getValue("b").depth)
        assertEquals(1, snapshot.byId.getValue("c").depth)
        assertEquals(2, snapshot.byId.getValue("a").depth)
        assertEquals(3, snapshot.byId.getValue("tail").depth)
        assertEquals(3, snapshot.byId.getValue("b").descendantCount)
        assertEquals(2, snapshot.byId.getValue("c").descendantCount)
        assertEquals(1, snapshot.byId.getValue("a").descendantCount)
        assertEquals(0, snapshot.byId.getValue("tail").descendantCount)
        assertEquals(
            setOf(
                StarRenderEdge("c", "a"),
                StarRenderEdge("b", "c"),
                StarRenderEdge("a", "tail"),
            ),
            snapshot.edges.toSet(),
        )
        assertEquals(3, snapshot.edges.size)
    }

    @Test
    fun selfParentAndDanglingParent_areBrokenAndTreatedAsRoots() {
        val entities = listOf(
            star("self", parentId = "self"),
            star("childOfSelf", parentId = "self"),
            star("dangling", parentId = "missing"),
            star("childOfDangling", parentId = "dangling"),
        )

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 1_000L)

        assertEquals(setOf("self", "dangling"), snapshot.brokenLinkChildIds)
        assertNull(snapshot.byId.getValue("self").parentId)
        assertNull(snapshot.byId.getValue("dangling").parentId)
        assertEquals(0, snapshot.byId.getValue("self").depth)
        assertEquals(1, snapshot.byId.getValue("childOfSelf").depth)
        assertEquals(1, snapshot.byId.getValue("self").descendantCount)
        assertEquals(1, snapshot.byId.getValue("dangling").descendantCount)
        assertEquals(1, snapshot.byId.getValue("childOfDangling").depth)
        assertEquals(2, snapshot.edges.size)
        assertEquals(
            setOf(
                StarRenderEdge("self", "childOfSelf"),
                StarRenderEdge("dangling", "childOfDangling"),
            ),
            snapshot.edges.toSet(),
        )
    }

    @Test
    fun shortTitle_usesFirstNonBlankTrimmedLine() {
        assertEquals("第一行标题", StarRenderSnapshot.shortTitleOf("\n  \n  第一行标题  \r\n第二行"))
        assertEquals("只有一行", StarRenderSnapshot.shortTitleOf("  只有一行  "))
        assertEquals("", StarRenderSnapshot.shortTitleOf(""))
        assertEquals("", StarRenderSnapshot.shortTitleOf("   \n\t\n  "))
    }

    @Test
    fun shortTitle_keepsUpTo13CodePointsAndTruncatesCjkWithEllipsis() {
        val exactlyThirteen = "星".repeat(13)
        assertEquals(exactlyThirteen, StarRenderSnapshot.shortTitleOf(exactlyThirteen))

        val fourteenCjk = "一二三四五六七八九十甲乙丙丁"
        val expected = "一二三四五六七八九十甲乙丙\u2026"
        assertEquals(expected, StarRenderSnapshot.shortTitleOf(fourteenCjk))

        val snapshot = StarRenderSnapshot.build(
            listOf(star("s", content = fourteenCjk)),
            nowMillis = 1_000L,
        )
        assertEquals(expected, snapshot.byId.getValue("s").shortTitle)
    }

    @Test
    fun shortTitle_codePointTruncationNeverSplitsEmojiSurrogatePairs() {
        val twelveCjkPlusEmoji = "星".repeat(12) + "\uD83C\uDF0C" // 13 code points, 14 UTF-16 units
        assertEquals(twelveCjkPlusEmoji, StarRenderSnapshot.shortTitleOf(twelveCjkPlusEmoji))

        val input = "星".repeat(12) + "\uD83C\uDF0C" + "尾巴" // 15 code points
        val output = StarRenderSnapshot.shortTitleOf(input)
        assertEquals("星".repeat(12) + "\uD83C\uDF0C\u2026", output)
        assertEquals(14, output.codePointCount(0, output.length))
        assertEquals(1, output.count { Character.isHighSurrogate(it) })
        assertEquals(1, output.count { Character.isLowSurrogate(it) })

        val manyEmoji = StarRenderSnapshot.shortTitleOf("\uD83C\uDF0C".repeat(20))
        assertEquals("\uD83C\uDF0C".repeat(13) + "\u2026", manyEmoji)
        assertEquals(13, manyEmoji.count { Character.isHighSurrogate(it) })
        assertEquals(13, manyEmoji.count { Character.isLowSurrogate(it) })
    }

    @Test
    fun dimming_requiresRawLeafAndStrictlyOlderThan30Days() {
        val day = 24L * 60 * 60 * 1_000L
        val now = 200L * day
        val old = now - StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS - 1
        val entities = listOf(
            star("oldLeaf", lastInteractedAt = old),
            star("exactly30Days", lastInteractedAt = now - StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS),
            star("freshLeaf", lastInteractedAt = now - 1),
            star("oldIncubating", status = StarStatus.INCUBATING, lastInteractedAt = old),
            star("oldLanded", status = StarStatus.LANDED, lastInteractedAt = old),
            star("oldParent", lastInteractedAt = old),
            star("child", parentId = "oldParent", lastInteractedAt = now),
        )

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = now)

        assertEquals(30L * 24 * 60 * 60 * 1_000L, StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS)
        assertTrue(snapshot.byId.getValue("oldLeaf").isDimmed)
        assertFalse("exactly 30 days is not 'more than 30 days'", snapshot.byId.getValue("exactly30Days").isDimmed)
        assertFalse(snapshot.byId.getValue("freshLeaf").isDimmed)
        assertFalse(snapshot.byId.getValue("oldIncubating").isDimmed)
        assertFalse(snapshot.byId.getValue("oldLanded").isDimmed)
        assertEquals(1, snapshot.byId.getValue("oldParent").descendantCount)
        assertFalse("a parent with a descendant is not dimmed", snapshot.byId.getValue("oldParent").isDimmed)
    }

    @Test
    fun constellationCentroid_onlyForNamedLv2PlusAnchors() {
        val entities = listOf(
            star("named", constellationName = "织女", posX = 0.0, posY = 0.0),
            star("a", parentId = "named", posX = 4.0, posY = 0.0),
            star("b", parentId = "named", posX = 0.0, posY = 4.0),
            star("d", parentId = "named", posX = 4.0, posY = 4.0),
            star("tooSmall", constellationName = "小星", posX = 10.0, posY = 10.0),
            star("s1", parentId = "tooSmall", posX = 12.0, posY = 10.0),
            star("s2", parentId = "tooSmall", posX = 10.0, posY = 12.0),
            star("blankName", constellationName = "   ", posX = -2.0, posY = -2.0),
            star("b1", parentId = "blankName", posX = -2.0, posY = -4.0),
            star("b2", parentId = "blankName", posX = -4.0, posY = -2.0),
            star("b3", parentId = "blankName", posX = -4.0, posY = -4.0),
        )

        val snapshot = StarRenderSnapshot.build(entities.map { it.copy(isManualPos = true) }, nowMillis = 1_000L)

        val named = snapshot.byId.getValue("named")
        assertEquals("织女", named.constellationName)
        assertEquals(3, named.descendantCount)
        assertEquals(StarRenderPoint(2f, 2f), named.constellationCentroid)
        assertEquals(StarRenderBounds(0f, 0f, 4f, 4f), named.constellationBounds)
        assertNull("n=2 is Lv.1 and has no constellation anchor", snapshot.byId.getValue("tooSmall").constellationCentroid)
        assertNull(snapshot.byId.getValue("tooSmall").constellationBounds)
        assertNull("blank names are not constellation anchors", snapshot.byId.getValue("blankName").constellationCentroid)
        assertNull(snapshot.byId.getValue("blankName").constellationBounds)
        assertNull("descendants never inherit the anchor", snapshot.byId.getValue("a").constellationCentroid)
        assertNull(snapshot.byId.getValue("a").constellationBounds)
        assertNull(snapshot.byId.getValue("s1").constellationCentroid)
        assertNull(snapshot.byId.getValue("s1").constellationBounds)
        assertNull(snapshot.byId.getValue("b3").constellationCentroid)
        assertNull(snapshot.byId.getValue("b3").constellationBounds)
    }

    @Test
    fun nodeFieldsAndInputOrder_arePreservedWithAChildListedBeforeItsParent() {
        val child = star(
            id = "child",
            parentId = "root",
            content = "子星内容",
            categoryId = "cat-2",
            posX = 3.0,
            posY = 4.0,
            isManualPos = true,
        )
        val root = star(
            id = "root",
            content = "  根标题  \n第二行",
            categoryId = "cat-1",
            constellationName = "  ",
            status = StarStatus.INCUBATING,
            posX = 1.5,
            posY = -2.25,
            isManualPos = true,
        )

        val snapshot = StarRenderSnapshot.build(listOf(child, root), nowMillis = 42L)

        assertEquals(listOf("child", "root"), snapshot.nodes.map { it.id })
        assertEquals(2, snapshot.byId.size)
        assertEquals(42L, snapshot.generatedAtMillis)
        assertEquals(listOf(StarRenderEdge(parentId = "root", childId = "child")), snapshot.edges)

        val rootNode = snapshot.byId.getValue("root")
        assertEquals(0, rootNode.depth)
        assertEquals(1, rootNode.descendantCount)
        assertEquals("root", snapshot.byId.getValue("child").parentId)
        assertEquals(1, snapshot.byId.getValue("child").depth)
        assertEquals("cat-1", rootNode.categoryId)
        assertEquals("根标题", rootNode.shortTitle)
        assertEquals(StarStatus.INCUBATING, rootNode.status)
        assertEquals(1.5f, rootNode.posX, 0.0f)
        assertEquals(-2.25f, rootNode.posY, 0.0f)
        assertTrue(rootNode.isManualPos)
        assertNull(rootNode.constellationCentroid)
        assertFalse(rootNode.isDimmed)
        assertEquals("cat-2", snapshot.byId.getValue("child").categoryId)
        assertEquals(3.0f, snapshot.byId.getValue("child").posX, 0.0f)
        assertEquals(4.0f, snapshot.byId.getValue("child").posY, 0.0f)
    }

    @Test
    fun cycleWithLeadingTail_isBrokenAtTheSameDeterministicEdge() {
        // Input order starts outside the cycle: tail -> a -> c -> b -> a.
        val entities = listOf(
            star("tail", parentId = "a"),
            star("a", parentId = "c"),
            star("b", parentId = "a"),
            star("c", parentId = "b"),
        )

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 1_000L)

        assertEquals(4, snapshot.totalCount)
        assertEquals(setOf("b"), snapshot.brokenLinkChildIds)
        assertEquals(3, snapshot.edges.size)
        assertEquals(0, snapshot.byId.getValue("b").depth)
        assertEquals(3, snapshot.byId.getValue("tail").depth)
        assertEquals(3, snapshot.byId.getValue("b").descendantCount)
        assertEquals(listOf("tail", "a", "b", "c"), snapshot.nodes.map { it.id })
    }

    @Test
    fun duplicateIds_firstOccurrenceWinsAndGraphStaysConsistent() {
        val entities = listOf(
            star("a", content = "first"),
            star("a", content = "duplicate", parentId = "a"),
            star("b", parentId = "a"),
        )

        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 1_000L)

        assertEquals(2, snapshot.totalCount)
        assertEquals(listOf("a", "b"), snapshot.nodes.map { it.id })
        assertEquals("first", snapshot.byId.getValue("a").shortTitle)
        assertNull(snapshot.byId.getValue("a").parentId)
        assertEquals("a", snapshot.byId.getValue("b").parentId)
        assertEquals(listOf(StarRenderEdge("a", "b")), snapshot.edges)
        assertTrue(snapshot.brokenLinkChildIds.isEmpty())
    }

    @Test
    fun sizeLevelAndRadius_coverFiveSixAndCapAtNineteen() {
        val five = listOf(star("five")) + (1..5).map { star("f$it", parentId = "five") }
        val six = listOf(star("six")) + (1..6).map { star("s$it", parentId = "six") }

        val snap5 = StarRenderSnapshot.build(five, nowMillis = 1L)
        val snap6 = StarRenderSnapshot.build(six, nowMillis = 1L)

        assertEquals(5, snap5.byId.getValue("five").descendantCount)
        assertEquals(2, snap5.byId.getValue("five").sizeLevel) // Lv.2 ends at n = 5
        assertEquals(6, snap6.byId.getValue("six").descendantCount)
        assertEquals(3, snap6.byId.getValue("six").sizeLevel) // Lv.3 starts at n = 6

        val nineteen = listOf(star("root")) + (1..19).map { star("n$it", parentId = "root") }
        val snap19 = StarRenderSnapshot.build(nineteen, nowMillis = 1L)

        assertEquals(19, snap19.byId.getValue("root").descendantCount)
        assertEquals(
            StarRenderSnapshot.MAX_CORE_RADIUS_DP,
            snap19.byId.getValue("root").coreRadiusDp,
            0.0f,
        )
        assertTrue("n=18 is just below the cap", StarRenderSnapshot.coreRadiusDpFor(18) < StarRenderSnapshot.MAX_CORE_RADIUS_DP)
        assertEquals(3.0f, StarRenderSnapshot.coreRadiusDpFor(0), 0.0f)
        assertEquals(StarRenderSnapshot.MAX_CORE_RADIUS_DP, StarRenderSnapshot.coreRadiusDpFor(19), 0.0f)
        assertEquals(StarRenderSnapshot.MAX_CORE_RADIUS_DP, StarRenderSnapshot.coreRadiusDpFor(10_000), 0.0f)
        assertEquals(6.95f, snap5.byId.getValue("five").effectiveRadiusDp, 0.0f)
        assertEquals(8.55f, snap19.byId.getValue("root").effectiveRadiusDp, 0.0f)
    }

    @Test
    fun effectiveRadiusDp_groupsEveryStarIntoOneOfFourM1ToM4Tiers() {
        val expected = listOf(
            0 to 3.00f, // M1
            1 to 4.98f, // M2
            2 to 4.98f,
            3 to 6.95f, // M3
            5 to 6.95f,
            6 to 8.55f, // M4
            100 to 8.55f,
        )
        for ((descendants, dp) in expected) {
            assertEquals("n=$descendants", dp, StarRenderSnapshot.effectiveRadiusDpFor(descendants), 0.0001f)
        }
    }

    @Test
    fun constellationBounds_followOnlyTheAnchorsOwnSubtree() {
        val entities = listOf(
            star("named", constellationName = "远星", posX = 6.0, posY = 4.0),
            star("a", parentId = "named", posX = 10.0, posY = -2.0),
            star("b", parentId = "named", posX = -4.0, posY = 8.0),
            star("c", parentId = "named", posX = 2.0, posY = 1.0),
            star("outside", posX = 500.0, posY = 500.0),
        )
        val snapshot = StarRenderSnapshot.build(entities.map { it.copy(isManualPos = true) }, nowMillis = 1_000L)
        assertEquals(StarRenderBounds(-4f, -2f, 10f, 8f), snapshot.byId.getValue("named").constellationBounds)
        assertNull(snapshot.byId.getValue("outside").constellationBounds)
    }

    @Test
    fun autoLayoutDrivesNonManualStars_andManualCoordinatesAreKept() {
        val entities = listOf(
            star("manual", posX = 33.0, posY = -44.0, isManualPos = true).copy(createdAt = 1_000L),
            star("auto", posX = 999.0, posY = 999.0, isManualPos = false).copy(createdAt = 2_000L),
        )
        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 2_000L)

        val manual = snapshot.byId.getValue("manual")
        val auto = snapshot.byId.getValue("auto")
        assertEquals(33.0f, manual.posX, 0.0f)
        assertEquals(-44.0f, manual.posY, 0.0f)
        assertTrue(manual.isManualPos)
        val expected = StarAutoLayout.positionFor(1)
        assertEquals(expected.x, auto.posX, 1e-4f)
        assertEquals(expected.y, auto.posY, 1e-4f)
        assertFalse(auto.isManualPos)
    }

    @Test
    fun dimBrightness_defaultsToThresholdAndOldOpaqueContractsStayCompatible() {
        val day = 24L * 60 * 60 * 1_000L
        val now = 200L * day
        val atDue = now - StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS
        val entities = listOf(
            star("atDue", lastInteractedAt = atDue),
            star("dormant", lastInteractedAt = atDue - 1),
            star("incubating", status = StarStatus.INCUBATING, lastInteractedAt = atDue - 100L * day),
            star("parent", lastInteractedAt = atDue - 100L * day),
            star("child", parentId = "parent", lastInteractedAt = now),
        )
        val snapshot = StarRenderSnapshot.build(entities, nowMillis = now)
        assertEquals(DormancyParams(), snapshot.dormancy)
        assertEquals(1f, snapshot.byId.getValue("atDue").dimBrightness, 0f)
        assertFalse(snapshot.byId.getValue("atDue").isDimmed)
        assertEquals(0.35f, snapshot.byId.getValue("dormant").dimBrightness, 0f)
        assertTrue(snapshot.byId.getValue("dormant").isDimmed)
        assertEquals(1f, snapshot.byId.getValue("incubating").dimBrightness, 0f)
        assertEquals(1f, snapshot.byId.getValue("parent").dimBrightness, 0f)
        assertEquals(1f, snapshot.byId.getValue("child").dimBrightness, 0f)

        val replay = StarRenderSnapshot.build(listOf(entities[1]), nowMillis = now, applyDimming = false)
        assertEquals(1f, replay.byId.getValue("dormant").dimBrightness, 0f)
        assertFalse(replay.byId.getValue("dormant").isDimmed)
    }

    @Test
    fun dimBrightness_rampFollowsCoefficientWindowAndNeverDimsBeforeTheBoundary() {
        val day = 24L * 60 * 60 * 1_000L
        val now = 50L * day
        val ramp = DormancyParams(mode = DormancyMode.RAMP, floor = 0.35f, exponent = 1f, windowDays = 30)
        val snapshot = StarRenderSnapshot.build(
            stars = listOf(
                star("p0", lastInteractedAt = now),
                star("p15", lastInteractedAt = now - 15L * day),
                star("p30", lastInteractedAt = now - 30L * day),
                star("p45", lastInteractedAt = now - 45L * day),
                star("parent", lastInteractedAt = now - 45L * day),
                star("child", parentId = "parent", lastInteractedAt = now),
            ),
            nowMillis = now,
            dormancy = ramp,
        )
        assertEquals(1f, snapshot.byId.getValue("p0").dimBrightness, 0.0001f)
        assertEquals(0.675f, snapshot.byId.getValue("p15").dimBrightness, 0.0001f)
        assertEquals(0.35f, snapshot.byId.getValue("p30").dimBrightness, 0.0001f)
        assertEquals(0.35f, snapshot.byId.getValue("p45").dimBrightness, 0.0001f)
        assertFalse(snapshot.byId.getValue("p15").isDimmed)
        // RAMP is already at its floor at exactly 30 days, while the legacy
        // strict ">" isDimmed flag stays false at the boundary instant.
        assertFalse(snapshot.byId.getValue("p30").isDimmed)
        // Aging applies only to RAW leaf nodes, never to a parent or its child.
        assertEquals(1f, snapshot.byId.getValue("parent").dimBrightness, 0f)
        assertEquals(1f, snapshot.byId.getValue("child").dimBrightness, 0f)
        val replay = StarRenderSnapshot.build(
            stars = listOf(star("p15", lastInteractedAt = now - 15L * day)),
            nowMillis = now,
            applyDimming = false,
            dormancy = ramp,
        )
        assertEquals(1f, replay.byId.getValue("p15").dimBrightness, 0f)
    }

    @Test
    fun customStarSize_scalesTheBaselineAndCapsAtMaxDp() {
        val entities = listOf(star("root")) + (1..5).map { star("c$it", parentId = "root") }
        val custom = StarSizeParams(baseDp = 4f, logCoefficient = 2f, maxDp = 8f)
        val snapshot = StarRenderSnapshot.build(entities, nowMillis = 1_000L, starSize = custom)
        val root = snapshot.byId.getValue("root")
        assertEquals((4.0 + 2.0 * ln(6.0)).toFloat(), root.coreRadiusDp, 0.0001f)
        assertEquals(4f, snapshot.byId.getValue("c1").coreRadiusDp, 0.0001f)
        assertEquals(6.77f, root.effectiveRadiusDp, 0.0001f)
        assertEquals(4.00f, snapshot.byId.getValue("c1").effectiveRadiusDp, 0.0001f)
        assertEquals(5.39f, StarRenderSnapshot.effectiveRadiusDpFor(1, custom), 0.0001f)
        assertEquals(7.89f, StarRenderSnapshot.effectiveRadiusDpFor(6, custom), 0.0001f)
        val capped = StarRenderSnapshot.build(
            (0..100).map { star("n$it", parentId = if (it == 0) null else "n${it - 1}") },
            nowMillis = 1_000L,
            starSize = custom,
        )
        assertEquals(8f, capped.byId.getValue("n0").coreRadiusDp, 0f)
        // coreRadiusDp keeps the raw capped growth (8f), while the effective
        // M4 radius is sampled at the tier lower bound n=6 -> 4+2*ln(7)=7.89.
        assertEquals(7.89f, capped.byId.getValue("n0").effectiveRadiusDp, 0f)
    }
}
