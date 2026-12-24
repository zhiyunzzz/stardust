package com.stardust.app.ui.starmap

import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.DormancyParams
import com.stardust.app.core.theme.StarfieldMath

/**
 * Pure scheduling helper for the 30-day dimming refresh.
 *
 * The star map rebuilds its snapshot when the app resumes and whenever the
 * next RAW leaf is about to cross the dimming threshold. Keeping the schedule
 * math here makes the strict "now > last_interacted_at + 30 days" boundary
 * testable on the JVM without Android time sources.
 */
object StarDimRefresh {
    /**
     * Earliest wall-clock instant at which [StarRenderSnapshot.build] must run
     * again, or null when no future dimming change is pending.
     *
     * A star whose due instant equals the snapshot's time base is not dimmed
     * yet (the rule is strictly older than 30 days), so the refresh is
     * scheduled at `due + 1 ms`.
     */
    fun nextRefreshAt(
        snapshot: StarRenderSnapshot,
        dormancy: DormancyParams = snapshot.dormancy,
    ): Long? {
        val now = snapshot.generatedAtMillis
        if (dormancy.mode == DormancyMode.RAMP) {
            var earliest: Long? = null
            for (node in snapshot.nodes) {
                val due = node.dimDueAtMillis ?: continue
                if (due <= now) continue
                val candidate = minOf(due, now + RAMP_REFRESH_INTERVAL_MILLIS)
                if (earliest == null || candidate < earliest) earliest = candidate
            }
            return earliest
        }
        var earliestDue: Long? = null
        for (node in snapshot.nodes) {
            val due = node.dimDueAtMillis ?: continue
            if (due < now) continue
            if (earliestDue == null || due < earliestDue) earliestDue = due
        }
        val earliest = earliestDue ?: return null
        return if (earliest == Long.MAX_VALUE) null else earliest + 1L
    }

    /** Milliseconds to wait from [StarRenderSnapshot.generatedAtMillis], or null. */
    fun delayMillis(
        snapshot: StarRenderSnapshot,
        dormancy: DormancyParams = snapshot.dormancy,
    ): Long? {
        val next = nextRefreshAt(snapshot, dormancy) ?: return null
        return (next - snapshot.generatedAtMillis).coerceAtLeast(1L)
    }

    /** RAMP recomputes at most every six hours while a star is fading. */
    const val RAMP_REFRESH_INTERVAL_MILLIS: Long = 6L * 60 * 60 * 1000
}
