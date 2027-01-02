package com.stardust.app.ui.settings

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.settings.SettingsStore
import com.stardust.app.core.settings.StardustSettingKeys
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.StarGlyphShape
import com.stardust.app.core.theme.StarLinePattern
import com.stardust.app.core.theme.ThemeRepository
import com.stardust.app.core.theme.ThemeSpec
import com.stardust.app.core.theme.ThemeState
import com.stardust.app.core.theme.ThemeValidator
import com.stardust.app.core.theme.ThemeWriteResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Layout density is a phone-side workbench preference, not part of the theme
 * spec, so it lives in its own key of the independent settings store.
 */
internal class LanWorkbenchLayoutPreferences(private val store: SettingsStore) {
    private val _density = MutableStateFlow(read())
    val density: StateFlow<WorkbenchDensity> = _density.asStateFlow()

    fun setDensity(density: WorkbenchDensity): Boolean {
        val ok = store.writeString(
            StardustSettingKeys.WORKBENCH_DENSITY,
            density.takeIf { it != WorkbenchDensity.STANDARD }?.name,
        )
        if (ok) _density.value = density
        return ok
    }

    private fun read(): WorkbenchDensity =
        WorkbenchDensity.entries.firstOrNull {
            it.name == store.readString(StardustSettingKeys.WORKBENCH_DENSITY)
        } ?: WorkbenchDensity.STANDARD
}

/**
 * Pure mapping between the phone customization draft and the theme spec.
 * Every write goes through the normal ThemeValidator (schema, locked values,
 * Chroma Guard, WCAG AA) and ThemeRepository, so the resulting theme is
 * persisted atomically and broadcast to the Web workbench over SSE.
 */
internal object LanWorkbenchDraftMapper {
    fun applyTo(draft: LanWorkbenchCustomDraft, base: ThemeSpec): JsonValue.Obj {
        var root = base.root
        root = put(root, listOf("starfield", "grain", "opacity"), num(draft.grainOpacityPreview.toDouble()))
        root = put(root, listOf("starfield", "l1", "density"), num(draft.l1DensityPreview.toDouble()))
        val (l0, l1) = parallaxFor(draft.parallaxTier)
        root = put(root, listOf("starfield", "parallax", "l0"), num(l0))
        root = put(root, listOf("starfield", "parallax", "l1"), num(l1))
        root = put(root, listOf("starfield", "orbit", "pattern"), JsonValue.Str(draft.linePattern.name))
        root = put(root, listOf("starfield", "link", "pattern"), JsonValue.Str(draft.linePattern.name))
        root = put(root, listOf("starfield", "dormancy", "mode"), JsonValue.Str(draft.dormancyMode.name))
        root = put(root, listOf("starfield", "dormancy", "windowDays"), num(draft.dormancyDays.toDouble()))
        root = put(root, listOf("starGeometry", "RAW"), JsonValue.Str(draft.glyphPreset.raw.name))
        root = put(root, listOf("starGeometry", "INCUBATING"), JsonValue.Str(draft.glyphPreset.incubating.name))
        root = put(root, listOf("starGeometry", "LANDED"), JsonValue.Str(draft.glyphPreset.landed.name))
        root = put(root, listOf("guards", "chromaGuard"), JsonValue.Bool(draft.chromaGuardEnabled))
        return root
    }

    fun fromSpec(spec: ThemeSpec, density: WorkbenchDensity): LanWorkbenchCustomDraft {
        val grain = spec.number("starfield.grain.opacity").toFloat()
        val darkStar = spec.number("starfield.l1.density").toFloat()
        val l0 = spec.number("starfield.parallax.l0").toFloat()
        val rawShape = spec.string("starGeometry.RAW")
        val incubatingShape = spec.string("starGeometry.INCUBATING")
        val landedShape = spec.string("starGeometry.LANDED")
        return LanWorkbenchCustomDraft(
            density = density,
            grainTier = nearest(grain, StrengthTier.LOW to 0.012f, StrengthTier.MEDIUM to 0.025f, StrengthTier.HIGH to 0.048f),
            darkStarTier = nearest(darkStar, StrengthTier.LOW to 0.12f, StrengthTier.MEDIUM to 0.22f, StrengthTier.HIGH to 0.38f),
            parallaxTier = nearest(l0, StrengthTier.LOW to 0.04f, StrengthTier.MEDIUM to 0.08f, StrengthTier.HIGH to 0.12f),
            linePattern = runCatching { StarLinePattern.valueOf(spec.string("starfield.orbit.pattern")) }
                .getOrDefault(StarLinePattern.SOLID),
            dormancyMode = runCatching { DormancyMode.valueOf(spec.string("starfield.dormancy.mode")) }
                .getOrDefault(DormancyMode.THRESHOLD),
            dormancyDays = spec.int("starfield.dormancy.windowDays"),
            glyphPreset = GlyphPreset.entries.firstOrNull {
                it.raw.name == rawShape && it.incubating.name == incubatingShape && it.landed.name == landedShape
            } ?: GlyphPreset.GEOMETRIC,
            chromaGuardEnabled = spec.boolean("guards.chromaGuard"),
        )
    }

    private fun parallaxFor(tier: StrengthTier): Pair<Double, Double> = when (tier) {
        StrengthTier.LOW -> 0.04 to 0.15
        StrengthTier.MEDIUM -> 0.08 to 0.25
        StrengthTier.HIGH -> 0.12 to 0.35
    }

    private fun nearest(value: Float, vararg candidates: Pair<StrengthTier, Float>): StrengthTier =
        candidates.minByOrNull { abs(it.second - value) }?.first ?: StrengthTier.MEDIUM

    private fun num(value: Double): JsonValue = JsonValue.Num(value)

    private fun put(root: JsonValue.Obj, path: List<String>, value: JsonValue): JsonValue.Obj {
        val key = path.first()
        val fields = LinkedHashMap(root.fields)
        fields[key] = if (path.size == 1) {
            value
        } else {
            put(root.fields[key] as? JsonValue.Obj ?: JsonValue.Obj(emptyMap()), path.drop(1), value)
        }
        return JsonValue.Obj(fields)
    }
}

/**
 * Phone-side LAN customization entry point. [apply] / [reset] commit through
 * the shared [ThemeRepository] (the same single writer the LAN server's SSE
 * stream observes), so phone edits and Web edits converge on one version.
 */
internal class LanWorkbenchCustomizer(
    private val themeRepository: ThemeRepository,
    private val layoutPreferences: LanWorkbenchLayoutPreferences,
    private val onThemeCommitted: () -> Unit = {},
) {
    fun draft(): LanWorkbenchCustomDraft =
        LanWorkbenchDraftMapper.fromSpec(themeRepository.current().spec, layoutPreferences.density.value)

    fun draftOf(state: ThemeState, density: WorkbenchDensity): LanWorkbenchCustomDraft =
        LanWorkbenchDraftMapper.fromSpec(state.spec, density)

    fun validate(draft: LanWorkbenchCustomDraft): String? {
        val raw = LanWorkbenchDraftMapper.applyTo(draft, themeRepository.current().spec)
        val result = ThemeValidator.validate(raw, themeRepository.defaults)
        return if (result.ok) null else result.violations.joinToString("；") { it.message }
            .ifBlank { "主题校验未通过" }
    }

    suspend fun apply(draft: LanWorkbenchCustomDraft): String? {
        // Re-read inside the same turn: a Web edit may have bumped the version.
        val current = themeRepository.current()
        val raw = LanWorkbenchDraftMapper.applyTo(draft, current.spec)
        val check = ThemeValidator.validate(raw, themeRepository.defaults)
        if (!check.ok) {
            return check.violations.joinToString("；") { it.message }.ifBlank { "主题校验未通过" }
        }
        return when (val result = themeRepository.save(current.version, raw)) {
            is ThemeWriteResult.Success -> {
                onThemeCommitted()
                if (layoutPreferences.setDensity(draft.density)) null else "布局密度保存失败，主题已生效"
            }
            is ThemeWriteResult.Conflict -> "主题已被其他端更新，请重试"
            is ThemeWriteResult.Invalid -> result.violations.joinToString("；") { it.message }
                .ifBlank { "主题校验未通过" }
            is ThemeWriteResult.Failure -> result.message
        }
    }

    suspend fun reset(): String? {
        val current = themeRepository.current()
        return when (val result = themeRepository.reset(current.version)) {
            is ThemeWriteResult.Success -> {
                onThemeCommitted()
                if (layoutPreferences.setDensity(WorkbenchDensity.STANDARD)) null else "布局密度重置失败"
            }
            is ThemeWriteResult.Conflict -> "主题已被其他端更新，请重试"
            is ThemeWriteResult.Invalid -> result.violations.joinToString("；") { it.message }
                .ifBlank { "主题校验未通过" }
            is ThemeWriteResult.Failure -> result.message
        }
    }
}
