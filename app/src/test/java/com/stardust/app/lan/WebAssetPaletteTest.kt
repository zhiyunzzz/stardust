package com.stardust.app.lan

import com.stardust.app.core.theme.ThemeTestSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * S10g contract: the static Web workbench stylesheets must track the obsidian
 * palette in theme-spec.schema.json (the single source of truth), must not keep
 * any retired pre-S10 value, and must stay free of blur.
 */
class WebAssetPaletteTest {
    private val defaults = ThemeTestSupport.defaults()
    private val obsidian = defaults.preset("obsidian")!!.spec

    private fun asset(name: String): String = File("src/main/assets/web/$name").readText()

    private fun token(css: String, name: String): String {
        val match = Regex(Regex.escape(name) + """:\s*([^;]+);""").find(css)
        assertTrue("missing CSS token $name", match != null)
        return match!!.groupValues[1].trim()
    }

    @Test
    fun workbenchTokensMatchTheObsidianPalette() {
        val css = asset("style.css")
        assertEquals(obsidian.string("palette.background.canvas"), token(css, "--bg-canvas"))
        assertEquals(obsidian.string("palette.surface.sheet"), token(css, "--bg-rail"))
        assertEquals(obsidian.string("palette.surface.elevated"), token(css, "--bg-surface"))
        assertEquals(obsidian.string("palette.text.primary"), token(css, "--text-primary"))
        assertEquals(obsidian.string("palette.text.secondary"), token(css, "--text-secondary"))
        assertEquals(obsidian.string("palette.text.muted"), token(css, "--text-muted"))
        assertEquals(obsidian.string("palette.line.hairline"), token(css, "--border-subtle"))
        assertEquals(obsidian.string("palette.line.hairlineStrong"), token(css, "--border-strong"))
        assertEquals(obsidian.string("palette.danger.stroke"), token(css, "--danger-border"))
        assertEquals(obsidian.string("palette.danger.text"), token(css, "--danger-text"))
        assertEquals(obsidian.string("palette.stars.uncategorized"), token(css, "--star-default"))
    }

    @Test
    fun darkroomTokensMatchTheObsidianPalette() {
        val css = asset("darkroom.css")
        assertEquals(obsidian.string("palette.background.canvas"), token(css, "--dr-canvas"))
        assertEquals(obsidian.string("palette.background.mid"), token(css, "--dr-rail"))
        assertEquals(obsidian.string("palette.surface.sheet"), token(css, "--dr-panel"))
        assertEquals(obsidian.string("palette.surface.elevated"), token(css, "--dr-elevated"))
        assertEquals(obsidian.string("palette.text.primary"), token(css, "--dr-ink"))
        assertEquals(obsidian.string("palette.text.secondary"), token(css, "--dr-ink-2"))
        assertEquals(obsidian.string("palette.text.muted"), token(css, "--dr-ink-3"))
        assertEquals(obsidian.string("palette.line.hairline"), token(css, "--dr-hair"))
        assertEquals(obsidian.string("palette.line.hairlineStrong"), token(css, "--dr-hair-strong"))
        assertEquals(obsidian.string("palette.danger.stroke"), token(css, "--dr-danger-stroke"))
        assertEquals(obsidian.string("palette.danger.text"), token(css, "--dr-danger-text"))
    }

    @Test
    fun webAssetsCarryNoRetiredPaletteValue() {
        val retired = listOf(
            "#101218", "#15171E", "#E8EAEE", "#8B92A0", "#5C6370",
            "#0C0E13", "#A2A9B5", "#6E7684", "#0B0D12", "#12151C", "#13161D",
            "#1A1D25", "#4C545F", "#2A2E37", "#C8CED8", "#050608",
            "rgba(232, 234, 238", "232,234,238",
        )
        for (name in listOf("style.css", "darkroom.css", "index.html", "app.js", "darkroom.js", "theme-core.js")) {
            val text = asset(name)
            for (value in retired) {
                assertFalse("$name still carries retired value $value", text.contains(value, ignoreCase = true))
            }
        }
    }

    @Test
    fun webAssetsRejectRetiredCanvasAsDecimalRgbOrRgba() {
        // 退役旧画布 #07080B 的十进制写法：rgba(7, 8, 11, .72) 以及空格/斜杠语法。
        val retiredCanvasRgb = Regex(
            """rgba?\(\s*7(?:\s*,\s*|\s+)8(?:\s*,\s*|\s+)11\s*(?:(?:,|/)\s*[0-9.]+%?\s*)?\)""",
            RegexOption.IGNORE_CASE,
        )
        for (sample in listOf(
            "rgba(7, 8, 11, 0.72)",
            "RGB(7,8,11)",
            "rgb(7 8 11 / 72%)",
        )) {
            assertTrue("decimal canvas guard must match $sample", retiredCanvasRgb.containsMatchIn(sample))
        }
        for (name in listOf("style.css", "darkroom.css", "index.html", "app.js", "darkroom.js", "theme-core.js")) {
            val hit = retiredCanvasRgb.find(asset(name))
            assertTrue(
                "$name still carries retired canvas as rgb()/rgba(): ${hit?.value}",
                hit == null,
            )
        }
        val css = asset("style.css")
        val drawerBackdrop = Regex("""\.drawer-backdrop\s*\{([^}]*)\}""", RegexOption.DOT_MATCHES_ALL)
            .find(css)?.groupValues?.get(1).orEmpty()
        assertTrue(
            "drawer backdrop must tint the current --bg-canvas token",
            drawerBackdrop.contains("color-mix(in srgb, var(--bg-canvas) 72%, transparent)"),
        )
    }

    @Test
    fun webAssetsStayBlurFree() {
        for (name in listOf("style.css", "darkroom.css", "index.html", "app.js", "darkroom.js", "theme-core.js")) {
            val text = asset(name)
            assertFalse("$name must not use backdrop-filter", text.contains("backdrop-filter"))
            assertFalse("$name must not blur", text.contains("blur("))
        }
    }

    @Test
    fun numericRulesStayTabular() {
        for (name in listOf("style.css", "darkroom.css")) {
            val css = asset(name)
            assertTrue("$name must enable tabular-nums", css.contains("font-variant-numeric: tabular-nums"))
        }
    }
}
