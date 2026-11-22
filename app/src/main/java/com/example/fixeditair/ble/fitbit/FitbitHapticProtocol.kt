package com.example.fixeditair.ble.fitbit

import com.example.fixeditair.util.HexUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Fitbit Air DirectSettings (`/settings`) haptic protocol and Google Health channel monitor.
 *
 * Firmware behavior verified on Fitbit Air:
 * - Reading haptics: `PUT /settings` with protobuf `0A 01 01` returns `SettingsResponse`
 *   containing `HapticsSetting { intensity = 1(OFF) | 2(LOW) | 3(HIGH) }`.
 * - Writing haptics: `POST /settings` with `0A 04 0A 02 08 <intensity>` physically vibrates
 *   the band whenever the intensity changes to a different non-OFF value.
 * - Sending two entries `[alternate, original]` in a single `POST /settings` produces one
 *   crisp wrist pulse while leaving the user's Google Health vibration strength unchanged.
 */
object FitbitHapticProtocol {

    const val SETTINGS_PATH = "settings"

    /** DirectSettings.SettingsRequest { setting_type: SETTING_TYPE_HAPTICS(1) } */
    val READ_HAPTICS_REQUEST: ByteArray = byteArrayOf(0x0A, 0x01, 0x01)

    const val PULSE_GAP_DOUBLE_MS = 800L
    const val PULSE_GAP_TRIPLE_MS = 600L

    enum class HapticIntensity(val protoValue: Int) {
        OFF(1),
        LOW(2),
        HIGH(3);

        fun alternateForVibration(): HapticIntensity = when (this) {
            HIGH -> LOW
            LOW, OFF -> HIGH
        }

        companion object {
            fun fromProtoValue(value: Int): HapticIntensity? = entries.firstOrNull { it.protoValue == value }
        }
    }

    enum class HapticCadence(
        val displayName: String,
        val pulseCount: Int,
        val storageCode: String,
        val shortDescription: String
    ) {
        SINGLE_PULSE(
            displayName = "Single Tap",
            pulseCount = 1,
            storageCode = "010500",
            shortDescription = "1 crisp pulse"
        ),
        DOUBLE_PULSE(
            displayName = "Double Pulse",
            pulseCount = 2,
            storageCode = "010A05",
            shortDescription = "2 distinct pulses"
        ),
        TRIPLE_PULSE(
            displayName = "Triple Pulse",
            pulseCount = 3,
            storageCode = "011400",
            shortDescription = "3 strong pulses"
        )
    }

    /**
     * Maps FixIt Air's existing alert hex patterns to real Fitbit Air haptic cadences
     * so all saved patterns and Quick Test buttons vibrate cleanly without DB changes.
     */
    fun cadenceFromHexPattern(hexPattern: String): HapticCadence {
        val bytes = HexUtils.hexToByteArray(hexPattern)
        val normalized = HexUtils.byteArrayToHex(bytes)
        return when (normalized) {
            "010500", "0102", "010A00" -> HapticCadence.SINGLE_PULSE
            "010A05" -> HapticCadence.DOUBLE_PULSE
            "011400" -> HapticCadence.TRIPLE_PULSE
            else -> when {
                bytes.size >= 3 && (bytes[2].toInt() and 0xFF) > 0 -> HapticCadence.DOUBLE_PULSE
                bytes.size >= 2 && (bytes[1].toInt() and 0xFF) >= 0x14 -> HapticCadence.TRIPLE_PULSE
                bytes.size >= 4 -> HapticCadence.TRIPLE_PULSE
                else -> HapticCadence.SINGLE_PULSE
            }
        }
    }

    /**
     * Encodes a single `DirectSettings.SettingsResponse` entry setting haptic [intensity].
     * Wire bytes: `0A 04 0A 02 08 <intensity>`.
     */
    fun encodeSingleSetting(intensity: HapticIntensity): ByteArray = byteArrayOf(
        0x0A, 0x04, 0x0A, 0x02, 0x08, intensity.protoValue.toByte()
    )

    /**
     * Encodes a two-entry `[alternate, original]` `POST /settings` payload that triggers one
     * crisp haptic tap on Fitbit Air while keeping the band's saved strength unchanged.
     */
    fun encodeSingleTap(alternate: HapticIntensity, original: HapticIntensity): ByteArray {
        val out = ByteArrayOutputStream(12)
        out.write(encodeSingleSetting(alternate))
        out.write(encodeSingleSetting(original))
        return out.toByteArray()
    }

    /**
     * Parses `DirectSettings.SettingsResponse -> Setting (field 1) -> HapticsSetting (field 1)
     * -> intensity (field 1, varint)` from a CoAP `/settings` response payload.
     */
    fun parseHapticIntensity(payload: ByteArray): HapticIntensity? {
        // Walk top-level SettingsResponse fields looking for field 1 (length-delimited Setting)
        var offset = 0
        while (offset < payload.size) {
            val tagRes = readVarint(payload, offset) ?: return null
            offset = tagRes.nextOffset
            val fieldNumber = (tagRes.value ushr 3).toInt()
            val wireType = (tagRes.value and 0x07L).toInt()

            if (wireType == 2) {
                val lenRes = readVarint(payload, offset) ?: return null
                val len = lenRes.value.toInt()
                val start = lenRes.nextOffset
                val end = start + len
                if (len < 0 || end > payload.size) return null
                if (fieldNumber == 1) {
                    parseSettingForHaptics(payload, start, end)?.let { return it }
                }
                offset = end
            } else {
                offset = skipField(payload, offset, wireType) ?: return null
            }
        }
        return null
    }

    private fun parseSettingForHaptics(buf: ByteArray, start: Int, end: Int): HapticIntensity? {
        var offset = start
        while (offset < end) {
            val tagRes = readVarint(buf, offset, end) ?: return null
            offset = tagRes.nextOffset
            val fieldNumber = (tagRes.value ushr 3).toInt()
            val wireType = (tagRes.value and 0x07L).toInt()

            if (wireType == 2) {
                val lenRes = readVarint(buf, offset, end) ?: return null
                val len = lenRes.value.toInt()
                val innerStart = lenRes.nextOffset
                val innerEnd = innerStart + len
                if (len < 0 || innerEnd > end) return null
                if (fieldNumber == 1) {
                    parseHapticsSetting(buf, innerStart, innerEnd)?.let { return it }
                }
                offset = innerEnd
            } else {
                offset = skipField(buf, offset, wireType, end) ?: return null
            }
        }
        return null
    }

    private fun parseHapticsSetting(buf: ByteArray, start: Int, end: Int): HapticIntensity? {
        var offset = start
        while (offset < end) {
            val tagRes = readVarint(buf, offset, end) ?: return null
            offset = tagRes.nextOffset
            val fieldNumber = (tagRes.value ushr 3).toInt()
            val wireType = (tagRes.value and 0x07L).toInt()

            if (fieldNumber == 1 && wireType == 0) {
                val valRes = readVarint(buf, offset, end) ?: return null
                return HapticIntensity.fromProtoValue(valRes.value.toInt())
            } else {
                offset = skipField(buf, offset, wireType, end) ?: return null
            }
        }
        return null
    }

    private data class VarintResult(val value: Long, val nextOffset: Int)

    private fun readVarint(buf: ByteArray, start: Int, limit: Int = buf.size): VarintResult? {
        var result = 0L
        var shift = 0
        var offset = start
        while (offset < limit && shift < 64) {
            val b = buf[offset++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return VarintResult(result, offset)
            }
            shift += 7
        }
        return null
    }

    private fun skipField(buf: ByteArray, offset: Int, wireType: Int, limit: Int = buf.size): Int? =
        when (wireType) {
            0 -> readVarint(buf, offset, limit)?.nextOffset
            1 -> if (offset + 8 <= limit) offset + 8 else null
            2 -> {
                val lenRes = readVarint(buf, offset, limit) ?: return null
                val next = lenRes.nextOffset + lenRes.value.toInt()
                if (lenRes.value >= 0 && next <= limit) next else null
            }
            5 -> if (offset + 4 <= limit) offset + 4 else null
            else -> null
        }

    /**
     * Reads the current haptic intensity, triggers [cadence] on the Fitbit Air via CoAP `/settings`,
     * and guarantees the user's original haptic intensity is verified and restored.
     */
    @Throws(IOException::class)
    suspend fun executeHapticAlert(
        coapClient: CoapClient,
        cadence: HapticCadence,
        delayFn: suspend (Long) -> Unit = { delay(it) }
    ) {
        val original = readCurrentIntensity(coapClient)
            ?: throw IOException("Fitbit Air did not return a valid haptic setting")
        val alternate = original.alternateForVibration()

        var needsRestoreCheck = false
        try {
            when (cadence) {
                HapticCadence.SINGLE_PULSE -> {
                    needsRestoreCheck = true
                    postSettings(coapClient, encodeSingleTap(alternate = alternate, original = original))
                }

                HapticCadence.DOUBLE_PULSE -> {
                    needsRestoreCheck = true
                    postSettings(coapClient, encodeSingleSetting(alternate))
                    delayFn(PULSE_GAP_DOUBLE_MS)
                    postSettings(coapClient, encodeSingleSetting(original))
                }

                HapticCadence.TRIPLE_PULSE -> {
                    needsRestoreCheck = true
                    postSettings(coapClient, encodeSingleSetting(alternate))
                    delayFn(PULSE_GAP_DOUBLE_MS)
                    postSettings(coapClient, encodeSingleSetting(original))
                    delayFn(PULSE_GAP_TRIPLE_MS)
                    postSettings(coapClient, encodeSingleTap(alternate = alternate, original = original))
                }
            }
        } finally {
            if (needsRestoreCheck) {
                withContext(NonCancellable) {
                    verifyAndRestoreIntensity(coapClient, original)
                }
            }
        }
    }

    /**
     * Continuously vibrates the Fitbit Air over a single open CoAP/DTLS session by alternating
     * haptic intensity every [pulseIntervalMs] until [isActive] returns false or the coroutine
     * is cancelled. Always restores the user's original haptic intensity on exit.
     */
    @Throws(IOException::class)
    suspend fun runContinuousAlarmLoop(
        coapClient: CoapClient,
        pulseIntervalMs: Long = 1_400L,
        isActive: () -> Boolean = { true },
        onPulseSent: () -> Unit = {},
        delayFn: suspend (Long) -> Unit = { delay(it) }
    ) {
        val original = readCurrentIntensity(coapClient)
            ?: throw IOException("Fitbit Air did not return a valid haptic setting")
        val alternate = original.alternateForVibration()
        var current = original
        var modified = false

        try {
            while (isActive()) {
                val next = if (current == original) alternate else original
                postSettings(coapClient, encodeSingleSetting(next))
                current = next
                modified = true
                onPulseSent()
                delayFn(pulseIntervalMs)
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            if (modified) {
                withContext(NonCancellable) {
                    verifyAndRestoreIntensity(coapClient, original)
                }
            }
        }
    }

    @Throws(IOException::class)
    private fun readCurrentIntensity(coapClient: CoapClient): HapticIntensity? {
        val response = coapClient.sendRequest(
            code = CoapClient.CODE_PUT,
            uriPath = SETTINGS_PATH,
            payload = READ_HAPTICS_REQUEST
        )
        if (!response.isSuccess) {
            throw IOException("CoAP PUT /settings failed with ${response.codeString}")
        }
        return parseHapticIntensity(response.payload)
    }

    @Throws(IOException::class)
    private fun postSettings(coapClient: CoapClient, payload: ByteArray) {
        val response = coapClient.sendRequest(
            code = CoapClient.CODE_POST,
            uriPath = SETTINGS_PATH,
            payload = payload
        )
        if (!response.isSuccess) {
            throw IOException("CoAP POST /settings failed with ${response.codeString}")
        }
    }

    private fun verifyAndRestoreIntensity(coapClient: CoapClient, expected: HapticIntensity) {
        repeat(2) {
            try {
                val current = readCurrentIntensity(coapClient)
                if (current == expected) return
                postSettings(coapClient, encodeSingleSetting(expected))
            } catch (_: Exception) {
                // Best-effort retry to restore user's original strength
                try {
                    postSettings(coapClient, encodeSingleSetting(expected))
                } catch (_: Exception) {
                    return
                }
            }
        }
    }
}

/**
 * Observes incoming ABBAFF02 GATT notification volume before resetting Gattlink so FixIt Air
 * does not interrupt an active Google Health sync.
 */
class ChannelActivityMonitor(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val quietWindowMs: Long = DEFAULT_QUIET_WINDOW_MS,
    private val activeBytesThreshold: Int = DEFAULT_ACTIVE_BYTES_THRESHOLD
) {
    companion object {
        const val DEFAULT_PASSIVE_OBSERVE_MS = 700L
        const val DEFAULT_QUIET_WINDOW_MS = 1_200L
        const val DEFAULT_MAX_HOLD_MS = 10_000L
        const val DEFAULT_ACTIVE_BYTES_THRESHOLD = 400
    }

    private data class Sample(val timestampMs: Long, val byteCount: Int)

    private val lock = Any()
    private val samples = ArrayDeque<Sample>()

    fun recordBytes(byteCount: Int) {
        if (byteCount <= 0) return
        val now = nowMs()
        synchronized(lock) {
            samples.addLast(Sample(now, byteCount))
            pruneLocked(now)
        }
    }

    fun recentBytes(): Int {
        val now = nowMs()
        synchronized(lock) {
            pruneLocked(now)
            var total = 0
            for (s in samples) total += s.byteCount
            return total
        }
    }

    fun isChannelBusy(): Boolean = recentBytes() >= activeBytesThreshold

    /**
     * Passively watches the shared ABBAFF02 channel for [passiveObserveMs]; if Google Health is
     * actively transferring data, waits until the channel is quiet or [maxHoldMs] elapses.
     */
    suspend fun waitForQuietChannel(
        passiveObserveMs: Long = DEFAULT_PASSIVE_OBSERVE_MS,
        maxHoldMs: Long = DEFAULT_MAX_HOLD_MS,
        pollIntervalMs: Long = 150L,
        delayFn: suspend (Long) -> Unit = { delay(it) }
    ) {
        val start = nowMs()
        delayFn(passiveObserveMs)
        while (isChannelBusy() && (nowMs() - start) < maxHoldMs) {
            delayFn(pollIntervalMs)
        }
    }

    private fun pruneLocked(now: Long) {
        val cutoff = now - quietWindowMs
        while (samples.isNotEmpty() && samples.first().timestampMs < cutoff) {
            samples.removeFirst()
        }
    }
}
