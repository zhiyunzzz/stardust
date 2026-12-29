package com.stardust.app.core.roles

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Pure JVM coverage for role codec, independent sets, validation and degradation. */
class StarRoleCodecTest {
    @Test
    fun encodeAndDecode_roundTripSortedAndEscapedIds() {
        val ids = linkedSetOf("star-b", "star,comma", "star%pct", "star-a")
        val encoded = StarRoleCodec.encode(ids)
        assertEquals("v1:star%25pct,star%2Ccomma,star-a,star-b", encoded)
        assertEquals(ids, StarRoleCodec.decode(encoded))
        assertEquals("v1:", StarRoleCodec.encode(emptySet()))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode(null))
        assertEquals(emptySet<String>(), StarRoleCodec.decode(""))
    }

    @Test
    fun decode_degradesCorruptOrOversizedPayloadsToEmptySet() {
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v2:a,b"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("a,b"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:a,,b"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:bad%2escape"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:trailing%"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1: leading"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:line\nbreak"))
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:" + "x".repeat(StarRoleCodec.MAX_ID_LENGTH + 1)))

        val tooMany = (0..StarRoleCodec.MAX_ROLE_IDS).joinToString(",") { "s$it" }
        assertEquals(emptySet<String>(), StarRoleCodec.decode("v1:$tooMany"))
    }

    @Test
    fun capacityIsIndependentFromMotifMarkLimit() {
        assertTrue(StarRoleCodec.MAX_ROLE_IDS > 512)
        val ids = (0 until StarRoleCodec.MAX_ROLE_IDS).mapTo(LinkedHashSet()) { "s$it" }
        assertEquals(ids, StarRoleCodec.decode(StarRoleCodec.encode(ids)))
        assertFalse(StarRoleCodec.isValidId(""))
        assertFalse(StarRoleCodec.isValidId(" padded "))
        assertFalse(StarRoleCodec.isValidId("bad\tid"))
    }
}

class StarRolePreferencesTest {
    private class FakeStore(
        var motherRaw: String? = null,
        var whisperRaw: String? = null,
        var failWrites: Boolean = false,
    ) : StarRoleStore {
        var writes = 0
        var throwOnRead = false
        var throwOnWrite = false

        override fun readMotherRaw(): String? {
            if (throwOnRead) throw IllegalStateException("read failed")
            return motherRaw
        }

        override fun readWhisperRaw(): String? {
            if (throwOnRead) throw IllegalStateException("read failed")
            return whisperRaw
        }

        override fun writeRoles(motherRaw: String, whisperRaw: String): Boolean {
            writes += 1
            if (throwOnWrite) throw IllegalStateException("write failed")
            if (failWrites) return false
            this.motherRaw = motherRaw
            this.whisperRaw = whisperRaw
            return true
        }
    }

    @Test
    fun initialRead_decodesEachRoleIndependently() {
        val store = FakeStore(motherRaw = "corrupt", whisperRaw = "v1:w2,w1")
        val prefs = StarRolePreferences(store)
        assertEquals(emptySet<String>(), prefs.motherIds.value)
        assertEquals(setOf("w1", "w2"), prefs.whisperIds.value)
        assertEquals(0, store.writes)
        assertEquals("corrupt", store.motherRaw)
    }

    @Test
    fun setRoles_writesBothKeysTogether_andPublishesOnlyAfterSuccess() {
        val store = FakeStore()
        val prefs = StarRolePreferences(store)
        assertTrue(prefs.setRoles("s1", mother = true, whisper = true))
        assertEquals(setOf("s1"), prefs.motherIds.value)
        assertEquals(setOf("s1"), prefs.whisperIds.value)
        assertEquals("v1:s1", store.motherRaw)
        assertEquals("v1:s1", store.whisperRaw)
        assertEquals(1, store.writes)
        assertTrue(prefs.isMother("s1"))
        assertTrue(prefs.isWhisper("s1"))

        // Same targets are an idempotent no-op.
        assertTrue(prefs.setRoles("s1", mother = true, whisper = true))
        assertEquals(1, store.writes)

        store.failWrites = true
        assertFalse(prefs.setRoles("s1", mother = false, whisper = false))
        assertEquals(setOf("s1"), prefs.motherIds.value)
        assertEquals(setOf("s1"), prefs.whisperIds.value)
        assertEquals(2, store.writes)

        store.failWrites = false
        assertTrue(prefs.setRoles("s1", mother = false, whisper = false))
        assertEquals(emptySet<String>(), prefs.motherIds.value)
        assertEquals(emptySet<String>(), prefs.whisperIds.value)
        assertEquals("v1:", store.motherRaw)
        assertEquals("v1:", store.whisperRaw)
    }

    @Test
    fun setMotherAndWhisper_keepOtherRoleIntact() {
        val store = FakeStore()
        val prefs = StarRolePreferences(store)
        assertTrue(prefs.setMother("s1", true))
        assertTrue(prefs.setWhisper("s1", true))
        assertTrue(prefs.isMother("s1"))
        assertTrue(prefs.isWhisper("s1"))

        assertTrue(prefs.setMother("s1", false))
        assertFalse(prefs.isMother("s1"))
        assertTrue(prefs.isWhisper("s1"))
        assertTrue(prefs.setWhisper("s1", false))
        assertFalse(prefs.isWhisper("s1"))

        assertTrue(prefs.setWhisper("only-whisper", true))
        assertTrue(prefs.setMother("other-mother", true))
        assertEquals(setOf("other-mother"), prefs.motherIds.value)
        assertEquals(setOf("only-whisper"), prefs.whisperIds.value)
    }

    @Test
    fun invalidIdsAndFailedOrThrowingWrites_leavePublishedStateUntouched() {
        val store = FakeStore()
        val prefs = StarRolePreferences(store)
        assertFalse(prefs.setMother("", true))
        assertFalse(prefs.setRoles(" padded ", true, true))
        assertFalse(prefs.setWhisper("bad\nid", true))
        assertEquals(0, store.writes)

        store.throwOnWrite = true
        assertFalse(prefs.setWhisper("s1", true))
        assertEquals(emptySet<String>(), prefs.whisperIds.value)
        assertEquals(emptySet<String>(), prefs.motherIds.value)
        assertFalse(prefs.isWhisper("s1"))
    }

    @Test
    fun throwingInitialReads_degradeToEmptyWithoutCrashing() {
        val store = FakeStore(motherRaw = "v1:a", whisperRaw = "v1:b").apply { throwOnRead = true }
        val prefs = StarRolePreferences(store)
        assertEquals(emptySet<String>(), prefs.motherIds.value)
        assertEquals(emptySet<String>(), prefs.whisperIds.value)
        store.throwOnRead = false
        assertTrue(prefs.setRoles("s1", mother = true, whisper = false))
        assertEquals(setOf("s1"), prefs.motherIds.value)
    }

    @Test
    fun onStarsDeleted_andPruneMissing_clearOnlyMatchingIdsFromBothRoles() {
        val store = FakeStore(motherRaw = "v1:a,b,c", whisperRaw = "v1:b,c,d")
        val prefs = StarRolePreferences(store)
        assertTrue(prefs.onStarsDeleted(emptyList()))
        assertEquals(0, store.writes)

        assertTrue(prefs.onStarsDeleted(listOf("b", "c", "missing")))
        assertEquals(setOf("a"), prefs.motherIds.value)
        assertEquals(setOf("d"), prefs.whisperIds.value)
        assertEquals("v1:a", store.motherRaw)
        assertEquals("v1:d", store.whisperRaw)
        assertEquals(1, store.writes)

        assertTrue(prefs.onStarsDeleted(listOf("missing")))
        assertEquals(1, store.writes)

        assertTrue(prefs.pruneMissing(setOf("a")))
        assertEquals(setOf("a"), prefs.motherIds.value)
        assertEquals(emptySet<String>(), prefs.whisperIds.value)
        assertEquals(2, store.writes)
    }

    @Test
    fun capacityOverflow_rejectsOnlyTheNewAddition() {
        val full = (0 until StarRoleCodec.MAX_ROLE_IDS).mapTo(LinkedHashSet()) { "s$it" }
        val store = FakeStore(motherRaw = StarRoleCodec.encode(full))
        val prefs = StarRolePreferences(store)
        assertEquals(StarRoleCodec.MAX_ROLE_IDS, prefs.motherIds.value.size)

        assertFalse(prefs.setRoles("overflow", mother = true, whisper = true))
        assertEquals(0, store.writes)
        assertEquals(emptySet<String>(), prefs.whisperIds.value)

        // The full mother set does not consume or reject whisper capacity.
        assertTrue(prefs.setWhisper("overflow", true))
        assertEquals(setOf("overflow"), prefs.whisperIds.value)
        assertFalse(prefs.isMother("overflow"))
        assertEquals(1, store.writes)
        assertTrue(prefs.setWhisper("only-whisper", true))
        assertEquals(setOf("only-whisper", "overflow"), prefs.whisperIds.value)
    }
}

/** Real Android SharedPreferences two-key commit coverage for role persistence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedPreferencesStarRoleStoreTest {
    @Test
    fun commitPersistsBothRolesAcrossFreshInstances() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = StarRolePreferences(SharedPreferencesStarRoleStore(context))
        assertTrue(prefs.setRoles("star-1", mother = true, whisper = true))
        assertTrue(prefs.setWhisper("star,2", true))
        assertTrue(prefs.setMother("star%3", true))

        val reloaded = StarRolePreferences(SharedPreferencesStarRoleStore(context))
        assertEquals(setOf("star%3", "star-1"), reloaded.motherIds.value)
        assertEquals(setOf("star,2", "star-1"), reloaded.whisperIds.value)

        assertTrue(reloaded.onStarsDeleted(listOf("star-1")))
        val afterCleanup = StarRolePreferences(SharedPreferencesStarRoleStore(context))
        assertEquals(setOf("star%3"), afterCleanup.motherIds.value)
        assertEquals(setOf("star,2"), afterCleanup.whisperIds.value)
    }
}
