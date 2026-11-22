package com.example.fixeditair.service

import com.example.fixeditair.data.entity.QuietHoursRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietHoursEvaluatorTest {

    @Test
    fun isTimeInQuietHours_daytimeRule_withinHours() {
        // 09:00 (540) to 17:00 (1020)
        val result = QuietHoursEvaluator.isTimeInQuietHours(
            timeMinutes = 600, // 10:00
            startTimeMinutes = 540,
            endTimeMinutes = 1020
        )
        assertTrue(result)
    }

    @Test
    fun isTimeInQuietHours_daytimeRule_outsideHours() {
        // 09:00 (540) to 17:00 (1020)
        val beforeStart = QuietHoursEvaluator.isTimeInQuietHours(
            timeMinutes = 480, // 08:00
            startTimeMinutes = 540,
            endTimeMinutes = 1020
        )
        assertFalse(beforeStart)

        val afterEnd = QuietHoursEvaluator.isTimeInQuietHours(
            timeMinutes = 1080, // 18:00
            startTimeMinutes = 540,
            endTimeMinutes = 1020
        )
        assertFalse(afterEnd)
    }

    @Test
    fun isTimeInQuietHours_daytimeRule_boundaries() {
        // Start boundary (inclusive)
        assertTrue(QuietHoursEvaluator.isTimeInQuietHours(540, 540, 1020))
        // End boundary (exclusive)
        assertFalse(QuietHoursEvaluator.isTimeInQuietHours(1020, 540, 1020))
    }

    @Test
    fun isTimeInQuietHours_overnightRule_withinHours() {
        // 22:00 (1320) to 07:00 (420)
        val lateNight = QuietHoursEvaluator.isTimeInQuietHours(
            timeMinutes = 1380, // 23:00
            startTimeMinutes = 1320,
            endTimeMinutes = 420
        )
        assertTrue(lateNight)

        val earlyMorning = QuietHoursEvaluator.isTimeInQuietHours(
            timeMinutes = 180, // 03:00
            startTimeMinutes = 1320,
            endTimeMinutes = 420
        )
        assertTrue(earlyMorning)
    }

    @Test
    fun isTimeInQuietHours_overnightRule_outsideHours() {
        // 22:00 (1320) to 07:00 (420)
        val midday = QuietHoursEvaluator.isTimeInQuietHours(
            timeMinutes = 720, // 12:00
            startTimeMinutes = 1320,
            endTimeMinutes = 420
        )
        assertFalse(midday)
    }

    @Test
    fun isTimeInQuietHours_overnightRule_boundaries() {
        // 22:00 (1320) to 07:00 (420)
        assertTrue(QuietHoursEvaluator.isTimeInQuietHours(1320, 1320, 420)) // Start
        assertFalse(QuietHoursEvaluator.isTimeInQuietHours(420, 1320, 420)) // End
    }

    @Test
    fun isTimeInQuietHours_equalStartAndEnd_returnsFalse() {
        assertFalse(QuietHoursEvaluator.isTimeInQuietHours(600, 600, 600))
    }

    @Test
    fun isQuietHoursActive_withMultipleRules() {
        val rules = listOf(
            QuietHoursRule(id = 1, startTimeMinutes = 540, endTimeMinutes = 1020, isEnabled = false),
            QuietHoursRule(id = 2, startTimeMinutes = 1320, endTimeMinutes = 420, isEnabled = true)
        )

        // At 10:00 (600), rule 1 matches but is disabled -> active = false
        assertFalse(QuietHoursEvaluator.isQuietHoursActive(rules, 600))

        // At 23:00 (1380), rule 2 matches and is enabled -> active = true
        assertTrue(QuietHoursEvaluator.isQuietHoursActive(rules, 1380))
    }

    @Test
    fun format12Hour_handlesMidnightNoonAndAmPm() {
        org.junit.Assert.assertEquals("12:00 AM", QuietHoursEvaluator.format12Hour(0))
        org.junit.Assert.assertEquals("12:30 AM", QuietHoursEvaluator.format12Hour(30))
        org.junit.Assert.assertEquals("7:05 AM", QuietHoursEvaluator.format12Hour(7 * 60 + 5))
        org.junit.Assert.assertEquals("12:00 PM", QuietHoursEvaluator.format12Hour(12 * 60))
        org.junit.Assert.assertEquals("1:15 PM", QuietHoursEvaluator.format12Hour(13 * 60 + 15))
        org.junit.Assert.assertEquals("10:00 PM", QuietHoursEvaluator.format12Hour(22 * 60))
        org.junit.Assert.assertEquals("11:59 PM", QuietHoursEvaluator.format12Hour(23 * 60 + 59))
    }

    @Test
    fun fromAndTo12HourParts_roundTripsAllKeyTimes() {
        val samples = listOf(0, 15, 7 * 60, 11 * 60 + 59, 12 * 60, 12 * 60 + 30, 22 * 60, 23 * 60 + 59)
        for (mins in samples) {
            val parts = QuietHoursEvaluator.to12HourParts(mins)
            org.junit.Assert.assertEquals(
                mins,
                QuietHoursEvaluator.from12HourParts(parts.hour12, parts.minute, parts.isPm)
            )
        }
    }

    @Test
    fun isQuietHoursActiveNow_respectsProvidedDeviceTimezone() {
        // 2026-01-15T04:00:00Z -> 11:00 PM EST (UTC-5) and 8:00 PM PST (UTC-8)
        val instantUtc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(2026, java.util.Calendar.JANUARY, 15, 4, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        val rule = listOf(
            QuietHoursRule(
                id = 1,
                startTimeMinutes = 22 * 60, // 10:00 PM
                endTimeMinutes = 7 * 60,    // 7:00 AM
                isEnabled = true
            )
        )

        val est = java.util.TimeZone.getTimeZone("America/New_York")
        val pst = java.util.TimeZone.getTimeZone("America/Los_Angeles")

        assertTrue("11:00 PM EST should be in 10:00 PM–7:00 AM quiet hours",
            QuietHoursEvaluator.isQuietHoursActiveNow(rule, est, instantUtc))
        assertFalse("8:00 PM PST should NOT be in 10:00 PM–7:00 AM quiet hours",
            QuietHoursEvaluator.isQuietHoursActiveNow(rule, pst, instantUtc))
    }
}
