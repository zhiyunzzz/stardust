package com.stardust.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Typography roles from docs/DESIGN_SYSTEM.md §3.
 *
 * Sans-serif (system font), wide tracking for wordmarks and celestial ticks,
 * and tabular numerals (`tnum`) on every number, clock, count and tick.
 */
@Immutable
data class StardustTypography(
    val focusClock: TextStyle,
    val focusWallClock: TextStyle,
    val focusTimer: TextStyle,
    val focusModeTag: TextStyle,
    val focusClockCaption: TextStyle,
    val focusDate: TextStyle,
    val focusExitHint: TextStyle,
    val pageTitle: TextStyle,
    val brandWordmark: TextStyle,
    val body: TextStyle,
    val bodyCompact: TextStyle,
    val starShortTitle: TextStyle,
    val numericMeta: TextStyle,
    val constellationLabel: TextStyle,
    val celestialTick: TextStyle,
)

val StardustType = StardustTypography(
    focusClock = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = 0.02.em,
        fontFeatureSettings = "tnum",
    ),
    // L3 focus running page: system wall clock is the hero (60–64sp light,
    // tabular, untracked); the countdown / count-up timer sits below
    // at 16–18sp, and the top bar carries a quiet wide-tracked mode tag.
    focusWallClock = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 62.sp,
        lineHeight = 72.sp,
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    ),
    focusTimer = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.05.em,
        fontFeatureSettings = "tnum",
    ),
    focusModeTag = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.16.em,
        fontFeatureSettings = "tnum",
    ),
    focusClockCaption = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.22.em,
        fontFeatureSettings = "tnum",
    ),
    focusDate = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.12.em,
        fontFeatureSettings = "tnum",
    ),
    // S9 running page: quiet bottom hint for "long press or swipe up to end".
    focusExitHint = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.08.em,
        fontFeatureSettings = "tnum",
    ),
    pageTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    ),
    brandWordmark = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.06.em,
        fontFeatureSettings = "tnum",
    ),
    body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyCompact = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontFeatureSettings = "tnum",
    ),
    starShortTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.01.em,
        fontFeatureSettings = "tnum",
    ),
    numericMeta = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.04.em,
        fontFeatureSettings = "tnum",
    ),
    constellationLabel = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.08.em,
        fontFeatureSettings = "tnum",
    ),
    celestialTick = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 9.5.sp,
        lineHeight = 11.sp,
        letterSpacing = 0.08.em,
        fontFeatureSettings = "tnum",
    ),
)
