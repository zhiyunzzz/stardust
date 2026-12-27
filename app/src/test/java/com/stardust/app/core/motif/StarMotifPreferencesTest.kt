package com.stardust.app.core.motif

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Pure JVM coverage for motif ID codec, validation, degradation and rollback. */
class StarMotifCodecTest {
    @Test
    fun encodeAndDecode_roundTripSortedAndEscapedIds() {
        val ids = linkedSetOf("star-b", "star,comma", "star%pct", "star-a")
        val encoded = StarMotifCodec.encode(ids)
        assertEquals("v1:star%25pct,star%2Ccomma,star-a,star-b", encoded)
        assertEquals(ids, StarMotifCodec.decode(encoded))
        assertEquals("v1:", StarMotifCodec.encode(emptySet()))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode(null))
        assertEquals(emptySet<String>(), StarMotifCodec.decode(""))
    }

    @Test
    fun decode_degradesCorruptOrOversizedPayloadsToEmptySet() {
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v2:a,b"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("a,b"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:a,,b"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:bad%2escape"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:trailing%"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1: leading"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:line\nbreak"))
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:" + "x".repeat(StarMotifCodec.MAX_ID_LENGTH + 1)))

        val tooMany = (0..StarMotifCodec.MAX_MOTIF_IDS).joinToString(",") { "s$it" }
        assertEquals(emptySet<String>(), StarMotifCodec.decode("v1:$tooMany"))
    }
}

class StarMotifPreferencesTest {
    private class FakeStore(
        initial: String? = null,
        var failWrites: Boolean = false,
    ) : StarMotifStore {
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
    fun setToggleAndNoOp_commitOnlyWhenStateChanges() {
        val store = FakeStore()
        val prefs = StarMotifPreferences(store)
        assertFalse(prefs.isMotif("s1"))

        assertTrue(prefs.setMotif("s1", true))
        assertTrue(prefs.isMotif("s1"))
        assertEquals(setOf("s1"), prefs.motifIds.value)
        assertEquals(1, store.writes)

        // Setting the same value is an idempotent no-op.
        assertTrue(prefs.setMotif("s1", true))
        assertEquals(1, store.writes)

        assertTrue(prefs.toggle("s1"))
        assertFalse(prefs.isMotif("s1"))
        assertEquals(emptySet<String>(), prefs.motifIds.value)
        assertEquals(2, store.writes)
    }

    @Test
    fun invalidIdsAndFailedWrites_leavePublishedStateAndDiskIntact() {
        val store = FakeStore()
        val prefs = StarMotifPreferences(store)
        assertFalse(prefs.setMotif("", true))
        assertFalse(prefs.setMotif("  padded  ", true))
        assertFalse(prefs.setMotif("bad\nid", true))
        assertEquals(0, store.writes)
        assertEquals(emptySet<String>(), prefs.motifIds.value)

        store.failWrites = true
        assertFalse(prefs.setMotif("s1", true))
        assertFalse(prefs.isMotif("s1"))
        assertEquals(null, store.raw)

        store.failWrites = false
        assertTrue(prefs.setMotif("s1", true))
        assertTrue(prefs.isMotif("s1"))
        assertEquals("v1:s1", store.raw)
    }

    @Test
    fun corruptInitialStore_degradesWithoutRewritingDisk() {
        val store = FakeStore(initial = "corrupt-payload")
        val prefs = StarMotifPreferences(store)
        assertEquals(emptySet<String>(), prefs.motifIds.value)
        assertEquals(0, store.writes)
        assertEquals("corrupt-payload", store.raw)
    }

    @Test
    fun pruneMissing_removesOnlyConfirmedStaleIds() {
        val store = FakeStore(initial = "v1:a,b,c")
        val prefs = StarMotifPreferences(store)
        assertEquals(setOf("a", "b", "c"), prefs.motifIds.value)

        assertTrue(prefs.pruneMissing(setOf("a", "b", "c", "d")))
        assertEquals(0, store.writes)

        assertTrue(prefs.pruneMissing(setOf("a", "c")))
        assertEquals(setOf("a", "c"), prefs.motifIds.value)
        assertEquals("v1:a,c", store.raw)
        assertEquals(1, store.writes)
    }

    @Test
    fun maxCapacity_rejectsAdditionsPastLimit() {
        val full = (0 until StarMotifCodec.MAX_MOTIF_IDS).mapTo(LinkedHashSet()) { "s$it" }
        val store = FakeStore(initial = StarMotifCodec.encode(full))
        val prefs = StarMotifPreferences(store)
        assertEquals(StarMotifCodec.MAX_MOTIF_IDS, prefs.motifIds.value.size)

        assertFalse(prefs.setMotif("overflow", true))
        assertEquals(0, store.writes)
        assertTrue(prefs.setMotif("s0", false))
        assertTrue(prefs.setMotif("overflow", true))
        assertTrue(prefs.isMotif("overflow"))
    }
}

/** Real Android SharedPreferences commit/read coverage for motif persistence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedPreferencesStarMotifStoreTest {
    @Test
    fun commitPersistsAcrossFreshInstances() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = StarMotifPreferences(SharedPreferencesStarMotifStore(context))
        assertTrue(prefs.setMotif("star-1", true))
        assertTrue(prefs.setMotif("star,2", true))

        val reloaded = StarMotifPreferences(SharedPreferencesStarMotifStore(context))
        assertEquals(setOf("star-1", "star,2"), reloaded.motifIds.value)

        assertTrue(reloaded.toggle("star-1"))
        val afterToggle = StarMotifPreferences(SharedPreferencesStarMotifStore(context))
        assertEquals(setOf("star,2"), afterToggle.motifIds.value)
    }
}
