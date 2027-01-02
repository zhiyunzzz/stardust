package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import com.stardust.app.core.layout.StarAutoLayout
import com.stardust.app.core.theme.DormancyParams
import com.stardust.app.core.theme.StarSizeParams
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus

/** Normalized world-space position used by the star-map renderer. */
@Immutable
data class StarRenderPoint(val x: Float, val y: Float)

/** A directed parent -> child link that should be drawn in the star map. */
@Immutable
data class StarRenderEdge(val parentId: String, val childId: String)

/** Subtree bounding box in world dp, spanning the centres of a constellation's stars. */
@Immutable
data class StarRenderBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

/**
 * One star with every aggregate the Canvas layer needs, computed once per
 * snapshot (DESIGN_SYSTEM.md §6.1/§6.4, GATE1_PLAN.md §3 "StarRenderSnapshot").
 *
 * [parentId] is the *effective* parent after corrupt links have been broken:
 * a dangling parent or the closing edge of a cycle is ignored and listed in
 * [StarRenderSnapshot.brokenLinkChildIds]. [constellationCentroid] is non-null
 * only for a named constellation anchor (n >= 3, non-blank name).
 *
 * [dimDueAtMillis] is the wall-clock instant at which a RAW leaf crosses the
 * 30-day threshold; it is null for other nodes and when dimming is bypassed.
 * The renderer only uses it to schedule its next snapshot refresh.
 */
@Immutable
data class StarRenderNode(
    val id: String,
    val parentId: String?,
    val categoryId: String?,
    val shortTitle: String,
    val constellationName: String?,
    val constellationCentroid: StarRenderPoint?,
    val status: StarStatus,
    val depth: Int,
    val descendantCount: Int,
    val coreRadiusDp: Float,
    val isDimmed: Boolean,
    val posX: Float,
    val posY: Float,
    val isManualPos: Boolean,
    val dimDueAtMillis: Long? = null,
    /** Effective glyph brightness for the current dormancy mode (1 = full). */
    val dimBrightness: Float = 1f,
    /**
     * S10i M1–M4 tier radius used by every visual consumer (glyph, viewport
     * fit, hit target). [coreRadiusDp] stays as the continuous log curve.
     */
    val effectiveRadiusDp: Float = coreRadiusDp,
    /**
     * Non-null only for a named constellation anchor: bounds of the subtree's
     * star centres. The label sits above the top-centre of this box.
     */
    val constellationBounds: StarRenderBounds? = null,
) {
    /** Star-size tier from DESIGN_SYSTEM.md §6.1: Lv.0 / Lv.1 / Lv.2 / Lv.3. */
    val sizeLevel: Int
        get() = when (descendantCount) {
            0 -> 0
            in 1..2 -> 1
            in 3..5 -> 2
            else -> 3
        }
}

/**
 * Immutable star-map render input for one frame.
 *
 * Built in a single iterative pass: O(V + E) time and memory, no recursive
 * traversal and no per-frame tree walking. Malformed parent links never throw
 * and never cause an infinite loop; they are degraded to roots and exposed via
 * [brokenLinkChildIds] so the renderer can stay alive.
 */
@Immutable
data class StarRenderSnapshot(
    val nodes: List<StarRenderNode>,
    val edges: List<StarRenderEdge>,
    val byId: Map<String, StarRenderNode>,
    /**
     * IDs of child stars whose declared parent link was dropped (dangling
     * parent, self-link, or the closing edge of a cycle). These stars render as
     * roots. The set holds child ids, not parent ids.
     */
    val brokenLinkChildIds: Set<String>,
    val generatedAtMillis: Long,
    val dormancy: DormancyParams = DormancyParams(),
) {
    val isEmpty: Boolean get() = nodes.isEmpty()

    val totalCount: Int get() = nodes.size

    val hasBrokenLinks: Boolean get() = brokenLinkChildIds.isNotEmpty()

    companion object {
        /** Short title: first non-blank line, at most this many Unicode code points. */
        const val SHORT_TITLE_MAX_CODE_POINTS = 13

        /** "超过 30 天未互动" — strictly greater than this threshold. */
        const val DEFAULT_DIM_AFTER_MILLIS: Long = 30L * 24 * 60 * 60 * 1000

        /** `Lv.2` requires at least 3 descendants (n >= 3). */
        const val MIN_CONSTELLATION_DESCENDANTS = 3

        const val MAX_CORE_RADIUS_DP: Float = 11.5f
        private const val ELLIPSIS = "\u2026"

        /**
         * Build a render snapshot from a list of stars.
         *
         * @param nowMillis time base for [StarRenderNode.isDimmed]; callers refresh
         * the snapshot on foreground/resume/timer so the 30-day window stays honest.
         * @param applyDimming pass false for time-lapse replay (S6), which must
         * ignore the 30-day dimming entirely.
         */
        fun build(
            stars: List<StarEntity>,
            nowMillis: Long,
            dimAfterMillis: Long = DEFAULT_DIM_AFTER_MILLIS,
            applyDimming: Boolean = true,
            dormancy: DormancyParams = DormancyParams(),
            starSize: StarSizeParams = StarSizeParams(),
            whisperIds: Set<String> = emptySet(),
        ): StarRenderSnapshot {
            if (stars.isEmpty()) {
                return StarRenderSnapshot(
                    nodes = emptyList(),
                    edges = emptyList(),
                    byId = emptyMap(),
                    brokenLinkChildIds = emptySet(),
                    generatedAtMillis = nowMillis,
                    dormancy = dormancy,
                )
            }

            // 1. De-duplicate by id while preserving input order (DB guarantees
            // uniqueness; this keeps the builder total even on hostile input).
            val uniqueStars = ArrayList<StarEntity>(stars.size)
            val indexById = HashMap<String, Int>(stars.size * 2)
            for (star in stars) {
                if (indexById.containsKey(star.id)) continue
                indexById[star.id] = uniqueStars.size
                uniqueStars.add(star)
            }
            val count = uniqueStars.size
            // S2b: auto stars get a deterministic golden-angle slot; manual
            // stars keep their stored coordinates. Every downstream position
            // (node pos, subtree centroid, viewport fit) consumes this map.
            // Whisper stars that are not manually pinned are laid out on the
            // outer ring around the non-whisper core (WhisperRingLayout);
            // manual positions are never touched.
            val layout = StarAutoLayout.layout(uniqueStars, whisperIds)

            // 2. Resolve declared parents to indices; -1 = root or missing parent.
            val declaredParent = IntArray(count) { index ->
                val parentId = uniqueStars[index].parentId
                if (parentId == null) -1 else indexById[parentId] ?: -1
            }

            // 3. Iterative cycle-breaking. 0 = unvisited, 1 = on current walk,
            // 2 = done. The closing edge of a cycle is dropped by turning the
            // last node of the walk into a root; every node is visited once.
            val effectiveParent = IntArray(count) { -1 }
            val broken = LinkedHashSet<String>()
            val state = IntArray(count)
            val path = IntArray(count)
            for (start in 0 until count) {
                if (state[start] != 0) continue
                var length = 0
                var current = start
                while (current >= 0 && state[current] == 0) {
                    state[current] = 1
                    path[length++] = current
                    current = declaredParent[current]
                }
                val closesCycle = current >= 0 && state[current] == 1
                for (position in 0 until length) {
                    val index = path[position]
                    state[index] = 2
                    val declared = declaredParent[index]
                    effectiveParent[index] = declared
                    // A declared parent that does not exist is ignored.
                    if (declared < 0 && uniqueStars[index].parentId != null) {
                        broken.add(uniqueStars[index].id)
                    }
                }
                if (closesCycle) {
                    val closing = path[length - 1]
                    effectiveParent[closing] = -1
                    broken.add(uniqueStars[closing].id)
                }
            }

            // 4. Children adjacency + roots, then BFS for depth and reverse order.
            val children = Array(count) { mutableListOf<Int>() }
            val roots = ArrayList<Int>()
            for (index in 0 until count) {
                val parent = effectiveParent[index]
                if (parent >= 0) children[parent].add(index) else roots.add(index)
            }
            val bfsOrder = IntArray(count)
            val depth = IntArray(count) { -1 }
            var tail = 0
            for (root in roots) {
                depth[root] = 0
                bfsOrder[tail++] = root
            }
            var head = 0
            while (head < tail) {
                val parent = bfsOrder[head++]
                val childDepth = depth[parent] + 1
                for (child in children[parent]) {
                    depth[child] = childDepth
                    bfsOrder[tail++] = child
                }
            }
            check(tail == count) { "cycle-breaking produced an unreachable star; this is a bug" }

            // 5. Reverse BFS accumulation: subtree size + positional sums.
            val subtreeSize = IntArray(count) { 1 }
            val sumX = DoubleArray(count) { layout.getValue(uniqueStars[it].id).x.toDouble() }
            val sumY = DoubleArray(count) { layout.getValue(uniqueStars[it].id).y.toDouble() }
            val minX = DoubleArray(count) { layout.getValue(uniqueStars[it].id).x.toDouble() }
            val maxX = DoubleArray(count) { layout.getValue(uniqueStars[it].id).x.toDouble() }
            val minY = DoubleArray(count) { layout.getValue(uniqueStars[it].id).y.toDouble() }
            val maxY = DoubleArray(count) { layout.getValue(uniqueStars[it].id).y.toDouble() }
            for (position in count - 1 downTo 0) {
                val index = bfsOrder[position]
                val parent = effectiveParent[index]
                if (parent >= 0) {
                    subtreeSize[parent] += subtreeSize[index]
                    sumX[parent] += sumX[index]
                    sumY[parent] += sumY[index]
                    if (minX[index] < minX[parent]) minX[parent] = minX[index]
                    if (maxX[index] > maxX[parent]) maxX[parent] = maxX[index]
                    if (minY[index] < minY[parent]) minY[parent] = minY[index]
                    if (maxY[index] > maxY[parent]) maxY[parent] = maxY[index]
                }
            }

            // 6. Materialise nodes in the original input order; edges in input order.
            val nodes = ArrayList<StarRenderNode>(count)
            for (index in 0 until count) {
                val star = uniqueStars[index]
                val descendants = subtreeSize[index] - 1
                val namedAnchor = descendants >= MIN_CONSTELLATION_DESCENDANTS &&
                    !star.constellationName.isNullOrBlank()
                val centroid = if (namedAnchor) {
                    val size = subtreeSize[index].toDouble()
                    StarRenderPoint(
                        x = (sumX[index] / size).toFloat(),
                        y = (sumY[index] / size).toFloat(),
                    )
                } else {
                    null
                }
                val bounds = if (namedAnchor) {
                    StarRenderBounds(
                        minX = minX[index].toFloat(),
                        minY = minY[index].toFloat(),
                        maxX = maxX[index].toFloat(),
                        maxY = maxY[index].toFloat(),
                    )
                } else {
                    null
                }
                val parentIndex = effectiveParent[index]
                val position = layout.getValue(star.id)
                val rawLeaf = star.status == StarStatus.RAW && descendants == 0
                val dimDue = if (applyDimming && rawLeaf) {
                    star.lastInteractedAt + dimAfterMillis
                } else {
                    null
                }
                val dimBrightness = if (dimDue == null) {
                    1f
                } else {
                    StarfieldMath.dimBrightness(
                        nowMillis = nowMillis,
                        lastInteractedAtMillis = star.lastInteractedAt,
                        dimAfterMillis = dimAfterMillis,
                        applyDimming = applyDimming,
                        isRawLeaf = rawLeaf,
                        dormancy = dormancy,
                    )
                }
                nodes.add(
                    StarRenderNode(
                        id = star.id,
                        parentId = if (parentIndex >= 0) uniqueStars[parentIndex].id else null,
                        categoryId = star.categoryId,
                        shortTitle = shortTitleOf(star.content),
                        constellationName = star.constellationName,
                        constellationCentroid = centroid,
                        status = star.status,
                        depth = depth[index],
                        descendantCount = descendants,
                        coreRadiusDp = StarfieldMath.starRadiusDp(descendants, starSize),
                        isDimmed = dimDue != null && nowMillis > dimDue,
                        posX = position.x,
                        posY = position.y,
                        isManualPos = star.isManualPos,
                        dimDueAtMillis = dimDue,
                        dimBrightness = dimBrightness,
                        effectiveRadiusDp = StarfieldMath.starEffectiveRadiusDp(descendants, starSize),
                        constellationBounds = bounds,
                    ),
                )
            }
            val edges = ArrayList<StarRenderEdge>(count - roots.size)
            for (index in 0 until count) {
                val parentIndex = effectiveParent[index]
                if (parentIndex >= 0) {
                    edges.add(
                        StarRenderEdge(
                            parentId = uniqueStars[parentIndex].id,
                            childId = uniqueStars[index].id,
                        ),
                    )
                }
            }
            val byId = LinkedHashMap<String, StarRenderNode>(count * 2)
            for (node in nodes) byId[node.id] = node

            return StarRenderSnapshot(
                nodes = nodes,
                edges = edges,
                byId = byId,
                brokenLinkChildIds = broken,
                generatedAtMillis = nowMillis,
                dormancy = dormancy,
            )
        }

        /** `min(11.5, 3.0 + 2.85 * ln(1 + n))`, DESIGN_SYSTEM.md §6.1. */
        fun coreRadiusDpFor(descendantCount: Int): Float {
            return StarfieldMath.starRadiusDp(descendantCount)
        }

        /** S10i M1–M4 tier radius (2-decimal dp), applicable from [StarSizeParams]. */
        fun effectiveRadiusDpFor(
            descendantCount: Int,
            starSize: StarSizeParams = StarSizeParams(),
        ): Float {
            return StarfieldMath.starEffectiveRadiusDp(descendantCount, starSize)
        }

        /**
         * First non-blank line, trimmed, truncated to 13 Unicode code points
         * with an ellipsis. Operates on code points (never UTF-16 units), so a
         * surrogate pair is never split.
         */
        fun shortTitleOf(content: String): String {
            val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (firstLine.isEmpty()) return ""
            if (firstLine.codePointCount(0, firstLine.length) <= SHORT_TITLE_MAX_CODE_POINTS) {
                return firstLine
            }
            val end = firstLine.offsetByCodePoints(0, SHORT_TITLE_MAX_CODE_POINTS)
            return firstLine.substring(0, end) + ELLIPSIS
        }
    }
}
