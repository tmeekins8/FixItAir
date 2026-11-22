package com.example.fixeditair.ble.fitbit

import org.bouncycastle.tls.AlertDescription
import org.bouncycastle.tls.CipherSuite
import org.bouncycastle.tls.DTLSServerProtocol
import org.bouncycastle.tls.DTLSTransport
import org.bouncycastle.tls.DatagramTransport
import org.bouncycastle.tls.PSKTlsServer
import org.bouncycastle.tls.ProtocolVersion
import org.bouncycastle.tls.TlsFatalAlert
import org.bouncycastle.tls.TlsPSKIdentityManager
import org.bouncycastle.tls.TlsUtils
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-Kotlin / BouncyCastle DTLS 1.2 PSK Server matching Google Health Golden Gate's
 * Hub configuration (`jni_gg_stackbuilder.cpp` + `BootstrapTlsKeyResolver.kt`).
 *
 * Key Fitbit Air protocol invariants:
 * - Phone acts as DTLS **Server** (Hub); Fitbit Air acts as DTLS **Client** (Node).
 * - DTLS cookies (`HelloVerifyRequest`) MUST be disabled (`verifyRequests = false`).
 * - Golden Gate cipher suites:
 *   1. `TLS_PSK_WITH_AES_128_CCM` (0xC0A4)
 *   2. `TLS_PSK_WITH_AES_128_GCM_SHA256` (0x00A8)
 *   3. `TLS_ECDHE_PSK_WITH_AES_128_CBC_SHA256` (0xC037)
 * - When connecting after a Gattlink reset, Fitbit Air first offers its paired Google Health
 *   identity; returning `null` triggers an `unknown_psk_identity` alert, causing the Air to
 *   immediately retry with the public `"BOOTSTRAP"` PSK.
 */
object DtlsPskCredentials {
    val BOOTSTRAP_IDENTITY: ByteArray = "BOOTSTRAP".toByteArray(Charsets.US_ASCII)
    val BOOTSTRAP_KEY: ByteArray = byteArrayOf(
        0x81.toByte(), 0x06, 0x54, 0xE3.toByte(),
        0x36, 0xAD.toByte(), 0xCA.toByte(), 0xB0.toByte(),
        0xA0.toByte(), 0x3C, 0x60, 0xF7.toByte(),
        0x4A, 0xA0.toByte(), 0xB6.toByte(), 0xFB.toByte()
    )

    val HELLO_IDENTITY: ByteArray = "hello".toByteArray(Charsets.US_ASCII)
    val HELLO_KEY: ByteArray = byteArrayOf(
        0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
        0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F
    )

    /** Resolves BOOTSTRAP and hello PSKs; rejects unknown/paired identities so Air falls back to BOOTSTRAP. */
    fun bootstrapIdentityManager(): TlsPSKIdentityManager = object : TlsPSKIdentityManager {
        override fun getHint(): ByteArray? = null

        override fun getPSK(identity: ByteArray?): ByteArray? {
            if (identity == null) return null
            return when {
                identity.contentEquals(BOOTSTRAP_IDENTITY) -> BOOTSTRAP_KEY.copyOf()
                identity.contentEquals(HELLO_IDENTITY) -> HELLO_KEY.copyOf()
                else -> null
            }
        }
    }

    /**
     * Refuses all PSK identities (including BOOTSTRAP) to trigger an immediate Gattlink reset
     * by the Fitbit Air, handing the BLE channel cleanly back to Google Health.
     */
    fun refusingIdentityManager(): TlsPSKIdentityManager = object : TlsPSKIdentityManager {
        override fun getHint(): ByteArray? = null
        override fun getPSK(identity: ByteArray?): ByteArray? = null
    }
}

/**
 * In-memory [DatagramTransport] bridging BouncyCastle DTLS to [Ipv4UdpCodec] / [GattlinkSession].
 */
class QueueDatagramTransport(
    private val sendDatagram: (ByteArray) -> Unit,
    private val receiveLimitBytes: Int = Ipv4UdpCodec.DEFAULT_IP_MTU - 28,
    private val sendLimitBytes: Int = Ipv4UdpCodec.DEFAULT_IP_MTU - 28
) : DatagramTransport {

    private val incomingQueue = LinkedBlockingQueue<ByteArray>()
    private val closed = AtomicBoolean(false)

    fun offerIncoming(datagram: ByteArray) {
        if (!closed.get()) {
            incomingQueue.offer(datagram)
        }
    }

    fun clearIncoming() {
        incomingQueue.clear()
    }

    override fun getReceiveLimit(): Int = receiveLimitBytes

    override fun getSendLimit(): Int = sendLimitBytes

    @Throws(IOException::class)
    override fun receive(buf: ByteArray, off: Int, len: Int, waitMillis: Int): Int {
        if (closed.get()) throw IOException("DTLS transport closed")
        val packet = try {
            if (waitMillis <= 0) {
                incomingQueue.poll()
            } else {
                incomingQueue.poll(waitMillis.toLong(), TimeUnit.MILLISECONDS)
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("DTLS receive interrupted")
        }

        if (closed.get()) throw IOException("DTLS transport closed")
        if (packet == null) return -1

        val copyLen = minOf(len, packet.size)
        System.arraycopy(packet, 0, buf, off, copyLen)
        return copyLen
    }

    @Throws(IOException::class)
    override fun send(buf: ByteArray, off: Int, len: Int) {
        if (closed.get()) throw IOException("DTLS transport closed")
        val copy = buf.copyOfRange(off, off + len)
        sendDatagram(copy)
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            incomingQueue.clear()
        }
    }

    /**
     * Returns a [DatagramTransport] delegating to this transport whose [close] is a no-op.
     *
     * BouncyCastle's [DTLSServerProtocol.accept] closes the passed [DatagramTransport] whenever
     * it sends a fatal alert (such as `unknown_psk_identity` for the Fitbit Air's initial paired
     * identity). Using a non-closing view during handshake retry keeps the underlying Gattlink/UDP
     * queue open for the band's immediate `"BOOTSTRAP"` retry.
     */
    fun nonClosingView(): DatagramTransport = object : DatagramTransport {
        override fun getReceiveLimit(): Int = this@QueueDatagramTransport.receiveLimit
        override fun getSendLimit(): Int = this@QueueDatagramTransport.sendLimit
        override fun receive(buf: ByteArray, off: Int, len: Int, waitMillis: Int): Int =
            this@QueueDatagramTransport.receive(buf, off, len, waitMillis)
        override fun send(buf: ByteArray, off: Int, len: Int) =
            this@QueueDatagramTransport.send(buf, off, len)
        override fun close() {
            // Intentionally keep underlying QueueDatagramTransport open across PSK identity fallback
        }
    }
}

/**
 * Custom [PSKTlsServer] configured for DTLS 1.2 and Fitbit Golden Gate cipher suites.
 */
class FitbitPskTlsServer(
    pskIdentityManager: TlsPSKIdentityManager,
    private val handshakeTimeoutMillis: Int = 10_000,
    private val handshakeResendMillis: Int = 1_000,
    secureRandom: SecureRandom = SecureRandom()
) : PSKTlsServer(BcTlsCrypto(secureRandom), pskIdentityManager) {

    companion object {
        private val GOLDEN_GATE_CIPHER_SUITES = intArrayOf(
            CipherSuite.TLS_PSK_WITH_AES_128_CCM,
            CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_PSK_WITH_AES_128_CBC_SHA256,
            CipherSuite.TLS_PSK_WITH_AES_128_CCM_8,
            CipherSuite.TLS_PSK_WITH_AES_128_CBC_SHA256
        )
    }

    override fun getSupportedVersions(): Array<ProtocolVersion> = ProtocolVersion.DTLSv12.only()

    override fun getSupportedCipherSuites(): IntArray =
        TlsUtils.getSupportedCipherSuites(crypto, GOLDEN_GATE_CIPHER_SUITES)

    override fun getHandshakeTimeoutMillis(): Int = handshakeTimeoutMillis

    override fun getHandshakeResendTimeMillis(): Int = handshakeResendMillis

    override fun requiresCloseNotify(): Boolean = false

    override fun notifySecureRenegotiation(secureRenegotiation: Boolean) {
        // Embedded mbedTLS peers on Fitbit wearables may omit renegotiation_info.
    }
}

/**
 * Accepts a DTLS 1.2 PSK connection from Fitbit Air on [transport].
 *
 * Automatically handles the Air's initial attempt with its paired Google Health identity:
 * when the server raises `unknown_psk_identity`, it loops to accept the Air's immediate
 * fallback handshake using `"BOOTSTRAP"`.
 */
object DtlsPskAcceptor {

    @Throws(IOException::class)
    fun acceptWithBootstrapFallback(
        transport: QueueDatagramTransport,
        pskIdentityManager: TlsPSKIdentityManager = DtlsPskCredentials.bootstrapIdentityManager(),
        totalTimeoutMs: Long = 12_000L,
        maxIdentityRetries: Int = 3
    ): DTLSTransport {
        val deadlineMs = System.currentTimeMillis() + totalTimeoutMs
        var attempts = 0
        var lastError: IOException? = null

        while (attempts <= maxIdentityRetries) {
            val remainingMs = (deadlineMs - System.currentTimeMillis()).toInt()
            if (remainingMs <= 0) {
                throw lastError ?: SocketTimeoutException("DTLS handshake timed out")
            }

            val protocol = DTLSServerProtocol().apply {
                verifyRequests = false
            }
            val server = FitbitPskTlsServer(
                pskIdentityManager = pskIdentityManager,
                handshakeTimeoutMillis = remainingMs.coerceAtLeast(1000)
            )

            try {
                return protocol.accept(server, transport.nonClosingView())
            } catch (alert: TlsFatalAlert) {
                lastError = alert
                if (alert.alertDescription == AlertDescription.unknown_psk_identity && attempts < maxIdentityRetries) {
                    // Air tried its paired identity first and will immediately send a fresh
                    // ClientHello using the BOOTSTRAP PSK.
                    attempts++
                    continue
                }
                throw alert
            }
        }

        throw lastError ?: IOException("DTLS handshake failed after $maxIdentityRetries retries")
    }

    /**
     * Runs a refusing DTLS server loop to reject BOTH the Fitbit Air's paired identity and its
     * fallback `"BOOTSTRAP"` attempt with `unknown_psk_identity`, prompting the band to reset
     * Gattlink so Google Health can immediately reclaim the session.
     */
    fun refuseHandshakeForHandoff(
        transport: QueueDatagramTransport,
        timeoutMs: Long = 2_500L,
        maxRefusals: Int = 3
    ) {
        val deadlineMs = System.currentTimeMillis() + timeoutMs
        var refusals = 0
        while (refusals < maxRefusals) {
            val remainingMs = (deadlineMs - System.currentTimeMillis()).toInt()
            if (remainingMs <= 0) break

            val protocol = DTLSServerProtocol().apply {
                verifyRequests = false
            }
            val server = FitbitPskTlsServer(
                pskIdentityManager = DtlsPskCredentials.refusingIdentityManager(),
                handshakeTimeoutMillis = remainingMs.coerceAtLeast(300)
            )
            try {
                protocol.accept(server, transport.nonClosingView()).close()
                break
            } catch (alert: TlsFatalAlert) {
                if (alert.alertDescription == AlertDescription.unknown_psk_identity) {
                    refusals++
                    continue
                }
                break
            } catch (_: Exception) {
                // Transport closed (e.g. Air sent Gattlink Reset Request) or timed out
                break
            }
        }
    }
}
