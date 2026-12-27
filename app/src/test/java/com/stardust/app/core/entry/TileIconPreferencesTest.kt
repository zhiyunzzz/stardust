package com.stardust.app.core.entry

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class TileIconStyleTest {
    @Test
    fun defaultAndDisplayEntries_areStable() {
        assertEquals(TileIconStyle.PEN_STAR, TileIconStyle.DEFAULT)
        assertEquals(
            listOf("pen_star", "logbook_star", "memo_star"),
            TileIconStyle.entries.map { it.storageKey },
        )
        assertEquals(
            listOf("钢笔落星", "星记日志本", "折角便签"),
            TileIconStyle.entries.map { it.displayName },
        )
    }

    @Test
    fun fromStored_acceptsOnlyExactKnownKeysAndFallsBackToPenStar() {
        assertEquals(TileIconStyle.PEN_STAR, TileIconStyle.fromStored("pen_star"))
        assertEquals(TileIconStyle.LOGBOOK_STAR, TileIconStyle.fromStored("logbook_star"))
        assertEquals(TileIconStyle.MEMO_STAR, TileIconStyle.fromStored("memo_star"))
        for (bad in listOf(null, "", " ", "PEN_STAR", "pen_star ", " pen_star", "star", "1")) {
            assertEquals("raw=$bad", TileIconStyle.PEN_STAR, TileIconStyle.fromStored(bad))
        }
    }
}

class TileIconPreferencesTest {
    private class FakeStore(
        initial: String? = null,
        var failWrites: Boolean = false,
    ) : TileIconStore {
        var raw: String? = initial
        var writes = 0

        override fun readRaw(): String? = raw

        override fun writeRaw(value: String): Boolean {
            writes += 1
            if (failWrites) return false
            raw = value
            return true
        }
    }

    @Test
    fun missingInitialValue_defaultsToPenStarWithoutWriting() {
        val store = FakeStore()
        val prefs = TileIconPreferences(store)
        assertEquals(TileIconStyle.PEN_STAR, prefs.style.value)
        assertNull(store.raw)
        assertEquals(0, store.writes)
    }

    @Test
    fun validInitialValue_isRestoredFromItsStableKey() {
        assertEquals(
            TileIconStyle.LOGBOOK_STAR,
            TileIconPreferences(FakeStore("logbook_star")).style.value,
        )
        assertEquals(
            TileIconStyle.MEMO_STAR,
            TileIconPreferences(FakeStore("memo_star")).style.value,
        )
    }

    @Test
    fun corruptInitialValue_degradesToDefaultWithoutRewritingDisk() {
        val store = FakeStore("retired_star")
        val prefs = TileIconPreferences(store)
        assertEquals(TileIconStyle.PEN_STAR, prefs.style.value)
        assertEquals("retired_star", store.raw)
        assertEquals(0, store.writes)
    }

    @Test
    fun select_commitsBeforePublishingAndNoOpDoesNotWriteAgain() {
        val store = FakeStore()
        val prefs = TileIconPreferences(store)

        assertTrue(prefs.select(TileIconStyle.PEN_STAR))
        assertEquals(0, store.writes)

        assertTrue(prefs.select(TileIconStyle.LOGBOOK_STAR))
        assertEquals("logbook_star", store.raw)
        assertEquals(TileIconStyle.LOGBOOK_STAR, prefs.style.value)
        assertEquals(1, store.writes)

        assertTrue(prefs.select(TileIconStyle.LOGBOOK_STAR))
        assertEquals(1, store.writes)
    }

    @Test
    fun failedWrite_keepsPreviousPublishedStateAndDiskValue() {
        val store = FakeStore("memo_star")
        val prefs = TileIconPreferences(store)

        store.failWrites = true
        assertFalse(prefs.select(TileIconStyle.PEN_STAR))
        assertEquals(TileIconStyle.MEMO_STAR, prefs.style.value)
        assertEquals("memo_star", store.raw)

        store.failWrites = false
        assertTrue(prefs.select(TileIconStyle.PEN_STAR))
        assertEquals(TileIconStyle.PEN_STAR, prefs.style.value)
        assertEquals("pen_star", store.raw)
    }

    @Test
    fun refresh_picksUpExternalChangeAndFallsBackForCorruptValueWithoutWriting() {
        val store = FakeStore()
        val prefs = TileIconPreferences(store)

        store.raw = "logbook_star"
        prefs.refresh()
        assertEquals(TileIconStyle.LOGBOOK_STAR, prefs.style.value)

        store.raw = "not_an_icon"
        prefs.refresh()
        assertEquals(TileIconStyle.PEN_STAR, prefs.style.value)
        assertEquals("not_an_icon", store.raw)
        assertEquals(0, store.writes)
    }
}

/** Real Android SharedPreferences commit/read coverage for the tile icon choice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedPreferencesTileIconStoreTest {
    private fun reset(context: Context) {
        context.getSharedPreferences(SharedPreferencesTileIconStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun commitPersistsAcrossFreshInstancesUnderDocumentedKeys() {
        val context = RuntimeEnvironment.getApplication()
        reset(context)
        assertEquals("stardust_tile_prefs", SharedPreferencesTileIconStore.PREFS_NAME)
        assertEquals("tile_icon_style", SharedPreferencesTileIconStore.KEY_TILE_ICON)

        val first = TileIconPreferences(SharedPreferencesTileIconStore(context))
        assertEquals(TileIconStyle.PEN_STAR, first.style.value)
        assertTrue(first.select(TileIconStyle.MEMO_STAR))

        assertEquals(
            "memo_star",
            context.getSharedPreferences(SharedPreferencesTileIconStore.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(SharedPreferencesTileIconStore.KEY_TILE_ICON, null),
        )
        val second = TileIconPreferences(SharedPreferencesTileIconStore(context))
        assertEquals(TileIconStyle.MEMO_STAR, second.style.value)
    }

    @Test
    fun unknownStoredValue_fallsBackWithoutRewritingAndWrongTypeReadsAsMissing() {
        val context = RuntimeEnvironment.getApplication()
        reset(context)
        val androidPrefs = context.getSharedPreferences(
            SharedPreferencesTileIconStore.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        androidPrefs.edit().putString(SharedPreferencesTileIconStore.KEY_TILE_ICON, "unknown").commit()

        val fromUnknown = TileIconPreferences(SharedPreferencesTileIconStore(context))
        assertEquals(TileIconStyle.PEN_STAR, fromUnknown.style.value)
        assertEquals("unknown", androidPrefs.getString(SharedPreferencesTileIconStore.KEY_TILE_ICON, null))

        androidPrefs.edit().putInt(SharedPreferencesTileIconStore.KEY_TILE_ICON, 7).commit()
        val fromWrongType = TileIconPreferences(SharedPreferencesTileIconStore(context))
        assertEquals(TileIconStyle.PEN_STAR, fromWrongType.style.value)
        assertTrue(fromWrongType.select(TileIconStyle.LOGBOOK_STAR))
        assertEquals("logbook_star", androidPrefs.getString(SharedPreferencesTileIconStore.KEY_TILE_ICON, null))
    }
}
