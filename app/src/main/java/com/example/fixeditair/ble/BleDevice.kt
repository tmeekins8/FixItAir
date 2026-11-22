package com.example.fixeditair.ble

data class BleDevice(
    val name: String,
    val address: String,
    val rssi: Int = 0,
    val isSystemConnected: Boolean = false,
    val isBonded: Boolean = false
)
