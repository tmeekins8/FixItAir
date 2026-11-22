package com.example.fixeditair.ble.fitbit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Pure-Kotlin implementation of the Fitbit / Google Health Golden Gate Gattlink reliable
 * streaming protocol (`xp/gattlink/gg_gattlink.c`).
 *
 * Wire format:
 * - Control packets (bit 7 = 1, 0x80):
 *   - Reset Request:  [0x80]
 *   - Reset Complete: [0x81, minVer(0), maxVer(0), maxRxWindow, maxTxWindow]
 * - Data packets (bit 7 = 0):
 *   - Optional ACK byte first when bit 6 (0x40) is set: `ackPsn = b[0] & 0x1F`
 *   - Optional Data segment: `psn = b[offset] & 0x1F`, followed by payload bytes
 *
 * Sequence numbers wrap modulo 32 (5-bit PSN).
 */
class GattlinkSession(
    private val scope: CoroutineScope,
    private val sendRawPacket: (ByteArray) -> Unit,
    private val onSessionReady: () -> Unit = {},
    private val onRemoteResetRequest: () -> Unit = {},
    private val onDataReceived: (ByteArray) -> Unit = {},
    private val desiredMaxRxWindow: Int = DEFAULT_WINDOW_SIZE,
    private val desiredMaxTxWindow: Int = DEFAULT_WINDOW_SIZE,
    private val ackDelayMs: Long = DEFAULT_SEND_ACK_TIMEOUT_MS,
    private val retransmitTimeoutMs: Long = DEFAULT_RETRANSMIT_TIMEOUT_MS,
    private val resetRetryTimeoutMs: Long = DEFAULT_RESET_TIMEOUT_MS
) {
    companion object {
        const val SN_WINDOW_SIZE = 32
        const val DEFAULT_WINDOW_SIZE = 8
        const val DEFAULT_MAX_FRAGMENT_SIZE = 20
        const val MAX_PACKET_SIZE = 512

        const val PACKET_TYPE_MASK = 0x80
        const val PACKET_TYPE_CONTROL = 0x80
        const val CONTROL_TYPE_MASK = 0x7F
        const val CONTROL_RESET_REQUEST = 0x00
        const val CONTROL_RESET_COMPLETE = 0x01

        const val DATA_WITH_ACK_FLAG = 0x40
        const val DATA_PSN_MASK = 0x1F

        const val PROTOCOL_VERSION = 0x00

        const val DEFAULT_SEND_ACK_TIMEOUT_MS = 120L
        const val DEFAULT_RETRANSMIT_TIMEOUT_MS = 1500L
        const val DEFAULT_RESET_TIMEOUT_MS = 1000L
    }

    enum class State {
        INITIALIZED,
        AWAITING_RESET_COMPLETE_SELF_INITIATED,
        AWAITING_RESET_COMPLETE_REMOTE_INITIATED,
        READY,
        CLOSED
    }

    private data class InFlightPacket(
        val psn: Int,
        val payload: ByteArray
    )

    private val lock = Any()

    @Volatile
    var state: State = State.INITIALIZED
        private set

    @Volatile
    var maxFragmentSize: Int = DEFAULT_MAX_FRAGMENT_SIZE
        private set

    @Volatile
    private var txMuted: Boolean = false

    private var actualTxWindow: Int = desiredMaxTxWindow
    private var actualRxWindow: Int = desiredMaxRxWindow

    // Outgoing state
    private val outgoingBuffer = ArrayDeque<Byte>()
    private val inFlight = ArrayDeque<InFlightPacket>()
    private var nextTxPsn: Int = 0
    private var oldestUnackedPsn: Int = 0

    // Incoming state
    private var nextExpectedRxPsn: Int = 0
    private var hasPendingAck: Boolean = false
    private var pendingAckPsn: Int = 0
    private var unackedRxCount: Int = 0

    // Timers
    private var resetTimerJob: Job? = null
    private var ackTimerJob: Job? = null
    private var retransmitTimerJob: Job? = null

    fun setMaxFragmentSize(mtuPayloadSize: Int) {
        synchronized(lock) {
            maxFragmentSize = mtuPayloadSize.coerceIn(DEFAULT_MAX_FRAGMENT_SIZE, MAX_PACKET_SIZE)
        }
    }

    /**
     * Prevents any further raw GATT TX writes (used during Google Health channel handoff).
     */
    fun muteTx() {
        synchronized(lock) {
            txMuted = true
            cancelAllTimersLocked()
        }
    }

    /**
     * Initiates a Gattlink session reset (`Reset Request` = 0x80).
     */
    fun reset() {
        val packetsToSend: List<ByteArray>
        synchronized(lock) {
            if (state == State.CLOSED) return
            cancelAllTimersLocked()
            resetStreamStateLocked()
            state = State.AWAITING_RESET_COMPLETE_SELF_INITIATED
            packetsToSend = listOf(buildResetRequest())
            scheduleResetTimerLocked()
        }
        dispatchRawPackets(packetsToSend)
    }

    /**
     * Queues outgoing application bytes (e.g. IPv4 frames) to be transmitted reliably over Gattlink.
     */
    fun sendData(data: ByteArray) {
        if (data.isEmpty()) return
        val packetsToSend: List<ByteArray>
        synchronized(lock) {
            if (state == State.CLOSED) return
            for (b in data) {
                outgoingBuffer.addLast(b)
            }
            packetsToSend = if (state == State.READY) {
                drainOutgoingPacketsLocked()
            } else {
                emptyList()
            }
        }
        dispatchRawPackets(packetsToSend)
    }

    /**
     * Feeds a raw GATT notification received from ABBAFF02 into the Gattlink state machine.
     */
    fun onRawPacketReceived(raw: ByteArray) {
        if (raw.isEmpty()) return

        var notifyReady = false
        var notifyRemoteReset = false
        var deliveredPayload: ByteArray? = null
        val packetsToSend = mutableListOf<ByteArray>()

        synchronized(lock) {
            if (state == State.CLOSED) return

            val firstByte = raw[0].toInt() and 0xFF
            if ((firstByte and PACKET_TYPE_MASK) == PACKET_TYPE_CONTROL) {
                val controlType = firstByte and CONTROL_TYPE_MASK
                when (controlType) {
                    CONTROL_RESET_REQUEST -> {
                        notifyRemoteReset = true
                        if (!txMuted) {
                            cancelAllTimersLocked()
                            resetStreamStateLocked()
                            state = State.AWAITING_RESET_COMPLETE_REMOTE_INITIATED
                            packetsToSend.add(buildResetComplete())
                            scheduleResetTimerLocked()
                        }
                    }

                    CONTROL_RESET_COMPLETE -> {
                        if ((state == State.AWAITING_RESET_COMPLETE_SELF_INITIATED ||
                                state == State.AWAITING_RESET_COMPLETE_REMOTE_INITIATED) &&
                            raw.size >= 5
                        ) {
                            val peerMaxRx = (raw[3].toInt() and 0xFF).coerceAtLeast(1)
                            val peerMaxTx = (raw[4].toInt() and 0xFF).coerceAtLeast(1)
                            actualTxWindow = min(desiredMaxTxWindow, peerMaxRx).coerceAtLeast(1)
                            actualRxWindow = min(desiredMaxRxWindow, peerMaxTx).coerceAtLeast(1)

                            val wasSelfInitiated = state == State.AWAITING_RESET_COMPLETE_SELF_INITIATED
                            if (wasSelfInitiated && !txMuted) {
                                packetsToSend.add(buildResetComplete())
                            }

                            cancelAllTimersLocked()
                            resetStreamStateLocked()
                            state = State.READY
                            notifyReady = true
                            packetsToSend.addAll(drainOutgoingPacketsLocked())
                        }
                    }
                }
            } else {
                // Data / ACK packet
                if (state != State.READY) return

                var offset = 0
                val hasAck = (firstByte and DATA_WITH_ACK_FLAG) != 0
                if (hasAck) {
                    val ackPsn = firstByte and DATA_PSN_MASK
                    processAckLocked(ackPsn)
                    offset = 1
                }

                if (offset < raw.size) {
                    val psnByte = raw[offset].toInt() and 0xFF
                    val psn = psnByte and DATA_PSN_MASK
                    val payloadOffset = offset + 1
                    val payloadLen = raw.size - payloadOffset

                    if (psn == nextExpectedRxPsn) {
                        pendingAckPsn = psn
                        hasPendingAck = true
                        nextExpectedRxPsn = nextSn(nextExpectedRxPsn)
                        unackedRxCount++

                        if (payloadLen > 0) {
                            deliveredPayload = raw.copyOfRange(payloadOffset, raw.size)
                        }
                    } else if (isDuplicatePsnLocked(psn)) {
                        // Peer retransmitted an already-received packet: re-ACK last in-order PSN.
                        pendingAckPsn = prevSn(nextExpectedRxPsn)
                        hasPendingAck = true
                        unackedRxCount = actualRxWindow
                    }
                }

                // First try piggybacking ACK onto any pending outgoing data packets
                packetsToSend.addAll(drainOutgoingPacketsLocked())

                // If ACK is still pending, send standalone ACK immediately once half-window reached
                if (hasPendingAck) {
                    val immediateThreshold = (actualRxWindow / 2).coerceAtLeast(1)
                    if (unackedRxCount >= immediateThreshold) {
                        packetsToSend.add(buildStandaloneAckLocked())
                    } else if (ackTimerJob == null) {
                        scheduleAckTimerLocked()
                    }
                }
            }
        }

        // Invoke callbacks outside lock to avoid re-entrancy deadlocks
        if (notifyRemoteReset) {
            onRemoteResetRequest()
        }
        dispatchRawPackets(packetsToSend)
        if (notifyReady) {
            onSessionReady()
        }
        deliveredPayload?.let { onDataReceived(it) }
    }

    fun close() {
        synchronized(lock) {
            state = State.CLOSED
            txMuted = true
            cancelAllTimersLocked()
            outgoingBuffer.clear()
            inFlight.clear()
        }
    }

    private fun resetStreamStateLocked() {
        outgoingBuffer.clear()
        inFlight.clear()
        nextTxPsn = 0
        oldestUnackedPsn = 0
        nextExpectedRxPsn = 0
        hasPendingAck = false
        pendingAckPsn = 0
        unackedRxCount = 0
    }

    private fun drainOutgoingPacketsLocked(): List<ByteArray> {
        if (txMuted || state != State.READY) return emptyList()
        val packets = mutableListOf<ByteArray>()

        while (outgoingBuffer.isNotEmpty() && inFlight.size < actualTxWindow) {
            val includeAck = hasPendingAck
            val headerOverhead = if (includeAck) 2 else 1
            val maxPayload = (maxFragmentSize - headerOverhead).coerceAtLeast(1)
            val payloadSize = min(maxPayload, outgoingBuffer.size)

            val payload = ByteArray(payloadSize)
            for (i in 0 until payloadSize) {
                payload[i] = outgoingBuffer.removeFirst()
            }

            val psn = nextTxPsn
            nextTxPsn = nextSn(nextTxPsn)

            inFlight.addLast(InFlightPacket(psn = psn, payload = payload))

            val packet = ByteArrayOutputStream(headerOverhead + payloadSize)
            if (includeAck) {
                packet.write(DATA_WITH_ACK_FLAG or (pendingAckPsn and DATA_PSN_MASK))
                clearPendingAckLocked()
            }
            packet.write(psn and DATA_PSN_MASK)
            packet.write(payload)
            packets.add(packet.toByteArray())
        }

        if (inFlight.isNotEmpty() && retransmitTimerJob == null) {
            scheduleRetransmitTimerLocked()
        }

        return packets
    }

    private fun processAckLocked(ackPsn: Int) {
        if (inFlight.isEmpty()) return

        // Check if ackPsn falls within [oldestUnackedPsn .. lastSentPsn]
        val distFromOldest = snDistance(oldestUnackedPsn, ackPsn)
        if (distFromOldest >= inFlight.size) {
            return
        }

        val ackCount = distFromOldest + 1
        repeat(ackCount) {
            if (inFlight.isNotEmpty()) {
                inFlight.removeFirst()
            }
        }
        oldestUnackedPsn = nextSn(ackPsn)

        retransmitTimerJob?.cancel()
        retransmitTimerJob = null
        if (inFlight.isNotEmpty()) {
            scheduleRetransmitTimerLocked()
        }
    }

    private fun isDuplicatePsnLocked(psn: Int): Boolean {
        val distBehind = snDistance(psn, nextExpectedRxPsn)
        return distBehind in 1..actualRxWindow
    }

    private fun buildStandaloneAckLocked(): ByteArray {
        val ackByte = (DATA_WITH_ACK_FLAG or (pendingAckPsn and DATA_PSN_MASK)).toByte()
        clearPendingAckLocked()
        return byteArrayOf(ackByte)
    }

    private fun clearPendingAckLocked() {
        hasPendingAck = false
        unackedRxCount = 0
        ackTimerJob?.cancel()
        ackTimerJob = null
    }

    private fun buildResetRequest(): ByteArray {
        return byteArrayOf((PACKET_TYPE_CONTROL or CONTROL_RESET_REQUEST).toByte())
    }

    private fun buildResetComplete(): ByteArray {
        return byteArrayOf(
            (PACKET_TYPE_CONTROL or CONTROL_RESET_COMPLETE).toByte(),
            PROTOCOL_VERSION.toByte(),
            PROTOCOL_VERSION.toByte(),
            desiredMaxRxWindow.toByte(),
            desiredMaxTxWindow.toByte()
        )
    }

    private fun scheduleResetTimerLocked() {
        resetTimerJob?.cancel()
        resetTimerJob = scope.launch {
            delay(resetRetryTimeoutMs)
            val retryPacket: ByteArray? = synchronized(lock) {
                if (txMuted) {
                    null
                } else when (state) {
                    State.AWAITING_RESET_COMPLETE_SELF_INITIATED -> {
                        scheduleResetTimerLocked()
                        buildResetRequest()
                    }
                    State.AWAITING_RESET_COMPLETE_REMOTE_INITIATED -> {
                        scheduleResetTimerLocked()
                        buildResetComplete()
                    }
                    else -> null
                }
            }
            retryPacket?.let { dispatchRawPackets(listOf(it)) }
        }
    }

    private fun scheduleAckTimerLocked() {
        ackTimerJob?.cancel()
        ackTimerJob = scope.launch {
            delay(ackDelayMs)
            val ackPacket: ByteArray? = synchronized(lock) {
                if (!txMuted && state == State.READY && hasPendingAck) {
                    buildStandaloneAckLocked()
                } else {
                    null
                }
            }
            ackPacket?.let { dispatchRawPackets(listOf(it)) }
        }
    }

    private fun scheduleRetransmitTimerLocked() {
        retransmitTimerJob?.cancel()
        retransmitTimerJob = scope.launch {
            delay(retransmitTimeoutMs)
            val resendPackets: List<ByteArray> = synchronized(lock) {
                if (txMuted || state != State.READY || inFlight.isEmpty()) {
                    retransmitTimerJob = null
                    emptyList()
                } else {
                    val out = inFlight.map { pkt ->
                        val includeAck = hasPendingAck
                        val buf = ByteArrayOutputStream((if (includeAck) 2 else 1) + pkt.payload.size)
                        if (includeAck) {
                            buf.write(DATA_WITH_ACK_FLAG or (pendingAckPsn and DATA_PSN_MASK))
                            clearPendingAckLocked()
                        }
                        buf.write(pkt.psn and DATA_PSN_MASK)
                        buf.write(pkt.payload)
                        buf.toByteArray()
                    }
                    scheduleRetransmitTimerLocked()
                    out
                }
            }
            dispatchRawPackets(resendPackets)
        }
    }

    private fun cancelAllTimersLocked() {
        resetTimerJob?.cancel()
        resetTimerJob = null
        ackTimerJob?.cancel()
        ackTimerJob = null
        retransmitTimerJob?.cancel()
        retransmitTimerJob = null
    }

    private fun dispatchRawPackets(packets: List<ByteArray>) {
        if (packets.isEmpty() || txMuted) return
        for (pkt in packets) {
            if (txMuted) break
            sendRawPacket(pkt)
        }
    }

    private fun nextSn(sn: Int): Int = (sn + 1) and DATA_PSN_MASK
    private fun prevSn(sn: Int): Int = (sn + SN_WINDOW_SIZE - 1) and DATA_PSN_MASK
    private fun snDistance(fromInclusive: Int, toExclusive: Int): Int =
        (SN_WINDOW_SIZE + toExclusive - fromInclusive) and DATA_PSN_MASK
}
