package com.example.fixeditair.service

import com.example.fixeditair.data.entity.AlarmRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AlarmTimeCalculatorTest {

    @Test
    fun oneTimeAlarm_schedulesTodayWhenFuture_andTomorrowWhenPast() {
        val tz = TimeZone.getTimeZone("America/New_York")
        // Wednesday 2026-06-10 at 06:30:00
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 10, 6, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val laterTodayRule = AlarmRule(
            id = 1,
            timeMinutes = 7 * 60, // 7:00 AM
            daysOfWeekMask = 0
        )
        val triggerToday = AlarmTimeCalculator.nextTriggerTimeMillis(laterTodayRule, now, tz)
        val calToday = Calendar.getInstance(tz).apply { timeInMillis = triggerToday }
        assertEquals(10, calToday.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, calToday.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, calToday.get(Calendar.MINUTE))

        val pastTodayRule = AlarmRule(
            id = 2,
            timeMinutes = 6 * 60, // 6:00 AM (already passed)
            daysOfWeekMask = 0
        )
        val triggerTomorrow = AlarmTimeCalculator.nextTriggerTimeMillis(pastTodayRule, now, tz)
        val calTomorrow = Calendar.getInstance(tz).apply { timeInMillis = triggerTomorrow }
        assertEquals(11, calTomorrow.get(Calendar.DAY_OF_MONTH))
        assertEquals(6, calTomorrow.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, calTomorrow.get(Calendar.MINUTE))
    }

    @Test
    fun repeatingWeekdaysAlarm_skipsWeekendToMonday() {
        val tz = TimeZone.getTimeZone("America/New_York")
        // Friday 2026-06-12 at 08:00:00
        val fridayMorning = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 12, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val weekdayAlarm = AlarmRule(
            id = 3,
            timeMinutes = 7 * 60, // 7:00 AM already passed on Friday
            daysOfWeekMask = AlarmTimeCalculator.DAYS_WEEKDAYS
        )

        val nextMillis = AlarmTimeCalculator.nextTriggerTimeMillis(weekdayAlarm, fridayMorning, tz)
        val calNext = Calendar.getInstance(tz).apply { timeInMillis = nextMillis }
        assertEquals(Calendar.MONDAY, calNext.get(Calendar.DAY_OF_WEEK))
        assertEquals(15, calNext.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, calNext.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun timezoneChange_reschedulesWallClockTimeInNewLocalTimezone() {
        val scTz = TimeZone.getTimeZone("America/New_York")
        val caTz = TimeZone.getTimeZone("America/Los_Angeles")

        val alarm = AlarmRule(
            id = 4,
            timeMinutes = 7 * 60, // 7:00 AM local wall clock
            daysOfWeekMask = AlarmTimeCalculator.DAYS_EVERY_DAY
        )

        // Same instant: 6:00 AM EDT = 3:00 AM PDT
        val nowInstant = Calendar.getInstance(scTz).apply {
            set(2026, Calendar.JUNE, 10, 6, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val scTrigger = AlarmTimeCalculator.nextTriggerTimeMillis(alarm, nowInstant, scTz)
        val caTrigger = AlarmTimeCalculator.nextTriggerTimeMillis(alarm, nowInstant, caTz)

        // 7:00 AM California time occurs 3 hours after 7:00 AM South Carolina time
        assertEquals(3 * 60 * 60 * 1000L, caTrigger - scTrigger)
    }

    @Test
    fun createNapTimerRule_setsExactTriggerAndWakeMinutes() {
        val tz = TimeZone.getTimeZone("America/New_York")
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 10, 14, 15, 0) // 2:15 PM
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val nap = AlarmTimeCalculator.createNapTimerRule(
            durationMinutes = 20,
            fallbackToPhone = true,
            nowMillis = now,
            timeZone = tz
        )

        assertTrue(nap.isNapTimer)
        assertTrue(nap.fallbackToPhone)
        assertEquals("20 min Nap", nap.label)
        assertEquals(now + 20 * 60_000L, nap.napTriggerAtMillis)
        assertEquals(14 * 60 + 35, nap.timeMinutes) // 2:35 PM
        assertEquals(now + 20 * 60_000L, AlarmTimeCalculator.nextTriggerTimeMillis(nap, now, tz))
    }

    @Test
    fun formatDaysSummary_and_formatTimeUntil_areHumanReadable() {
        assertEquals("One-time", AlarmTimeCalculator.formatDaysSummary(0, isNapTimer = false))
        assertEquals("Weekdays", AlarmTimeCalculator.formatDaysSummary(AlarmTimeCalculator.DAYS_WEEKDAYS, isNapTimer = false))
        assertEquals("Weekends", AlarmTimeCalculator.formatDaysSummary(AlarmTimeCalculator.DAYS_WEEKENDS, isNapTimer = false))
        assertEquals("Every day", AlarmTimeCalculator.formatDaysSummary(AlarmTimeCalculator.DAYS_EVERY_DAY, isNapTimer = false))
        assertEquals("Nap Timer", AlarmTimeCalculator.formatDaysSummary(0, isNapTimer = true))
        assertEquals(
            "Mon, Wed, Fri",
            AlarmTimeCalculator.formatDaysSummary(
                AlarmTimeCalculator.DAY_MON or AlarmTimeCalculator.DAY_WED or AlarmTimeCalculator.DAY_FRI,
                isNapTimer = false
            )
        )

        val now = 1_000_000L
        assertEquals("in < 1 min", AlarmTimeCalculator.formatTimeUntil(now + 20_000L, now))
        assertEquals("in 20m", AlarmTimeCalculator.formatTimeUntil(now + 20 * 60_000L, now))
        assertEquals("in 2h 15m", AlarmTimeCalculator.formatTimeUntil(now + (2 * 60 + 15) * 60_000L, now))
    }
}
