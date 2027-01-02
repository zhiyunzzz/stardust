package com.stardust.app.ui.settings

import com.stardust.app.core.settings.AirplanePolicy
import com.stardust.app.core.settings.CanvasGestureMode
import com.stardust.app.core.settings.ReduceMotionPolicy
import com.stardust.app.core.settings.StardustSettings
import com.stardust.app.core.settings.TouchEffectMode
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.StarGlyphShape
import com.stardust.app.core.theme.StarLinePattern

/**
 * UI-only settings & LAN customization contracts.
 *
 * Persistence, layout algorithms and validation are intentionally reserved as
 * injectable callbacks for dsh to wire into preferences / ThemeRepository.
 * The stored user-level option enums live in
 * [com.stardust.app.core.settings.StardustSettings] so the persistence layer
 * does not depend on the UI package.
 */

internal enum class WorkbenchDensity(val label: String) {
    COMPACT("紧凑"),
    STANDARD("标准"),
    SPACIOUS("舒展"),
}

internal enum class StrengthTier(val label: String) {
    LOW("低"),
    MEDIUM("中"),
    HIGH("高"),
}

internal enum class GlyphPreset(
    val label: String,
    val raw: StarGlyphShape,
    val incubating: StarGlyphShape,
    val landed: StarGlyphShape,
) {
    GEOMETRIC("标准几何", StarGlyphShape.DOT, StarGlyphShape.RING, StarGlyphShape.CROSSHAIR),
    SURVEY("观测环", StarGlyphShape.DOT, StarGlyphShape.RING, StarGlyphShape.RING),
    MINIMAL("细点", StarGlyphShape.DOT, StarGlyphShape.DOT, StarGlyphShape.RING),
}

internal data class SettingsDraftState(
    val airplanePolicy: AirplanePolicy = AirplanePolicy.REQUIRED,
    val canvasGestureMode: CanvasGestureMode = CanvasGestureMode.SINGLE_TAP,
    val touchEffectMode: TouchEffectMode = TouchEffectMode.SUBTLE,
    val dimAfter30Days: Boolean = true,
    val reduceMotionPolicy: ReduceMotionPolicy = ReduceMotionPolicy.SYSTEM,
    val quickCaptureDefaultCategoryId: String? = null,
    val focusDefaultNightVision: Boolean = false,
)

/** Persisted settings snapshot → the immutable draft the settings screen renders. */
internal fun StardustSettings.toDraftState(): SettingsDraftState = SettingsDraftState(
    airplanePolicy = airplanePolicy,
    canvasGestureMode = canvasGestureMode,
    touchEffectMode = touchEffectMode,
    dimAfter30Days = dimAfter30Days,
    reduceMotionPolicy = reduceMotionPolicy,
    quickCaptureDefaultCategoryId = quickCaptureDefaultCategoryId,
    focusDefaultNightVision = focusDefaultNightVision,
)

internal data class LanWorkbenchCustomDraft(
    val density: WorkbenchDensity = WorkbenchDensity.STANDARD,
    val grainTier: StrengthTier = StrengthTier.MEDIUM,
    val darkStarTier: StrengthTier = StrengthTier.MEDIUM,
    val parallaxTier: StrengthTier = StrengthTier.MEDIUM,
    val linePattern: StarLinePattern = StarLinePattern.SOLID,
    val dormancyMode: DormancyMode = DormancyMode.THRESHOLD,
    val dormancyDays: Int = 30,
    val glyphPreset: GlyphPreset = GlyphPreset.GEOMETRIC,
    val chromaGuardEnabled: Boolean = true,
) {
    val grainOpacityPreview: Float
        get() = when (grainTier) {
            StrengthTier.LOW -> 0.012f
            StrengthTier.MEDIUM -> 0.025f
            StrengthTier.HIGH -> 0.048f
        }

    val l1DensityPreview: Float
        get() = when (darkStarTier) {
            StrengthTier.LOW -> 0.12f
            StrengthTier.MEDIUM -> 0.22f
            StrengthTier.HIGH -> 0.38f
        }

    val parallaxPreview: Float
        get() = when (parallaxTier) {
            StrengthTier.LOW -> 0.04f
            StrengthTier.MEDIUM -> 0.08f
            StrengthTier.HIGH -> 0.12f
        }
}

/**
 * Persistence seams for the settings screen. Each setter returns whether the
 * value was committed; the UI reads its visible state back from the
 * [StardustSettingsPreferences.settings] StateFlow, never from a local draft.
 */
internal data class SettingsCallbacks(
    val onAirplanePolicyChange: (AirplanePolicy) -> Boolean = { true },
    val onCanvasGestureModeChange: (CanvasGestureMode) -> Boolean = { true },
    val onTouchEffectModeChange: (TouchEffectMode) -> Boolean = { true },
    val onDimAfter30DaysChange: (Boolean) -> Boolean = { true },
    val onReduceMotionPolicyChange: (ReduceMotionPolicy) -> Boolean = { true },
)
