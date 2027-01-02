package com.stardust.app.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import com.stardust.app.ui.theme.motion.StardustMotionSpec

/**
 * v1.0.4 三级表面语义的唯一真源：中性选中/按压 + 形式 C 终局主按钮。
 *
 * 三级语义全部从现有 [StardustPalette] 令牌派生，曜石 / 银盐 / 琥珀 / 暗红夜视
 * 自动跟色，不新增主题键，也不改任何锁定色值：
 *
 * 1. 切换芯片 / 分段选项：明确压暗的选中底 + 清晰 1dp 描边 + text.primary 字。
 * 2. 整行列表选中卡：与一级共用同一选中底与描边，追加 2dp 左竖线指示条。
 * 3. 终局主提交钮（每屏/每弹窗唯一，仅 落星 / 保存 / 开始专注）：形式 C，启用为低饱和
 *    钢蓝实底（夜视锁定暗红实底），禁用为透明底 + 可见弱描边 + 不透明可读文字。
 *    非夜视按压向画布压暗 12%，夜视保留提亮；旧的哑光钛银/枪灰方案 A 已整体移除。
 *
 * 非主提交控件的按压反馈（描边按钮、撤销、工具图标、加号、列表入口）一律使用中性
 * 按压底，不再把 accent.primary 当作通用反色背景。
 */
internal object StardustSurfaceSpec {
    /** 一级 / 二级选中底在 surface.elevated 上抬高的 text.primary 比例。 */
    const val SELECTION_TINT = 0.08f

    /** 非主提交控件的按压反馈底在 surface.elevated 上抬高的 text.primary 比例。 */
    const val PRESS_TINT = 0.12f

    /** 主提交钮 WCAG AA 对比度下限（启用态与按压态）。 */
    const val MIN_PRIMARY_CONTRAST = 4.5f

    /** 禁用态文字的可辨识下限（不追求 AA，但必须能读清轮廓与标签）。 */
    const val MIN_DISABLED_TEXT_CONTRAST = 3.0f
}

/**
 * sRGB 逐通道混合，[fraction] 夹在 0..1。
 *
 * 刻意不复用 compose 的 `lerp(Color, Color, Float)`：后者在 Oklab 空间插值，
 * 同样的 0.08 / 0.12 / 0.60 会得到与设计色值不同的结果。
 */
internal fun blendSrgb(from: Color, to: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = from.red + (to.red - from.red) * f,
        green = from.green + (to.green - from.green) * f,
        blue = from.blue + (to.blue - from.blue) * f,
        alpha = from.alpha + (to.alpha - from.alpha) * f,
        colorSpace = ColorSpaces.Srgb,
    )
}

/** 一级 / 二级：选中态背景；标准预设由 ThemeSpec 定稿，旧主题缺省时沿用派生公式。 */
internal val StardustPalette.selectionFill: Color
    get() = selectionToneFill
        ?: blendSrgb(surfaceElevated, textPrimary, StardustSurfaceSpec.SELECTION_TINT)

/** 一级 / 二级：选中态 1dp 描边；缺失时回落 text.muted。 */
internal val StardustPalette.selectionOutline: Color
    get() = selectionToneOutline ?: textMuted

/** 非主提交控件的按压反馈底；缺失时回落 lerp(surface.elevated, text.primary, 0.12)。 */
internal val StardustPalette.pressFill: Color
    get() = selectionTonePressFill
        ?: blendSrgb(surfaceElevated, textPrimary, StardustSurfaceSpec.PRESS_TINT)

/** 非主提交控件按压时的 1dp 描边，与选中态保持同一清晰度。 */
internal val StardustPalette.pressOutline: Color
    get() = selectionOutline

/** 整行单选卡内侧左侧的 2dp 平头竖线；只属于整行选中态。 */
internal val StardustPalette.selectionIndicatorBar: Color
    get() = selectionToneIndicatorBar ?: selectionOutline

/** 非终局控件禁用态的弱描边（不透明），与形式 C 禁用框同源。 */
internal val StardustPalette.btnDisabledBorder: Color
    get() = controlDisabledBorder ?: primaryAction?.disabledBorder ?: primaryCDisabledBorder

/** 非终局控件禁用态的文字（不透明、可读），绝不靠整块 alpha 淡出。 */
internal val StardustPalette.btnDisabledText: Color
    get() = controlDisabledText ?: primaryAction?.disabledInk ?: textMuted

// ---- v1.0.4 形式 C（低饱和主题主按钮，色值随 ThemeSpec 输出）+ 克制聚焦框 ----

internal object StardustPrimaryCSpec {
    val NIGHT_ENABLED_FILL: Color = Color(0xFFB85E58)
    val NIGHT_PRESSED_FILL: Color = Color(0xFFC77A74)
    val NIGHT_INK: Color = Color(0xFF120606)

    /** 旧主题回退路径：非夜视按压底 = blendSrgb(启用底, 画布, 0.12)，向画布压暗。 */
    const val PRESSED_DARKEN_TINT: Float = 0.12f

    /** 禁用态弱描边 = blendSrgb(surface.sheet, 禁用文字, 0.60)：不透明，不叠低 alpha hairline。 */
    const val DISABLED_BORDER_TINT: Float = 0.60f

    /** 主按钮热区高度：48dp 可点，36dp 视觉高，上下各留 6dp 透明按压区。 */
    const val TOUCH_TARGET_DP: Int = 48
    const val VISUAL_HEIGHT_DP: Int = 36
}

/**
 * 旧 `.stardust-theme.json` 没有 `palette.primaryAction` 时的回退：
 * 非夜视沿用「画布 → 主色」的中性派生；夜视始终使用锁定暗红常量。
 */
private val StardustPalette.primaryActionOrDerived: StardustPrimaryActionTone
    get() = primaryAction ?: if (isNightVision) {
        StardustPrimaryActionTone(
            enabledFill = StardustPrimaryCSpec.NIGHT_ENABLED_FILL,
            enabledBorder = StardustPrimaryCSpec.NIGHT_ENABLED_FILL,
            enabledInk = StardustPrimaryCSpec.NIGHT_INK,
            pressedFill = StardustPrimaryCSpec.NIGHT_PRESSED_FILL,
            pressedBorder = StardustPrimaryCSpec.NIGHT_ENABLED_FILL,
            pressedInk = StardustPrimaryCSpec.NIGHT_INK,
            disabledBorder = blendSrgb(surfaceSheet, textSecondary, StardustPrimaryCSpec.DISABLED_BORDER_TINT),
            disabledInk = textSecondary,
        )
    } else {
        // `accent.primary` is a light ink colour in v1 themes, so it cannot be
        // used as a fill behind `text.primary`. Tint the canvas with the text
        // ink instead: it stays neutral for arbitrary older custom themes.
        val fill = blendSrgb(backgroundTop, textPrimary, 0.22f)
        val border = blendSrgb(fill, textPrimary, 0.14f)
        StardustPrimaryActionTone(
            enabledFill = fill,
            enabledBorder = border,
            enabledInk = textPrimary,
            pressedFill = blendSrgb(fill, backgroundTop, StardustPrimaryCSpec.PRESSED_DARKEN_TINT),
            pressedBorder = border,
            pressedInk = textPrimary,
            disabledBorder = blendSrgb(surfaceSheet, textMuted, StardustPrimaryCSpec.DISABLED_BORDER_TINT),
            disabledInk = textMuted,
        )
    }

/** 形式 C 终局主按钮启用态实底（仅 落星 / 保存正文 / 开始专注）。 */
internal val StardustPalette.primaryCEnabledFill: Color
    get() = primaryActionOrDerived.enabledFill

/** 形式 C 终局主按钮启用态 1dp 描边。 */
internal val StardustPalette.primaryCEnabledBorder: Color
    get() = primaryActionOrDerived.enabledBorder

/** 形式 C 终局主按钮启用态文字。 */
internal val StardustPalette.primaryCEnabledInk: Color
    get() = primaryActionOrDerived.enabledInk

/**
 * 形式 C 终局主按钮按压态实底。
 *
 * 非夜视：由 ThemeSpec 定稿的按压色（向画布压暗），不再提亮；夜视保持锁定提亮 #C77A74。
 */
internal val StardustPalette.primaryCPressedFill: Color
    get() = primaryActionOrDerived.pressedFill

/** 形式 C 终局主按钮按压态 1dp 描边。 */
internal val StardustPalette.primaryCPressedBorder: Color
    get() = primaryActionOrDerived.pressedBorder

/** 形式 C 终局主按钮按压态文字。 */
internal val StardustPalette.primaryCPressedInk: Color
    get() = primaryActionOrDerived.pressedInk

/** 形式 C 终局主按钮禁用态：透明底（轮廓交给不透明弱描边，不再靠 fill 辨认）。 */
internal val StardustPalette.primaryCDisabledFill: Color
    get() = Color.Transparent

/** 形式 C 禁用态可见弱描边：ThemeSpec 定稿的不透明弱框（夜视 #623835）。 */
internal val StardustPalette.primaryCDisabledBorder: Color
    get() = primaryActionOrDerived.disabledBorder

/**
 * 形式 C 禁用态文字：不透明，禁用 0.62 alpha 淡出。
 *
 * 非夜视用 text.muted 自身，夜视用不低于 text.muted 的 text.secondary（#9A5A55，暗红，绝不露白）。
 */
internal val StardustPalette.primaryCDisabledInk: Color
    get() = primaryActionOrDerived.disabledInk

/**
 * 非终局控件的禁用文字：与形式 C 禁用态同源，夜视用 text.secondary 避免露白。
 */
internal val StardustPalette.controlDisabledInk: Color
    get() = btnDisabledText

/**
 * 输入框与描边按钮的常驻弱描边。
 *
 * 非夜视复用 hairlineStrong；夜视的 hairlineStrong 带 45% alpha，合成后几乎不可辨，
 * 因此按 sheet 为底把 text.muted 混成不透明暗红弱描边（不改任何锁定色板值）。
 */
internal val StardustPalette.controlOutline: Color
    get() = if (isNightVision) {
        blendSrgb(surfaceSheet, textMuted, StardustPrimaryCSpec.DISABLED_BORDER_TINT)
    } else {
        hairlineStrong
    }

/**
 * 形式 C 按压过渡：启用态 90ms Detent 压入，松手 160ms ShutterOpen 回弹；
 * 关闭动效（motionEnabled == false）时退化为 snap，不做任何补间。
 */
internal fun formCPressAnimationSpec(motionEnabled: Boolean, pressed: Boolean): AnimationSpec<Float> =
    if (!motionEnabled) {
        snap()
    } else {
        tween(
            durationMillis = if (pressed) StardustMotionSpec.PressIn else StardustMotionSpec.PressOut,
            easing = if (pressed) StardustMotionSpec.Detent else StardustMotionSpec.ShutterOpen,
        )
    }

/**
 * 克制的输入框聚焦边框：略强于 hairlineStrong，绝不亮白/钢蓝抢过主按钮。
 *
 * 夜视的 hairlineStrong 带 alpha，直接混色会得到半透明描边；这里改用不透明的
 * controlOutline 与 textSecondary 混合。标准预设若本身是带 alpha 的线色
 * （如银盐），先把混色结果合成到 surfaceSheet 再输出，保证四套预设最终均为
 * 不透明描边，同时保留原有视觉强度。
 */
internal val StardustPalette.inputFocusBorder: Color
    get() = if (isNightVision) {
        blendSrgb(controlOutline, textSecondary, 0.28f).copy(alpha = 1f)
    } else {
        blendSrgb(controlOutline, textSecondary, 0.28f).compositeOver(surfaceSheet)
    }
