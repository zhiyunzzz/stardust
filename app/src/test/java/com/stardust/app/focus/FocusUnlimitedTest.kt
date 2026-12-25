package com.stardust.app.focus

import com.stardust.app.data.local.entity.FocusSessionEntity
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unlimited focus mode is encoded with the existing `planned_minutes = 0`
 * sentinel (Room schema untouched). These tests pin the duration helpers,
 * persistence round-trip, no-auto-meteor lifecycle, elapsed-minute settlement
 * and the new running-page timer / wall-clock formatting.
 */
class FocusUnlimitedTest {

    @Test
    fun durations_addUnlimitedSentinelAlongsideExistingPresets() {
        assertEquals(0, FocusDurations.UNLIMITED_MINUTES)
        assertEquals(listOf(15, 25, 45, 60), FocusDurations.presets)
        assertEquals(25, FocusDurations.DEFAULT_MINUTES)

        assertTrue(FocusDurations.isUnlimited(0))
        assertFalse(FocusDurations.isUnlimited(5))
        assertTrue(FocusDurations.isValidSelection(0))
        assertFalse(FocusDurations.isValidSelection(1))
        assertTrue(FocusDurations.isValidSelection(5))
        assertTrue(FocusDurations.isValidSelection(180))
        assertFalse(FocusDurations.isValidSelection(181))
        assertFalse(FocusDurations.isValidSelection(-1))

        // clampMinutes preserves the 0 sentinel; timed selections keep 5..180.
        assertEquals(0, FocusDurations.clampMinutes(0))
        assertEquals(5, FocusDurations.clampMinutes(1))
        assertEquals(5, FocusDurations.clampMinutes(-10))
        assertEquals(25, FocusDurations.clampMinutes(25))
        assertEquals(180, FocusDurations.clampMinutes(999))

        assertEquals("无限制", FocusDurations.label(0))
        assertEquals("25 分钟", FocusDurations.label(25))
    }

    @Test
    fun unlimited_neverMeteors_andEndingRecordsElapsedMinutes() = runBlocking {
        val fx = FocusFixture()
        val controller = fx.controller()
        fx.start(controller, FocusDurations.UNLIMITED_MINUTES)

        val active = controller.state.value.active!!
        assertTrue(active.isUnlimited)
        assertEquals(0, active.plannedMinutes)
        assertEquals(FocusPhase.ACTIVE, controller.state.value.phase)
        assertEquals(Long.MAX_VALUE, active.remainingMillis(fx.now))

        // Far beyond the 180-minute timed ceiling: still ACTIVE, never METEOR.
        fx.now += 5L * 60L * 60L * 1000L
        controller.tick()
        assertEquals(FocusPhase.ACTIVE, controller.state.value.phase)
        assertTrue(fx.inserted.isEmpty())

        // Escape confirm can be cancelled and the session keeps running.
        controller.requestEscapeConfirm()
        assertEquals(FocusPhase.ESCAPE_CONFIRM, controller.state.value.phase)
        controller.tick()
        assertEquals(FocusPhase.ESCAPE_CONFIRM, controller.state.value.phase)
        controller.cancelEscapeConfirm()
        assertEquals(FocusPhase.ACTIVE, controller.state.value.phase)

        // Confirming end finishes an unlimited session: completed, real elapsed.
        controller.requestEscapeConfirm()
        controller.confirmEndEarly()
        val state = controller.state.value
        assertEquals(FocusPhase.SUMMARY, state.phase)
        val summary = state.summary!!
        assertTrue("unlimited ends by user decision = completed", summary.completed)
        assertEquals(0, summary.plannedMinutes)
        assertEquals(300, summary.actualMinutes)
        assertTrue(summary.recordSaved)
        assertFalse(summary.dndRestorePending)

        val row = fx.inserted.single()
        assertEquals("s-1", row.id)
        assertEquals("planned_minutes = 0 sentinel", 0, row.plannedMinutes)
        assertEquals(300, row.actualMinutes)
        assertTrue(row.completed)
        assertEquals(300L * 60_000L, row.endedAt!! - row.startedAt)
        assertTrue("timed ceiling must not clamp unlimited minutes", row.actualMinutes > FocusDurations.MAX_MINUTES)

        assertFalse(fx.sessionPrefs.hasActiveFlag())
        assertFalse(fx.dndPrefs.hasAnySnapshotData())
        assertEquals(FocusInterruption.FILTER_PRIORITY, fx.gateway.filter)
    }

    @Test
    fun unlimited_shortSession_floorsElapsedSecondsToWholeMinutes() = runBlocking {
        val fx = FocusFixture()
        val controller = fx.controller()
        fx.start(controller, FocusDurations.UNLIMITED_MINUTES)
        fx.now += 125_000L // 2m 05s
        controller.requestEscapeConfirm()
        controller.confirmEndEarly()
        val summary = controller.state.value.summary!!
        assertEquals(2, summary.actualMinutes)
        assertTrue(summary.completed)
    }

    @Test
    fun timedMode_keepsAutoMeteorAndEarlyEndSemantics() = runBlocking {
        val fx = FocusFixture()
        val controller = fx.controller()
        fx.start(controller, 25)
        val active = controller.state.value.active!!
        assertFalse(active.isUnlimited)
        fx.now += 25L * 60_000L
        controller.tick()
        assertEquals(FocusPhase.METEOR, controller.state.value.phase)
        controller.finishAfterMeteor()
        val summary = controller.state.value.summary!!
        assertTrue(summary.completed)
        assertEquals(25, summary.plannedMinutes)
        assertEquals(25, summary.actualMinutes)
        assertEquals(25, fx.inserted.single().plannedMinutes)
        assertEquals(25, fx.inserted.single().actualMinutes)

        // Early end still clamps to planned minutes and survives cancellation.
        val fx2 = FocusFixture()
        val c2 = fx2.controller()
        fx2.start(c2, 25)
        fx2.now += 66_000L
        c2.requestEscapeConfirm()
        c2.confirmEndEarly()
        val early = c2.state.value.summary!!
        assertFalse(early.completed)
        assertEquals(25, early.plannedMinutes)
        assertEquals(1, early.actualMinutes)
        assertFalse(fx2.inserted.single().completed)
    }

    @Test
    fun persistedUnlimitedSession_restoresActiveBeyondTimedWindow() {
        val fx = FocusFixture()
        val persisted = FocusPersistedSession(
            sessionId = "unlimited-restore",
            startedAtElapsed = fx.now - 6L * 60L * 60L * 1000L,
            startedAtWallClock = 1_700_000_000_000L,
            plannedMinutes = 0,
            focusCategoryId = null,
            nightVision = true,
            airplaneModeAtStart = true,
            starsCreatedCount = 3,
        )
        assertTrue(fx.sessionPrefs.save(persisted))

        val controller = fx.controller()
        val state = controller.state.value
        assertEquals(FocusPhase.ACTIVE, state.phase)
        val active = state.active!!
        assertTrue(active.isUnlimited)
        assertEquals(0, active.plannedMinutes)
        assertEquals(3, active.starsCreatedCount)
        assertTrue(active.nightVision)
        assertEquals(0, state.draft.plannedMinutes)

        // Still ACTIVE even though 6 hours elapsed; tick does not meteor.
        controller.tick()
        assertEquals(FocusPhase.ACTIVE, controller.state.value.phase)
        assertEquals(
            "已专注 360:00",
            FocusClockFormat.timerText(controller.state.value.active!!, fx.now),
        )
    }

    @Test
    fun persistedMinutes_acceptZeroSentinelAndRejectOutOfRange() {
        val fx = FocusFixture()
        fun persisted(minutes: Int) = FocusPersistedSession(
            sessionId = "prefs-$minutes",
            startedAtElapsed = fx.now,
            startedAtWallClock = 1_700_000_000_000L,
            plannedMinutes = minutes,
            focusCategoryId = null,
            nightVision = false,
            airplaneModeAtStart = true,
            starsCreatedCount = 0,
        )

        assertTrue(fx.sessionPrefs.save(persisted(0)))
        assertEquals(0, fx.sessionPrefs.load()!!.plannedMinutes)

        assertTrue(fx.sessionPrefs.save(persisted(25)))
        assertEquals(25, fx.sessionPrefs.load()!!.plannedMinutes)

        assertFalse("plannedMinutes = 1 is not a valid selection", fx.sessionPrefs.save(persisted(1)))
        assertNull(fx.sessionPrefs.load())

        assertFalse("plannedMinutes = 181 exceeds the timed ceiling", fx.sessionPrefs.save(persisted(181)))
        assertNull(fx.sessionPrefs.load())

        // The unlimited sentinel load still works after the rejected writes.
        assertTrue(fx.sessionPrefs.save(persisted(0)))
        assertEquals(0, fx.sessionPrefs.load()!!.plannedMinutes)
    }

    @Test
    fun timerText_countdownForTimed_andCountUpForUnlimited() {
        val start = 1_000L
        val timed = ActiveFocus(
            sessionId = "timed",
            startedAtElapsed = start,
            startedAtWallClock = 0L,
            plannedMinutes = 25,
            focusCategoryId = null,
            nightVision = false,
            airplaneModeAtStart = true,
        )
        assertEquals("剩余 25:00", FocusClockFormat.timerText(timed, start))
        assertEquals("剩余 24:00", FocusClockFormat.timerText(timed, start + 60_000L))
        // 500ms remaining rounds up to 00:01 for the countdown.
        assertEquals(
            "剩余 00:01",
            FocusClockFormat.timerText(timed, start + 24L * 60_000L + 59_500L),
        )
        assertEquals("剩余 00:00", FocusClockFormat.timerText(timed, start + 25L * 60_000L))

        val unlimited = timed.copy(plannedMinutes = 0)
        assertEquals("已专注 00:00", FocusClockFormat.timerText(unlimited, start))
        // Count-up floors elapsed seconds: 12.4s => 00:12, 125.999s => 02:05.
        assertEquals("已专注 00:12", FocusClockFormat.timerText(unlimited, start + 12_400L))
        assertEquals("已专注 02:05", FocusClockFormat.timerText(unlimited, start + 125_999L))
        assertEquals("已专注 120:00", FocusClockFormat.timerText(unlimited, start + 7_200_000L))

        assertEquals("00:00", FocusClockFormat.formatElapsed(-50L))
        assertEquals("00:00", FocusClockFormat.formatElapsed(999L))
        assertEquals("00:01", FocusClockFormat.formatElapsed(1_000L))
        assertEquals("59:59", FocusClockFormat.formatElapsed(3_599_000L))
        assertEquals("60:00", FocusClockFormat.formatElapsed(3_600_000L))
    }

    @Test
    fun wallClockFormat_heroTimeAndQuietDateLine() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val evening = ZonedDateTime.of(2026, 12, 25, 17, 35, 0, 0, shanghai)
            .toInstant().toEpochMilli()
        assertEquals("17:35", FocusWallClockFormat.time(evening, shanghai))
        assertEquals("2026 / 12 / 25 · 周五", FocusWallClockFormat.date(evening, shanghai))

        val midnight = ZonedDateTime.of(2026, 1, 1, 0, 5, 0, 0, shanghai)
            .toInstant().toEpochMilli()
        assertEquals("00:05", FocusWallClockFormat.time(midnight, shanghai))
        assertEquals("2026 / 01 / 01 · 周四", FocusWallClockFormat.date(midnight, shanghai))
    }

    @Test
    fun modeTag_usesWideTrackedTokenNames() {
        val timed = ActiveFocus(
            sessionId = "timed",
            startedAtElapsed = 1_000L,
            startedAtWallClock = 0L,
            plannedMinutes = 45,
            focusCategoryId = null,
            nightVision = false,
            airplaneModeAtStart = true,
        )
        assertEquals("45M", FocusWallClockFormat.modeTag(timed))
        assertEquals("25M", FocusWallClockFormat.modeTag(timed.copy(plannedMinutes = 25)))
        assertEquals("UNLIMITED", FocusWallClockFormat.modeTag(timed.copy(plannedMinutes = 0)))
        assertTrue(timed.copy(plannedMinutes = 0).isUnlimited)
    }

    private class FocusFixture {
        val store = InMemoryStore()
        val gateway = Gateway(FocusInterruption.FILTER_PRIORITY)
        val dndPrefs = FocusDndPrefs(store)
        val dndManager = FocusDndManager(dndPrefs, gateway)
        val sessionPrefs = FocusSessionPrefs(store)
        val inserted = mutableListOf<FocusSessionEntity>()
        var now = 100_000L
        private var nextId = 0

        fun controller(): FocusSessionController = FocusSessionController(
            dndManager = dndManager,
            sessionPrefs = sessionPrefs,
            sessionIdFactory = { "s-${++nextId}" },
            elapsedRealtime = { now },
            wallClock = { 1_700_000_000_000L + (now - 100_000L) },
            airplaneModeOn = { true },
            loadCategory = { null },
            loadFocusRecord = { id -> inserted.firstOrNull { it.id == id } },
            insertFocusRecord = { inserted += it },
        )

        suspend fun start(controller: FocusSessionController, minutes: Int) {
            controller.openSetup()
            controller.updateDraftMinutes(minutes)
            assertEquals(
                "draft selection for $minutes",
                minutes,
                controller.state.value.draft.plannedMinutes,
            )
            controller.continueToPreflight()
            controller.beginFocus()
        }
    }

    private class InMemoryStore : FocusPrefsStore {
        private val values = mutableMapOf<String, Any>()

        override fun readString(key: String): String? = values[key] as? String
        override fun readInt(key: String): Int? = values[key] as? Int
        override fun readLong(key: String): Long? = values[key] as? Long
        override fun readBoolean(key: String): Boolean? = values[key] as? Boolean

        override fun edit(block: (MutableMap<String, Any?>) -> Unit): Boolean {
            val changes = mutableMapOf<String, Any?>()
            block(changes)
            for ((key, value) in changes) {
                if (value == null) values.remove(key) else values[key] = value
            }
            return true
        }
    }

    private class Gateway(initialFilter: Int) : InterruptionFilterGateway {
        var filter: Int = initialFilter
            private set

        override fun isNotificationPolicyAccessGranted(): Boolean = true
        override fun currentInterruptionFilter(): Int = filter

        override fun setInterruptionFilter(filter: Int): Boolean {
            this.filter = filter
            return true
        }
    }
}
