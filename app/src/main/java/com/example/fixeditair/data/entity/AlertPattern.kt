package com.example.fixeditair.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "alert_patterns",
    indices = [Index(value = ["packageName"])]
)
data class AlertPattern(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val packageName: String,
    val appName: String,
    val patternName: String,
    val patternType: String = "CUSTOM",
    val vibrationBytesHex: String = "",
    val isEnabled: Boolean = true
)
