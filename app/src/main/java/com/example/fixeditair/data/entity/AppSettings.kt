package com.example.fixeditair.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val masterToggleEnabled: Boolean = true,
    val targetDeviceAddress: String? = null,
    val targetDeviceName: String? = null
)
