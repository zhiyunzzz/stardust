package com.stardust.app.ui.starmap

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
    fun nextRefreshAt(snapshot: StarRenderSnapshot): Long? {
        var earliestDue: Long? = null
        for (node in snapshot.nodes) {
            val due = node.dimDueAtMillis ?: continue
            if (due < snapshot.generatedAtMillis) continue
            if (earliestDue == null || due < earliestDue) earliestDue = due
        }
        val earliest = earliestDue ?: return null
        return if (earliest == Long.MAX_VALUE) null else earliest + 1L
    }

    /** Milliseconds to wait from [StarRenderSnapshot.generatedAtMillis], or null. */
    fun delayMillis(snapshot: StarRenderSnapshot): Long? {
        val next = nextRefreshAt(snapshot) ?: return null
        return (next - snapshot.generatedAtMillis).coerceAtLeast(1L)
    }
}
