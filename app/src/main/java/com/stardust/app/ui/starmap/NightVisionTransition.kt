package com.stardust.app.ui.starmap

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.nightVisionStarColor

/** Low-intensity red used by the L0 grain and L1 dust while night vision is active. */
internal val NightVisionStarBase: Color = Color(0xFFB86A64)

/** Upper bound of the night-vision star spectrum (the brightest mapped core). */
internal val NightVisionCoreHighlight: Color = Color(0xFFCB6F68)

/**
 * Palette used while the star map is between two colours. Star tokens are
 * mapped through the night-vision curve up front, so `isNightVision` stays
 * false and [starColorFor] never applies the red curve a second time.
 */
internal fun nightVisionBlendPalette(
    day: StardustPalette,
    night: StardustPalette,
    fraction: Float,
): StardustPalette {
    val f = fraction.coerceIn(0f, 1f)
    if (f <= 0f) return day
    if (f >= 1f) return night
    val nightStars = night.copy(
        isNightVision = false,
        starUncategorized = nightVisionStarColor(day.starUncategorized),
        starMinerals = day.starMinerals.map(::nightVisionStarColor),
    )
    return day.copy(
        isNightVision = false,
        backgroundTop = lerp(day.backgroundTop, nightStars.backgroundTop, f),
        backgroundMid = lerp(day.backgroundMid, nightStars.backgroundMid, f),
        backgroundBottom = lerp(day.backgroundBottom, nightStars.backgroundBottom, f),
        nebulaCool = lerp(day.nebulaCool, nightStars.nebulaCool, f),
        nebulaWarm = lerp(day.nebulaWarm, nightStars.nebulaWarm, f),
        surfaceSheet = lerp(day.surfaceSheet, nightStars.surfaceSheet, f),
        surfaceElevated = lerp(day.surfaceElevated, nightStars.surfaceElevated, f),
        scrim = lerp(day.scrim, nightStars.scrim, f),
        hairline = lerp(day.hairline, nightStars.hairline, f),
        hairlineStrong = lerp(day.hairlineStrong, nightStars.hairlineStrong, f),
        textPrimary = lerp(day.textPrimary, nightStars.textPrimary, f),
        textSecondary = lerp(day.textSecondary, nightStars.textSecondary, f),
        textMuted = lerp(day.textMuted, nightStars.textMuted, f),
        tickMuted = lerp(day.tickMuted, nightStars.tickMuted, f),
        accentPrimary = lerp(day.accentPrimary, nightStars.accentPrimary, f),
        onAccent = lerp(day.onAccent, nightStars.onAccent, f),
        dangerMuted = lerp(day.dangerMuted, nightStars.dangerMuted, f),
        dangerText = lerp(day.dangerText, nightStars.dangerText, f),
        dangerSurface = lerp(day.dangerSurface, nightStars.dangerSurface, f),
        link = lerp(day.link, nightStars.link, f),
        starUncategorized = lerp(day.starUncategorized, nightStars.starUncategorized, f),
        starMinerals = day.starMinerals.zip(nightStars.starMinerals) { a, b -> lerp(a, b, f) },
        starNightBlend = f,
    )
}

/**
 * Opacity of one half of the backdrop cross-fade. The outgoing daylight layer
 * runs from `opacity` to zero while the incoming nvStarBase layer runs zero to
 * its low-opacity tuning, so both stay inside `0..opacity`.
 */
internal fun starfieldTransitionOpacity(opacity: Float, fraction: Float, night: Boolean): Float {
    val f = fraction.coerceIn(0f, 1f)
    return (opacity.coerceIn(0f, 1f) * if (night) f else 1f - f).coerceIn(0f, 1f)
}
