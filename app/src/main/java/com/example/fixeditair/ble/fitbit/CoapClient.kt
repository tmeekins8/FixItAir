package com.example.fixeditair.ble.fitbit

import org.bouncycastle.tls.DTLSTransport
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal RFC 7252 CoAP client for sending confirmable (CON) requests over DTLS to Fitbit Air.
 */
class CoapClient(
    private val sendPacket: (ByteArray) -> Unit,
    private val receivePacket: (timeoutMs: Int) -> ByteArray?
) {
    companion object {
        const val TYPE_CON = 0
        const val TYPE_NON = 1
        const val TYPE_ACK = 2
        const val TYPE_RST = 3

        const val CODE_EMPTY = 0x00
        const val CODE_GET = 0x01
        const val CODE_POST = 0x02
        const val CODE_PUT = 0x03
        const val CODE_DELETE = 0x04

        const val OPTION_URI_PATH = 11
        private const val PAYLOAD_MARKER = 0xFF

        fun fromDtlsTransport(transport: DTLSTransport): CoapClient {
            val rxBuf = ByteArray(transport.receiveLimit.coerceAtLeast(1500))
            return CoapClient(
                sendPacket = { bytes ->
                    transport.send(bytes, 0, bytes.size)
                },
                receivePacket = { timeoutMs ->
                    val read = transport.receive(rxBuf, 0, rxBuf.size, timeoutMs)
                    if (read > 0) rxBuf.copyOf(read) else null
                }
            )
        }

        fun encodeRequest(
            code: Int,
            uriPath: String,
            payload: ByteArray,
            messageId: Int,
            token: ByteArray,
            type: Int = TYPE_CON
        ): ByteArray {
            require(token.size in 0..8) { "CoAP token length must be 0..8" }

            val out = ByteArrayOutputStream(32 + payload.size)
            // Byte 0: Version(1) << 6 | Type << 4 | TKL
            out.write((1 shl 6) or ((type and 0x03) shl 4) or (token.size and 0x0F))
            out.write(code and 0xFF)
            out.write((messageId ushr 8) and 0xFF)
            out.write(messageId and 0xFF)
            out.write(token)

            // Encode Uri-Path segments (Option 11)
            val segments = uriPath.trim('/').split('/').filter { it.isNotEmpty() }
            var lastOptionNumber = 0
            for (segment in segments) {
                val segBytes = segment.toByteArray(Charsets.UTF_8)
                val delta = OPTION_URI_PATH - lastOptionNumber
                writeOption(out, delta, segBytes)
                lastOptionNumber = OPTION_URI_PATH
            }

            if (payload.isNotEmpty()) {
                out.write(PAYLOAD_MARKER)
                out.write(payload)
            }
            return out.toByteArray()
        }

        fun encodeEmptyAck(messageId: Int): ByteArray = byteArrayOf(
            ((1 shl 6) or (TYPE_ACK shl 4)).toByte(),
            CODE_EMPTY.toByte(),
            ((messageId ushr 8) and 0xFF).toByte(),
            (messageId and 0xFF).toByte()
        )

        fun decodeMessage(bytes: ByteArray): CoapMessage? {
            if (bytes.size < 4) return null
            val b0 = bytes[0].toInt() and 0xFF
            val version = (b0 ushr 6) and 0x03
            if (version != 1) return null

            val type = (b0 ushr 4) and 0x03
            val tokenLen = b0 and 0x0F
            if (tokenLen > 8 || bytes.size < 4 + tokenLen) return null

            val code = bytes[1].toInt() and 0xFF
            val messageId = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
            val token = bytes.copyOfRange(4, 4 + tokenLen)

            var offset = 4 + tokenLen
            var payload = ByteArray(0)
            while (offset < bytes.size) {
                val marker = bytes[offset].toInt() and 0xFF
                if (marker == PAYLOAD_MARKER) {
                    payload = bytes.copyOfRange(offset + 1, bytes.size)
                    break
                }
                offset++
                val deltaNibble = (marker ushr 4) and 0x0F
                val lenNibble = marker and 0x0F

                when (deltaNibble) {
                    13 -> offset += 1
                    14 -> offset += 2
                    15 -> return null
                }
                val optLen = when (lenNibble) {
                    13 -> {
                        if (offset >= bytes.size) return null
                        13 + (bytes[offset++].toInt() and 0xFF)
                    }
                    14 -> {
                        if (offset + 1 >= bytes.size) return null
                        val ext = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
                        offset += 2
                        269 + ext
                    }
                    15 -> return null
                    else -> lenNibble
                }
                if (offset + optLen > bytes.size) return null
                offset += optLen
            }

            return CoapMessage(
                type = type,
                code = code,
                messageId = messageId,
                token = token,
                payload = payload
            )
        }

        private fun writeOption(out: ByteArrayOutputStream, delta: Int, value: ByteArray) {
            val deltaNibble = encodeExtNibble(delta)
            val lenNibble = encodeExtNibble(value.size)
            out.write((deltaNibble shl 4) or lenNibble)
            writeExtValue(out, delta)
            writeExtValue(out, value.size)
            out.write(value)
        }

        private fun encodeExtNibble(v: Int): Int = when {
            v < 13 -> v
            v < 269 -> 13
            else -> 14
        }

        private fun writeExtValue(out: ByteArrayOutputStream, v: Int) {
            when {
                v < 13 -> Unit
                v < 269 -> out.write(v - 13)
                else -> {
                    val ext = v - 269
                    out.write((ext ushr 8) and 0xFF)
                    out.write(ext and 0xFF)
                }
            }
        }
    }

    data class CoapMessage(
        val type: Int,
        val code: Int,
        val messageId: Int,
        val token: ByteArray,
        val payload: ByteArray
    ) {
        val codeClass: Int get() = (code ushr 5) and 0x07
        val codeDetail: Int get() = code and 0x1F
        val isSuccess: Boolean get() = codeClass == 2
        val codeString: String get() = "$codeClass.${codeDetail.toString().padStart(2, '0')}"

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is CoapMessage) return false
            return type == other.type &&
                code == other.code &&
                messageId == other.messageId &&
                token.contentEquals(other.token) &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = type
            result = 31 * result + code
            result = 31 * result + messageId
            result = 31 * result + token.contentHashCode()
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    private val random = SecureRandom()
    private val nextMessageId = AtomicInteger(random.nextInt(0x10000))

    /**
     * Sends a Confirmable CoAP request and waits for the matching response (piggybacked ACK or
     * separate CON/NON response), retransmitting on timeout if not yet ACKed.
     */
    @Throws(IOException::class)
    fun sendRequest(
        code: Int,
        uriPath: String,
        payload: ByteArray,
        timeoutMs: Long = 5_000L,
        retransmitIntervalMs: Long = 1_500L
    ): CoapMessage {
        val msgId = nextMessageId.getAndIncrement() and 0xFFFF
        val token = ByteArray(4).also { random.nextBytes(it) }
        val requestBytes = encodeRequest(
            code = code,
            uriPath = uriPath,
            payload = payload,
            messageId = msgId,
            token = token,
            type = TYPE_CON
        )

        val deadline = System.currentTimeMillis() + timeoutMs
        var nextRetransmitAt = System.currentTimeMillis() + retransmitIntervalMs
        var ackReceived = false

        sendPacket(requestBytes)

        while (true) {
            val now = System.currentTimeMillis()
            val remaining = deadline - now
            if (remaining <= 0) {
                throw SocketTimeoutException("CoAP $uriPath timed out after ${timeoutMs}ms")
            }

            if (!ackReceived && now >= nextRetransmitAt) {
                sendPacket(requestBytes)
                nextRetransmitAt = now + retransmitIntervalMs
            }

            val waitSlice = if (!ackReceived) {
                minOf(remaining, (nextRetransmitAt - now).coerceAtLeast(50L))
            } else {
                remaining
            }.toInt().coerceAtLeast(1)

            val raw = receivePacket(waitSlice) ?: continue
            val msg = decodeMessage(raw) ?: continue

            if (msg.type == TYPE_RST && msg.messageId == msgId) {
                throw IOException("CoAP request reset by Fitbit Air (mid=$msgId)")
            }

            // Piggybacked ACK response
            if (msg.type == TYPE_ACK && msg.messageId == msgId) {
                if (msg.code == CODE_EMPTY) {
                    // Empty ACK -> separate response will follow with matching token
                    ackReceived = true
                    continue
                }
                if (msg.token.contentEquals(token) || msg.token.isEmpty()) {
                    return msg
                }
            }

            // Separate CON/NON response with matching token
            if ((msg.type == TYPE_CON || msg.type == TYPE_NON) && msg.token.contentEquals(token)) {
                if (msg.type == TYPE_CON) {
                    sendPacket(encodeEmptyAck(msg.messageId))
                }
                return msg
            }
        }
    }
}
