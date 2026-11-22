package com.example.fixeditair.service

import com.example.fixeditair.data.entity.QuietHoursRule
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object QuietHoursEvaluator {

    data class Time12HourParts(
        val hour12: Int,
        val minute: Int,
        val isPm: Boolean
    )

    /**
     * Returns the current local time of day in minutes from midnight (0..1439)
     * using the device's active [timeZone] (defaults to [TimeZone.getDefault]).
     */
    fun currentLocalTimeMinutes(
        timeZone: TimeZone = TimeZone.getDefault(),
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        val calendar = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    }

    /**
     * Returns a short user-friendly label for the device's active timezone (e.g., "EST", "PDT").
     */
    fun currentTimeZoneShortName(
        timeZone: TimeZone = TimeZone.getDefault(),
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        val inDst = timeZone.inDaylightTime(Date(nowMillis))
        return timeZone.getDisplayName(inDst, TimeZone.SHORT, locale)
    }

    /**
     * Converts minutes-from-midnight (0..1439) to 12-hour clock components (1..12, 0..59, AM/PM).
     */
    fun to12HourParts(totalMinutes: Int): Time12HourParts {
        val normalized = ((totalMinutes % 1440) + 1440) % 1440
        val hour24 = normalized / 60
        val minute = normalized % 60
        val isPm = hour24 >= 12
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return Time12HourParts(hour12 = hour12, minute = minute, isPm = isPm)
    }

    /**
     * Converts 12-hour clock components (1..12, 0..59, AM/PM) into minutes-from-midnight (0..1439).
     */
    fun from12HourParts(hour12: Int, minute: Int, isPm: Boolean): Int {
        val clampedHour = hour12.coerceIn(1, 12)
        val clampedMinute = minute.coerceIn(0, 59)
        val hour24 = when {
            !isPm && clampedHour == 12 -> 0
            isPm && clampedHour == 12 -> 12
            isPm -> clampedHour + 12
            else -> clampedHour
        }
        return hour24 * 60 + clampedMinute
    }

    /**
     * Formats minutes-from-midnight (0..1439) in 12-hour AM/PM format (e.g., "10:00 PM", "7:05 AM").
     */
    fun format12Hour(totalMinutes: Int): String {
        val parts = to12HourParts(totalMinutes)
        val minPadded = parts.minute.toString().padStart(2, '0')
        val period = if (parts.isPm) "PM" else "AM"
        return "${parts.hour12}:$minPadded $period"
    }

    /**
     * Checks if a given time (in minutes from midnight, 0..1439) falls within the specified start and end time.
     * Supports both same-day intervals (e.g., 9:00 AM to 5:00 PM -> 540 to 1020)
     * and overnight intervals (e.g., 10:00 PM to 7:00 AM -> 1320 to 420).
     */
    fun isTimeInQuietHours(timeMinutes: Int, startTimeMinutes: Int, endTimeMinutes: Int): Boolean {
        val normalizedTime = ((timeMinutes % 1440) + 1440) % 1440
        val normalizedStart = ((startTimeMinutes % 1440) + 1440) % 1440
        val normalizedEnd = ((endTimeMinutes % 1440) + 1440) % 1440

        if (normalizedStart == normalizedEnd) {
            return false
        }

        return if (normalizedStart < normalizedEnd) {
            normalizedTime >= normalizedStart && normalizedTime < normalizedEnd
        } else {
            normalizedTime >= normalizedStart || normalizedTime < normalizedEnd
        }
    }

    /**
     * Checks if current time in minutes is within any enabled quiet hours rule in the list.
     */
    fun isQuietHoursActive(rules: List<QuietHoursRule>, currentMinutes: Int): Boolean {
        return rules.any { rule ->
            rule.isEnabled && isTimeInQuietHours(currentMinutes, rule.startTimeMinutes, rule.endTimeMinutes)
        }
    }

    /**
     * Checks if quiet hours are currently active in the device's current [timeZone].
     */
    fun isQuietHoursActiveNow(
        rules: List<QuietHoursRule>,
        timeZone: TimeZone = TimeZone.getDefault(),
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        return isQuietHoursActive(rules, currentLocalTimeMinutes(timeZone, nowMillis))
    }
}
