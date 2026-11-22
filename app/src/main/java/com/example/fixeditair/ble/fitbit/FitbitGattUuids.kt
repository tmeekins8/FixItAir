package com.example.fixeditair.ble.fitbit

import java.util.UUID

/**
 * Verified BLE GATT UUIDs for Google Fitbit Air / Golden Gate tracker transport.
 *
 * Fitbit Air communicates over the Golden Gate stack layered on top of the ABBAFF00
 * tracker service rather than the standard Bluetooth Immediate Alert (0x1802) service.
 */
object FitbitGattUuids {
    /** Golden Gate Gattlink transport service on Fitbit Air. */
    val TRACKER_SERVICE: UUID = UUID.fromString("abbaff00-e56a-484c-b832-8b17cf6cbfe8")

    /** Phone -> Air TX characteristic (WRITE_TYPE_NO_RESPONSE). */
    val TRACKER_TX_CHAR: UUID = UUID.fromString("abbaff01-e56a-484c-b832-8b17cf6cbfe8")

    /** Air -> Phone RX characteristic (Notifications). */
    val TRACKER_RX_CHAR: UUID = UUID.fromString("abbaff02-e56a-484c-b832-8b17cf6cbfe8")

    /** Standard Bluetooth Client Characteristic Configuration Descriptor (CCCD). */
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** Golden Gate Link Configuration / Status service (optional diagnostic metadata). */
    val LINK_CONFIG_SERVICE: UUID = UUID.fromString("abbafd00-e56a-484c-b832-8b17cf6cbfe8")
    val LINK_STATUS_CHAR: UUID = UUID.fromString("abbafd01-e56a-484c-b832-8b17cf6cbfe8")
    val LINK_CONFIG_CHAR: UUID = UUID.fromString("abbafd02-e56a-484c-b832-8b17cf6cbfe8")
}
