package com.stardust.app.core.export

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity

data class ImportPlan(
    val policy: ImportConflictPolicy,
    val preview: ImportPreview,
    val categoriesToInsert: List<CategoryEntity>,
    val categoriesToUpdate: List<CategoryEntity>,
    val starsToInsert: List<StarEntity>,
    val starsToUpdate: List<StarEntity>,
    val skippedStarIds: Set<String>,
    val generatedStarIds: Map<String, String>,
    val generatedCategoryIds: Map<String, String>,
)

sealed interface ImportPlanResult {
    data class Planned(val plan: ImportPlan) : ImportPlanResult
    data class Rejected(val errors: List<String>) : ImportPlanResult
}

/**
 * Pure import planning: previews counts, applies the selected conflict policy,
 * detaches missing parents/categories, and verifies the final graph is acyclic
 * before the repository opens a write transaction.
 */
object ImportPlanner {
    fun plan(
        payload: BackupPayload,
        existingStars: List<StarEntity>,
        existingCategories: List<CategoryEntity>,
        policy: ImportConflictPolicy,
        newId: () -> String,
    ): ImportPlanResult {
        val errors = validateIncoming(payload)
        if (errors.isNotEmpty()) return ImportPlanResult.Rejected(errors)

        val existingStarById = existingStars.associateBy { it.id }
        val existingCategoryIds = existingCategories.mapTo(HashSet()) { it.id }
        val incomingStarIds = payload.stars.mapTo(HashSet()) { it.id }
        val incomingCategoryIds = payload.categories.mapTo(HashSet()) { it.id }
        val usedIds = HashSet<String>()
        usedIds += existingStarById.keys
        usedIds += existingCategoryIds
        usedIds += incomingStarIds
        usedIds += incomingCategoryIds

        fun freshId(): String {
            var candidate = newId()
            var attempts = 0
            while (candidate.isBlank() || !usedIds.add(candidate)) {
                if (++attempts > 64) throw IllegalStateException("无法生成唯一 ID")
                candidate = newId()
            }
            return candidate
        }

        val conflictStarIds = incomingStarIds.filterTo(HashSet()) { it in existingStarById }
        val conflictCategoryIds = incomingCategoryIds.filterTo(HashSet()) { it in existingCategoryIds }

        val starIdMap = LinkedHashMap<String, String>()
        val categoryIdMap = LinkedHashMap<String, String>()
        for (id in payload.stars.map { it.id }) {
            starIdMap[id] = if (policy == ImportConflictPolicy.REGENERATE_IDS) freshId() else id
        }
        for (id in payload.categories.map { it.id }) {
            categoryIdMap[id] = if (policy == ImportConflictPolicy.REGENERATE_IDS && id in existingCategoryIds) {
                freshId()
            } else {
                id
            }
        }

        val categoriesToInsert = ArrayList<CategoryEntity>()
        val categoriesToUpdate = ArrayList<CategoryEntity>()
        for (category in payload.categories) {
            val mapped = category.copy(id = categoryIdMap.getValue(category.id))
            when {
                mapped.id !in existingCategoryIds -> categoriesToInsert += mapped
                policy == ImportConflictPolicy.OVERWRITE -> categoriesToUpdate += mapped
                // SKIP keeps existing category; REGENERATE never maps onto an existing id.
            }
        }

        val starsToInsert = ArrayList<StarEntity>()
        val starsToUpdate = ArrayList<StarEntity>()
        val skipped = LinkedHashSet<String>()
        val danglingParents = ArrayList<String>()
        val missingCategories = ArrayList<String>()

        for (star in payload.stars) {
            if (policy == ImportConflictPolicy.SKIP && star.id in existingStarById) {
                skipped += star.id
                continue
            }
            val mappedId = starIdMap.getValue(star.id)
            val mappedParent = when (val parent = star.parentId) {
                null -> null
                in incomingStarIds -> if (policy == ImportConflictPolicy.REGENERATE_IDS) {
                    starIdMap.getValue(parent)
                } else {
                    parent
                }
                in existingStarById -> parent
                else -> {
                    danglingParents += star.id
                    null
                }
            }
            val mappedCategory = when (val category = star.categoryId) {
                null -> null
                else -> categoryIdMap[category] ?: category.takeIf { it in existingCategoryIds } ?: run {
                    missingCategories += star.id
                    null
                }
            }
            val transformed = star.copy(id = mappedId, parentId = mappedParent, categoryId = mappedCategory)
            if (transformed.id in existingStarById) {
                starsToUpdate += transformed
            } else {
                starsToInsert += transformed
            }
        }

        val finalStars = LinkedHashMap<String, StarEntity>()
        existingStars.forEach { finalStars[it.id] = it }
        starsToUpdate.forEach { finalStars[it.id] = it }
        starsToInsert.forEach { finalStars[it.id] = it }
        if (containsCycle(finalStars)) {
            return ImportPlanResult.Rejected(listOf("检测到循环引用，已拒绝导入；未写入任何数据"))
        }

        val preview = ImportPreview(
            policy = policy,
            starCount = payload.stars.size,
            categoryCount = payload.categories.size,
            conflictCount = conflictStarIds.size,
            danglingParentCount = danglingParents.size,
            missingCategoryCount = missingCategories.size,
        )
        return ImportPlanResult.Planned(
            ImportPlan(
                policy = policy,
                preview = preview,
                categoriesToInsert = categoriesToInsert,
                categoriesToUpdate = categoriesToUpdate,
                starsToInsert = starsToInsert,
                starsToUpdate = starsToUpdate,
                skippedStarIds = skipped,
                generatedStarIds = starIdMap.filter { (old, new) -> old != new },
                generatedCategoryIds = categoryIdMap.filter { (old, new) -> old != new },
            ),
        )
    }

    private fun validateIncoming(payload: BackupPayload): List<String> {
        val errors = ArrayList<String>()
        val starIds = HashSet<String>()
        payload.stars.forEachIndexed { index, star ->
            if (star.id.isBlank()) errors += "stars[$index].id 不能为空"
            if (!starIds.add(star.id)) errors += "stars[$index].id 重复：${star.id}"
        }
        val categoryIds = HashSet<String>()
        payload.categories.forEachIndexed { index, category ->
            if (category.id.isBlank()) errors += "categories[$index].id 不能为空"
            if (!categoryIds.add(category.id)) errors += "categories[$index].id 重复：${category.id}"
        }
        return errors
    }

    /** True when following parent links from any node revisits a node in the current walk. */
    internal fun containsCycle(stars: Map<String, StarEntity>): Boolean {
        val state = HashMap<String, Int>()
        for (id in stars.keys) {
            if (state[id] == 2) continue
            val path = ArrayList<String>()
            var current: String? = id
            while (current != null) {
                val star = stars[current] ?: break
                when (state[current]) {
                    1 -> return true
                    2 -> break
                }
                state[current] = 1
                path += current
                val parent = star.parentId
                current = if (parent != null && stars.containsKey(parent)) parent else null
            }
            for (visited in path) state[visited] = 2
        }
        return false
    }
}
