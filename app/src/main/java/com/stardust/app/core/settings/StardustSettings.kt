package com.stardust.app.core.settings

/**
 * 用户级设置（独立于主题 ThemeSpec 与焦点会话快照，存放在自己的
 * SharedPreferences 文件里）。全部为纯 Kotlin，可被纯 JVM 单测覆盖。
 */

/** 专注开始前的飞行模式检查策略。 */
enum class AirplanePolicy(val label: String) {
    /** 必须开启飞行模式才能开始（默认，与旧行为一致）。 */
    REQUIRED("强制开启"),

    /** 未开启时给出提示，但仍允许开始。 */
    REMIND("仅提醒"),

    /** 不检查飞行模式。 */
    IGNORE("不检查"),
}

/** 星图空白处的手势模式。 */
enum class CanvasGestureMode(val label: String) {
    /** 默认：单击空白（经双击窗口仲裁后）清选，双击空白复位视野。 */
    SINGLE_TAP("单击"),

    /** 只有双击空白才清选并复位视野；单击空白不改选区。 */
    DOUBLE_TAP("双击"),

    /** 空白点击与双击都不改选区、不复位视野。 */
    OFF("关闭"),
}

/** 点击 / 长按的视觉与触感反馈强度。 */
enum class TouchEffectMode(val label: String) {
    /** 默认：涟漪、充能环与触感反馈全部开启。 */
    SUBTLE("微反馈"),

    /** 关闭点击/长按特效与触感；长按落星仍按同样的时长生效。 */
    OFF("关闭"),
}

/** 减动效策略。 */
enum class ReduceMotionPolicy(val label: String) {
    /** 跟随系统动画时长与省电模式（默认）。 */
    SYSTEM("跟随系统"),

    /** 强制减弱：motionEnabled 恒为 false，各处直接落到终态。 */
    ON("强制减弱"),

    /** 强制保持动效开启（仍尊重系统的无动画设置以外的其他逻辑）。 */
    OFF("保持开启"),
}

/** 一份不可变的用户设置快照。默认值与旧版硬编码行为保持一致。 */
data class StardustSettings(
    val airplanePolicy: AirplanePolicy = AirplanePolicy.REQUIRED,
    val canvasGestureMode: CanvasGestureMode = CanvasGestureMode.SINGLE_TAP,
    val touchEffectMode: TouchEffectMode = TouchEffectMode.SUBTLE,
    val dimAfter30Days: Boolean = true,
    val reduceMotionPolicy: ReduceMotionPolicy = ReduceMotionPolicy.SYSTEM,
    /** 快速记录的默认分类；null 表示未分类（或分类已不存在时忽略）。 */
    val quickCaptureDefaultCategoryId: String? = null,
    /** 新建专注会话的默认夜视开关。 */
    val focusDefaultNightVision: Boolean = false,
    /** 空库星图占位准星；默认沿用双层分度环。 */
    val emptyReticleStyle: EmptyReticleStyle = EmptyReticleStyle.DEFAULT,
) {
    /**
     * 结合系统动画/省电读数得到最终 motionEnabled：
     * 强制减弱恒为 false（终态硬切）；强制开启恒为 true；跟随系统时沿用旧口径。
     */
    fun motionEnabled(animatorEnabled: Boolean, powerSaveMode: Boolean): Boolean =
        when (reduceMotionPolicy) {
            ReduceMotionPolicy.ON -> false
            ReduceMotionPolicy.OFF -> true
            ReduceMotionPolicy.SYSTEM -> animatorEnabled && !powerSaveMode
        }
}
