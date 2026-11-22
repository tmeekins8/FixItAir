package com.example.fixeditair.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quiet_hours_rules")
data class QuietHoursRule(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val startTimeMinutes: Int,
    val endTimeMinutes: Int,
    val isEnabled: Boolean = true
)
