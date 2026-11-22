package com.example.fixeditair.service

import com.example.fixeditair.data.entity.AlarmRule
import java.util.Calendar
import java.util.TimeZone

/**
 * Pure-Kotlin, timezone-aware alarm schedule calculator and formatter.
 * All wall-clock alarms automatically adapt to the device's current [TimeZone].
 */
object AlarmTimeCalculator {
    const val DAY_SUN = 1 shl 0
    const val DAY_MON = 1 shl 1
    const val DAY_TUE = 1 shl 2
    const val DAY_WED = 1 shl 3
    const val DAY_THU = 1 shl 4
    const val DAY_FRI = 1 shl 5
    const val DAY_SAT = 1 shl 6

    const val DAYS_WEEKDAYS = DAY_MON or DAY_TUE or DAY_WED or DAY_THU or DAY_FRI
    const val DAYS_WEEKENDS = DAY_SUN or DAY_SAT
    const val DAYS_EVERY_DAY = DAYS_WEEKDAYS or DAYS_WEEKENDS

    val ALL_DAY_BITS: List<Pair<Int, String>> = listOf(
        DAY_SUN to "S",
        DAY_MON to "M",
        DAY_TUE to "T",
        DAY_WED to "W",
        DAY_THU to "T",
        DAY_FRI to "F",
        DAY_SAT to "S"
    )

    private val DAY_SHORT_NAMES: List<Pair<Int, String>> = listOf(
        DAY_SUN to "Sun",
        DAY_MON to "Mon",
        DAY_TUE to "Tue",
        DAY_WED to "Wed",
        DAY_THU to "Thu",
        DAY_FRI to "Fri",
        DAY_SAT to "Sat"
    )

    /**
     * Computes the next trigger epoch millis for [rule] in the device's current [timeZone].
     */
    fun nextTriggerTimeMillis(
        rule: AlarmRule,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        if (rule.isNapTimer && rule.napTriggerAtMillis > nowMillis) {
            return rule.napTriggerAtMillis
        }

        val normalizedMins = ((rule.timeMinutes % 1440) + 1440) % 1440
        val hour24 = normalizedMins / 60
        val minute = normalizedMins % 60

        val base = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (rule.daysOfWeekMask == 0) {
            if (base.timeInMillis <= nowMillis) {
                base.add(Calendar.DAY_OF_YEAR, 1)
            }
            return base.timeInMillis
        }

        for (dayOffset in 0..7) {
            val candidate = (base.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, dayOffset)
            }
            val dowBit = 1 shl (candidate.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY)
            if ((rule.daysOfWeekMask and dowBit) != 0 && candidate.timeInMillis > nowMillis) {
                return candidate.timeInMillis
            }
        }

        // Defensive fallback: tomorrow at requested time
        base.add(Calendar.DAY_OF_YEAR, 1)
        return base.timeInMillis
    }

    /**
     * Builds a new [AlarmRule] configured as a Quick Nap timer firing [durationMinutes] from [nowMillis].
     */
    fun createNapTimerRule(
        durationMinutes: Int,
        fallbackToPhone: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): AlarmRule {
        val clampedDuration = durationMinutes.coerceIn(1, 720)
        val triggerAt = nowMillis + clampedDuration * 60_000L
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = triggerAt }
        val wakeMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return AlarmRule(
            label = "$clampedDuration min Nap",
            timeMinutes = wakeMinutes,
            daysOfWeekMask = 0,
            isNapTimer = true,
            napTriggerAtMillis = triggerAt,
            snoozeMinutes = 5,
            fallbackToPhone = fallbackToPhone,
            isEnabled = true
        )
    }

    fun formatDaysSummary(daysOfWeekMask: Int, isNapTimer: Boolean): String {
        if (isNapTimer) return "Nap Timer"
        val masked = daysOfWeekMask and DAYS_EVERY_DAY
        return when (masked) {
            0 -> "One-time"
            DAYS_EVERY_DAY -> "Every day"
            DAYS_WEEKDAYS -> "Weekdays"
            DAYS_WEEKENDS -> "Weekends"
            else -> DAY_SHORT_NAMES
                .filter { (bit, _) -> (masked and bit) != 0 }
                .joinToString(", ") { it.second }
        }
    }

    fun formatTimeUntil(triggerAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diffMs = (triggerAtMillis - nowMillis).coerceAtLeast(0L)
        val totalMinutes = ((diffMs + 59_999L) / 60_000L).toInt()
        if (totalMinutes <= 1) return "in < 1 min"
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val mins = totalMinutes % 60
        return buildString {
            append("in ")
            if (days > 0) append("${days}d ")
            if (hours > 0) append("${hours}h ")
            if (mins > 0 || (days == 0 && hours == 0)) append("${mins}m")
        }.trim()
    }
}
