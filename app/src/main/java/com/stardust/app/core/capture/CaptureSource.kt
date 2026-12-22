package com.stardust.app.core.capture

/**
 * Where a capture payload came from (GATE1_PLAN.md §2 `core/capture`).
 *
 * This is a contract-only tree in Slice 1c: the actual Android entry points
 * (quick-capture sheet, static shortcut, quick-settings tile, `ACTION_SEND`
 * receiver, debug seed) are implemented in Slices 3–4 and tag their payload
 * with one of these variants.
 */
sealed interface CaptureSource {
    data object InApp : CaptureSource

    data object AppShortcut : CaptureSource

    data object QuickSettingsTile : CaptureSource

    data object ShareText : CaptureSource

    data object DebugSeed : CaptureSource
}
