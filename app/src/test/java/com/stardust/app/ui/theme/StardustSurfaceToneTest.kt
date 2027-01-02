package com.stardust.app.ui.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.stardust.app.core.theme.ThemeTestSupport
import com.stardust.app.core.export.asObject
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.4 三级表面语义契约：中性选中/按压 + 形式 C 终局主按钮。
 *
 * 形式 C 在曜石 / 银盐 / 琥珀 / 暗红夜视四套色板下逐一校准：
 * - 启用态与按压态：文字对实底对比度 ≥ 4.5:1（WCAG AA）；非夜视按压色由 ThemeSpec 定稿且
 *   亮度严格低于启用态，夜视保留锁定暗红提亮方向。
 * - 禁用态：透明底 + 不透明可见弱描边 + 不透明可读文字，文字对 sheet / elevated / canvas 均 ≥ 3.0:1。
 * - 夜视五个锁定值零改写，所有状态均为暗红通道，没有任何通道露白。
 */
class StardustSurfaceToneTest {

    private data class ActionExpectation(
        val enabledFill: String,
        val enabledBorder: String,
        val enabledInk: String,
        val pressedFill: String,
        val pressedBorder: String,
        val disabledBorder: String,
        val disabledInk: String,
    )

    private val expected = mapOf(
        "obsidian" to ActionExpectation(
            enabledFill = "#475567", enabledBorder = "#5D6D82", enabledInk = "#E9EBEF",
            pressedFill = "#3E4A5A", pressedBorder = "#5D6D82",
            disabledBorder = "#252B35", disabledInk = "#626B7A",
        ),
        "silverGelatin" to ActionExpectation(
            enabledFill = "#4B5B6E", enabledBorder = "#63758B", enabledInk = "#EDF2F6",
            pressedFill = "#425061", pressedBorder = "#63758B",
            disabledBorder = "#2B3644", disabledInk = "#6E7C8B",
        ),
        "amberObservatory" to ActionExpectation(
            enabledFill = "#6B5A45", enabledBorder = "#847058", enabledInk = "#F2E7D5",
            pressedFill = "#5E4F3C", pressedBorder = "#847058",
            disabledBorder = "#352C23", disabledInk = "#7C6E5B",
        ),
        "nightVision" to ActionExpectation(
            enabledFill = "#B85E58", enabledBorder = "#B85E58", enabledInk = "#120606",
            pressedFill = "#C77A74", pressedBorder = "#B85E58",
            disabledBorder = "#623835", disabledInk = "#9A5A55",
        ),
    )

    private fun hex(color: Color): String = String.format("#%06X", color.toArgb() and 0xFFFFFF)

    private fun palette(id: String): StardustPalette {
        val preset = ThemeTestSupport.defaults().preset(id)!!
        return paletteFromThemeSpec(preset.spec, nightVision = id == "nightVision")
    }

    private fun allPalettes(): List<Pair<String, StardustPalette>> =
        listOf("obsidian", "silverGelatin", "amberObservatory", "nightVision").map { it to palette(it) }

    @Test
    fun selectionAndPressFills_areNeutralInAllPalettes_neverAccentWhite() {
        val expectedTones = mapOf(
            "obsidian" to listOf("#1A2029", "#212834", "#7D8AA0", "#8EA4C8"),
            "silverGelatin" to listOf("#1A222C", "#232D38", "#7F95AC", "#9FBBD6"),
            "amberObservatory" to listOf("#231C16", "#2C241C", "#B79A76", "#C8A882"),
            "nightVision" to listOf("#260F0F", "#2D1413", "#9A5A55", "#B85E58"),
        )
        for ((id, colors) in allPalettes()) {
            val (selection, press, outline, indicatorBar) = expectedTones.getValue(id)
            assertEquals("$id selectionFill", selection, hex(colors.selectionFill))
            assertEquals("$id pressFill", press, hex(colors.pressFill))
            assertEquals("$id selectionOutline", outline, hex(colors.selectionOutline))
            assertEquals("$id pressOutline follows selectionOutline", outline, hex(colors.pressOutline))
            assertEquals("$id selectionIndicatorBar", indicatorBar, hex(colors.selectionIndicatorBar))
            assertEquals("$id selectionFill is opaque", 1f, colors.selectionFill.alpha)
            assertEquals("$id pressFill is opaque", 1f, colors.pressFill.alpha)
            assertEquals("$id selectionOutline is opaque", 1f, colors.selectionOutline.alpha)
            assertEquals("$id selectionIndicatorBar is opaque", 1f, colors.selectionIndicatorBar.alpha)
            assertTrue("$id selectionFill must differ from accent", hex(colors.selectionFill) != hex(colors.accentPrimary))
            assertTrue("$id selectionFill must stay near sheet", hex(colors.selectionFill) != hex(colors.hairline))
            assertTrue(
                "$id selectionOutline on sheet %.3f:1 is below the visible floor".format(contrastRatio(colors.selectionOutline, colors.surfaceSheet)),
                contrastRatio(colors.selectionOutline, colors.surfaceSheet) >= 3.0,
            )
            assertTrue(
                "$id selectionIndicatorBar on fill %.3f:1 is below the visible floor".format(contrastRatio(colors.selectionIndicatorBar, colors.selectionFill)),
                contrastRatio(colors.selectionIndicatorBar, colors.selectionFill) >= 3.0,
            )
            assertTrue(
                "$id text.primary on selectionFill %.3f:1 < 4.5:1".format(contrastRatio(colors.textPrimary, colors.selectionFill)),
                contrastRatio(colors.textPrimary, colors.selectionFill) >= 4.5,
            )
            assertTrue(
                "$id text.primary on pressFill %.3f:1 < 4.5:1".format(contrastRatio(colors.textPrimary, colors.pressFill)),
                contrastRatio(colors.textPrimary, colors.pressFill) >= 4.5,
            )
            // Disabled labels are an explicit token, never a faded text.muted on selection/pressed fills.
            assertTrue(
                "$id disabled ink must not fall back to text.muted",
                hex(colors.btnDisabledText) != hex(colors.textMuted),
            )
            assertEquals("$id disabled outline is opaque", 1f, colors.btnDisabledBorder.alpha)
            assertEquals("$id disabled ink is opaque", 1f, colors.btnDisabledText.alpha)
            for ((name, surface) in listOf("surface.sheet" to colors.surfaceSheet, "surface.elevated" to colors.surfaceElevated)) {
                assertTrue(
                    "$id disabled ink on $name = %.3f:1 < 3.0:1".format(contrastRatio(colors.btnDisabledText, surface)),
                    contrastRatio(colors.btnDisabledText, surface) >= 3.0,
                )
            }
            // text.muted is a grouping / meta ink and is never the label colour on selected or pressed rows.
            assertTrue("$id selected label stays text.primary", colors.textPrimary != colors.textMuted)
            assertTrue("$id unselected label stays text.secondary", colors.textSecondary != colors.textMuted)
        }
    }

    @Test
    fun formC_enabledState_meetsAaInAllFourPalettes() {
        for ((id, colors) in allPalettes()) {
            val exp = expected.getValue(id)
            assertEquals("$id enabled fill", exp.enabledFill, hex(colors.primaryCEnabledFill))
            assertEquals("$id enabled 1dp border", exp.enabledBorder, hex(colors.primaryCEnabledBorder))
            assertEquals("$id enabled ink", exp.enabledInk, hex(colors.primaryCEnabledInk))
            assertEquals("$id enabled ink is opaque", 1f, colors.primaryCEnabledInk.alpha)
            val ratio = contrastRatio(colors.primaryCEnabledInk, colors.primaryCEnabledFill)
            assertTrue(
                "$id enabled contrast %.3f:1 < 4.5:1".format(ratio),
                ratio >= StardustSurfaceSpec.MIN_PRIMARY_CONTRAST,
            )
        }
    }

    @Test
    fun formC_pressedState_darkensInNeutralThemes_andStaysLightenedInNightVision() {
        for ((id, colors) in allPalettes()) {
            val exp = expected.getValue(id)
            assertEquals("$id pressed fill", exp.pressedFill, hex(colors.primaryCPressedFill))
            assertEquals("$id pressed 1dp border", exp.pressedBorder, hex(colors.primaryCPressedBorder))
            assertEquals("$id pressed ink", exp.enabledInk, hex(colors.primaryCPressedInk))
            val ratio = contrastRatio(colors.primaryCPressedInk, colors.primaryCPressedFill)
            assertTrue(
                "$id pressed contrast %.3f:1 < 4.5:1".format(ratio),
                ratio >= StardustSurfaceSpec.MIN_PRIMARY_CONTRAST,
            )
            if (colors.isNightVision) {
                assertTrue(
                    "night vision press must keep the locked lightening direction",
                    relativeLuminance(colors.primaryCPressedFill) > relativeLuminance(colors.primaryCEnabledFill),
                )
                assertEquals("#C77A74", hex(colors.primaryCPressedFill))
            } else {
                assertTrue(
                    "$id press must darken, not lighten",
                    relativeLuminance(colors.primaryCPressedFill) < relativeLuminance(colors.primaryCEnabledFill),
                )
                // 被替换的旧钢蓝 / 提亮按压值不得回归（精确值断言见 expected 表）。
                assertTrue("$id pressed fill must stay a dark theme colour", colors.primaryCPressedFill.red < 0x80)
            }
        }
    }

    @Test
    fun formC_disabledState_isOpaqueReadableAndVisibleInAllPalettes() {
        for ((id, colors) in allPalettes()) {
            val exp = expected.getValue(id)
            assertEquals("$id disabled fill stays transparent", 0f, colors.primaryCDisabledFill.alpha)
            assertEquals("$id disabled ink", exp.disabledInk, hex(colors.primaryCDisabledInk))
            assertEquals("$id disabled ink must be opaque", 1f, colors.primaryCDisabledInk.alpha)
            assertEquals("$id disabled border", exp.disabledBorder, hex(colors.primaryCDisabledBorder))
            assertEquals("$id disabled border must be opaque", 1f, colors.primaryCDisabledBorder.alpha)
            if (colors.isNightVision) {
                assertTrue(
                    "night vision disabled ink must not sit darker than text.muted",
                    relativeLuminance(colors.primaryCDisabledInk) >= relativeLuminance(colors.textMuted),
                )
                assertEquals("night vision disabled ink uses text.secondary", hex(colors.textSecondary), hex(colors.primaryCDisabledInk))
            }
            for ((surfaceName, surface) in listOf(
                "surface.sheet" to colors.surfaceSheet,
                "surface.elevated" to colors.surfaceElevated,
                "background.top" to colors.backgroundTop,
            )) {
                val textRatio = contrastRatio(colors.primaryCDisabledInk, surface)
                assertTrue(
                    "$id disabled ink on $surfaceName = %.3f:1 < 3.0:1".format(textRatio),
                    textRatio >= StardustSurfaceSpec.MIN_DISABLED_TEXT_CONTRAST,
                )
            }
            val sheetBorderRatio = contrastRatio(colors.primaryCDisabledBorder, colors.surfaceSheet)
            assertTrue(
                "$id disabled outline on surface.sheet = %.3f:1 is indistinguishable".format(sheetBorderRatio),
                sheetBorderRatio >= 1.25,
            )
            assertTrue("$id disabled outline equals sheet", hex(colors.primaryCDisabledBorder) != hex(colors.surfaceSheet))
        }
    }

    @Test
    fun formC_nightVision_keepsLockedDarkRedWithNoLeakToWhite() {
        val colors = palette("nightVision")
        assertTrue(colors.isNightVision)
        assertEquals("#834B47", hex(colors.textMuted))
        assertEquals("#B85E58", hex(colors.accentPrimary))
        assertEquals("#120606", hex(colors.onAccent))
        assertEquals("#A84440", hex(colors.dangerMuted))
        assertEquals("#C77A74", hex(colors.textPrimary))
        // Base palette (preview / focus fallback path) carries the same locked values.
        assertEquals("#834B47", hex(NightVisionPalette.textMuted))
        assertEquals("#B85E58", hex(NightVisionPalette.accentPrimary))
        assertEquals("#120606", hex(NightVisionPalette.onAccent))
        assertEquals("#A84440", hex(NightVisionPalette.dangerMuted))
        assertEquals("#C77A74", hex(NightVisionPalette.textPrimary))
        assertEquals("#C77A74", hex(colors.dangerText))
        assertEquals("#C77A74", hex(NightVisionPalette.dangerText))

        val redRoles = listOf(
            colors.primaryCEnabledFill,
            colors.primaryCEnabledBorder,
            colors.primaryCEnabledInk,
            colors.primaryCPressedFill,
            colors.primaryCPressedBorder,
            colors.primaryCPressedInk,
            colors.primaryCDisabledInk,
            colors.primaryCDisabledBorder,
            colors.dangerText,
            colors.controlOutline,
        )
        for (role in redRoles) {
            assertTrue("night vision role must stay red-dominant: ${hex(role)}", role.red > role.green && role.red > role.blue)
            assertTrue("night vision role leaks a bright channel: ${hex(role)}", role.red <= 0xD0 / 255f)
        }
        for (role in listOf(colors.primaryCDisabledInk, colors.primaryCDisabledBorder)) {
            assertTrue("night vision disabled role too bright: ${hex(role)}", role.red <= 0x9A / 255f)
        }
        // 夜视五值在 ThemeSpec 的 nightVision 锁定段中也必须逐字未改。
    }

    @Test
    fun controlOutlineAndDisabledInk_keepNeutralThemesAndStayOpaqueDarkRedInNightVision() {
        for ((id, colors) in allPalettes()) {
            assertEquals("$id control outline alpha", colors.controlOutline.alpha, if (colors.isNightVision) 1f else colors.hairlineStrong.alpha)
            if (colors.isNightVision) {
                assertEquals("night vision disabled ink follows primary C", hex(colors.primaryCDisabledInk), hex(colors.controlDisabledInk))
                assertEquals("night vision control ink uses text.secondary", hex(colors.textSecondary), hex(colors.controlDisabledInk))
                assertEquals("#552F2C", hex(colors.controlOutline))
                assertTrue("night vision control outline must stay red-dominant", colors.controlOutline.red > colors.controlOutline.green && colors.controlOutline.red > colors.controlOutline.blue)
                assertTrue("night vision control outline leaks white", colors.controlOutline.red <= 0x55 / 255f)
                for ((surfaceName, surface) in listOf("surface.sheet" to colors.surfaceSheet, "surface.elevated" to colors.surfaceElevated)) {
                    assertTrue(
                        "night vision control outline on $surfaceName = %.3f:1 < 1.3:1".format(contrastRatio(colors.controlOutline, surface)),
                        contrastRatio(colors.controlOutline, surface) >= 1.3,
                    )
                    assertTrue(
                        "night vision control ink on $surfaceName = %.3f:1 < 3.0:1".format(contrastRatio(colors.controlDisabledInk, surface)),
                        contrastRatio(colors.controlDisabledInk, surface) >= StardustSurfaceSpec.MIN_DISABLED_TEXT_CONTRAST,
                    )
                }
            } else {
                assertEquals("$id control ink keeps the explicit readable disabled token", expected.getValue(id).disabledInk, hex(colors.controlDisabledInk))
                assertEquals("$id control outline reuses hairlineStrong", hex(colors.hairlineStrong), hex(colors.controlOutline))
            }
        }
    }

    @Test
    fun inputFocusBorder_isOpaqueAndReadableOnSheetAndRecessedAcrossAllPalettes() {
        val expectedFocusHex = mapOf(
            "obsidian" to "#464D5A",
            "silverGelatin" to "#5D656E",
            "amberObservatory" to "#5F5042",
            "nightVision" to "#683B37",
        )
        for ((id, colors) in allPalettes()) {
            val border = colors.inputFocusBorder
            assertEquals("$id input focus border alpha channel", 255, border.toArgb() ushr 24)
            assertEquals("$id input focus border alpha", 1f, border.alpha)
            assertEquals("$id input focus border hex", expectedFocusHex.getValue(id), hex(border))
            for ((surfaceName, surface) in listOf(
                "surfaceRecessed" to colors.surfaceRecessed,
                "surfaceSheet" to colors.surfaceSheet,
            )) {
                val ratio = contrastRatio(border, surface)
                assertTrue(
                    "$id input focus border on $surfaceName = %.3f:1 < 2.0:1".format(ratio),
                    ratio >= 2.0,
                )
            }
        }
    }

    @Test
    fun legacySpecWithoutPrimaryAction_fallsBackToReadableDerivedTone() {
        val legacy = palette("obsidian").copy(primaryAction = null)
        assertEquals("#34363A", hex(legacy.primaryCEnabledFill))
        assertEquals("#DCE1EA", hex(legacy.primaryCEnabledInk))
        assertTrue(contrastRatio(legacy.primaryCEnabledInk, legacy.primaryCEnabledFill) >= 4.5)
        assertTrue(relativeLuminance(legacy.primaryCPressedFill) < relativeLuminance(legacy.primaryCEnabledFill))
        assertTrue(contrastRatio(legacy.primaryCPressedInk, legacy.primaryCPressedFill) >= 4.5)
        assertEquals(1f, legacy.primaryCDisabledBorder.alpha)
        assertEquals(1f, legacy.primaryCDisabledInk.alpha)
        for (surface in listOf(legacy.surfaceSheet, legacy.surfaceElevated, legacy.backgroundTop)) {
            assertTrue(contrastRatio(legacy.primaryCDisabledInk, surface) >= 3.0)
            assertTrue(contrastRatio(legacy.primaryCDisabledBorder, surface) >= 1.25)
        }
    }

    @Test
    fun formC_pressMotion_is90msDetent160msShutterOpen_andReducedMotionSnaps() {
        assertEquals(90, StardustMotionSpec.PressIn)
        assertEquals(160, StardustMotionSpec.PressOut)

        val press = formCPressAnimationSpec(motionEnabled = true, pressed = true)
        assertTrue("press-in must be a TweenSpec", press is TweenSpec<*>)
        press as TweenSpec<*>
        assertEquals("press-in duration", StardustMotionSpec.PressIn, press.durationMillis)
        assertEquals(90, press.durationMillis)
        assertSame("press-in easing", StardustMotionSpec.Detent, press.easing)

        val release = formCPressAnimationSpec(motionEnabled = true, pressed = false)
        assertTrue("release must be a TweenSpec", release is TweenSpec<*>)
        release as TweenSpec<*>
        assertEquals("release duration", StardustMotionSpec.PressOut, release.durationMillis)
        assertEquals(160, release.durationMillis)
        assertSame("release easing", StardustMotionSpec.ShutterOpen, release.easing)

        // motionEnabled == false：按下与松手都必须直接 snap，不做任何补间。
        val reducedPress = formCPressAnimationSpec(motionEnabled = false, pressed = true)
        val reducedRelease = formCPressAnimationSpec(motionEnabled = false, pressed = false)
        assertTrue("reduced-motion press-in must snap", reducedPress is SnapSpec<*>)
        assertTrue("reduced-motion release must snap", reducedRelease is SnapSpec<*>)
        assertFalse(reducedPress is TweenSpec<*>)
        assertFalse(reducedRelease is TweenSpec<*>)
    }

    @Test
    fun formC_primaryButton_contracts48dpTouchTarget36dpVisualHeightAndTnum() {
        assertEquals(48, StardustPrimaryCSpec.TOUCH_TARGET_DP)
        assertEquals(36, StardustPrimaryCSpec.VISUAL_HEIGHT_DP)
        assertEquals(
            "top/bottom transparent press bands must be symmetric",
            0,
            (StardustPrimaryCSpec.TOUCH_TARGET_DP - StardustPrimaryCSpec.VISUAL_HEIGHT_DP) % 2,
        )
        assertEquals(
            "visual height plus both press bands must equal the touch target",
            StardustPrimaryCSpec.TOUCH_TARGET_DP,
            StardustPrimaryCSpec.VISUAL_HEIGHT_DP + 2 * ((StardustPrimaryCSpec.TOUCH_TARGET_DP - StardustPrimaryCSpec.VISUAL_HEIGHT_DP) / 2),
        )
        assertTrue(
            "form C button label style must carry tabular numerals (tnum)",
            StardustType.bodyCompact.fontFeatureSettings.orEmpty().contains("tnum"),
        )
        assertTrue(StardustType.numericMeta.fontFeatureSettings.orEmpty().contains("tnum"))
    }

    @Test
    fun blendSrgb_isPlainChannelMix() {
        val mixed = blendSrgb(Color(0xFF000000), Color(0xFFFFFFFF), 0.5f)
        assertEquals("#808080", hex(mixed))
    }

    @Test
    fun silverGelatinHierarchy_comesFromSchemaRegardlessOfOrigin() {
        val defaults = ThemeTestSupport.defaults()
        val silver = defaults.preset("silverGelatin")!!.spec
        val meta = silver.root.fields.getValue("meta").asObject()!!
        val customMeta = com.stardust.app.core.export.JsonValue.Obj(meta.fields + ("origin" to com.stardust.app.core.export.JsonValue.Str("custom")))
        val customRoot = com.stardust.app.core.export.JsonValue.Obj(silver.root.fields + ("meta" to customMeta))
        val custom = com.stardust.app.core.theme.ThemeSpec.fromJson(customRoot)
        assertEquals("custom", custom.origin)
        assertTrue(com.stardust.app.core.theme.ThemeValidator.validate(custom.toJson(), defaults).ok)
        val colors = paletteFromThemeSpec(custom, nightVision = false)
        assertEquals("#11161D", hex(colors.surfaceSheet))
        assertEquals("#181F28", hex(colors.surfaceElevated))
        assertEquals("#0B0F15", hex(colors.surfaceRecessed))
        assertEquals("#1C2530", hex(colors.hairline))
        assertEquals("#4B5B6E", hex(colors.primaryCEnabledFill))
        assertEquals("#6E7C8B", hex(colors.primaryCDisabledInk))
        assertEquals("#1A222C", hex(colors.selectionFill))
        assertEquals("#7F95AC", hex(colors.selectionOutline))
        assertEquals("#9FBBD6", hex(colors.selectionIndicatorBar))
    }
}
