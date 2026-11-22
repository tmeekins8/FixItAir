package com.example.fixeditair.ble.fitbit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.bouncycastle.tls.BasicTlsPSKIdentity
import org.bouncycastle.tls.CipherSuite
import org.bouncycastle.tls.DTLSClientProtocol
import org.bouncycastle.tls.PSKTlsClient
import org.bouncycastle.tls.ProtocolVersion
import org.bouncycastle.tls.TlsUtils
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Full-stack JVM loopback test simulating a real Google Fitbit Air band (Gattlink + IPv4/UDP +
 * DTLS 1.2 PSK Client with paired-identity-then-BOOTSTRAP fallback + CoAP `/settings` server)
 * talking to [FitbitGoldenGateClient].
 */
class FitbitGoldenGateEndToEndTest {

    private class SimulatedFitbitAirDtlsClient(
        identity: ByteArray,
        psk: ByteArray
    ) : PSKTlsClient(BcTlsCrypto(SecureRandom()), BasicTlsPSKIdentity(identity, psk)) {
        override fun getSupportedVersions(): Array<ProtocolVersion> = ProtocolVersion.DTLSv12.only()

        override fun getSupportedCipherSuites(): IntArray = TlsUtils.getSupportedCipherSuites(
            crypto,
            intArrayOf(
                CipherSuite.TLS_PSK_WITH_AES_128_CCM,
                CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256
            )
        )

        override fun requiresCloseNotify(): Boolean = false

        override fun notifySecureRenegotiation(secureRenegotiation: Boolean) {}
    }

    @Test
    fun fullGoldenGateStack_pairedFallbackToBootstrap_vibratesAndRestoresSettings() = runBlocking {
        val bandScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val bandIntensity = AtomicReference(FitbitHapticProtocol.HapticIntensity.HIGH)
        val recordedSettingsWrites = CopyOnWriteArrayList<FitbitHapticProtocol.HapticIntensity>()
        val dtlsEstablished = AtomicBoolean(false)
        val handoffResetSentByBand = CountDownLatch(1)

        lateinit var phoneClient: FitbitGoldenGateClient
        lateinit var bandGattlink: GattlinkSession

        val bandAssembler = Ipv4UdpCodec.FrameAssembler(
            defaultSrcIp = Ipv4UdpCodec.DEFAULT_HUB_IP,
            defaultDstIp = Ipv4UdpCodec.DEFAULT_NODE_IP
        )
        val bandUdpTransport = AtomicReference<QueueDatagramTransport?>(null)
        val bandSessionCount = java.util.concurrent.atomic.AtomicInteger(0)

        fun startBandDtlsWorker(sessionNumber: Int) {
            val transport = QueueDatagramTransport(
                sendDatagram = { dtlsBytes ->
                    val frame = Ipv4UdpCodec.encodeUdpPacket(
                        payload = dtlsBytes,
                        srcIp = Ipv4UdpCodec.DEFAULT_NODE_IP,
                        srcPort = Ipv4UdpCodec.DEFAULT_DTLS_PORT,
                        dstIp = Ipv4UdpCodec.DEFAULT_HUB_IP,
                        dstPort = Ipv4UdpCodec.DEFAULT_DTLS_PORT
                    )
                    bandGattlink.sendData(frame)
                }
            )
            bandUdpTransport.getAndSet(transport)?.close()

            Thread {
                try {
                    // 1. Just like real Fitbit Air firmware, first attempt paired Google Health PSK
                    val pairedFailed = try {
                        DTLSClientProtocol().connect(
                            SimulatedFitbitAirDtlsClient(
                                "PAIRED_GOOGLE_HEALTH_ID".toByteArray(),
                                ByteArray(16) { 0x42 }
                            ),
                            transport.nonClosingView()
                        ).close()
                        false
                    } catch (_: Exception) {
                        true
                    }
                    assertTrue("Paired identity should be refused by FixIt Air", pairedFailed)

                    // 2. Fallback to BOOTSTRAP PSK
                    val dtls = try {
                        DTLSClientProtocol().connect(
                            SimulatedFitbitAirDtlsClient(
                                DtlsPskCredentials.BOOTSTRAP_IDENTITY,
                                DtlsPskCredentials.BOOTSTRAP_KEY
                            ),
                            transport.nonClosingView()
                        )
                    } catch (_: Exception) {
                        // On session 2 (handoff), FixIt Air refuses BOOTSTRAP too -> band resets Gattlink!
                        if (sessionNumber >= 2) {
                            bandGattlink.reset()
                            handoffResetSentByBand.countDown()
                        }
                        return@Thread
                    }

                    // 3. Serve CoAP /settings requests on the band
                    val buf = ByteArray(1500)
                    while (true) {
                        val read = dtls.receive(buf, 0, buf.size, 3_000)
                        if (read <= 0) break
                        val req = CoapClient.decodeMessage(buf.copyOf(read)) ?: continue
                        val respPayload = when (req.code) {
                            CoapClient.CODE_PUT ->
                                FitbitHapticProtocol.encodeSingleSetting(bandIntensity.get())
                            CoapClient.CODE_POST -> {
                                var off = 0
                                while (off + 6 <= req.payload.size) {
                                    val next = FitbitHapticProtocol.parseHapticIntensity(
                                        req.payload.copyOfRange(off, off + 6)
                                    )!!
                                    if (next != bandIntensity.get()) {
                                        bandIntensity.set(next)
                                        recordedSettingsWrites.add(next)
                                    }
                                    off += 6
                                }
                                byteArrayOf()
                            }
                            else -> byteArrayOf()
                        }
                        val ack = byteArrayOf(
                            ((1 shl 6) or (CoapClient.TYPE_ACK shl 4) or req.token.size).toByte(),
                            0x44,
                            ((req.messageId ushr 8) and 0xFF).toByte(),
                            (req.messageId and 0xFF).toByte(),
                            *req.token,
                            *(if (respPayload.isNotEmpty()) byteArrayOf(0xFF.toByte()) + respPayload else byteArrayOf())
                        )
                        dtls.send(ack, 0, ack.size)
                    }
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                start()
            }
        }

        bandGattlink = GattlinkSession(
            scope = bandScope,
            sendRawPacket = { raw -> phoneClient.onRxNotification(raw) },
            onSessionReady = {
                bandAssembler.reset()
                startBandDtlsWorker(bandSessionCount.incrementAndGet())
            },
            onDataReceived = { chunk ->
                bandAssembler.feed(chunk) { udp ->
                    bandUdpTransport.get()?.offerIncoming(udp.payload)
                }
            }
        ).apply { setMaxFragmentSize(244) }

        phoneClient = FitbitGoldenGateClient(
            sendTxPacket = { raw ->
                bandGattlink.onRawPacketReceived(raw)
                true
            },
            onDtlsEstablished = { dtlsEstablished.set(true) },
            maxFragmentSize = 244,
            passiveObserveMs = 0L,
            performHandoff = true
        )

        try {
            val result = phoneClient.executeHaptic(FitbitHapticProtocol.HapticCadence.DOUBLE_PULSE)

            assertTrue("End-to-end haptic execution should succeed: ${result.exceptionOrNull()}", result.isSuccess)
            assertTrue("DTLS callback should fire", dtlsEstablished.get())
            assertEquals(
                listOf(
                    FitbitHapticProtocol.HapticIntensity.LOW,
                    FitbitHapticProtocol.HapticIntensity.HIGH
                ),
                recordedSettingsWrites
            )
            assertEquals(FitbitHapticProtocol.HapticIntensity.HIGH, bandIntensity.get())
            assertTrue(
                "Band should initiate Reset Request during Google Health handoff",
                handoffResetSentByBand.await(3, TimeUnit.SECONDS)
            )
        } finally {
            bandUdpTransport.get()?.close()
            bandGattlink.close()
            phoneClient.close()
            bandScope.cancel()
        }
    }
}
