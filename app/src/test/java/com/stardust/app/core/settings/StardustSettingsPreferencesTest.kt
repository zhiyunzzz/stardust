package com.stardust.app.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StardustSettingsPreferencesTest {
    private class FakeStore : SettingsStore {
        val values = LinkedHashMap<String, Any>()
        val writes = ArrayList<String>()
        var failOn: (String) -> Boolean = { false }
        var readFailureOn: (String) -> Boolean = { false }

        override fun readString(key: String): String? {
            if (readFailureOn(key)) error("read failed for $key")
            return values[key] as? String
        }

        override fun readBoolean(key: String, default: Boolean): Boolean =
            values[key] as? Boolean ?: default

        override fun writeString(key: String, value: String?): Boolean {
            writes += key
            if (failOn(key)) return false
            if (value == null) values.remove(key) else values[key] = value
            return true
        }

        override fun writeBoolean(key: String, value: Boolean): Boolean {
            writes += key
            if (failOn(key)) return false
            values[key] = value
            return true
        }
    }

    @Test
    fun defaults_matchLegacyBehavior_andUseIndependentFile() {
        assertEquals("stardust_settings", StardustSettingKeys.FILE_NAME)
        val prefs = StardustSettingsPreferences(FakeStore())
        val defaults = prefs.settings.value
        assertEquals(AirplanePolicy.REQUIRED, defaults.airplanePolicy)
        assertEquals(CanvasGestureMode.SINGLE_TAP, defaults.canvasGestureMode)
        assertEquals(TouchEffectMode.SUBTLE, defaults.touchEffectMode)
        assertTrue(defaults.dimAfter30Days)
        assertEquals(ReduceMotionPolicy.SYSTEM, defaults.reduceMotionPolicy)
        assertNull(defaults.quickCaptureDefaultCategoryId)
        assertFalse(defaults.focusDefaultNightVision)
        assertEquals(EmptyReticleStyle.SURVEY_RING, defaults.emptyReticleStyle)
    }

    @Test
    fun everySetting_persistsUnderItsKey_andSurvivesRestart() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        assertTrue(prefs.setAirplanePolicy(AirplanePolicy.REMIND))
        assertTrue(prefs.setCanvasGestureMode(CanvasGestureMode.DOUBLE_TAP))
        assertTrue(prefs.setTouchEffectMode(TouchEffectMode.OFF))
        assertTrue(prefs.setDimAfter30Days(false))
        assertTrue(prefs.setReduceMotionPolicy(ReduceMotionPolicy.ON))
        assertTrue(prefs.setQuickCaptureDefaultCategoryId("cat-1"))
        assertTrue(prefs.setFocusDefaultNightVision(true))
        assertTrue(prefs.setEmptyReticleStyle(EmptyReticleStyle.HEXAGRAM))

        assertEquals("REMIND", store.values[StardustSettingKeys.AIRPLANE_POLICY])
        assertEquals("DOUBLE_TAP", store.values[StardustSettingKeys.CANVAS_GESTURE_MODE])
        assertEquals("OFF", store.values[StardustSettingKeys.TOUCH_EFFECT_MODE])
        assertEquals(false, store.values[StardustSettingKeys.DIM_AFTER_30_DAYS])
        assertEquals("ON", store.values[StardustSettingKeys.REDUCE_MOTION_POLICY])
        assertEquals("cat-1", store.values[StardustSettingKeys.QUICK_CAPTURE_DEFAULT_CATEGORY_ID])
        assertEquals(true, store.values[StardustSettingKeys.FOCUS_DEFAULT_NIGHT_VISION])
        assertEquals("hexagram", store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])

        val reloaded = StardustSettingsPreferences(store).settings.value
        assertEquals(AirplanePolicy.REMIND, reloaded.airplanePolicy)
        assertEquals(CanvasGestureMode.DOUBLE_TAP, reloaded.canvasGestureMode)
        assertEquals(TouchEffectMode.OFF, reloaded.touchEffectMode)
        assertFalse(reloaded.dimAfter30Days)
        assertEquals(ReduceMotionPolicy.ON, reloaded.reduceMotionPolicy)
        assertEquals("cat-1", reloaded.quickCaptureDefaultCategoryId)
        assertTrue(reloaded.focusDefaultNightVision)
        assertEquals(EmptyReticleStyle.HEXAGRAM, reloaded.emptyReticleStyle)
    }

    @Test
    fun returningToDefault_removesTheKey() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        assertTrue(prefs.setAirplanePolicy(AirplanePolicy.IGNORE))
        assertNotNull(store.values[StardustSettingKeys.AIRPLANE_POLICY])
        assertTrue(prefs.setAirplanePolicy(AirplanePolicy.REQUIRED))
        assertNull(store.values[StardustSettingKeys.AIRPLANE_POLICY])
        assertTrue(prefs.setCanvasGestureMode(CanvasGestureMode.OFF))
        assertTrue(prefs.setCanvasGestureMode(CanvasGestureMode.SINGLE_TAP))
        assertNull(store.values[StardustSettingKeys.CANVAS_GESTURE_MODE])
        assertTrue(prefs.setQuickCaptureDefaultCategoryId("cat-1"))
        assertTrue(prefs.setQuickCaptureDefaultCategoryId(null))
        assertNull(store.values[StardustSettingKeys.QUICK_CAPTURE_DEFAULT_CATEGORY_ID])
        assertTrue(prefs.setQuickCaptureDefaultCategoryId("   "))
        assertEquals(null, prefs.settings.value.quickCaptureDefaultCategoryId)
        assertTrue(prefs.setEmptyReticleStyle(EmptyReticleStyle.HEXAGRAM))
        assertNotNull(store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])
        assertTrue(prefs.setEmptyReticleStyle(EmptyReticleStyle.SURVEY_RING))
        assertNull(store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])
    }

    @Test
    fun invalidStoredValues_fallBackPerKey() {
        val store = FakeStore()
        store.values[StardustSettingKeys.AIRPLANE_POLICY] = "BOGUS"
        store.values[StardustSettingKeys.CANVAS_GESTURE_MODE] = "triple"
        store.values[StardustSettingKeys.TOUCH_EFFECT_MODE] = ""
        store.values[StardustSettingKeys.REDUCE_MOTION_POLICY] = "on"
        store.values[StardustSettingKeys.QUICK_CAPTURE_DEFAULT_CATEGORY_ID] = "  "
        store.values[StardustSettingKeys.DIM_AFTER_30_DAYS] = "not-a-boolean"
        store.values[StardustSettingKeys.FOCUS_DEFAULT_NIGHT_VISION] = 1
        store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE] = "Hexagram"
        val prefs = StardustSettingsPreferences(store)
        assertEquals(StardustSettings(), prefs.settings.value)
    }

    @Test
    fun emptyReticle_roundTripsAndInvalidValuesFallBackWithoutRewritingDisk() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        assertTrue(prefs.setEmptyReticleStyle(EmptyReticleStyle.HEXAGRAM))
        assertEquals("hexagram", store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])
        assertEquals(
            EmptyReticleStyle.HEXAGRAM,
            StardustSettingsPreferences(store).settings.value.emptyReticleStyle,
        )

        for (invalid in listOf(null, "", "hexagram ", " Hexagram", "HEXAGRAM", "Survey_Ring", "diamond")) {
            val invalidStore = FakeStore()
            if (invalid != null) {
                invalidStore.values[StardustSettingKeys.EMPTY_RETICLE_STYLE] = invalid
            }
            val loaded = StardustSettingsPreferences(invalidStore)
            assertEquals(
                "raw=$invalid",
                EmptyReticleStyle.SURVEY_RING,
                loaded.settings.value.emptyReticleStyle,
            )
            assertTrue("fallback must not rewrite disk for raw=$invalid", invalidStore.writes.isEmpty())
            assertEquals(invalid, invalidStore.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])
        }
    }

    @Test
    fun emptyReticle_readFailureFallsBackToRing_andDoesNotRewriteDisk() {
        val store = FakeStore()
        store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE] = "hexagram"
        store.readFailureOn = { it == StardustSettingKeys.EMPTY_RETICLE_STYLE }
        val prefs = StardustSettingsPreferences(store)
        assertEquals(EmptyReticleStyle.SURVEY_RING, prefs.settings.value.emptyReticleStyle)
        assertTrue(store.writes.isEmpty())
        assertEquals("hexagram", store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])
    }

    @Test
    fun emptyReticle_commitFailureKeepsOldPublishedAndStoredState() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        store.failOn = { it == StardustSettingKeys.EMPTY_RETICLE_STYLE }
        assertFalse(prefs.setEmptyReticleStyle(EmptyReticleStyle.HEXAGRAM))
        assertEquals(EmptyReticleStyle.SURVEY_RING, prefs.settings.value.emptyReticleStyle)
        assertNull(store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])

        store.failOn = { false }
        assertTrue(prefs.setEmptyReticleStyle(EmptyReticleStyle.HEXAGRAM))
        store.failOn = { it == StardustSettingKeys.EMPTY_RETICLE_STYLE }
        assertFalse(prefs.setEmptyReticleStyle(EmptyReticleStyle.SURVEY_RING))
        assertEquals(EmptyReticleStyle.HEXAGRAM, prefs.settings.value.emptyReticleStyle)
        assertEquals("hexagram", store.values[StardustSettingKeys.EMPTY_RETICLE_STYLE])
    }

    @Test
    fun writeFailure_keepsPublishedSnapshot_andReportsFalse() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        store.failOn = { it == StardustSettingKeys.REDUCE_MOTION_POLICY }
        assertFalse(prefs.setReduceMotionPolicy(ReduceMotionPolicy.ON))
        assertEquals(ReduceMotionPolicy.SYSTEM, prefs.settings.value.reduceMotionPolicy)
        assertNull(store.values[StardustSettingKeys.REDUCE_MOTION_POLICY])
    }

    @Test
    fun partialWriteFailure_reloadsFromStoreInsteadOfDiverging() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        // First key writes fine, second key fails: memory must reflect what is actually on disk.
        store.failOn = { it == StardustSettingKeys.TOUCH_EFFECT_MODE }
        assertTrue(prefs.setAirplanePolicy(AirplanePolicy.IGNORE))
        assertEquals("IGNORE", store.values[StardustSettingKeys.AIRPLANE_POLICY])
        val result = prefs.setTouchEffectMode(TouchEffectMode.OFF)
        assertFalse(result)
        assertEquals(TouchEffectMode.SUBTLE, prefs.settings.value.touchEffectMode)
        assertEquals(AirplanePolicy.IGNORE, prefs.settings.value.airplanePolicy)
        assertEquals(AirplanePolicy.IGNORE, StardustSettingsPreferences(store).settings.value.airplanePolicy)
    }

    @Test
    fun resetToDefaults_clearsAllKeys_andPublishesDefaults() {
        val store = FakeStore()
        val prefs = StardustSettingsPreferences(store)
        prefs.setAirplanePolicy(AirplanePolicy.IGNORE)
        prefs.setCanvasGestureMode(CanvasGestureMode.OFF)
        prefs.setTouchEffectMode(TouchEffectMode.OFF)
        prefs.setDimAfter30Days(false)
        prefs.setReduceMotionPolicy(ReduceMotionPolicy.OFF)
        prefs.setQuickCaptureDefaultCategoryId("cat-9")
        prefs.setFocusDefaultNightVision(true)
        prefs.setEmptyReticleStyle(EmptyReticleStyle.HEXAGRAM)
        assertTrue(store.values.isNotEmpty())
        assertTrue(prefs.resetToDefaults())
        assertEquals(StardustSettings(), StardustSettingsPreferences(store).settings.value)
        assertEquals(StardustSettings(), prefs.settings.value)
    }

    @Test
    fun motionEnabled_appliesReduceMotionPolicy() {
        val on = StardustSettings(reduceMotionPolicy = ReduceMotionPolicy.ON)
        assertFalse(on.motionEnabled(animatorEnabled = true, powerSaveMode = false))
        val off = StardustSettings(reduceMotionPolicy = ReduceMotionPolicy.OFF)
        assertTrue(off.motionEnabled(animatorEnabled = false, powerSaveMode = true))
        val system = StardustSettings(reduceMotionPolicy = ReduceMotionPolicy.SYSTEM)
        assertTrue(system.motionEnabled(animatorEnabled = true, powerSaveMode = false))
        assertFalse(system.motionEnabled(animatorEnabled = false, powerSaveMode = false))
        assertFalse(system.motionEnabled(animatorEnabled = true, powerSaveMode = true))
    }
}
