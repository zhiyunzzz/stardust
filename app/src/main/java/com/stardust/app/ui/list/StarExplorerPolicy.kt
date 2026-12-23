package com.stardust.app.ui.list

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import kotlin.random.Random

enum class StarListMode { TIMELINE, CONSTELLATION }

sealed interface StarCategoryFilter {
    data object All : StarCategoryFilter
    data object Uncategorized : StarCategoryFilter
    data class One(val categoryId: String) : StarCategoryFilter
}

data class StarExplorerQuery(
    val search: String = "",
    val category: StarCategoryFilter = StarCategoryFilter.All,
    val statuses: Set<StarStatus> = emptySet(),
    val hideLanded: Boolean = false,
    val mode: StarListMode = StarListMode.TIMELINE,
)

data class StarExplorerRow(
    val star: StarEntity,
    val depth: Int,
    val hasChildren: Boolean,
    val collapsed: Boolean,
)

/**
 * Pure filtering/ordering for the L1 list panel. Search, category/status filters
 * and collapsed branches are all applied without touching the database.
 */
object StarExplorerPolicy {
    fun filter(
        stars: List<StarEntity>,
        categories: List<CategoryEntity>,
        query: StarExplorerQuery,
    ): List<StarEntity> {
        val categoryNames = categories.associate { it.id to it.name }
        val needle = query.search.trim()
        return stars.asSequence().filter { star ->
            if (query.hideLanded && star.status == StarStatus.LANDED) return@filter false
            if (query.statuses.isNotEmpty() && star.status !in query.statuses) return@filter false
            when (val category = query.category) {
                StarCategoryFilter.All -> Unit
                StarCategoryFilter.Uncategorized -> if (star.categoryId != null) return@filter false
                is StarCategoryFilter.One -> if (star.categoryId != category.categoryId) return@filter false
            }
            if (needle.isNotEmpty()) {
                val matches = star.content.contains(needle, ignoreCase = true) ||
                    star.constellationName?.contains(needle, ignoreCase = true) == true ||
                    (star.categoryId?.let(categoryNames::get)?.contains(needle, ignoreCase = true) == true)
                if (!matches) return@filter false
            }
            true
        }.toList()
    }

    fun timeline(
        stars: List<StarEntity>,
        categories: List<CategoryEntity>,
        query: StarExplorerQuery,
    ): List<StarExplorerRow> = filter(stars, categories, query)
        .sortedWith(
            compareByDescending<StarEntity> { it.lastInteractedAt }
                .thenByDescending { it.createdAt }
                .thenBy { it.id },
        )
        .map { StarExplorerRow(it, depth = 0, hasChildren = false, collapsed = false) }

    /** Indented forest in stable chronological sibling order; iterative + cycle-safe. */
    fun forest(
        stars: List<StarEntity>,
        categories: List<CategoryEntity>,
        query: StarExplorerQuery,
        collapsed: Set<String>,
    ): List<StarExplorerRow> {
        val visible = filter(stars, categories, query)
        if (visible.isEmpty()) return emptyList()
        val ordered = visible.sortedWith(compareBy<StarEntity> { it.createdAt }.thenBy { it.id })
        val ids = ordered.mapTo(HashSet()) { it.id }
        val children = ordered.groupBy { star ->
            star.parentId?.takeIf { it != star.id && it in ids }
        }
        val naturalRoots = ordered.filter { star ->
            val parent = star.parentId
            parent == null || parent == star.id || parent !in ids
        }

        // Reachability ignores collapse so a folded branch is hidden rather
        // than mistaken for a cycle leftover. Only truly unreachable rows
        // (legacy cycles) are promoted to roots.
        val reachable = HashSet<String>(ordered.size)
        val probe = ArrayDeque<StarEntity>()
        naturalRoots.forEach { star ->
            if (reachable.add(star.id)) probe.addLast(star)
        }
        while (probe.isNotEmpty()) {
            val star = probe.removeLast()
            children[star.id].orEmpty().forEach { child ->
                if (reachable.add(child.id)) probe.addLast(child)
            }
        }
        val effectiveRoots = naturalRoots + ordered.filter { it.id !in reachable }

        val visited = HashSet<String>()
        val rows = ArrayList<StarExplorerRow>(ordered.size)
        val stack = ArrayDeque<Pair<StarEntity, Int>>()
        // The stack pops from the tail, so push roots in reverse to emit them
        // (and every sibling group) in stable chronological order.
        effectiveRoots.asReversed().forEach { star ->
            stack.addLast(star to 0)
        }
        while (stack.isNotEmpty()) {
            val (star, depth) = stack.removeLast()
            if (!visited.add(star.id)) continue
            val kids = children[star.id].orEmpty().filter { it.id !in visited }
            val isCollapsed = star.id in collapsed
            rows += StarExplorerRow(star, depth, hasChildren = kids.isNotEmpty(), collapsed = isCollapsed)
            if (!isCollapsed) {
                for (index in kids.indices.reversed()) stack.addLast(kids[index] to depth + 1)
            }
        }
        return rows
    }

    fun pickRandom(stars: List<StarEntity>, random: Random = Random.Default): StarEntity? =
        if (stars.isEmpty()) null else stars[random.nextInt(stars.size)]
}
