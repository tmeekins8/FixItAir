package com.example.fixeditair.ble

sealed interface BleConnectionState {
    object Disconnected : BleConnectionState
    object Connecting : BleConnectionState
    object Connected : BleConnectionState
    object ConnectedViaSystem : BleConnectionState
    object Disconnecting : BleConnectionState
    data class Error(val message: String) : BleConnectionState
}
