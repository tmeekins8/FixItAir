package com.example.fixeditair.ble.fitbit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * End-to-end orchestrator for a single Fitbit Air Golden Gate haptic session:
 *
 * `BLE GATT (ABBAFF00)` <-> [GattlinkSession] <-> [Ipv4UdpCodec] <-> [DtlsPskAcceptor]
 * <-> [CoapClient] <-> [FitbitHapticProtocol]
 *
 * Designed for clean coexistence with Google Health:
 * 1. Passively watches ABBAFF02 notifications first and holds off while Google Health is syncing.
 * 2. Retries once after a brief backoff if Google Health wins the initial handshake race.
 * 3. After sending the haptic alert and verifying intensity restoration, executes a refusing
 *    Gattlink/DTLS handoff and immediately mutes TX on the band's `Reset Request` so Google
 *    Health reclaims the channel right away.
 */
class FitbitGoldenGateClient(
    private val sendTxPacket: suspend (ByteArray) -> Boolean,
    private val onDtlsEstablished: () -> Unit = {},
    private val log: (String) -> Unit = {},
    private val maxFragmentSize: Int = GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE,
    private val passiveObserveMs: Long = ChannelActivityMonitor.DEFAULT_PASSIVE_OBSERVE_MS,
    private val maxChannelHoldMs: Long = ChannelActivityMonitor.DEFAULT_MAX_HOLD_MS,
    private val gattlinkReadyTimeoutMs: Long = 5_000L,
    private val dtlsHandshakeTimeoutMs: Long = 10_000L,
    private val retryBackoffMs: Long = 1_500L,
    private val performHandoff: Boolean = true
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activityMonitor = ChannelActivityMonitor()
    private val txQueue = Channel<ByteArray>(capacity = Channel.UNLIMITED)
    private val txPumpJob: Job

    @Volatile
    private var activeGattlink: GattlinkSession? = null

    @Volatile
    private var currentFragmentSize: Int = maxFragmentSize

    init {
        txPumpJob = scope.launch {
            for (packet in txQueue) {
                try {
                    sendTxPacket(packet)
                } catch (_: Exception) {
                    // Underlying GATT write failures will surface via Gattlink/DTLS timeout
                }
            }
        }
    }

    fun updateFragmentSize(fragmentSize: Int) {
        currentFragmentSize = fragmentSize.coerceIn(
            GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE,
            GattlinkSession.MAX_PACKET_SIZE
        )
        activeGattlink?.setMaxFragmentSize(currentFragmentSize)
    }

    /**
     * Feeds a raw GATT notification from `ABBAFF02` into both the passive channel monitor
     * and the active [GattlinkSession] (if any).
     */
    fun onRxNotification(bytes: ByteArray) {
        activityMonitor.recordBytes(bytes.size)
        activeGattlink?.onRawPacketReceived(bytes)
    }

    /**
     * Executes a full haptic alert cadence on the connected Fitbit Air.
     */
    suspend fun executeHaptic(cadence: FitbitHapticProtocol.HapticCadence): Result<Unit> =
        withContext(Dispatchers.IO) {
            var didTouchGattlink = false
            try {
                // 1. Respect active Google Health syncs before resetting Gattlink
                if (passiveObserveMs > 0L) {
                    log("Observing Fitbit Air channel for Google Health activity...")
                    activityMonitor.waitForQuietChannel(
                        passiveObserveMs = passiveObserveMs,
                        maxHoldMs = maxChannelHoldMs
                    )
                }

                // 2. Establish Gattlink + DTLS 1.2 PSK (up to 2 attempts in case Google Health wins race)
                var lastError: Throwable? = null
                val maxAttempts = 2
                for (attempt in 1..maxAttempts) {
                    didTouchGattlink = true
                    val attemptResult = runSingleHapticAttempt(cadence, attempt)
                    if (attemptResult.isSuccess) {
                        return@withContext Result.success(Unit)
                    }
                    lastError = attemptResult.exceptionOrNull()
                    log("Attempt $attempt/$maxAttempts failed: ${lastError?.message}")
                    if (attempt < maxAttempts) {
                        delay(retryBackoffMs)
                    }
                }

                Result.failure(
                    lastError ?: IOException("Failed to complete Fitbit Air haptic command")
                )
            } finally {
                if (didTouchGattlink && performHandoff) {
                    withContext(NonCancellable) {
                        try {
                            runGoogleHealthHandoff()
                        } catch (_: Exception) {
                            // Best-effort channel handoff
                        }
                    }
                }
                close()
            }
        }

    /**
     * Establishes a single Golden Gate / DTLS session and continuously pulses the Fitbit Air
     * until the calling coroutine is cancelled (alarm dismissed/snoozed) or an error occurs.
     */
    suspend fun runContinuousAlarm(
        pulseIntervalMs: Long = 1_400L,
        onConnected: () -> Unit = {},
        onPulseSent: () -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var didTouchGattlink = false
        try {
            val observeMs = passiveObserveMs.coerceAtMost(350L)
            if (observeMs > 0L) {
                activityMonitor.waitForQuietChannel(
                    passiveObserveMs = observeMs,
                    maxHoldMs = maxChannelHoldMs.coerceAtMost(3_000L)
                )
            }

            var lastError: Throwable? = null
            val maxAttempts = 2
            for (attempt in 1..maxAttempts) {
                didTouchGattlink = true
                val result = runSingleAlarmAttempt(
                    attempt = attempt,
                    pulseIntervalMs = pulseIntervalMs,
                    onConnected = onConnected,
                    onPulseSent = onPulseSent
                )
                if (result.isSuccess) {
                    return@withContext Result.success(Unit)
                }
                lastError = result.exceptionOrNull()
                if (lastError is CancellationException) {
                    return@withContext Result.success(Unit)
                }
                if (attempt < maxAttempts) {
                    delay(retryBackoffMs)
                }
            }
            Result.failure(lastError ?: IOException("Failed to vibrate Fitbit Air for alarm"))
        } catch (_: CancellationException) {
            Result.success(Unit)
        } finally {
            if (didTouchGattlink && performHandoff) {
                withContext(NonCancellable) {
                    try {
                        runGoogleHealthHandoff()
                    } catch (_: Exception) {
                    }
                }
            }
            close()
        }
    }

    private suspend fun runSingleAlarmAttempt(
        attempt: Int,
        pulseIntervalMs: Long,
        onConnected: () -> Unit,
        onPulseSent: () -> Unit
    ): Result<Unit> {
        val readyDeferred = CompletableDeferred<Unit>()
        val assembler = Ipv4UdpCodec.FrameAssembler()

        val peerIp = AtomicInteger(Ipv4UdpCodec.DEFAULT_NODE_IP)
        val localIp = AtomicInteger(Ipv4UdpCodec.DEFAULT_HUB_IP)
        val peerPort = AtomicInteger(Ipv4UdpCodec.DEFAULT_DTLS_PORT)
        val localPort = AtomicInteger(Ipv4UdpCodec.DEFAULT_DTLS_PORT)

        lateinit var gattlink: GattlinkSession
        val dtlsTransport = QueueDatagramTransport(
            sendDatagram = { dtlsBytes ->
                val ipFrame = Ipv4UdpCodec.encodeUdpPacket(
                    payload = dtlsBytes,
                    srcIp = localIp.get(),
                    srcPort = localPort.get(),
                    dstIp = peerIp.get(),
                    dstPort = peerPort.get()
                )
                gattlink.sendData(ipFrame)
            }
        )

        gattlink = GattlinkSession(
            scope = scope,
            sendRawPacket = { raw -> txQueue.trySend(raw) },
            onSessionReady = {
                if (!readyDeferred.isCompleted) {
                    readyDeferred.complete(Unit)
                }
            },
            onDataReceived = { chunk ->
                assembler.feed(chunk) { udpPacket ->
                    peerIp.set(udpPacket.srcIp)
                    localIp.set(udpPacket.dstIp)
                    peerPort.set(udpPacket.srcPort)
                    localPort.set(udpPacket.dstPort)
                    dtlsTransport.offerIncoming(udpPacket.payload)
                }
            }
        ).apply {
            setMaxFragmentSize(currentFragmentSize)
        }

        activeGattlink = gattlink

        return try {
            log("Alarm attempt $attempt: Resetting Gattlink...")
            gattlink.reset()

            val gattlinkReady = withTimeoutOrNull(gattlinkReadyTimeoutMs) {
                readyDeferred.await()
                true
            } ?: false

            if (!gattlinkReady) {
                return Result.failure(IOException("Fitbit Air Gattlink handshake timed out"))
            }

            log("Alarm attempt $attempt: Starting DTLS 1.2 PSK server...")
            val dtlsSession = DtlsPskAcceptor.acceptWithBootstrapFallback(
                transport = dtlsTransport,
                totalTimeoutMs = dtlsHandshakeTimeoutMs
            )

            try {
                log("Alarm attempt $attempt: DTLS established, starting continuous vibration loop")
                onDtlsEstablished()
                onConnected()
                val coapClient = CoapClient.fromDtlsTransport(dtlsSession)
                val callerContext = kotlin.coroutines.coroutineContext
                FitbitHapticProtocol.runContinuousAlarmLoop(
                    coapClient = coapClient,
                    pulseIntervalMs = pulseIntervalMs,
                    isActive = { callerContext.isActive },
                    onPulseSent = onPulseSent
                )
                Result.success(Unit)
            } finally {
                try {
                    dtlsSession.close()
                } catch (_: Exception) {
                }
            }
        } catch (e: CancellationException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            dtlsTransport.close()
            gattlink.close()
            if (activeGattlink === gattlink) {
                activeGattlink = null
            }
        }
    }

    private suspend fun runSingleHapticAttempt(
        cadence: FitbitHapticProtocol.HapticCadence,
        attempt: Int
    ): Result<Unit> {
        val readyDeferred = CompletableDeferred<Unit>()
        val assembler = Ipv4UdpCodec.FrameAssembler()

        val peerIp = AtomicInteger(Ipv4UdpCodec.DEFAULT_NODE_IP)
        val localIp = AtomicInteger(Ipv4UdpCodec.DEFAULT_HUB_IP)
        val peerPort = AtomicInteger(Ipv4UdpCodec.DEFAULT_DTLS_PORT)
        val localPort = AtomicInteger(Ipv4UdpCodec.DEFAULT_DTLS_PORT)

        lateinit var gattlink: GattlinkSession
        val dtlsTransport = QueueDatagramTransport(
            sendDatagram = { dtlsBytes ->
                val ipFrame = Ipv4UdpCodec.encodeUdpPacket(
                    payload = dtlsBytes,
                    srcIp = localIp.get(),
                    srcPort = localPort.get(),
                    dstIp = peerIp.get(),
                    dstPort = peerPort.get()
                )
                gattlink.sendData(ipFrame)
            }
        )

        gattlink = GattlinkSession(
            scope = scope,
            sendRawPacket = { raw -> txQueue.trySend(raw) },
            onSessionReady = {
                if (!readyDeferred.isCompleted) {
                    readyDeferred.complete(Unit)
                }
            },
            onDataReceived = { chunk ->
                assembler.feed(chunk) { udpPacket ->
                    peerIp.set(udpPacket.srcIp)
                    localIp.set(udpPacket.dstIp)
                    peerPort.set(udpPacket.srcPort)
                    localPort.set(udpPacket.dstPort)
                    dtlsTransport.offerIncoming(udpPacket.payload)
                }
            }
        ).apply {
            setMaxFragmentSize(currentFragmentSize)
        }

        activeGattlink = gattlink

        return try {
            log("Attempt $attempt: Resetting Gattlink...")
            gattlink.reset()

            val gattlinkReady = withTimeoutOrNull(gattlinkReadyTimeoutMs) {
                readyDeferred.await()
                true
            } ?: false

            if (!gattlinkReady) {
                return Result.failure(IOException("Fitbit Air Gattlink handshake timed out"))
            }

            log("Attempt $attempt: Gattlink ready, starting DTLS 1.2 PSK server...")
            val dtlsSession = DtlsPskAcceptor.acceptWithBootstrapFallback(
                transport = dtlsTransport,
                totalTimeoutMs = dtlsHandshakeTimeoutMs
            )

            try {
                log("Attempt $attempt: DTLS established, executing ${cadence.displayName}...")
                onDtlsEstablished()
                val coapClient = CoapClient.fromDtlsTransport(dtlsSession)
                FitbitHapticProtocol.executeHapticAlert(coapClient, cadence)
                log("Attempt $attempt: Haptic alert confirmed & setting verified!")
                Result.success(Unit)
            } finally {
                try {
                    dtlsSession.close()
                } catch (_: Exception) {
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            dtlsTransport.close()
            gattlink.close()
            if (activeGattlink === gattlink) {
                activeGattlink = null
            }
        }
    }

    /**
     * Hands the shared BLE tracker channel cleanly back to Google Health:
     * resets Gattlink, refuses the band's next DTLS handshake so the band issues a fresh
     * Gattlink `Reset Request` (`0x80`), and immediately mutes TX so Google Health alone responds.
     */
    private suspend fun runGoogleHealthHandoff() {
        log("Handing tracker channel back to Google Health...")
        val readyDeferred = CompletableDeferred<Unit>()
        val remoteResetDeferred = CompletableDeferred<Unit>()
        val assembler = Ipv4UdpCodec.FrameAssembler()

        val peerIp = AtomicInteger(Ipv4UdpCodec.DEFAULT_NODE_IP)
        val localIp = AtomicInteger(Ipv4UdpCodec.DEFAULT_HUB_IP)
        val peerPort = AtomicInteger(Ipv4UdpCodec.DEFAULT_DTLS_PORT)
        val localPort = AtomicInteger(Ipv4UdpCodec.DEFAULT_DTLS_PORT)

        lateinit var handoffGattlink: GattlinkSession
        val handoffTransport = QueueDatagramTransport(
            sendDatagram = { dtlsBytes ->
                val ipFrame = Ipv4UdpCodec.encodeUdpPacket(
                    payload = dtlsBytes,
                    srcIp = localIp.get(),
                    srcPort = localPort.get(),
                    dstIp = peerIp.get(),
                    dstPort = peerPort.get()
                )
                handoffGattlink.sendData(ipFrame)
            }
        )

        handoffGattlink = GattlinkSession(
            scope = scope,
            sendRawPacket = { raw -> txQueue.trySend(raw) },
            onSessionReady = {
                if (!readyDeferred.isCompleted) {
                    readyDeferred.complete(Unit)
                }
            },
            onRemoteResetRequest = {
                // Immediately mute TX so Google Health alone answers the band's Reset Request
                handoffGattlink.muteTx()
                handoffTransport.close()
                if (!remoteResetDeferred.isCompleted) {
                    remoteResetDeferred.complete(Unit)
                }
            },
            onDataReceived = { chunk ->
                assembler.feed(chunk) { udpPacket ->
                    peerIp.set(udpPacket.srcIp)
                    localIp.set(udpPacket.dstIp)
                    peerPort.set(udpPacket.srcPort)
                    localPort.set(udpPacket.dstPort)
                    handoffTransport.offerIncoming(udpPacket.payload)
                }
            }
        ).apply {
            setMaxFragmentSize(currentFragmentSize)
        }

        activeGattlink = handoffGattlink

        try {
            handoffGattlink.reset()
            val ready = withTimeoutOrNull(2_000L) {
                readyDeferred.await()
                true
            } ?: false

            if (ready) {
                val refuseJob = scope.launch {
                    DtlsPskAcceptor.refuseHandshakeForHandoff(
                        transport = handoffTransport,
                        timeoutMs = 2_000L
                    )
                }
                withTimeoutOrNull(2_200L) {
                    remoteResetDeferred.await()
                }
                refuseJob.cancel()
            }
        } finally {
            handoffGattlink.muteTx()
            handoffTransport.close()
            handoffGattlink.close()
            if (activeGattlink === handoffGattlink) {
                activeGattlink = null
            }
        }
    }

    fun close() {
        activeGattlink?.close()
        activeGattlink = null
        txQueue.close()
        txPumpJob.cancel()
        scope.cancel()
    }
}
