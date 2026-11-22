package com.example.fixeditair.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarm_rules")
data class AlarmRule(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val label: String = "Wake Up",
    /** Local wall-clock time of day in minutes from midnight (0..1439). */
    val timeMinutes: Int = 7 * 60,
    /**
     * Bitmask of repeat days: bit 0 = Sunday .. bit 6 = Saturday.
     * 0 means a one-time alarm (auto-disables after ringing).
     */
    val daysOfWeekMask: Int = 0,
    /** True when created via Quick Nap Timer. */
    val isNapTimer: Boolean = false,
    /** Exact epoch millis for an active Quick Nap countdown (0 for regular alarms). */
    val napTriggerAtMillis: Long = 0L,
    /** Snooze length in minutes. */
    val snoozeMinutes: Int = 5,
    /** If true, rings phone sound + vibration when Fitbit Air cannot be reached. */
    val fallbackToPhone: Boolean = true,
    val isEnabled: Boolean = true
)
