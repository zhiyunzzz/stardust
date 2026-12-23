package com.stardust.app.core.debug

import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import java.util.Locale
import java.util.Random

/**
 * Deterministic Debug-only stress fixture planner (no Android/Room imports
 * beyond the plain entity). Produces a forest with 4 levels (roots + depth
 * 1..3), named constellation roots, mixed statuses, old RAW leaves that will
 * dim, and timestamps spread across the last 120 days.
 *
 * Ids are prefixed `debug-<hex seed>-...` and every row sets
 * `isDebugSeed = true`, so the cleanup path can remove them without touching
 * user stars.
 */
object DebugSeedPlanner {
    val SUPPORTED_COUNTS = listOf(50, 150)
    const val MAX_DEPTH = 3
    const val SPAN_DAYS = 120
    const val DIM_AFTER_DAYS = 31L
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    fun plan(
        count: Int,
        nowMillis: Long,
        seed: Long,
        categoryIds: List<String>,
    ): List<StarEntity> {
        require(count in SUPPORTED_COUNTS) {
            "debug seed count must be one of $SUPPORTED_COUNTS"
        }
        val rnd = Random(seed)
        val rootCount: Int
        val level1Count: Int
        val level2Count: Int
        if (count == 50) {
            rootCount = 5; level1Count = 10; level2Count = 15
        } else {
            rootCount = 10; level1Count = 20; level2Count = 40
        }
        val l1Start = rootCount
        val l2Start = l1Start + level1Count
        val l3Start = l2Start + level2Count
        val level3Count = count - l3Start
        require(level3Count > 0) { "debug seed layers must leave room for leaves" }

        val hash = java.lang.Long.toHexString(seed)
        val ids = Array(count) { index ->
            "debug-$hash-" + index.toString().padStart(3, '0')
        }
        val existingCategories = categoryIds.filter { it.isNotBlank() }
        val result = ArrayList<StarEntity>(count)

        for (index in 0 until count) {
            val depth: Int
            val parentIndex: Int?
            when {
                index < l1Start -> {
                    depth = 0
                    parentIndex = null
                }
                index < l2Start -> {
                    depth = 1
                    parentIndex = (index - l1Start) % rootCount
                }
                index < l3Start -> {
                    depth = 2
                    // First give every depth-1 node at least one child so a
                    // randomly empty branch can never become a dim leaf; the
                    // remaining level-2 nodes spread across level 1.
                    val secondLevelIndex = index - l2Start
                    parentIndex = l1Start + if (secondLevelIndex < level1Count) {
                        secondLevelIndex
                    } else {
                        rnd.nextInt(level1Count)
                    }
                }
                else -> {
                    depth = 3
                    // First give every depth-2 node at least one child so the
                    // forest always has exactly the planned leaf count; the
                    // remaining leaves spread randomly across level 2.
                    val leafIndex = index - l3Start
                    parentIndex = l2Start + if (leafIndex < level2Count) {
                        leafIndex
                    } else {
                        rnd.nextInt(level2Count)
                    }
                }
            }
            val leafIndex = index - l3Start
            val isLeaf = depth == 3
            val dimLeaf = isLeaf && leafIndex % 4 == 0
            val status: StarStatus = when {
                isLeaf -> StarStatus.RAW
                depth == 0 -> StarStatus.LANDED
                index % 5 == 0 -> StarStatus.INCUBATING
                index % 7 == 0 -> StarStatus.LANDED
                else -> StarStatus.RAW
            }

            var createdAt = nowMillis -
                rnd.nextInt(SPAN_DAYS * 24 * 60).toLong() * 60_000L -
                rnd.nextInt(60_000)
            val lastInteractedAt: Long
            if (isLeaf) {
                lastInteractedAt = if (dimLeaf) {
                    nowMillis - (DIM_AFTER_DAYS + 1 + rnd.nextInt(60)) * DAY_MILLIS
                } else {
                    nowMillis - rnd.nextInt(29) * DAY_MILLIS - rnd.nextInt(DAY_MILLIS.toInt())
                }
                if (createdAt > lastInteractedAt) createdAt = lastInteractedAt - 60_000L
            } else {
                lastInteractedAt = minOf(nowMillis, createdAt + rnd.nextInt(10) * DAY_MILLIS)
            }
            val updatedAt = minOf(nowMillis, maxOf(createdAt, createdAt + rnd.nextInt(8) * DAY_MILLIS))
            val categoryId = if (existingCategories.isEmpty()) {
                null
            } else {
                existingCategories[index % existingCategories.size]
            }
            val constellationName = when (index) {
                0 -> "造数星群 · 北辰"
                1 -> "造数星群 · 南箕"
                else -> null
            }
            result += StarEntity(
                id = ids[index],
                content = String.format(
                    Locale.US,
                    "造数样本 #%03d · 第 %d 层 · 仅用于调试验收",
                    index + 1,
                    depth,
                ),
                categoryId = categoryId,
                parentId = parentIndex?.let { ids[it] },
                constellationName = constellationName,
                status = status,
                posX = 0.0,
                posY = 0.0,
                isManualPos = false,
                version = 1,
                createdAt = createdAt,
                updatedAt = updatedAt,
                lastInteractedAt = lastInteractedAt,
                landedAt = if (status == StarStatus.LANDED) createdAt else null,
                isDebugSeed = true,
            )
        }
        return result
    }
}
