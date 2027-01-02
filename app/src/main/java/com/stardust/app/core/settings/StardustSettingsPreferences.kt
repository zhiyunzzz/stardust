package com.stardust.app.core.settings

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 设置持久化的键名与取值约定。 */
object StardustSettingKeys {
    /** 独立于主题 / 焦点 / 磁贴的其他 SharedPreferences 文件。 */
    const val FILE_NAME = "stardust_settings"

    /** 飞行模式策略：REQUIRED / REMIND / IGNORE。默认 REQUIRED。 */
    const val AIRPLANE_POLICY = "settings_airplane_policy"

    /** 空白处手势：SINGLE_TAP / DOUBLE_TAP / OFF。默认 SINGLE_TAP。 */
    const val CANVAS_GESTURE_MODE = "settings_canvas_gesture_mode"

    /** 点击/长按特效：SUBTLE / OFF。默认 SUBTLE。 */
    const val TOUCH_EFFECT_MODE = "settings_touch_effect_mode"

    /** 30 天旧碎片暗化：Boolean。默认 true。 */
    const val DIM_AFTER_30_DAYS = "settings_dim_after_30_days"

    /** 减动效：SYSTEM / ON / OFF。默认 SYSTEM。 */
    const val REDUCE_MOTION_POLICY = "settings_reduce_motion_policy"

    /** 快速记录默认分类 id（String，缺省/null 表示未分类）。 */
    const val QUICK_CAPTURE_DEFAULT_CATEGORY_ID = "settings_quick_capture_default_category_id"

    /** 专注默认夜视：Boolean。默认 false。 */
    const val FOCUS_DEFAULT_NIGHT_VISION = "settings_focus_default_night_vision"

    /** 空库星图占位准星：survey_ring / hexagram；缺省为分度环。 */
    const val EMPTY_RETICLE_STYLE = "empty_reticle_style"

    /** 手机端 LAN 工作台定制：布局密度（COMPACT / STANDARD / SPACIOUS）。默认 STANDARD。 */
    const val WORKBENCH_DENSITY = "settings_workbench_density"
}

/** 设置落盘的窄缝：纯 JVM 单测用内存实现，真机用 SharedPreferences。 */
interface SettingsStore {
    fun readString(key: String): String?
    fun readBoolean(key: String, default: Boolean): Boolean

    /** 写入字符串；value == null 表示移除该键。返回是否真正落盘。 */
    fun writeString(key: String, value: String?): Boolean
    fun writeBoolean(key: String, value: Boolean): Boolean
}

/** 基于独立 SharedPreferences 文件 `stardust_settings`（MODE_PRIVATE）的实现。 */
class SharedPreferencesSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences(
        StardustSettingKeys.FILE_NAME,
        Context.MODE_PRIVATE,
    )

    override fun readString(key: String): String? =
        runCatching { prefs.getString(key, null) }.getOrNull()

    override fun readBoolean(key: String, default: Boolean): Boolean =
        runCatching { prefs.getBoolean(key, default) }.getOrDefault(default)

    // 需要检查 commit() 的布尔返回值：落盘失败时不能发布 StateFlow。
    // KTX edit(commit = true) 不返回结果，内存读回无法证明已写入磁盘，因此保留显式 commit()。
    @SuppressLint("UseKtx", "ApplySharedPref")
    override fun writeString(key: String, value: String?): Boolean = runCatching {
        val hadKey = prefs.contains(key)
        val before = if (hadKey) prefs.getString(key, null) else null
        val editor = prefs.edit()
        if (value == null) editor.remove(key) else editor.putString(key, value)
        if (editor.commit()) return@runCatching true
        // commit() 失败时尽力把内存里的新值回滚，避免失败后读回污染 StateFlow。
        val rollback = prefs.edit()
        if (hadKey && before != null) rollback.putString(key, before) else rollback.remove(key)
        rollback.commit()
        false
    }.getOrDefault(false)

    /** 同 [writeString]：显式 commit() 的返回值就是唯一落盘成功依据。 */
    @SuppressLint("UseKtx", "ApplySharedPref")
    override fun writeBoolean(key: String, value: Boolean): Boolean = runCatching {
        val hadKey = prefs.contains(key)
        val before = hadKey && prefs.getBoolean(key, false)
        if (prefs.edit().putBoolean(key, value).commit()) return@runCatching true
        val rollback = prefs.edit()
        if (hadKey) rollback.putBoolean(key, before) else rollback.remove(key)
        rollback.commit()
        false
    }.getOrDefault(false)
}

/**
 * 用户设置的唯一读写入口：StateFlow 只发布已成功落盘的快照；非法/未知的
 * 存量值逐键回落到默认值；写失败时不改动内存快照并返回 false。
 */
class StardustSettingsPreferences(private val store: SettingsStore) {
    private val lock = Any()
    private val _settings = MutableStateFlow(readFromStore())
    val settings: StateFlow<StardustSettings> = _settings.asStateFlow()

    /** 重新读取底层存储（例如备份导入或另一进程改动后）。 */
    fun refresh() {
        synchronized(lock) { _settings.value = readFromStore() }
    }

    fun setAirplanePolicy(policy: AirplanePolicy): Boolean =
        update { it.copy(airplanePolicy = policy) }

    fun setCanvasGestureMode(mode: CanvasGestureMode): Boolean =
        update { it.copy(canvasGestureMode = mode) }

    fun setTouchEffectMode(mode: TouchEffectMode): Boolean =
        update { it.copy(touchEffectMode = mode) }

    fun setDimAfter30Days(enabled: Boolean): Boolean =
        update { it.copy(dimAfter30Days = enabled) }

    fun setReduceMotionPolicy(policy: ReduceMotionPolicy): Boolean =
        update { it.copy(reduceMotionPolicy = policy) }

    /** 传 null 或空白字符串表示取消默认分类。 */
    fun setQuickCaptureDefaultCategoryId(categoryId: String?): Boolean {
        val normalized = categoryId?.takeIf { it.isNotBlank() }
        return update { it.copy(quickCaptureDefaultCategoryId = normalized) }
    }

    fun setFocusDefaultNightVision(enabled: Boolean): Boolean =
        update { it.copy(focusDefaultNightVision = enabled) }

    fun setEmptyReticleStyle(style: EmptyReticleStyle): Boolean =
        update { it.copy(emptyReticleStyle = style) }

    /** 一键恢复默认设置（移除全部设置键）。 */
    fun resetToDefaults(): Boolean = update { StardustSettings() }

    private fun update(transform: (StardustSettings) -> StardustSettings): Boolean = synchronized(lock) {
        val current = _settings.value
        val next = transform(current)
        if (next == current) return true
        val ok = persist(current, next)
        if (ok) {
            _settings.value = next
        } else {
            // 落盘只成功了一部分时，以存储里的真实内容为准，避免 UI 与磁盘分叉。
            _settings.value = readFromStore()
        }
        ok
    }

    private fun persist(current: StardustSettings, next: StardustSettings): Boolean {
        var ok = true
        if (next.airplanePolicy != current.airplanePolicy) {
            ok = store.writeString(
                StardustSettingKeys.AIRPLANE_POLICY,
                next.airplanePolicy.takeIf { it != AirplanePolicy.REQUIRED }?.name,
            ) && ok
        }
        if (next.canvasGestureMode != current.canvasGestureMode) {
            ok = store.writeString(
                StardustSettingKeys.CANVAS_GESTURE_MODE,
                next.canvasGestureMode.takeIf { it != CanvasGestureMode.SINGLE_TAP }?.name,
            ) && ok
        }
        if (next.touchEffectMode != current.touchEffectMode) {
            ok = store.writeString(
                StardustSettingKeys.TOUCH_EFFECT_MODE,
                next.touchEffectMode.takeIf { it != TouchEffectMode.SUBTLE }?.name,
            ) && ok
        }
        if (next.dimAfter30Days != current.dimAfter30Days) {
            ok = store.writeBoolean(
                StardustSettingKeys.DIM_AFTER_30_DAYS,
                next.dimAfter30Days,
            ) && ok
        }
        if (next.reduceMotionPolicy != current.reduceMotionPolicy) {
            ok = store.writeString(
                StardustSettingKeys.REDUCE_MOTION_POLICY,
                next.reduceMotionPolicy.takeIf { it != ReduceMotionPolicy.SYSTEM }?.name,
            ) && ok
        }
        if (next.quickCaptureDefaultCategoryId != current.quickCaptureDefaultCategoryId) {
            ok = store.writeString(
                StardustSettingKeys.QUICK_CAPTURE_DEFAULT_CATEGORY_ID,
                next.quickCaptureDefaultCategoryId,
            ) && ok
        }
        if (next.focusDefaultNightVision != current.focusDefaultNightVision) {
            ok = store.writeBoolean(
                StardustSettingKeys.FOCUS_DEFAULT_NIGHT_VISION,
                next.focusDefaultNightVision,
            ) && ok
        }
        if (next.emptyReticleStyle != current.emptyReticleStyle) {
            ok = store.writeString(
                StardustSettingKeys.EMPTY_RETICLE_STYLE,
                next.emptyReticleStyle.takeIf { it != EmptyReticleStyle.DEFAULT }?.storageKey,
            ) && ok
        }
        return ok
    }

    private fun readFromStore(): StardustSettings {
        val defaults = StardustSettings()
        return StardustSettings(
            airplanePolicy = parseEnum(
                store.readString(StardustSettingKeys.AIRPLANE_POLICY),
                defaults.airplanePolicy,
            ),
            canvasGestureMode = parseEnum(
                store.readString(StardustSettingKeys.CANVAS_GESTURE_MODE),
                defaults.canvasGestureMode,
            ),
            touchEffectMode = parseEnum(
                store.readString(StardustSettingKeys.TOUCH_EFFECT_MODE),
                defaults.touchEffectMode,
            ),
            dimAfter30Days = store.readBoolean(
                StardustSettingKeys.DIM_AFTER_30_DAYS,
                defaults.dimAfter30Days,
            ),
            reduceMotionPolicy = parseEnum(
                store.readString(StardustSettingKeys.REDUCE_MOTION_POLICY),
                defaults.reduceMotionPolicy,
            ),
            quickCaptureDefaultCategoryId = store.readString(
                StardustSettingKeys.QUICK_CAPTURE_DEFAULT_CATEGORY_ID,
            )?.takeIf { it.isNotBlank() },
            focusDefaultNightVision = store.readBoolean(
                StardustSettingKeys.FOCUS_DEFAULT_NIGHT_VISION,
                defaults.focusDefaultNightVision,
            ),
            emptyReticleStyle = runCatching {
                EmptyReticleStyle.fromStored(
                    store.readString(StardustSettingKeys.EMPTY_RETICLE_STYLE),
                )
            }.getOrDefault(defaults.emptyReticleStyle),
        )
    }

    private inline fun <reified E : Enum<E>> parseEnum(raw: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == raw } ?: default
}
