package com.stardust.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import kotlin.math.pow
import kotlin.math.roundToInt

/** Asserts that a Compose [Color]'s RGB channels match a `0xRRGGBB` literal. */
internal fun assertRgbHex(expectedRgb: Int, actual: Color, message: String = "") {
    val prefix = if (message.isEmpty()) "" else "$message: "
    assertEquals("${prefix}red", (expectedRgb shr 16) and 0xFF, (actual.red * 255f).roundToInt())
    assertEquals("${prefix}green", (expectedRgb shr 8) and 0xFF, (actual.green * 255f).roundToInt())
    assertEquals("${prefix}blue", expectedRgb and 0xFF, (actual.blue * 255f).roundToInt())
}

/** Asserts all four channels of a `0xAARRGGBB` literal, including alpha. */
internal fun assertArgbHex(expectedArgb: Long, actual: Color, message: String = "") {
    val prefix = if (message.isEmpty()) "" else "$message: "
    assertEquals(
        "${prefix}alpha",
        ((expectedArgb shr 24) and 0xFFL).toInt(),
        (actual.alpha * 255f).roundToInt(),
    )
    assertRgbHex((expectedArgb and 0xFFFFFFL).toInt(), actual, message)
}

/** WCAG 2.x relative luminance computed from linearized sRGB channels. */
internal fun relativeLuminance(color: Color): Double {
    val r = linearizeSrgbTest(color.red)
    val g = linearizeSrgbTest(color.green)
    val b = linearizeSrgbTest(color.blue)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

internal fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val lighter = maxOf(la, lb)
    val darker = minOf(la, lb)
    return (lighter + 0.05) / (darker + 0.05)
}

private fun linearizeSrgbTest(channel: Float): Double {
    val c = channel.toDouble()
    return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}
