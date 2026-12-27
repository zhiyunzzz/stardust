package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset

/** One indented row of an expanded star-tree outline. */
data class StarOutlineRow(
    val id: String,
    val depth: Int,
    val shortTitle: String,
    val hasChildren: Boolean,
)

/** Snapshot of the coordinates to restore after a drag or an explicit auto re-layout. */
data class StarPositionUndo(
    val starId: String,
    val previousPosX: Double,
    val previousPosY: Double,
    val wasManual: Boolean,
    val previousParentId: String? = null,
    val restoreParent: Boolean = false,
)

/** Result of selecting a star with optional motif divergence resonance. */
data class StarDivergenceSelection(
    /** Selected star, ancestors, and full descendant subtree (brightened links + stars). */
    val branchIds: Set<String>,
    /** Other motif-marked stars present in this snapshot when the selected star is a motif. */
    val peerMotifIds: Set<String>,
)

/**
 * The selected branch: the selected star, every ancestor up to the root, and
 * its whole descendant subtree. Iterative with a visited set on both walks.
 */
fun StarRenderSnapshot.branchIdsFor(selectedId: String?): Set<String> {
    val selected = selectedId?.let { byId[it] } ?: return emptySet()
    val result = LinkedHashSet<String>()
    val visited = HashSet<String>()
    var cursor: StarRenderNode? = selected
    while (cursor != null && visited.add(cursor.id)) {
        result.add(cursor.id)
        cursor = cursor.parentId?.let { byId[it] }
    }
    val children = HashMap<String, MutableList<String>>()
    for (node in nodes) {
        val parent = node.parentId ?: continue
        children.getOrPut(parent) { ArrayList() }.add(node.id)
    }
    val stack = ArrayDeque<String>()
    stack.addLast(selected.id)
    while (stack.isNotEmpty()) {
        val id = stack.removeLast()
        result.add(id)
        for (child in children[id].orEmpty()) {
            if (visited.add(child)) stack.addLast(child)
        }
    }
    return result
}

/**
 * Resolves divergence linkage for [selectedId]: always includes its own
 * parent/descendant branch; when [selectedId] itself is motif-marked, other
 * motif stars currently in the snapshot are returned as [StarDivergenceSelection.peerMotifIds]
 * so they gently resonate without fabricating non-tree edges.
 */
fun StarRenderSnapshot.divergenceIdsFor(
    selectedId: String?,
    motifIds: Set<String>,
): StarDivergenceSelection {
    val branch = branchIdsFor(selectedId)
    if (selectedId == null || branch.isEmpty() || selectedId !in motifIds) {
        return StarDivergenceSelection(branchIds = branch, peerMotifIds = emptySet())
    }
    val peers = motifIds.filterTo(LinkedHashSet()) { it != selectedId && it in byId }
    return StarDivergenceSelection(branchIds = branch, peerMotifIds = peers)
}

/**
 * Pre-order outline of [rootId]'s subtree (root at depth 0). Uses an explicit
 * stack + visited set so a 15+ level chain cannot overflow the JVM stack.
 */
fun StarRenderSnapshot.outlineRowsFor(rootId: String): List<StarOutlineRow> {
    if (rootId !in byId) return emptyList()
    val children = HashMap<String, MutableList<StarRenderNode>>()
    for (node in nodes) {
        val parent = node.parentId ?: continue
        children.getOrPut(parent) { ArrayList() }.add(node)
    }
    val rows = ArrayList<StarOutlineRow>()
    val visited = HashSet<String>()
    val stack = ArrayDeque<Pair<String, Int>>()
    stack.addLast(rootId to 0)
    while (stack.isNotEmpty()) {
        val (id, depth) = stack.removeLast()
        if (!visited.add(id)) continue
        val node = byId[id] ?: continue
        val kids = children[id].orEmpty()
        rows.add(
            StarOutlineRow(
                id = id,
                depth = depth,
                shortTitle = node.shortTitle.ifEmpty { "未命名" },
                hasChildren = kids.isNotEmpty(),
            ),
        )
        for (index in kids.indices.reversed()) {
            stack.addLast(kids[index].id to depth + 1)
        }
    }
    return rows
}

/**
 * Screen-space hit test. Every star gets at least a 48dp × 48dp target
 * (`minHitRadiusDp = 24dp`); larger stars grow by their visual radius + 8dp.
 * Returns the nearest candidate or null.
 */
fun StarRenderSnapshot.hitTestStar(
    screenPoint: Offset,
    viewport: StarMapViewport,
    densityPx: Float,
    minHitRadiusDp: Float = 24f,
): String? {
    if (densityPx <= 0f) return null
    var bestId: String? = null
    var bestDistance = Float.MAX_VALUE
    for (node in nodes) {
        val worldPx = StarRenderPoint(node.posX * densityPx, node.posY * densityPx)
        val center = StarMapViewportPolicy.worldToScreen(worldPx, viewport)
        val dx = screenPoint.x - center.x
        val dy = screenPoint.y - center.y
        val distance = kotlin.math.sqrt(dx * dx + dy * dy)
        val radius = maxOf(minHitRadiusDp, node.effectiveRadiusDp + 8f) * densityPx
        if (distance <= radius && distance < bestDistance) {
            bestDistance = distance
            bestId = node.id
        }
    }
    return bestId
}
