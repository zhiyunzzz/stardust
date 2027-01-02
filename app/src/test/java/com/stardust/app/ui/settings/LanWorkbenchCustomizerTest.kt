package com.stardust.app.ui.settings

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.settings.SettingsStore
import com.stardust.app.core.settings.StardustSettingKeys
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.StarLinePattern
import com.stardust.app.core.theme.ThemeFileStore
import com.stardust.app.core.theme.ThemeRepository
import com.stardust.app.core.theme.ThemeSpec
import com.stardust.app.core.theme.ThemeTestSupport
import com.stardust.app.core.theme.ThemeValidator
import com.stardust.app.core.theme.ThemeWriteResult
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanWorkbenchCustomizerTest {
    private val defaults = ThemeTestSupport.defaults()
    private val directories = ArrayList<File>()

    @After
    fun cleanup() {
        directories.forEach { it.deleteRecursively() }
    }

    private fun tempDir(): File =
        Files.createTempDirectory("stardust-lan-custom-test").toFile().also { directories += it }

    private class MemorySettingsStore : SettingsStore {
        val values = LinkedHashMap<String, Any>()
        override fun readString(key: String): String? = values[key] as? String
        override fun readBoolean(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default
        override fun writeString(key: String, value: String?): Boolean {
            if (value == null) values.remove(key) else values[key] = value
            return true
        }
        override fun writeBoolean(key: String, value: Boolean): Boolean {
            values[key] = value
            return true
        }
    }

    private fun setField(node: JsonValue.Obj, path: List<String>, value: JsonValue): JsonValue.Obj {
        val key = path.first()
        val out = LinkedHashMap(node.fields)
        out[key] = if (path.size == 1) {
            value
        } else {
            setField(node.fields.getValue(key) as JsonValue.Obj, path.drop(1), value)
        }
        return JsonValue.Obj(out)
    }

    @Test
    fun draftFromBaseline_applyPersistsAtomically_publishesState_andSavesDensity() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val store = MemorySettingsStore()
        val layout = LanWorkbenchLayoutPreferences(store)
        var committed = 0
        val customizer = LanWorkbenchCustomizer(repository, layout) { committed++ }

        val baselineDraft = customizer.draft()
        assertEquals(WorkbenchDensity.STANDARD, baselineDraft.density)
        assertEquals(StrengthTier.MEDIUM, baselineDraft.grainTier)
        assertEquals(30, baselineDraft.dormancyDays)

        val draft = LanWorkbenchCustomDraft(
            density = WorkbenchDensity.COMPACT,
            grainTier = StrengthTier.HIGH,
            darkStarTier = StrengthTier.HIGH,
            parallaxTier = StrengthTier.HIGH,
            linePattern = StarLinePattern.DASHED,
            dormancyMode = DormancyMode.RAMP,
            dormancyDays = 30,
            glyphPreset = GlyphPreset.MINIMAL,
            chromaGuardEnabled = false,
        )
        assertEquals(0L, repository.current().version)
        assertNull(customizer.apply(draft))

        assertEquals(1L, repository.current().version)
        assertEquals(1, committed)
        assertEquals(0.048, repository.current().spec.number("starfield.grain.opacity"), 1e-6)
        assertEquals(0.38, repository.current().spec.number("starfield.l1.density"), 1e-6)
        assertEquals(0.12, repository.current().spec.number("starfield.parallax.l0"), 1e-6)
        assertEquals(0.35, repository.current().spec.number("starfield.parallax.l1"), 1e-6)
        assertEquals("DASHED", repository.current().spec.string("starfield.orbit.pattern"))
        assertEquals("DASHED", repository.current().spec.string("starfield.link.pattern"))
        assertEquals("RAMP", repository.current().spec.string("starfield.dormancy.mode"))
        assertEquals(30, repository.current().spec.int("starfield.dormancy.windowDays"))
        assertEquals("DOT", repository.current().spec.string("starGeometry.RAW"))
        assertEquals("DOT", repository.current().spec.string("starGeometry.INCUBATING"))
        assertEquals("RING", repository.current().spec.string("starGeometry.LANDED"))
        assertFalse(repository.current().spec.boolean("guards.chromaGuard"))
        // Published StateFlow is the exact stream the LAN SSE broadcaster observes.
        assertEquals(1L, repository.state.value.version)
        // Density is phone-side only, under its own key in the independent settings store.
        assertEquals("COMPACT", store.values[StardustSettingKeys.WORKBENCH_DENSITY])
        assertEquals(WorkbenchDensity.COMPACT, layout.density.value)
        // Round trip back into the editor draft.
        assertEquals(draft.copy(dormancyDays = 30), customizer.draft())

        // Survives a cold restart: theme version/spec and density both reload from disk.
        val reloaded = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        assertEquals(1L, reloaded.current().version)
        assertEquals(repository.current().spec.canonicalJson(), reloaded.current().spec.canonicalJson())
        assertEquals(WorkbenchDensity.COMPACT, LanWorkbenchLayoutPreferences(store).density.value)
    }

    @Test
    fun apply_rejectsIllegalDormancyDays_withoutBumpingVersionOrWritingDensity() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val store = MemorySettingsStore()
        val layout = LanWorkbenchLayoutPreferences(store)
        val customizer = LanWorkbenchCustomizer(repository, layout)
        val illegal = customizer.draft().copy(dormancyDays = 15)
        // Explicitly illegal: schema locks starfield.dormancy.windowDays to 30.
        assertNotNull(customizer.validate(illegal))
        assertNotNull(customizer.apply(illegal))
        assertEquals(0L, repository.current().version)
        assertFalse(store.values.containsKey(StardustSettingKeys.WORKBENCH_DENSITY))
        assertEquals(defaults.baseline.canonicalJson(), repository.current().spec.canonicalJson())
    }

    @Test
    fun appliedDraft_keepsLockedValuesAndPassesChromaGuardThroughRealValidator() {
        val base = defaults.baseline
        val draft = LanWorkbenchCustomDraft(
            density = WorkbenchDensity.SPACIOUS,
            grainTier = StrengthTier.LOW,
            darkStarTier = StrengthTier.LOW,
            parallaxTier = StrengthTier.LOW,
            linePattern = StarLinePattern.DASH_DOT,
            dormancyMode = DormancyMode.THRESHOLD,
            dormancyDays = 30,
            glyphPreset = GlyphPreset.SURVEY,
            chromaGuardEnabled = true,
        )
        val raw = LanWorkbenchDraftMapper.applyTo(draft, base)
        val result = ThemeValidator.validate(raw, defaults)
        assertTrue(result.violations.joinToString { it.message }, result.ok)
        val spec = result.spec!!
        assertEquals("DASH_DOT", spec.string("starfield.orbit.pattern"))
        assertEquals("DASH_DOT", spec.string("starfield.link.pattern"))
        // SURVEY preset: RAW = DOT, INCUBATING = RING, LANDED = RING.
        assertEquals("DOT", spec.string("starGeometry.RAW"))
        assertEquals("RING", spec.string("starGeometry.INCUBATING"))
        assertEquals("RING", spec.string("starGeometry.LANDED"))
        // Locked baseline values survive the mapper untouched.
        assertEquals(base.string("palette.background.canvas"), spec.string("palette.background.canvas"))
        assertEquals(base.int("schemaVersion"), spec.int("schemaVersion"))
        // High parallax stays inside schema bounds (l0 max 0.12, l1 max 0.35).
        val high = LanWorkbenchDraftMapper.applyTo(
            draft.copy(parallaxTier = StrengthTier.HIGH, grainTier = StrengthTier.HIGH),
            base,
        )
        val highResult = ThemeValidator.validate(high, defaults)
        assertTrue(highResult.violations.joinToString { it.message }, highResult.ok)
        assertEquals(0.12, highResult.spec!!.number("starfield.parallax.l0"), 1e-6)
        assertEquals(0.35, highResult.spec!!.number("starfield.parallax.l1"), 1e-6)
    }

    @Test
    fun mapperOutput_failsContrastGate_whenPaletteTextIsTooDark() {
        val baseRaw = setField(
            defaults.baseline.toJson(),
            listOf("palette", "text", "primary"),
            JsonValue.Str("#050607"),
        )
        val brokenBase = ThemeSpec.fromJson(baseRaw)
        val raw = LanWorkbenchDraftMapper.applyTo(LanWorkbenchCustomDraft(), brokenBase)
        val result = ThemeValidator.validate(raw, defaults)
        assertFalse(result.ok)
        assertTrue(
            result.violations.joinToString { "${it.code}:${it.message}" },
            result.violations.any { it.code == "CONTRAST_BELOW_AA" },
        )
    }

    @Test
    fun reset_restoresBaseline_clearsDensity_andBumpsVersion() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val store = MemorySettingsStore()
        val layout = LanWorkbenchLayoutPreferences(store)
        val customizer = LanWorkbenchCustomizer(repository, layout)
        val changed = LanWorkbenchCustomDraft(
            density = WorkbenchDensity.SPACIOUS,
            grainTier = StrengthTier.HIGH,
            darkStarTier = StrengthTier.HIGH,
            parallaxTier = StrengthTier.HIGH,
            linePattern = StarLinePattern.DASHED,
            dormancyMode = DormancyMode.RAMP,
            dormancyDays = 30,
            glyphPreset = GlyphPreset.MINIMAL,
            chromaGuardEnabled = false,
        )
        assertNull(customizer.apply(changed))
        assertEquals(1L, repository.current().version)
        assertNull(customizer.reset())
        assertEquals(2L, repository.current().version)
        assertEquals(defaults.baseline.canonicalJson(), repository.current().spec.canonicalJson())
        assertEquals(WorkbenchDensity.STANDARD, layout.density.value)
        assertNull(store.values[StardustSettingKeys.WORKBENCH_DENSITY])
        assertEquals(WorkbenchDensity.STANDARD, customizer.draft().density)
    }

    @Test
    fun persistenceFailure_isReported_andVersionStaysUntouched() = runBlocking {
        val dir = tempDir()
        val failingStore = ThemeFileStore(
            directory = dir,
            defaults = defaults,
            nowMillis = { 1L },
            newNonce = { "nonce" },
            writeSynced = { _, _ -> throw IOException("disk full") },
            atomicMove = { _, _ -> },
        )
        val repository = ThemeRepository(defaults, failingStore)
        val settings = MemorySettingsStore()
        val layout = LanWorkbenchLayoutPreferences(settings)
        val customizer = LanWorkbenchCustomizer(repository, layout)
        val message = customizer.apply(LanWorkbenchCustomDraft(density = WorkbenchDensity.COMPACT))
        assertEquals("主题原子保存失败，当前版本未改变", message)
        assertEquals(0L, repository.current().version)
        assertEquals(defaults.baseline.canonicalJson(), repository.current().spec.canonicalJson())
        assertFalse(settings.values.containsKey(StardustSettingKeys.WORKBENCH_DENSITY))
    }

    @Test
    fun staleExpectedVersion_isAConflict_andDoesNotSilentlyOverwrite() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        // Another writer (the LAN Web workbench) commits first.
        val webSave = repository.save(0L, defaults.baseline.toJson())
        assertTrue(webSave is ThemeWriteResult.Success)
        // Phone editor was holding version 0: its stale write must be rejected.
        val stale = repository.save(0L, LanWorkbenchDraftMapper.applyTo(LanWorkbenchCustomDraft(), repository.current().spec))
        assertTrue(stale is ThemeWriteResult.Conflict)
        assertEquals(1L, repository.current().version)
        // The customizer always re-reads the current version, so the retry succeeds and converges.
        val customizer = LanWorkbenchCustomizer(repository, LanWorkbenchLayoutPreferences(MemorySettingsStore()))
        assertNull(customizer.apply(LanWorkbenchCustomDraft(density = WorkbenchDensity.COMPACT)))
        assertEquals(2L, repository.current().version)
        assertEquals(LanWorkbenchCustomDraft(density = WorkbenchDensity.COMPACT), customizer.draft())
    }
}
