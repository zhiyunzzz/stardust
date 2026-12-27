package com.stardust.app.core.status

import android.app.Application
import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Pure JVM coverage for validation, order, persisted snapshots and rollback. */
class StarStatusConfigTest {
    @Test
    fun defaults_areCompleteCanonicalAndRoundTrip() {
        val config = StarStatusConfig.DEFAULT
        assertEquals(listOf(StarStatus.RAW, StarStatus.INCUBATING, StarStatus.LANDED), config.order)
        assertEquals("原星", config.name(StarStatus.RAW))
        assertEquals("孵化", config.name(StarStatus.INCUBATING))
        assertEquals("已落地", config.name(StarStatus.LANDED))
        assertEquals("#C9D1DB", config.colorHex(StarStatus.RAW))
        assertEquals(config, StarStatusConfig.fromStored(config.toStored()))
        assertEquals(config, StarStatusConfig.fromStored(emptyMap()))
    }

    @Test
    fun names_areTrimmedLimitedToEightCodePointsAndCaseInsensitivelyUnique() {
        assertEquals("种子", StarStatusConfig.DEFAULT.withName(StarStatus.RAW, "  种子  ")?.name(StarStatus.RAW))
        assertEquals("状态名称不能为空", StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "   "))
        assertEquals(
            "状态名称最多 8 个字",
            StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "一二三四五六七八九"),
        )
        assertNull(StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "一二三四五六七八"))
        assertNull(StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "✨星✨"))
        assertNull(StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "✨✨✨✨✨✨✨✨"))
        assertEquals(
            "状态名称最多 8 个字",
            StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "✨✨✨✨✨✨✨✨✨"),
        )
        assertEquals("状态名称不能含换行或控制字符", StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "星\n点"))
        assertEquals("状态名称不能含换行或控制字符", StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "星\u2028点"))
        assertEquals("状态名称不能重复", StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, " 孵化 "))
        assertNull("rejected rename must not produce a copy", StarStatusConfig.DEFAULT.withName(StarStatus.RAW, "已落地"))
    }

    @Test
    fun colors_acceptLowCaseAndMissingHashThenCanonicalize() {
        val config = StarStatusConfig.DEFAULT.withColor(StarStatus.RAW, " #a1b2c3 ")
        assertEquals("#A1B2C3", config?.colorHex(StarStatus.RAW))
        assertEquals("色值需为 #RRGGBB", StarStatusConfig.DEFAULT.colorError("#abc"))
        assertEquals("色值需为 #RRGGBB", StarStatusConfig.DEFAULT.colorError("#11223344"))
        assertEquals("色值需为 #RRGGBB", StarStatusConfig.DEFAULT.colorError("#gggggg"))
        assertNull(StarStatusConfig.DEFAULT.withColor(StarStatus.RAW, "12345"))
    }

    @Test
    fun order_movesWithinBoundsWithoutChangingLabelsOrColors() {
        val moved = StarStatusConfig.DEFAULT.moved(StarStatus.RAW, 1)
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.RAW, StarStatus.LANDED), moved.order)
        assertEquals(StarStatusConfig.DEFAULT.names, moved.names)
        assertEquals(StarStatusConfig.DEFAULT.colors, moved.colors)
        assertEquals(StarStatusConfig.DEFAULT, StarStatusConfig.DEFAULT.moved(StarStatus.RAW, -1))
        assertEquals(StarStatusConfig.DEFAULT, StarStatusConfig.DEFAULT.moved(StarStatus.LANDED, 4))
        assertEquals(StarStatusConfig.DEFAULT.order, StarStatusConfig.DEFAULT.moved(StarStatus.RAW, 0).order)
    }

    @Test
    fun storage_missingOrCorruptEntriesFallBackToTheWholeDefault() {
        val stored = StarStatusConfig.DEFAULT.toStored()
        val loaded = StarStatusConfig.fromStored(
            stored + mapOf(
                StarStatusConfig.ORDER_KEY to "INCUBATING,RAW,LANDED",
                StarStatusConfig.nameKey(StarStatus.RAW) to " 种子 ",
                StarStatusConfig.colorKey(StarStatus.RAW) to "#aabbcc",
            ),
        )
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.RAW, StarStatus.LANDED), loaded.order)
        assertEquals("种子", loaded.name(StarStatus.RAW))
        assertEquals("#AABBCC", loaded.colorHex(StarStatus.RAW))
        assertEquals("已落地", loaded.name(StarStatus.LANDED))
        assertEquals("孵化", loaded.name(StarStatus.INCUBATING))

        assertCorruptFallsBack(stored + (StarStatusConfig.ORDER_KEY to "RAW,RAW,LANDED"))
        assertCorruptFallsBack(stored + (StarStatusConfig.ORDER_KEY to "RAW,INCUBATING"))
        assertCorruptFallsBack(stored + (StarStatusConfig.ORDER_KEY to "RAW,INCUBATING,LANDED,UNKNOWN"))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.RAW) to " 孵化 "))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.RAW) to " "))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.RAW) to "星\n点"))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.RAW) to "一二三四五六七八九"))
        assertCorruptFallsBack(stored + (StarStatusConfig.colorKey(StarStatus.RAW) to "#abcd"))
    }

    private fun assertCorruptFallsBack(stored: Map<String, String?>) {
        assertEquals(StarStatusConfig.DEFAULT, StarStatusConfig.fromStored(stored))
    }

    @Test
    fun icons_excludeCrosshairAndFallbackToSolidDot() {
        assertFalse(StarStatusIcon.entries.any { it.name == "CROSSHAIR" })
        assertEquals(StarStatusIcon.DOT, StarStatusIcon.fromStored("CROSSHAIR"))
        assertEquals(StarStatusIcon.DOT, StarStatusIcon.fromStored("unknown"))
        assertEquals(StarStatusIcon.DOT, StarStatusIcon.fromStored(null))
        assertEquals(StarStatusIcon.RING, StarStatusIcon.fromStored("ring"))
        assertEquals(StarStatusIcon.CORE_RING, StarStatusIcon.fromStored("CORE_RING"))

        assertEquals(StarStatusIcon.DOT, StarStatusConfig.DEFAULT.icon(StarStatus.RAW))
        assertEquals(StarStatusIcon.RING, StarStatusConfig.DEFAULT.icon(StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.DOT, StarStatusConfig.DEFAULT.icon(StarStatus.LANDED))

        val legacyMap = mapOf<String, String?>(
            StarStatusConfig.ORDER_KEY to "RAW,INCUBATING,LANDED",
            StarStatusConfig.nameKey(StarStatus.RAW) to "原星",
            StarStatusConfig.colorKey(StarStatus.RAW) to "#C9D1DB",
            StarStatusConfig.iconKey(StarStatus.LANDED) to "CROSSHAIR",
        )
        val loaded = StarStatusConfig.fromStored(legacyMap)
        assertEquals(StarStatusIcon.DOT, loaded.icon(StarStatus.LANDED))
        assertEquals(StarStatusIcon.RING, loaded.icon(StarStatus.INCUBATING))
    }

    @Test
    fun customStatuses_addUpdateDeleteFallback_andRoundTrip() {
        val added = StarStatusConfig.DEFAULT.withAddedCustomStatus(
            id = "custom_1",
            rawName = " 待核验 ",
            rawColor = "#a1b2c3",
            icon = StarStatusIcon.CORE_RING,
            baseStatus = StarStatus.INCUBATING,
        )!!
        assertEquals(1, added.customStatuses.size)
        assertEquals("待核验", added.customStatuses.single().name)
        assertEquals("#A1B2C3", added.customStatuses.single().colorHex)
        assertNull(added.withAddedCustomStatus("custom_2", "待核验", "#AABBCC", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(added.withAddedCustomStatus("custom_2", "原星", "#AABBCC", StarStatusIcon.DOT, StarStatus.RAW))

        val bound = added.withStarCustomStatus("star-42", "custom_1")!!
        assertEquals("待核验", bound.displayNameForStar("star-42", StarStatus.INCUBATING))
        assertEquals("#A1B2C3", bound.displayColorHexForStar("star-42", StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.CORE_RING, bound.displayIconForStar("star-42", StarStatus.INCUBATING))

        val reloaded = StarStatusConfig.fromStored(bound.toStored())
        assertEquals(bound, reloaded)

        // Deleting a custom status drops its bindings so stars fall back to built-in status.
        val deleted = reloaded.withoutCustomStatus("custom_1")
        assertTrue(deleted.customStatuses.isEmpty())
        assertTrue(deleted.starCustomStatus.isEmpty())
        assertEquals("孵化", deleted.displayNameForStar("star-42", StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.RING, deleted.displayIconForStar("star-42", StarStatus.INCUBATING))
    }

    @Test
    fun corruptCustomPayload_degradesOnlyCustomData_keepingBuiltInConfig() {
        val stored = StarStatusConfig.DEFAULT.toStored() + mapOf(
            StarStatusConfig.nameKey(StarStatus.RAW) to "种子",
            StarStatusConfig.CUSTOM_STATUSES_KEY to "v2:broken",
            StarStatusConfig.CUSTOM_STAR_MAP_KEY to "v1:s1=custom_1",
        )
        val loaded = StarStatusConfig.fromStored(stored)
        assertEquals("种子", loaded.name(StarStatus.RAW))
        assertTrue(loaded.customStatuses.isEmpty())
        assertTrue(loaded.starCustomStatus.isEmpty())
    }
}

class StarStatusPreferencesTest {
    private class FakeStore(
        initial: Map<String, String?> = emptyMap(),
        var failWrites: Boolean = false,
    ) : StarStatusStore {
        var stored: Map<String, String?> = initial.toMap()
        var writes = 0
        override fun readAll(): Map<String, String?> = stored
        override fun writeAll(values: Map<String, String>): Boolean {
            writes += 1
            if (failWrites) return false
            stored = values.toMap()
            return true
        }
    }

    @Test
    fun update_commitsWholeValidatedSnapshotAndPublishesAfterCommit() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.update(StarStatus.RAW, " 种子 ", " #a1b2c3 "))
        val saved = StarStatusConfig.fromStored(store.stored)
        assertEquals("种子", saved.name(StarStatus.RAW))
        assertEquals("#A1B2C3", saved.colorHex(StarStatus.RAW))
        assertEquals("种子", preferences.config.value.name(StarStatus.RAW))
        assertEquals(saved, preferences.config.value)
        assertEquals(1, store.writes)
    }

    @Test
    fun invalidNameOrColor_isRejectedWithoutTouchingTheStoreOrPublishedState() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        val before = preferences.config.value
        assertFalse(preferences.update(StarStatus.RAW, "", "#A1B2C3"))
        assertFalse(preferences.update(StarStatus.RAW, "孵化", "#A1B2C3"))
        assertFalse(preferences.update(StarStatus.RAW, "种子", "not-a-color"))
        assertEquals(0, store.writes)
        assertEquals(before, preferences.config.value)
        assertTrue(store.stored.isEmpty())
    }

    @Test
    fun failedCommit_rollsBackToPreviousConfigAndCanRetry() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        val before = preferences.config.value
        store.failWrites = true
        assertFalse(preferences.update(StarStatus.RAW, "种子", "#A1B2C3"))
        assertEquals(before, preferences.config.value)
        assertEquals(before.name(StarStatus.RAW), preferences.config.value.name(StarStatus.RAW))
        assertEquals(before.colorHex(StarStatus.RAW), preferences.config.value.colorHex(StarStatus.RAW))
        assertEquals(0, preferences.config.value.order.indexOf(StarStatus.RAW))

        store.failWrites = false
        assertTrue(preferences.update(StarStatus.RAW, "种子", "#A1B2C3"))
        assertEquals("种子", preferences.config.value.name(StarStatus.RAW))
        assertEquals("#A1B2C3", preferences.config.value.colorHex(StarStatus.RAW))
        assertNotEquals(before, preferences.config.value)
    }

    @Test
    fun moveAndReset_persistOrderAndDefaultRestore() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.move(StarStatus.RAW, 1))
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.RAW, StarStatus.LANDED), preferences.config.value.order)
        val writesAfterMove = store.writes
        assertTrue("boundary move is a successful no-op", preferences.move(StarStatus.LANDED, 5))
        assertEquals(writesAfterMove, store.writes)
        assertTrue(preferences.update(StarStatus.LANDED, "完成", "#BBAA99"))
        assertTrue(preferences.reset())
        assertEquals(StarStatusConfig.DEFAULT, preferences.config.value)
        assertEquals(StarStatusConfig.fromStored(store.stored), StarStatusConfig.DEFAULT)
    }

    @Test
    fun corruptInitialStore_loadsDefaultsWithoutRewritingDisk() {
        val corrupt = mapOf<String, String?>(
            StarStatusConfig.ORDER_KEY to "RAW,RAW,LANDED",
            StarStatusConfig.nameKey(StarStatus.RAW) to "孵化",
        )
        val store = FakeStore(corrupt)
        val preferences = StarStatusPreferences(store)
        assertEquals(StarStatusConfig.DEFAULT, preferences.config.value)
        assertEquals(0, store.writes)
        assertEquals(corrupt, store.stored)
    }
}

/** Real Android SharedPreferences commit/read coverage for the persistence store. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedPreferencesStarStatusStoreTest {
    @Test
    fun writeAllCommitIsVisibleToFreshPreferencesAndResetRemovesOldSnapshot() {
        val context = RuntimeEnvironment.getApplication()
        val preferences = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertTrue(preferences.update(StarStatus.RAW, "种子", "#A1B2C3"))
        assertTrue(preferences.move(StarStatus.RAW, 2))

        val reloaded = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals("种子", reloaded.config.value.name(StarStatus.RAW))
        assertEquals("#A1B2C3", reloaded.config.value.colorHex(StarStatus.RAW))
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.LANDED, StarStatus.RAW), reloaded.config.value.order)

        assertTrue(reloaded.reset())
        val resetReloaded = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals(StarStatusConfig.DEFAULT, resetReloaded.config.value)
    }

    @Test
    fun customStatusesIconsAndDeleteFallbackPersistAcrossInstances() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertTrue(prefs.reset())
        assertTrue(prefs.update(StarStatus.LANDED, "完成", "#8FB7B3", StarStatusIcon.CORE_RING))
        assertTrue(prefs.addCustomStatus("复盘中", "#DFC088", StarStatusIcon.RING, StarStatus.INCUBATING))
        val customId = prefs.config.value.customStatuses.single().id
        assertTrue(prefs.assignCustomStatus("star-a", customId))

        val reloaded = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals(StarStatusIcon.CORE_RING, reloaded.config.value.icon(StarStatus.LANDED))
        assertEquals("复盘中", reloaded.config.value.displayNameForStar("star-a", StarStatus.INCUBATING))

        assertTrue(reloaded.deleteCustomStatus(customId))
        val afterDelete = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertTrue(afterDelete.config.value.customStatuses.isEmpty())
        assertEquals("孵化", afterDelete.config.value.displayNameForStar("star-a", StarStatus.INCUBATING))
    }
}
