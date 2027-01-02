package com.stardust.app.core.status

import android.app.Application
import android.content.Context
import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Pure JVM coverage for validation, shape-only icons, order and persisted
 * snapshots. Tints belong to star categories and are verified in the UI tests.
 */
class StarStatusConfigTest {
    @Test
    fun defaults_areCompleteCanonicalAndRoundTrip() {
        val config = StarStatusConfig.DEFAULT
        assertEquals(listOf(StarStatus.RAW, StarStatus.INCUBATING, StarStatus.LANDED), config.order)
        assertEquals("原星", config.name(StarStatus.RAW))
        assertEquals("孵化", config.name(StarStatus.INCUBATING))
        assertEquals("已落地", config.name(StarStatus.LANDED))
        assertEquals(StarStatusIcon.DOT, config.icon(StarStatus.RAW))
        assertEquals(StarStatusIcon.SPARK_4, config.icon(StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.HEXAGRAM, config.icon(StarStatus.LANDED))
        assertTrue(config.customStatuses.isEmpty())
        assertTrue(config.starCustomStatus.isEmpty())
        assertFalse(config.toStored().keys.any { it.startsWith("color_") })
        assertEquals(config, StarStatusConfig.fromStored(config.toStored()))
        assertEquals(config, StarStatusConfig.fromStored(emptyMap()))
    }

    @Test
    fun names_areTrimmedLimitedToEightCodePointsAndCaseInsensitivelyUnique() {
        val astral = "\uD840\uDC00"
        assertEquals("种子", StarStatusConfig.DEFAULT.withName(StarStatus.RAW, "  种子  ")?.name(StarStatus.RAW))
        assertEquals("状态名称不能为空", StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "   "))
        assertEquals(
            "状态名称最多 8 个字",
            StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, astral.repeat(9)),
        )
        assertNull(StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, astral.repeat(8)))
        assertEquals(
            "状态名称不能含换行或控制字符",
            StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "星\n点"),
        )
        assertEquals(
            "状态名称不能含换行或控制字符",
            StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, "星\u2028点"),
        )
        assertEquals("状态名称不能重复", StarStatusConfig.DEFAULT.nameError(StarStatus.RAW, " 孵化 "))
        assertNull("rejected rename must not produce a copy", StarStatusConfig.DEFAULT.withName(StarStatus.RAW, "已落地"))
    }

    @Test
    fun icons_areShapeOnlyDefaults_andEveryRegisteredShapeIsSelectable() {
        assertEquals(
            listOf(
                StarStatusIcon.DOT,
                StarStatusIcon.SPARK_4,
                StarStatusIcon.HEXAGRAM,
                StarStatusIcon.PENTAGRAM,
                StarStatusIcon.OCTAGRAM,
                StarStatusIcon.CRESCENT,
                StarStatusIcon.HALF_DISK,
                StarStatusIcon.HEXAGON,
                StarStatusIcon.TRIANGLE,
                StarStatusIcon.BINARY,
                StarStatusIcon.CLUSTER,
                StarStatusIcon.COMET_CORE,
            ),
            StarStatusIcon.entries,
        )
        assertEquals(
            listOf(
                "dot", "spark_4", "hexagram",
                "pentagram", "octagram", "crescent", "half_disk", "hexagon", "triangle",
                "binary", "cluster", "comet_core",
            ),
            StarStatusIcon.entries.map { it.storageKey },
        )
        assertEquals(
            listOf(
                "圆点", "四芒星", "六芒星",
                "五芒星", "八芒星", "弦月", "半月", "六角", "三棱",
                "双星", "星簇", "彗核",
            ),
            StarStatusIcon.entries.map { it.label },
        )
        assertEquals(
            listOf(StarStatusIcon.DOT, StarStatusIcon.SPARK_4, StarStatusIcon.HEXAGRAM),
            StarStatusIcon.entries.filter { it.isDefault },
        )
        assertTrue(StarStatusIcon.entries.drop(3).none { it.isDefault })
        // All optional picker entries must occupy rows 1..3 as 3×3, after the 3 built-ins.
        val optional = StarStatusIcon.entries.drop(3)
        assertEquals(9, optional.size)
        assertEquals("binary", optional[6].storageKey)
        assertEquals("cluster", optional[7].storageKey)
        assertEquals(
            mapOf(
                StarStatus.RAW to StarStatusIcon.DOT,
                StarStatus.INCUBATING to StarStatusIcon.SPARK_4,
                StarStatus.LANDED to StarStatusIcon.HEXAGRAM,
            ),
            StarStatusConfig.DEFAULT_ICONS,
        )
        assertEquals(StarStatusConfig.DEFAULT_ICONS, StarStatusConfig.DEFAULT.icons)
    }

    @Test
    fun legacyIconTokens_migrateAndUnknownTokensFallBackToDot() {
        val migrated = mapOf(
            "dot" to StarStatusIcon.DOT,
            "DOT" to StarStatusIcon.DOT,
            "stardust_cluster" to StarStatusIcon.DOT,
            "STARDUST_CLUSTER" to StarStatusIcon.DOT,
            "core_ring" to StarStatusIcon.DOT,
            "spark_4" to StarStatusIcon.SPARK_4,
            "SPARK_4" to StarStatusIcon.SPARK_4,
            "spark4" to StarStatusIcon.SPARK_4,
            "diamond" to StarStatusIcon.SPARK_4,
            "DIAMOND" to StarStatusIcon.SPARK_4,
            "hexagram" to StarStatusIcon.HEXAGRAM,
            "HEXAGRAM" to StarStatusIcon.HEXAGRAM,
            "saturn_bar" to StarStatusIcon.HEXAGRAM,
            "SATURN_BAR" to StarStatusIcon.HEXAGRAM,
            "open_orbit" to StarStatusIcon.SPARK_4,
            "OPEN_ORBIT" to StarStatusIcon.SPARK_4,
            "orbit_planet" to StarStatusIcon.SPARK_4,
            "orbitplanet" to StarStatusIcon.SPARK_4,
            "ring" to StarStatusIcon.SPARK_4,
            "leveled_saturn" to StarStatusIcon.HEXAGRAM,
            "LEVELED_SATURN" to StarStatusIcon.HEXAGRAM,
            "pentagram" to StarStatusIcon.PENTAGRAM,
            "PENTAGRAM" to StarStatusIcon.PENTAGRAM,
            "octagram" to StarStatusIcon.OCTAGRAM,
            "crescent" to StarStatusIcon.CRESCENT,
            "half_disk" to StarStatusIcon.HALF_DISK,
            "hexagon" to StarStatusIcon.HEXAGON,
            "triangle" to StarStatusIcon.TRIANGLE,
            "binary" to StarStatusIcon.BINARY,
            "cluster" to StarStatusIcon.CLUSTER,
            "comet_core" to StarStatusIcon.COMET_CORE,
            "CROSSHAIR" to StarStatusIcon.DOT,
            "unknown_future_icon" to StarStatusIcon.DOT,
        )
        for ((raw, expected) in migrated) {
            assertEquals("raw=$raw", expected, StarStatusIcon.fromStored(raw))
        }
        assertEquals(StarStatusIcon.DOT, StarStatusIcon.fromStored(null))
        assertEquals(StarStatusIcon.DOT, StarStatusIcon.fromStored("  "))
    }

    @Test
    fun missingIconKeysUseNewDefaultsAndLegacyConfiguredIconsStillLoad() {
        val stored = StarStatusConfig.DEFAULT.toStored()
        val missing = StarStatusConfig.fromStored(
            stored.filterKeys { !it.startsWith("icon_") } + mapOf("color_LANDED" to "#aabbcc"),
        )
        assertEquals(StarStatusConfig.DEFAULT, missing)

        val legacy = StarStatusConfig.fromStored(
            stored + mapOf(
                StarStatusConfig.iconKey(StarStatus.RAW) to "CROSSHAIR",
                StarStatusConfig.iconKey(StarStatus.INCUBATING) to "diamond",
                StarStatusConfig.iconKey(StarStatus.LANDED) to "leveled_saturn",
                "color_RAW" to "#gggggg",
                "color_LANDED" to "#not-a-color",
            ),
        )
        assertEquals(StarStatusIcon.DOT, legacy.icon(StarStatus.RAW))
        assertEquals(StarStatusIcon.SPARK_4, legacy.icon(StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.HEXAGRAM, legacy.icon(StarStatus.LANDED))
        assertEquals(StarStatusConfig.DEFAULT.names, legacy.names)
        assertEquals(StarStatusConfig.DEFAULT.order, legacy.order)
    }

    @Test
    fun order_movesWithinBoundsWithoutChangingLabelsOrIcons() {
        val moved = StarStatusConfig.DEFAULT.moved(StarStatus.RAW, 1)
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.RAW, StarStatus.LANDED), moved.order)
        assertEquals(StarStatusConfig.DEFAULT.names, moved.names)
        assertEquals(StarStatusConfig.DEFAULT.icons, moved.icons)
        assertEquals(StarStatusConfig.DEFAULT, StarStatusConfig.DEFAULT.moved(StarStatus.RAW, -1))
        assertEquals(StarStatusConfig.DEFAULT, StarStatusConfig.DEFAULT.moved(StarStatus.LANDED, 4))
        assertEquals(StarStatusConfig.DEFAULT.order, StarStatusConfig.DEFAULT.moved(StarStatus.RAW, 0).order)
    }

    @Test
    fun iconSwitches_applyToEveryBuiltInStatus_andRejectNothingSilently() {
        val raw = StarStatusConfig.DEFAULT.withIcon(StarStatus.RAW, StarStatusIcon.SPARK_4)
        val incubating = raw.withIcon(StarStatus.INCUBATING, StarStatusIcon.HEXAGRAM)
        val landed = incubating.withIcon(StarStatus.LANDED, StarStatusIcon.DOT)
        assertEquals(StarStatusIcon.SPARK_4, landed.icon(StarStatus.RAW))
        assertEquals(StarStatusIcon.HEXAGRAM, landed.icon(StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.DOT, landed.icon(StarStatus.LANDED))
        assertEquals(StarStatusConfig.DEFAULT.names, landed.names)
        assertEquals("dot", landed.toStored()[StarStatusConfig.iconKey(StarStatus.LANDED)])
        assertEquals("spark_4", landed.toStored()[StarStatusConfig.iconKey(StarStatus.RAW)])
        assertEquals(landed, StarStatusConfig.fromStored(landed.toStored()))
    }

    @Test
    fun storage_missingOrCorruptCoreFieldsFallBackToTheWholeDefault() {
        val stored = StarStatusConfig.DEFAULT.toStored()
        val loaded = StarStatusConfig.fromStored(
            stored + mapOf(
                StarStatusConfig.ORDER_KEY to "INCUBATING,RAW,LANDED",
                StarStatusConfig.nameKey(StarStatus.RAW) to " 种子 ",
                "color_RAW" to "not-a-color",
                "color_INCUBATING" to "",
            ),
        )
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.RAW, StarStatus.LANDED), loaded.order)
        assertEquals("种子", loaded.name(StarStatus.RAW))
        assertEquals(StarStatusConfig.DEFAULT.icons, loaded.icons)

        assertCorruptFallsBack(stored - StarStatusConfig.ORDER_KEY)
        assertCorruptFallsBack(stored + (StarStatusConfig.ORDER_KEY to "RAW,LANDED"))
        assertCorruptFallsBack(stored + (StarStatusConfig.ORDER_KEY to "RAW,RAW,LANDED"))
        assertCorruptFallsBack(stored + (StarStatusConfig.ORDER_KEY to "RAW,INCUBATING,UNKNOWN"))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.RAW) to "   "))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.RAW) to "一二三四五六七八九"))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.INCUBATING) to "原星"))
        assertCorruptFallsBack(stored + (StarStatusConfig.nameKey(StarStatus.LANDED) to "星\n点"))

        // Legacy colour keys are ignored even when malformed: they never invalidate the snapshot.
        val invalidLegacyColors = StarStatusConfig.fromStored(
            stored + mapOf(
                "color_RAW" to "#abc",
                "color_INCUBATING" to "#11223344",
                "color_LANDED" to "garbage",
            ),
        )
        assertEquals(StarStatusConfig.DEFAULT, invalidLegacyColors)
    }

    private fun assertCorruptFallsBack(stored: Map<String, String?>) {
        assertEquals(StarStatusConfig.DEFAULT, StarStatusConfig.fromStored(stored))
    }

    @Test
    fun customStatuses_addUpdateDeleteFallback_andRoundTripWithoutColors() {
        val added = StarStatusConfig.DEFAULT.withAddedCustomStatus(
            id = "custom_1",
            rawName = " 待核验 ",
            icon = StarStatusIcon.CLUSTER,
            baseStatus = StarStatus.INCUBATING,
        )!!
        val entry = added.customStatusById("custom_1")
        assertEquals(
            CustomStarStatus(
                id = "custom_1",
                name = "待核验",
                icon = StarStatusIcon.CLUSTER,
                baseStatus = StarStatus.INCUBATING,
            ),
            entry,
        )
        val addedAndBound = added.withStarCustomStatus("star-1", "custom_1")!!
        assertEquals("待核验", addedAndBound.displayNameForStar("star-1", StarStatus.RAW))
        assertEquals(StarStatusIcon.CLUSTER, addedAndBound.displayIconForStar("star-1", StarStatus.RAW))
        assertEquals("原星", added.displayNameForStar("star-1", StarStatus.RAW))
        assertEquals(StarStatusIcon.DOT, added.icon(StarStatus.RAW))
        assertEquals(added, StarStatusConfig.fromStored(added.toStored()))
        assertEquals("v2:custom_1|待核验|cluster|INCUBATING", added.toStored()[StarStatusConfig.CUSTOM_STATUSES_KEY])
        assertTrue(added.toStored().keys.none { it.startsWith("color_") })

        assertNull(StarStatusConfig.DEFAULT.withAddedCustomStatus("custom_2", "孵化", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(StarStatusConfig.DEFAULT.withAddedCustomStatus("custom_2", "", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(StarStatusConfig.DEFAULT.withAddedCustomStatus("bad id", "复盘", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(added.withAddedCustomStatus("custom_1", "另一个", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(StarStatusConfig.DEFAULT.withAddedCustomStatus("custom_2", " 原星 ", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(added.customNameError("custom_1", " 待核验 "))
        assertEquals("状态名称不能重复", added.customNameError(null, "待核验"))

        val updated = added.withUpdatedCustomStatus(
            id = "custom_1",
            rawName = " 深度复盘 ",
            icon = StarStatusIcon.HEXAGRAM,
            baseStatus = StarStatus.LANDED,
        )!!
        assertEquals("深度复盘", updated.customStatusById("custom_1")?.name)
        assertEquals(StarStatusIcon.HEXAGRAM, updated.customStatusById("custom_1")?.icon)
        assertEquals(StarStatus.LANDED, updated.customStatusById("custom_1")?.baseStatus)
        assertNull(updated.withUpdatedCustomStatus("missing", "任意", StarStatusIcon.DOT, StarStatus.RAW))
        assertNull(updated.withUpdatedCustomStatus("custom_1", "原星", StarStatusIcon.DOT, StarStatus.RAW))

        val bound = updated.withStarCustomStatus("star-42", "custom_1")!!
        assertEquals("深度复盘", bound.displayNameForStar("star-42", StarStatus.RAW))
        assertEquals(StarStatusIcon.HEXAGRAM, bound.displayIconForStar("star-42", StarStatus.RAW))
        assertEquals("原星", bound.displayNameForStar("unbound", StarStatus.RAW))
        assertEquals(StarStatusIcon.DOT, bound.displayIconForStar("unbound", StarStatus.RAW))
        assertNull(bound.withStarCustomStatus("star-42", "custom_missing"))
        assertEquals(bound, StarStatusConfig.fromStored(bound.toStored()))

        val unbound = bound.withStarCustomStatus("star-42", null)!!
        assertNull(unbound.customStatusForStar("star-42"))
        val deleted = bound.withoutCustomStatus("custom_1")
        assertTrue(deleted.customStatuses.isEmpty())
        assertTrue(deleted.starCustomStatus.isEmpty())
        assertEquals("原星", deleted.displayNameForStar("star-42", StarStatus.RAW))
        assertEquals(StarStatusIcon.DOT, deleted.displayIconForStar("star-42", StarStatus.RAW))
        assertEquals("孵化", deleted.displayNameForStar("star-42", StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.SPARK_4, deleted.displayIconForStar("star-42", StarStatus.INCUBATING))
        assertEquals(deleted, deleted.withoutCustomStatus("unknown_id"))
    }

    @Test
    fun customStatusCapacity_isBoundedAtTwelve() {
        var config = StarStatusConfig.DEFAULT
        for (index in 1..StarStatusConfig.MAX_CUSTOM_STATUSES) {
            config = config.withAddedCustomStatus("custom_$index", "状态$index", StarStatusIcon.DOT, StarStatus.RAW)!!
        }
        assertEquals(StarStatusConfig.MAX_CUSTOM_STATUSES, config.customStatuses.size)
        assertNull(
            config.withAddedCustomStatus(
                "custom_overflow",
                "第十三",
                StarStatusIcon.DOT,
                StarStatus.RAW,
            ),
        )
    }

    @Test
    fun legacyCustomPayloadsIgnoreColorSlotAndMigrateToColorlessV2() {
        val legacy = StarStatusConfig.DEFAULT.toStored() + mapOf(
            StarStatusConfig.CUSTOM_STATUSES_KEY to
                "v1:custom_1|旧状态|#gggggg|open_orbit|INCUBATING\ncustom_2|旧状态二|#AABBCC|hexagram|RAW",
            StarStatusConfig.CUSTOM_STAR_MAP_KEY to "v1:star-1=custom_1\nstar-2=custom_missing",
        )
        val loaded = StarStatusConfig.fromStored(legacy)
        assertEquals(2, loaded.customStatuses.size)
        assertEquals(
            CustomStarStatus("custom_1", "旧状态", StarStatusIcon.SPARK_4, StarStatus.INCUBATING),
            loaded.customStatusById("custom_1"),
        )
        assertEquals(
            CustomStarStatus("custom_2", "旧状态二", StarStatusIcon.HEXAGRAM, StarStatus.RAW),
            loaded.customStatusById("custom_2"),
        )
        assertEquals(mapOf("star-1" to "custom_1"), loaded.starCustomStatus)
        assertEquals("旧状态", loaded.displayNameForStar("star-1", StarStatus.LANDED))
        assertEquals(StarStatusIcon.SPARK_4, loaded.displayIconForStar("star-1", StarStatus.LANDED))
        assertEquals(
            "v2:custom_1|旧状态|spark_4|INCUBATING\ncustom_2|旧状态二|hexagram|RAW",
            loaded.toStored()[StarStatusConfig.CUSTOM_STATUSES_KEY],
        )
        assertTrue(loaded.toStored().keys.none { it.startsWith("color_") })
        assertEquals(loaded, StarStatusConfig.fromStored(loaded.toStored()))
    }

    @Test
    fun corruptCustomPayload_degradesOnlyCustomData_keepingBuiltInConfig() {
        val base = StarStatusConfig.DEFAULT.toStored()
        val corruptedPayloads = listOf(
            "garbage",
            "v1:broken",
            "v2:broken",
            "v2:custom_1|名称|dot",
            "v2:custom_1|名称|dot|RAW|extra",
            "v2:custom_1||dot|RAW",
            "v2:custom_1|原星|dot|RAW",
            "v2:bad id|合法|dot|RAW",
            "v2:custom_1|合法|dot|RAW\ncustom_1|重复|dot|RAW",
            "v2:custom_1|合法|dot|NOT_A_STATUS",
        )
        for (payload in corruptedPayloads) {
            val loaded = StarStatusConfig.fromStored(base + (StarStatusConfig.CUSTOM_STATUSES_KEY to payload))
            assertEquals("payload=$payload", StarStatusConfig.DEFAULT, loaded)
        }
        val dangling = StarStatusConfig.fromStored(
            base + mapOf(
                StarStatusConfig.CUSTOM_STATUSES_KEY to "v2:custom_1|复盘|open_orbit|RAW",
                StarStatusConfig.CUSTOM_STAR_MAP_KEY to "v1:star-1=custom_missing\nbad line without separator",
            ),
        )
        assertEquals(1, dangling.customStatuses.size)
        assertTrue(dangling.starCustomStatus.isEmpty())

        val keptWithValidBinding = StarStatusConfig.fromStored(
            base + mapOf(
                StarStatusConfig.CUSTOM_STATUSES_KEY to "v2:custom_1|复盘|open_orbit|RAW",
                StarStatusConfig.CUSTOM_STAR_MAP_KEY to "v1:star-1=custom_1\nstar-2=missing",
            ),
        )
        assertEquals(mapOf("star-1" to "custom_1"), keptWithValidBinding.starCustomStatus)
    }
}

class StarStatusPreferencesTest {
    private class FakeStore(
        var stored: Map<String, String?> = emptyMap(),
        var failWrites: Boolean = false,
    ) : StarStatusStore {
        var writes: Int = 0
        override fun readAll(): Map<String, String?> = stored
        override fun writeAll(values: Map<String, String>): Boolean {
            writes += 1
            if (failWrites) return false
            stored = values
            return true
        }
    }

    @Test
    fun update_commitsWholeValidatedSnapshotAndPublishesAfterCommit() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.update(StarStatus.RAW, " 种子 ", StarStatusIcon.HEXAGRAM))
        assertEquals(1, store.writes)
        assertEquals("种子", preferences.config.value.name(StarStatus.RAW))
        assertEquals(StarStatusIcon.HEXAGRAM, preferences.config.value.icon(StarStatus.RAW))
        assertEquals("hexagram", store.stored[StarStatusConfig.iconKey(StarStatus.RAW)])
        assertEquals("种子", store.stored[StarStatusConfig.nameKey(StarStatus.RAW)])
        assertTrue(store.stored.keys.none { it.startsWith("color_") })
    }

    @Test
    fun iconOnlyUpdate_keepsTheShapeWhenNameIsUnchanged_andPersistsIt() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.update(StarStatus.INCUBATING, "孵化"))
        assertEquals(0, store.writes)
        assertEquals(StarStatusIcon.SPARK_4, preferences.config.value.icon(StarStatus.INCUBATING))
        assertTrue(preferences.update(StarStatus.INCUBATING, "孵化", StarStatusIcon.PENTAGRAM))
        assertEquals(1, store.writes)
        assertEquals(StarStatusIcon.PENTAGRAM, preferences.config.value.icon(StarStatus.INCUBATING))
        assertEquals("pentagram", store.stored[StarStatusConfig.iconKey(StarStatus.INCUBATING)])
        assertEquals("孵化", store.stored[StarStatusConfig.nameKey(StarStatus.INCUBATING)])
    }

    @Test
    fun invalidName_isRejectedWithoutTouchingTheStoreOrPublishedState() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        val before = preferences.config.value
        assertFalse(preferences.update(StarStatus.RAW, "   ", StarStatusIcon.HEXAGRAM))
        assertFalse(preferences.update(StarStatus.RAW, "孵化", StarStatusIcon.HEXAGRAM))
        assertEquals(0, store.writes)
        assertEquals(before, preferences.config.value)
        assertEquals(StarStatusIcon.DOT, preferences.config.value.icon(StarStatus.RAW))
    }

    @Test
    fun customStatusLifecycle_persistsIconsAndBindings_andDeleteFallsBackToDefaultShape() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.addCustomStatus("复盘中", StarStatusIcon.CLUSTER, StarStatus.INCUBATING, id = "custom_7"))
        assertEquals("custom_7", preferences.config.value.customStatuses.single().id)
        assertEquals(StarStatusIcon.CLUSTER, preferences.config.value.customStatusById("custom_7")?.icon)
        assertTrue(store.stored[StarStatusConfig.CUSTOM_STATUSES_KEY] == "v2:custom_7|复盘中|cluster|INCUBATING")
        assertFalse(preferences.addCustomStatus("复盘中", StarStatusIcon.DOT, StarStatus.RAW, id = "custom_8"))

        assertTrue(preferences.updateCustomStatus("custom_7", " 深度复盘 ", StarStatusIcon.HEXAGRAM, StarStatus.LANDED))
        assertTrue(preferences.assignCustomStatus("star-9", "custom_7"))
        assertEquals("深度复盘", preferences.config.value.displayNameForStar("star-9", StarStatus.RAW))
        assertEquals(StarStatusIcon.HEXAGRAM, preferences.config.value.displayIconForStar("star-9", StarStatus.RAW))
        assertFalse(preferences.assignCustomStatus("star-9", "missing_custom"))
        assertEquals("custom_7", preferences.config.value.starCustomStatus["star-9"])

        assertTrue(preferences.deleteCustomStatus("custom_7"))
        assertTrue(preferences.config.value.customStatuses.isEmpty())
        assertFalse(preferences.config.value.starCustomStatus.containsKey("star-9"))
        assertEquals(StarStatusIcon.HEXAGRAM, preferences.config.value.displayIconForStar("star-9", StarStatus.LANDED))
        assertEquals(StarStatusIcon.SPARK_4, preferences.config.value.displayIconForStar("star-9", StarStatus.INCUBATING))
        assertTrue(preferences.deleteCustomStatus("missing_custom"))
    }

    @Test
    fun failedCommit_rollsBackBothNameAndIconAndCanRetry() {
        val store = FakeStore(failWrites = true)
        val preferences = StarStatusPreferences(store)
        val before = preferences.config.value
        assertFalse(preferences.update(StarStatus.RAW, "种子", StarStatusIcon.SPARK_4))
        assertEquals(1, store.writes)
        assertEquals(before, preferences.config.value)
        assertEquals(StarStatusIcon.DOT, preferences.config.value.icon(StarStatus.RAW))

        store.failWrites = false
        assertTrue(preferences.update(StarStatus.RAW, "种子", StarStatusIcon.SPARK_4))
        assertEquals(2, store.writes)
        assertEquals("种子", preferences.config.value.name(StarStatus.RAW))
        assertEquals(StarStatusIcon.SPARK_4, preferences.config.value.icon(StarStatus.RAW))
    }

    @Test
    fun moveAndReset_persistOrderAndDefaultRestore() {
        val store = FakeStore()
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.move(StarStatus.RAW, 1))
        assertEquals(listOf(StarStatus.INCUBATING, StarStatus.RAW, StarStatus.LANDED), preferences.config.value.order)
        val writesAfterMove = store.writes
        assertTrue(preferences.move(StarStatus.RAW, 0))
        assertEquals(writesAfterMove, store.writes)

        assertTrue(preferences.update(StarStatus.LANDED, "完成", StarStatusIcon.OCTAGRAM))
        assertTrue(preferences.addCustomStatus("待核验", StarStatusIcon.HEXAGRAM, StarStatus.INCUBATING, id = "custom_1"))
        assertTrue(preferences.assignCustomStatus("star-1", "custom_1"))
        assertTrue(preferences.reset())
        assertEquals(StarStatusConfig.DEFAULT, preferences.config.value)
        assertEquals(StarStatusConfig.DEFAULT, StarStatusPreferences(store).config.value)
    }

    @Test
    fun corruptInitialStore_loadsDefaultsWithoutRewritingDisk() {
        val corrupted = mapOf(
            StarStatusConfig.ORDER_KEY to "RAW,RAW,LANDED",
            StarStatusConfig.nameKey(StarStatus.RAW) to "",
            "color_RAW" to "#abc",
        )
        val store = FakeStore(stored = corrupted)
        val preferences = StarStatusPreferences(store)
        assertEquals(StarStatusConfig.DEFAULT, preferences.config.value)
        assertEquals(0, store.writes)
        assertEquals(corrupted, store.stored)
        assertNull(preferences.config.value.customStatusById("custom_1"))
    }
}

/** Real SharedPreferences round-trip; Robolectric stays on API 35 / JDK 17. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedPreferencesStarStatusStoreTest {
    private lateinit var context: Application
    private lateinit var raw: android.content.SharedPreferences

    @Before
    fun clearPreferences() {
        context = RuntimeEnvironment.getApplication()
        raw = context.getSharedPreferences(SharedPreferencesStarStatusStore.PREFS_NAME, Context.MODE_PRIVATE)
        raw.edit().clear().commit()
    }

    @Test
    fun favoritesRoundTripAcrossInstances_andLifecyclePersistsShapeAndBase() {
        raw.edit()
            .putString("color_RAW", "#abc")
            .putString("color_LANDED", "#AABBCC")
            .putString("unrelated_legacy", "keep-me")
            .commit()
        val store = SharedPreferencesStarStatusStore(context)
        val preferences = StarStatusPreferences(store)
        assertTrue(preferences.update(StarStatus.RAW, " 种子 ", StarStatusIcon.HEXAGRAM))
        assertTrue(preferences.update(StarStatus.LANDED, "完成"))
        assertTrue(preferences.addCustomStatus("复盘中", StarStatusIcon.BINARY, StarStatus.LANDED, id = "custom_1"))
        assertTrue(preferences.assignCustomStatus("star-7", "custom_1"))

        val fresh = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals("种子", fresh.config.value.name(StarStatus.RAW))
        assertEquals(StarStatusIcon.HEXAGRAM, fresh.config.value.icon(StarStatus.RAW))
        assertEquals(StarStatusIcon.BINARY, fresh.config.value.customStatusById("custom_1")?.icon)
        assertEquals(StarStatus.LANDED, fresh.config.value.customStatusById("custom_1")?.baseStatus)
        assertEquals("复盘中", fresh.config.value.displayNameForStar("star-7", StarStatus.RAW))
        assertEquals(StarStatusIcon.BINARY, fresh.config.value.displayIconForStar("star-7", StarStatus.RAW))
        assertFalse(fresh.config.value.toStored().keys.any { it.startsWith("color_") })
        assertEquals("#abc", raw.getString("color_RAW", null))
        assertEquals("#AABBCC", raw.getString("color_LANDED", null))
        assertEquals("keep-me", raw.getString("unrelated_legacy", null))

        assertTrue(fresh.updateCustomStatus("custom_1", "深度复盘", StarStatusIcon.HEXAGRAM, StarStatus.LANDED))
        val renamed = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals("深度复盘", renamed.config.value.customStatusById("custom_1")?.name)
        assertEquals(StarStatusIcon.HEXAGRAM, renamed.config.value.customStatusById("custom_1")?.icon)
        assertEquals("深度复盘", renamed.config.value.displayNameForStar("star-7", StarStatus.RAW))
        assertTrue(renamed.deleteCustomStatus("custom_1"))
        val deleted = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertTrue(deleted.config.value.customStatuses.isEmpty())
        assertFalse(deleted.config.value.starCustomStatus.containsKey("star-7"))
        // The custom shape was HEXAGRAM; deleting it falls back to the LANDED default, not the old custom shape.
        assertEquals(StarStatusIcon.HEXAGRAM, deleted.config.value.displayIconForStar("star-7", StarStatus.LANDED))
        assertEquals("完成", deleted.config.value.displayNameForStar("star-7", StarStatus.LANDED))
        assertEquals("#abc", raw.getString("color_RAW", null))
    }

    @Test
    fun resetRestoresDefaultsWithoutErasingLegacyColorKeys() {
        raw.edit().putString("color_RAW", "#123456").putString("color_LANDED", "#abcdef").commit()
        val preferences = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertTrue(preferences.update(StarStatus.RAW, "种子", StarStatusIcon.HEXAGRAM))
        assertTrue(preferences.move(StarStatus.LANDED, -1))
        val reloaded = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertNotEquals(StarStatusConfig.DEFAULT.order, reloaded.config.value.order)
        assertEquals(StarStatusIcon.HEXAGRAM, reloaded.config.value.icon(StarStatus.RAW))

        assertTrue(reloaded.reset())
        val reset = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals(StarStatusConfig.DEFAULT, reset.config.value)
        assertEquals("#123456", raw.getString("color_RAW", null))
        assertEquals("#abcdef", raw.getString("color_LANDED", null))
        assertFalse(reset.config.value.toStored().keys.any { it.startsWith("color_") })
    }

    @Test
    fun sharedPreferences_retiredShapesMigrateToSolidWhitelist_andNextWriteIsCanonicalShapeOnly() {
        raw.edit()
            .putString(StarStatusConfig.iconKey(StarStatus.RAW), "diamond")
            .putString(StarStatusConfig.iconKey(StarStatus.INCUBATING), "saturn_bar")
            .putString(StarStatusConfig.iconKey(StarStatus.LANDED), "open_orbit")
            .putString(
                StarStatusConfig.CUSTOM_STATUSES_KEY,
                "v1:custom_1|旧状态|#AABBCC|leveled_saturn|INCUBATING",
            )
            .putString(StarStatusConfig.CUSTOM_STAR_MAP_KEY, "v1:star-1=custom_1")
            .putString("color_RAW", "#123456")
            .commit()
        val store = SharedPreferencesStarStatusStore(context)
        val preferences = StarStatusPreferences(store)
        val loaded = preferences.config.value
        assertEquals(StarStatusIcon.SPARK_4, loaded.icon(StarStatus.RAW))
        assertEquals(StarStatusIcon.HEXAGRAM, loaded.icon(StarStatus.INCUBATING))
        assertEquals(StarStatusIcon.SPARK_4, loaded.icon(StarStatus.LANDED))
        assertEquals(StarStatusIcon.HEXAGRAM, loaded.customStatusById("custom_1")?.icon)
        assertEquals(mapOf("star-1" to StarStatusIcon.HEXAGRAM), loaded.starIconOverrides())
        // Read-only migration leaves the old store untouched until the user saves.
        assertEquals("diamond", raw.getString(StarStatusConfig.iconKey(StarStatus.RAW), null))
        assertEquals("#123456", raw.getString("color_RAW", null))

        assertTrue(preferences.update(StarStatus.INCUBATING, "孵化", StarStatusIcon.CLUSTER))
        assertEquals("spark_4", raw.getString(StarStatusConfig.iconKey(StarStatus.RAW), null))
        assertEquals("spark_4", raw.getString(StarStatusConfig.iconKey(StarStatus.LANDED), null))
        assertEquals("cluster", raw.getString(StarStatusConfig.iconKey(StarStatus.INCUBATING), null))
        assertEquals(
            "v2:custom_1|旧状态|hexagram|INCUBATING",
            raw.getString(StarStatusConfig.CUSTOM_STATUSES_KEY, null),
        )
        val canonicalKeys = StarStatusIcon.entries.mapTo(HashSet()) { it.storageKey }
        val snapshot = store.readAll()
        assertTrue(snapshot.keys.none { it.startsWith("color_") })
        for (status in StarStatus.entries) {
            val storedKey = raw.getString(StarStatusConfig.iconKey(status), null)
            assertTrue("icon_${status.name} was not canonical: $storedKey", storedKey in canonicalKeys)
        }
        assertEquals("#123456", raw.getString("color_RAW", null))
    }

    @Test
    fun writeAllFailureKeepsThePreviousCommittedSnapshotAvailableForFallback() {
        val preferences = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertTrue(preferences.update(StarStatus.RAW, "种子", StarStatusIcon.SPARK_4))
        val before = preferences.config.value
        val failing = object : StarStatusStore {
            override fun readAll(): Map<String, String?> = emptyMap()
            override fun writeAll(values: Map<String, String>): Boolean = false
        }
        assertFalse(StarStatusPreferences(failing).update(StarStatus.RAW, "不会保存", StarStatusIcon.DOT))
        assertEquals("种子", before.name(StarStatus.RAW))
        assertEquals("spark_4", raw.getString(StarStatusConfig.iconKey(StarStatus.RAW), null))
        val fresh = StarStatusPreferences(SharedPreferencesStarStatusStore(context))
        assertEquals(before, fresh.config.value)
    }
}
