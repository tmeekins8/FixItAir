package com.example.fixeditair.ble.fitbit

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FitbitHapticProtocolTest {

    @Test
    fun protobufEncodeAndDecode_matchesVerifiedFitbitAirWireBytes() {
        val lowBytes = FitbitHapticProtocol.encodeSingleSetting(FitbitHapticProtocol.HapticIntensity.LOW)
        val highBytes = FitbitHapticProtocol.encodeSingleSetting(FitbitHapticProtocol.HapticIntensity.HIGH)

        assertArrayEquals(byteArrayOf(0x0A, 0x04, 0x0A, 0x02, 0x08, 0x02), lowBytes)
        assertArrayEquals(byteArrayOf(0x0A, 0x04, 0x0A, 0x02, 0x08, 0x03), highBytes)

        assertEquals(
            FitbitHapticProtocol.HapticIntensity.LOW,
            FitbitHapticProtocol.parseHapticIntensity(lowBytes)
        )
        assertEquals(
            FitbitHapticProtocol.HapticIntensity.HIGH,
            FitbitHapticProtocol.parseHapticIntensity(highBytes)
        )

        val tapBytes = FitbitHapticProtocol.encodeSingleTap(
            alternate = FitbitHapticProtocol.HapticIntensity.LOW,
            original = FitbitHapticProtocol.HapticIntensity.HIGH
        )
        assertEquals(12, tapBytes.size)
        assertArrayEquals(lowBytes + highBytes, tapBytes)
    }

    @Test
    fun cadenceFromHexPattern_mapsExistingPresetsCorrectly() {
        assertEquals(
            FitbitHapticProtocol.HapticCadence.SINGLE_PULSE,
            FitbitHapticProtocol.cadenceFromHexPattern("010500")
        )
        assertEquals(
            FitbitHapticProtocol.HapticCadence.DOUBLE_PULSE,
            FitbitHapticProtocol.cadenceFromHexPattern("010A05")
        )
        assertEquals(
            FitbitHapticProtocol.HapticCadence.TRIPLE_PULSE,
            FitbitHapticProtocol.cadenceFromHexPattern("011400")
        )
    }

    @Test
    fun executeHapticAlert_doublePulseVibratesTwiceAndRestoresOriginalIntensity() = runTest {
        var currentBandIntensity = FitbitHapticProtocol.HapticIntensity.HIGH
        val physicalVibrations = mutableListOf<FitbitHapticProtocol.HapticIntensity>()
        var lastResponse: ByteArray? = null

        val fakeCoap = CoapClient(
            sendPacket = { raw ->
                val req = CoapClient.decodeMessage(raw)!!
                val respPayload = when (req.code) {
                    CoapClient.CODE_PUT -> FitbitHapticProtocol.encodeSingleSetting(currentBandIntensity)
                    CoapClient.CODE_POST -> {
                        // Walk every 6-byte setting entry and record a vibration whenever intensity changes
                        var off = 0
                        while (off + 6 <= req.payload.size) {
                            val next = FitbitHapticProtocol.parseHapticIntensity(
                                req.payload.copyOfRange(off, off + 6)
                            )!!
                            if (next != currentBandIntensity) {
                                currentBandIntensity = next
                                physicalVibrations.add(next)
                            }
                            off += 6
                        }
                        byteArrayOf()
                    }
                    else -> byteArrayOf()
                }
                lastResponse = byteArrayOf(
                    ((1 shl 6) or (CoapClient.TYPE_ACK shl 4) or req.token.size).toByte(),
                    0x44, // 2.04 Changed
                    ((req.messageId ushr 8) and 0xFF).toByte(),
                    (req.messageId and 0xFF).toByte(),
                    *req.token,
                    *(if (respPayload.isNotEmpty()) byteArrayOf(0xFF.toByte()) + respPayload else byteArrayOf())
                )
            },
            receivePacket = {
                val r = lastResponse
                lastResponse = null
                r
            }
        )

        FitbitHapticProtocol.executeHapticAlert(
            coapClient = fakeCoap,
            cadence = FitbitHapticProtocol.HapticCadence.DOUBLE_PULSE,
            delayFn = {}
        )

        assertEquals(
            listOf(
                FitbitHapticProtocol.HapticIntensity.LOW,
                FitbitHapticProtocol.HapticIntensity.HIGH
            ),
            physicalVibrations
        )
        assertEquals(FitbitHapticProtocol.HapticIntensity.HIGH, currentBandIntensity)
    }

    @Test
    fun executeHapticAlert_restoresOriginalIntensityWhenSecondWriteFails() = runTest {
        var currentBandIntensity = FitbitHapticProtocol.HapticIntensity.HIGH
        var postCalls = 0
        var lastResponse: ByteArray? = null

        val fakeCoap = CoapClient(
            sendPacket = { raw ->
                val req = CoapClient.decodeMessage(raw)!!
                val respCode: Byte
                val respPayload: ByteArray
                if (req.code == CoapClient.CODE_PUT) {
                    respCode = 0x45 // 2.05 Content
                    respPayload = FitbitHapticProtocol.encodeSingleSetting(currentBandIntensity)
                } else {
                    postCalls++
                    if (postCalls == 2) {
                        // Fail the second write during DOUBLE_PULSE so band is temporarily stuck on LOW
                        respCode = 0xA0.toByte() // 5.00 Internal Server Error
                        respPayload = byteArrayOf()
                    } else {
                        currentBandIntensity = FitbitHapticProtocol.parseHapticIntensity(req.payload)!!
                        respCode = 0x44 // 2.04 Changed
                        respPayload = byteArrayOf()
                    }
                }
                lastResponse = byteArrayOf(
                    ((1 shl 6) or (CoapClient.TYPE_ACK shl 4) or req.token.size).toByte(),
                    respCode,
                    ((req.messageId ushr 8) and 0xFF).toByte(),
                    (req.messageId and 0xFF).toByte(),
                    *req.token,
                    *(if (respPayload.isNotEmpty()) byteArrayOf(0xFF.toByte()) + respPayload else byteArrayOf())
                )
            },
            receivePacket = {
                val r = lastResponse
                lastResponse = null
                r
            }
        )

        var threw = false
        try {
            FitbitHapticProtocol.executeHapticAlert(
                coapClient = fakeCoap,
                cadence = FitbitHapticProtocol.HapticCadence.DOUBLE_PULSE,
                delayFn = {}
            )
        } catch (_: IOException) {
            threw = true
        }

        assertTrue("Expected IOException from failed second POST", threw)
        assertEquals(
            "Original intensity MUST be restored in finally block",
            FitbitHapticProtocol.HapticIntensity.HIGH,
            currentBandIntensity
        )
    }

    @Test
    fun channelActivityMonitor_detectsBusyAndQuietTransitions() = runTest {
        var clock = 1_000L
        val monitor = ChannelActivityMonitor(
            nowMs = { clock },
            quietWindowMs = 1_200L,
            activeBytesThreshold = 400
        )

        assertFalse(monitor.isChannelBusy())
        monitor.recordBytes(250)
        assertFalse(monitor.isChannelBusy())
        monitor.recordBytes(200)
        assertTrue(monitor.isChannelBusy())

        // Wait until traffic ages out
        monitor.waitForQuietChannel(
            passiveObserveMs = 200L,
            maxHoldMs = 5_000L,
            pollIntervalMs = 200L,
            delayFn = { ms -> clock += ms }
        )

        assertFalse(monitor.isChannelBusy())
        assertTrue(clock >= 2_200L)
    }

    @Test
    fun runContinuousAlarmLoop_pulsesUntilCancelledAndRestoresOriginalIntensity() = runTest {
        var currentBandIntensity = FitbitHapticProtocol.HapticIntensity.HIGH
        val pulses = mutableListOf<FitbitHapticProtocol.HapticIntensity>()
        var lastResponse: ByteArray? = null

        val fakeCoap = CoapClient(
            sendPacket = { raw ->
                val req = CoapClient.decodeMessage(raw)!!
                val respPayload = when (req.code) {
                    CoapClient.CODE_PUT -> FitbitHapticProtocol.encodeSingleSetting(currentBandIntensity)
                    CoapClient.CODE_POST -> {
                        val next = FitbitHapticProtocol.parseHapticIntensity(req.payload)!!
                        if (next != currentBandIntensity) {
                            currentBandIntensity = next
                            pulses.add(next)
                        }
                        byteArrayOf()
                    }
                    else -> byteArrayOf()
                }
                lastResponse = byteArrayOf(
                    ((1 shl 6) or (CoapClient.TYPE_ACK shl 4) or req.token.size).toByte(),
                    0x44,
                    ((req.messageId ushr 8) and 0xFF).toByte(),
                    (req.messageId and 0xFF).toByte(),
                    *req.token,
                    *(if (respPayload.isNotEmpty()) byteArrayOf(0xFF.toByte()) + respPayload else byteArrayOf())
                )
            },
            receivePacket = {
                val r = lastResponse
                lastResponse = null
                r
            }
        )

        var pulseCallbacks = 0
        var stopAfterThree = false
        var cancelled = false
        try {
            FitbitHapticProtocol.runContinuousAlarmLoop(
                coapClient = fakeCoap,
                pulseIntervalMs = 1L,
                onPulseSent = {
                    pulseCallbacks++
                    if (pulseCallbacks >= 3) {
                        stopAfterThree = true
                    }
                },
                delayFn = {
                    if (stopAfterThree) {
                        throw kotlinx.coroutines.CancellationException("User dismissed alarm")
                    }
                }
            )
        } catch (_: kotlinx.coroutines.CancellationException) {
            cancelled = true
        }

        assertTrue("Expected CancellationException to propagate cleanly", cancelled)
        assertEquals(3, pulseCallbacks)
        assertTrue("Expected at least 3 pulses plus restoration", pulses.size >= 3)
        assertEquals(
            "Original intensity MUST be restored when alarm is dismissed",
            FitbitHapticProtocol.HapticIntensity.HIGH,
            currentBandIntensity
        )
    }
}
