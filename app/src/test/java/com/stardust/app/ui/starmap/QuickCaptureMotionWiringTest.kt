package com.stardust.app.ui.starmap

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import com.stardust.app.ui.theme.formCPressAnimationSpec
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「落星」与「开始专注」共用同一套系统减动效来源。
 *
 * 纯 JVM 无法直接观测 @Composable 的参数传递，因此这里锁定两条契约：
 * 1. 源码接线：QuickCaptureSheet 的 motionEnabled 默认 true 并透传给落星按钮，
 *    三个调用方与专注「开始专注」按钮都传入 systemMode.motionEnabled；
 * 2. 行为：motionEnabled = false 时按压/松手均直接 snap（TweenSpec 分支见 StardustSurfaceToneTest）。
 */
class QuickCaptureMotionWiringTest {

    private fun source(relativePath: String): String = File(relativePath).readText()

    private fun balanced(source: String, openIndex: Int): String {
        var depth = 0
        var index = openIndex
        while (index < source.length) {
            when (source[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return source.substring(openIndex + 1, index)
                }
            }
            index++
        }
        throw AssertionError("unbalanced parentheses")
    }

    private fun parameterList(source: String, declaration: String): String {
        val start = source.indexOf("$declaration(")
        assertTrue("missing declaration: $declaration", start >= 0)
        return balanced(source, start + declaration.length)
    }

    /** 跳过同文件里的 `fun Callee(` 定义，只取调用点；[containing] 用于定位特定调用。 */
    private fun invocationArguments(source: String, callee: String, containing: String? = null): String {
        var from = 0
        while (true) {
            val index = source.indexOf("$callee(", from)
            assertTrue("missing invocation of $callee", index >= 0)
            from = index + callee.length
            val before = source.substring(0, index).trimEnd()
            if (before.endsWith("fun")) continue
            val args = balanced(source, index + callee.length)
            if (containing == null || args.contains(containing)) return args
        }
    }

    @Test
    fun quickCaptureSheet_motionEnabledDefaultsTrue_andForwardsToPrimaryActionButton() {
        val sheet = source("src/main/java/com/stardust/app/ui/starmap/QuickCaptureSheet.kt")
        val params = parameterList(sheet, "internal fun QuickCaptureSheet")
        assertTrue(
            "QuickCaptureSheet must keep the compatible default motionEnabled = true:\n$params",
            Regex("""\bmotionEnabled:\s*Boolean\s*=\s*true\b""").containsMatchIn(params),
        )
        val args = invocationArguments(sheet, "PrimaryActionButton")
        assertTrue(
            "落星 button must receive QuickCaptureSheet.motionEnabled:\n$args",
            Regex("""\bmotionEnabled\s*=\s*motionEnabled\b""").containsMatchIn(args),
        )
    }

    @Test
    fun quickCaptureCallers_allForwardSystemModeMotionEnabled() {
        val callers = listOf(
            "src/main/java/com/stardust/app/ui/starmap/QuickCaptureRoute.kt",
            "src/main/java/com/stardust/app/ui/starmap/StarMapScreen.kt",
            "src/main/java/com/stardust/app/ui/focus/FocusHost.kt",
        )
        for (path in callers) {
            val args = invocationArguments(source(path), "QuickCaptureSheet")
            assertTrue(
                "$path must forward motionEnabled = systemMode.motionEnabled:\n$args",
                Regex("""\bmotionEnabled\s*=\s*systemMode\.motionEnabled\b""").containsMatchIn(args),
            )
        }
        val route = source(callers.first())
        assertTrue(
            "QuickCaptureActivity host must observe the same system mode",
            Regex("""\bval\s+systemMode\s*=\s*rememberStarfieldSystemMode\(\)""").containsMatchIn(route),
        )
    }

    @Test
    fun focusStartButton_usesTheSameSystemModeMotionSource() {
        val screens = source("src/main/java/com/stardust/app/ui/focus/FocusScreens.kt")
        val args = invocationArguments(screens, "FocusPrimaryButton", containing = "开始专注")
        assertTrue("开始专注 must stay a terminal primary button:\n$args", args.contains("isTerminalPrimary = true"))
        assertTrue(
            "开始专注 must forward motionEnabled = systemMode.motionEnabled:\n$args",
            Regex("""\bmotionEnabled\s*=\s*systemMode\.motionEnabled\b""").containsMatchIn(args),
        )
    }

    @Test
    fun quickCapturePressAnimation_reducedMotion_snapsOnPressAndRelease() {
        for (pressed in listOf(true, false)) {
            val spec = formCPressAnimationSpec(motionEnabled = false, pressed = pressed)
            assertTrue("pressed=$pressed must snap", spec is SnapSpec<*>)
            assertFalse("pressed=$pressed must not tween", spec is TweenSpec<*>)
        }
    }

    @Test
    fun dropStarButton_isDisabledForBlankContentOrSubmittingDraft() {
        val sheet = source("src/main/java/com/stardust/app/ui/starmap/QuickCaptureSheet.kt")
        val args = invocationArguments(sheet, "PrimaryActionButton", containing = "落星")
        assertTrue(
            "落星 must require non-blank content while a submit is not already in flight:\n$args",
            Regex("""\benabled\s*=\s*!submitting\s*&&\s*draft\.content\.isNotBlank\(\)""").containsMatchIn(args),
        )
    }

    @Test
    fun constellationNamingSave_requiresChangedTrimmedName_andForwardsMotionEnabled() {
        val overlays = source("src/main/java/com/stardust/app/ui/starmap/StarMapOverlays.kt")
        val params = parameterList(overlays, "internal fun StarNamingDialog")
        assertTrue(
            "StarNamingDialog must keep the compatible default motionEnabled = true:\n$params",
            Regex("""\bmotionEnabled:\s*Boolean\s*=\s*true\b""").containsMatchIn(params),
        )
        val saveArgs = invocationArguments(overlays, "ActionButton", containing = "constellationName.orEmpty")
        assertTrue(
            "保存 must stay disabled until the trimmed name actually changes:\n$saveArgs",
            Regex("""\benabled\s*=\s*draft\.trim\(\)\s*!=\s*star\.constellationName\.orEmpty\(\)\.trim\(\)""").containsMatchIn(saveArgs),
        )
        assertTrue(
            "保存 must forward motionEnabled:\n$saveArgs",
            Regex("""\bmotionEnabled\s*=\s*motionEnabled\b""").containsMatchIn(saveArgs),
        )
        val screen = source("src/main/java/com/stardust/app/ui/starmap/StarMapScreen.kt")
        val call = invocationArguments(screen, "StarNamingDialog")
        assertTrue(
            "StarMapScreen must forward systemMode.motionEnabled to the naming dialog:\n$call",
            Regex("""\bmotionEnabled\s*=\s*systemMode\.motionEnabled\b""").containsMatchIn(call),
        )
    }
}
