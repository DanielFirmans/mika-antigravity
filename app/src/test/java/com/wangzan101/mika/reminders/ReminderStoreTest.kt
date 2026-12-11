package com.wangzan101.mika.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun createCompleteSnoozeDeleteRoundTrip() {
        var now = 1_700_000_000_000L
        val file = File(tmp.newFolder(), "reminders-v1.json")
        val store = ReminderStore(file, clock = { now })

        val item = store.create(
            title = "Minum vitamin",
            note = "Sesudah makan",
            triggerAtMs = now + 60_000L,
            priority = ReminderPriority.FullScreenAlarm,
            repeat = ReminderRepeat.Once,
        )

        assertEquals(1, store.list().size)
        assertEquals(ReminderPriority.FullScreenAlarm, item.priority)
        assertTrue(item.enabled)
        assertFalse(item.completed)

        // Persists across reload.
        val reloaded = ReminderStore(file, clock = { now })
        assertEquals("Minum vitamin", reloaded.get(item.id)?.title)
        assertEquals("Sesudah makan", reloaded.get(item.id)?.note)

        // Snooze shifts trigger time forward and keeps reminder enabled.
        now += 30_000L
        val snoozed = reloaded.snooze(item.id, minutes = 10)!!
        assertEquals(now + 10 * 60_000L, snoozed.triggerAtMs)
        assertTrue(snoozed.enabled)

        // Completing a one-shot reminder marks completed & disables it.
        val done = reloaded.markCompleted(item.id)!!
        assertTrue(done.completed)
        assertFalse(done.enabled)

        assertTrue(reloaded.delete(item.id))
        assertTrue(reloaded.list().isEmpty())
    }

    @Test
    fun repeatingRemindersAdvanceToNextOccurrenceWhenTriggered() {
        val zone = ZoneId.of("Asia/Jakarta")
        // Friday 2026-12-11 08:00:00+07:00
        val friMorning = ZonedDateTime.of(2026, 12, 11, 8, 0, 0, 0, zone)
        var now = friMorning.toInstant().toEpochMilli()
        val file = File(tmp.newFolder(), "reminders-v1.json")
        val store = ReminderStore(file, clock = { now }, zoneProvider = { zone })

        val weekdayItem = store.create(
            title = "Daily standup",
            triggerAtMs = now,
            repeat = ReminderRepeat.Weekdays,
        )

        val (fired, next) = store.onTriggered(weekdayItem.id)!!
        assertEquals(now, fired.lastTriggeredAtMs)
        assertNotNull(next)
        assertTrue(next!!.enabled)
        // Next weekday after Friday Dec 11 must be Monday Dec 14 at 08:00.
        val expectedMon = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expectedMon, next.triggerAtMs)
    }

    @Test
    fun scheduleMathComputesOnceDailyWeekdaysAndWeekly() {
        val zone = ZoneId.of("UTC")
        val base = ZonedDateTime.of(2026, 12, 10, 9, 30, 0, 0, zone).toInstant().toEpochMilli()

        val once = ReminderItem("1", "Once", "", base, repeat = ReminderRepeat.Once)
        assertEquals(base, ReminderScheduleMath.nextOccurrenceAfter(once, base - 1, zone))
        assertNull(ReminderScheduleMath.nextOccurrenceAfter(once, base, zone))

        val daily = once.copy(repeat = ReminderRepeat.Daily)
        assertEquals(base + 86_400_000L, ReminderScheduleMath.nextOccurrenceAfter(daily, base, zone))

        val weekly = once.copy(repeat = ReminderRepeat.Weekly)
        assertEquals(base + 7 * 86_400_000L, ReminderScheduleMath.nextOccurrenceAfter(weekly, base, zone))
    }
}
