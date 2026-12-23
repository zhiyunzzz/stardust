package com.stardust.app.core.entry

/** Shared constants for S4 entry points (shortcut, tile, share). */
object EntryRouting {
    const val ACTION_QUICK_CAPTURE = "com.stardust.app.action.QUICK_CAPTURE"
    const val EXTRA_LANDING_STAR_ID = "com.stardust.app.extra.LANDING_STAR_ID"
    const val EXTRA_CAPTURE_SOURCE = "com.stardust.app.extra.CAPTURE_SOURCE"
    const val SOURCE_SHORTCUT = "app_shortcut"
    const val SOURCE_TILE = "quick_settings_tile"

    fun isQuickCaptureAction(action: String?): Boolean = action == ACTION_QUICK_CAPTURE
}

/** Which platform launch path a QS tile must use. */
enum class TileLaunchRoute {
    /** Android 14+ (API 34+): `startActivityAndCollapse(PendingIntent)`. */
    PENDING_INTENT_API_34_PLUS,

    /** Android 8–13: the deprecated but still supported `Intent` overload. */
    LEGACY_INTENT,
}

data class TileLaunchPlan(
    val route: TileLaunchRoute,
    val unlockFirst: Boolean,
)

/**
 * Pure routing rule for [com.stardust.app.entry.StardustTileService].
 * API 34+ must never call the deprecated `Intent` overload; a locked device
 * must be unlocked first via `unlockAndRun`.
 */
object TileLaunchPolicy {
    const val API_34: Int = 34

    fun routeFor(sdkInt: Int): TileLaunchRoute =
        if (sdkInt >= API_34) TileLaunchRoute.PENDING_INTENT_API_34_PLUS else TileLaunchRoute.LEGACY_INTENT

    fun plan(sdkInt: Int, isLocked: Boolean): TileLaunchPlan =
        TileLaunchPlan(route = routeFor(sdkInt), unlockFirst = isLocked)
}
