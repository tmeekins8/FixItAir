package com.example.fixeditair.ble.fitbit

import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-Kotlin IPv4 + UDP frame codec compatible with Google Health / Fitbit Golden Gate
 * (`xp/protocols/gg_ipv4_protocol.c` and `xp/stack_builder/gg_stack_builder.c`).
 *
 * Supports:
 * - Outgoing uncompressed IPv4 + UDP serialization with RFC 791 IP checksum and RFC 768 UDP checksum.
 * - Incoming stream frame reassembly for BOTH standard uncompressed IPv4/UDP and Golden Gate
 *   header-compressed IPv4/UDP packets.
 */
object Ipv4UdpCodec {
    /** Default Hub (Phone) link-local address: 169.254.0.2 */
    const val DEFAULT_HUB_IP: Int = 0xA9FE0002.toInt()

    /** Default Node (Fitbit Air) link-local address: 169.254.0.3 */
    const val DEFAULT_NODE_IP: Int = 0xA9FE0003.toInt()

    /** Default Golden Gate DTLS UDP port (CoAPS). */
    const val DEFAULT_DTLS_PORT: Int = 5684

    const val DEFAULT_IP_MTU: Int = 1280

    private const val IPV4_MIN_HEADER_SIZE = 20
    private const val UDP_HEADER_SIZE = 8
    private const val PROTOCOL_ICMP = 1
    private const val PROTOCOL_TCP = 6
    private const val PROTOCOL_UDP = 17

    // Golden Gate compressed IPv4 header flags (`xp/protocols/gg_ipv4_protocol.c`)
    private const val COMPRESSED_FLAG_BYTE0 = 0x80
    private const val COMPRESSED_FIXED_SIZE = 6
    private const val FLAG_HAS_IHL = 0x0001
    private const val FLAG_HAS_DSCP = 0x0002
    private const val FLAG_HAS_ECN = 0x0004
    private const val FLAG_HAS_FLAGS = 0x0008
    private const val FLAG_HAS_FRAGMENT_OFFSET = 0x0010
    private const val FLAG_HAS_TTL = 0x0020
    private const val FLAG_PROTOCOL_MASK = 0x00C0
    private const val FLAG_PROTOCOL_TCP = 0x0000
    private const val FLAG_PROTOCOL_UDP = 0x0040
    private const val FLAG_PROTOCOL_ICMP = 0x0080
    private const val FLAG_HAS_SRC_ADDRESS = 0x0100
    private const val FLAG_HAS_DST_ADDRESS = 0x0200
    private const val FLAG_UDP_SRC_PORT_MASK = 0x0C00
    private const val FLAG_UDP_SRC_PORT_A = 0x0000
    private const val FLAG_UDP_SRC_PORT_B = 0x0400
    private const val FLAG_UDP_SRC_PORT_C = 0x0800
    private const val FLAG_UDP_DST_PORT_MASK = 0x3000
    private const val FLAG_UDP_DST_PORT_A = 0x0000
    private const val FLAG_UDP_DST_PORT_B = 0x1000
    private const val FLAG_UDP_DST_PORT_C = 0x2000
    private const val FLAG_UDP_HAS_LENGTH = 0x4000

    private val ipIdentificationCounter = AtomicInteger(1)

    data class UdpPacket(
        val srcIp: Int,
        val srcPort: Int,
        val dstIp: Int,
        val dstPort: Int,
        val payload: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is UdpPacket) return false
            return srcIp == other.srcIp &&
                srcPort == other.srcPort &&
                dstIp == other.dstIp &&
                dstPort == other.dstPort &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = srcIp
            result = 31 * result + srcPort
            result = 31 * result + dstIp
            result = 31 * result + dstPort
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    /**
     * Serializes a UDP datagram inside an uncompressed IPv4 packet.
     */
    fun encodeUdpPacket(
        payload: ByteArray,
        srcIp: Int = DEFAULT_HUB_IP,
        srcPort: Int = DEFAULT_DTLS_PORT,
        dstIp: Int = DEFAULT_NODE_IP,
        dstPort: Int = DEFAULT_DTLS_PORT
    ): ByteArray {
        val udpLength = UDP_HEADER_SIZE + payload.size
        val totalLength = IPV4_MIN_HEADER_SIZE + udpLength
        val out = ByteArray(totalLength)

        val id = ipIdentificationCounter.getAndIncrement() and 0xFFFF

        // IPv4 Header (20 bytes)
        out[0] = 0x45 // Version 4, IHL 5 (20 bytes)
        out[1] = 0x00 // DSCP/ECN
        writeUint16(out, 2, totalLength)
        writeUint16(out, 4, id)
        writeUint16(out, 6, 0) // Flags / Fragment offset
        out[8] = 64 // TTL
        out[9] = PROTOCOL_UDP.toByte()
        out[10] = 0 // Header checksum placeholder
        out[11] = 0
        writeUint32(out, 12, srcIp)
        writeUint32(out, 16, dstIp)

        val ipChecksum = computeOnesComplementChecksum(out, 0, IPV4_MIN_HEADER_SIZE)
        writeUint16(out, 10, ipChecksum)

        // UDP Header (8 bytes)
        val udpOffset = IPV4_MIN_HEADER_SIZE
        writeUint16(out, udpOffset, srcPort)
        writeUint16(out, udpOffset + 2, dstPort)
        writeUint16(out, udpOffset + 4, udpLength)
        out[udpOffset + 6] = 0 // UDP checksum placeholder
        out[udpOffset + 7] = 0

        System.arraycopy(payload, 0, out, udpOffset + UDP_HEADER_SIZE, payload.size)

        val udpChecksum = computeUdpChecksum(srcIp, dstIp, out, udpOffset, udpLength)
        writeUint16(out, udpOffset + 6, udpChecksum)

        return out
    }

    /**
     * Parses a complete framed IPv4 packet (either uncompressed or Golden Gate compressed)
     * and extracts its UDP datagram, or returns null if non-UDP / malformed.
     */
    fun decodeUdpPacket(
        frame: ByteArray,
        defaultSrcIp: Int = DEFAULT_NODE_IP,
        defaultDstIp: Int = DEFAULT_HUB_IP,
        defaultUdpPort: Int = DEFAULT_DTLS_PORT
    ): UdpPacket? {
        if (frame.size < COMPRESSED_FIXED_SIZE) return null

        val firstByte = frame[0].toInt() and 0xFF
        return if ((firstByte and COMPRESSED_FLAG_BYTE0) != 0) {
            decodeCompressedUdpPacket(frame, defaultSrcIp, defaultDstIp, defaultUdpPort)
        } else {
            decodeUncompressedUdpPacket(frame)
        }
    }

    private fun decodeUncompressedUdpPacket(frame: ByteArray): UdpPacket? {
        if (frame.size < IPV4_MIN_HEADER_SIZE + UDP_HEADER_SIZE) return null
        val version = (frame[0].toInt() and 0xF0) ushr 4
        if (version != 4) return null

        val ihlBytes = (frame[0].toInt() and 0x0F) * 4
        if (ihlBytes < IPV4_MIN_HEADER_SIZE || ihlBytes + UDP_HEADER_SIZE > frame.size) return null

        val totalLength = readUint16(frame, 2)
        if (totalLength < ihlBytes + UDP_HEADER_SIZE || totalLength > frame.size) return null

        val protocol = frame[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val srcIp = readUint32(frame, 12)
        val dstIp = readUint32(frame, 16)

        val srcPort = readUint16(frame, ihlBytes)
        val dstPort = readUint16(frame, ihlBytes + 2)
        val udpLength = readUint16(frame, ihlBytes + 4)

        val payloadStart = ihlBytes + UDP_HEADER_SIZE
        val payloadEnd = minOf(totalLength, ihlBytes + udpLength).coerceAtLeast(payloadStart)
        val payload = frame.copyOfRange(payloadStart, payloadEnd)

        return UdpPacket(
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            payload = payload
        )
    }

    private fun decodeCompressedUdpPacket(
        frame: ByteArray,
        defaultSrcIp: Int,
        defaultDstIp: Int,
        defaultUdpPort: Int
    ): UdpPacket? {
        if (frame.size < COMPRESSED_FIXED_SIZE) return null

        val flags = readUint16(frame, 0)
        val totalCompressedLen = readUint16(frame, 2)
        if (totalCompressedLen < COMPRESSED_FIXED_SIZE || totalCompressedLen > frame.size) return null

        val bits = BitReader(frame, COMPRESSED_FIXED_SIZE, totalCompressedLen - COMPRESSED_FIXED_SIZE)

        val ihl = if ((flags and FLAG_HAS_IHL) != 0) bits.read(4) else 5
        if ((flags and FLAG_HAS_DSCP) != 0) bits.read(6)
        if ((flags and FLAG_HAS_ECN) != 0) bits.read(2)
        if ((flags and FLAG_HAS_FLAGS) != 0) bits.read(3)
        if ((flags and FLAG_HAS_FRAGMENT_OFFSET) != 0) bits.read(13)
        if ((flags and FLAG_HAS_TTL) != 0) bits.read(8)

        val protocol = when (flags and FLAG_PROTOCOL_MASK) {
            FLAG_PROTOCOL_TCP -> PROTOCOL_TCP
            FLAG_PROTOCOL_UDP -> PROTOCOL_UDP
            FLAG_PROTOCOL_ICMP -> PROTOCOL_ICMP
            else -> bits.read(8)
        }

        val srcIp = if ((flags and FLAG_HAS_SRC_ADDRESS) != 0) bits.read(32) else defaultSrcIp
        val dstIp = if ((flags and FLAG_HAS_DST_ADDRESS) != 0) bits.read(32) else defaultDstIp

        if (ihl < 5) return null
        val optionBytes = (ihl - 5) * 4
        repeat(optionBytes) { bits.read(8) }

        if (protocol != PROTOCOL_UDP) return null

        val srcPort = when (flags and FLAG_UDP_SRC_PORT_MASK) {
            FLAG_UDP_SRC_PORT_A -> defaultUdpPort
            FLAG_UDP_SRC_PORT_B -> 0
            FLAG_UDP_SRC_PORT_C -> 0
            else -> bits.read(16)
        }
        val dstPort = when (flags and FLAG_UDP_DST_PORT_MASK) {
            FLAG_UDP_DST_PORT_A -> defaultUdpPort
            FLAG_UDP_DST_PORT_B -> 0
            FLAG_UDP_DST_PORT_C -> 0
            else -> bits.read(16)
        }
        if ((flags and FLAG_UDP_HAS_LENGTH) != 0) {
            bits.read(16)
        }

        if (bits.overflowed) return null

        val variableBytes = (bits.bitsRead + 7) / 8
        val compressedHeaderSize = COMPRESSED_FIXED_SIZE + variableBytes
        if (compressedHeaderSize > totalCompressedLen) return null

        val payload = frame.copyOfRange(compressedHeaderSize, totalCompressedLen)
        return UdpPacket(
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            payload = payload
        )
    }

    /**
     * Stateful byte-stream assembler that extracts complete IPv4 frames (uncompressed or
     * Golden Gate compressed) from an arbitrary Gattlink byte stream.
     */
    class FrameAssembler(
        private val maxPacketSize: Int = DEFAULT_IP_MTU + 64,
        private val defaultSrcIp: Int = DEFAULT_NODE_IP,
        private val defaultDstIp: Int = DEFAULT_HUB_IP,
        private val defaultUdpPort: Int = DEFAULT_DTLS_PORT
    ) {
        private val buffer = ByteArrayOutputStream()
        private var expectedFrameSize: Int = 0

        fun reset() {
            buffer.reset()
            expectedFrameSize = 0
        }

        /**
         * Feeds incoming bytes from Gattlink and invokes [onUdpPacket] for each complete
         * UDP packet assembled.
         */
        fun feed(chunk: ByteArray, onUdpPacket: (UdpPacket) -> Unit) {
            var offset = 0
            while (offset < chunk.size) {
                if (expectedFrameSize == 0) {
                    val neededForHeader = 4 - buffer.size()
                    val toCopy = minOf(neededForHeader, chunk.size - offset)
                    buffer.write(chunk, offset, toCopy)
                    offset += toCopy

                    if (buffer.size() < 4) {
                        return
                    }

                    val header = buffer.toByteArray()
                    val b0 = header[0].toInt() and 0xFF
                    val isCompressed = (b0 and COMPRESSED_FLAG_BYTE0) != 0
                    val isUncompressedV4 = ((b0 ushr 4) == 4) && ((b0 and 0x0F) >= 5)
                    val packetLen = readUint16(header, 2)
                    val minLen = if (isCompressed) COMPRESSED_FIXED_SIZE else IPV4_MIN_HEADER_SIZE

                    if ((!isCompressed && !isUncompressedV4) || packetLen < minLen || packetLen > maxPacketSize) {
                        // Resync by discarding the first byte
                        buffer.reset()
                        buffer.write(header, 1, 3)
                        expectedFrameSize = 0
                        continue
                    }

                    expectedFrameSize = packetLen
                }

                val remaining = expectedFrameSize - buffer.size()
                val toCopy = minOf(remaining, chunk.size - offset)
                buffer.write(chunk, offset, toCopy)
                offset += toCopy

                if (buffer.size() == expectedFrameSize) {
                    val frame = buffer.toByteArray()
                    buffer.reset()
                    expectedFrameSize = 0
                    decodeUdpPacket(frame, defaultSrcIp, defaultDstIp, defaultUdpPort)
                        ?.let(onUdpPacket)
                }
            }
        }
    }

    private class BitReader(
        private val data: ByteArray,
        private val startOffset: Int,
        private val length: Int
    ) {
        var bitsRead: Int = 0
            private set
        var overflowed: Boolean = false
            private set

        fun read(bitCount: Int): Int {
            if (bitsRead + bitCount > length * 8) {
                overflowed = true
                return 0
            }
            var value = 0
            repeat(bitCount) {
                val byteIndex = startOffset + (bitsRead ushr 3)
                val bitIndex = 7 - (bitsRead and 7)
                val bit = (data[byteIndex].toInt() ushr bitIndex) and 1
                value = (value shl 1) or bit
                bitsRead++
            }
            return value
        }
    }

    private fun computeOnesComplementChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }

    private fun computeUdpChecksum(
        srcIp: Int,
        dstIp: Int,
        packet: ByteArray,
        udpOffset: Int,
        udpLength: Int
    ): Int {
        var sum = 0
        // IPv4 pseudo-header
        sum += (srcIp ushr 16) and 0xFFFF
        sum += srcIp and 0xFFFF
        sum += (dstIp ushr 16) and 0xFFFF
        sum += dstIp and 0xFFFF
        sum += PROTOCOL_UDP
        sum += udpLength

        var i = udpOffset
        val end = udpOffset + udpLength
        while (i + 1 < end) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val result = sum.inv() and 0xFFFF
        return if (result == 0) 0xFFFF else result
    }

    private fun readUint16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun readUint32(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
            ((buf[offset + 1].toInt() and 0xFF) shl 16) or
            ((buf[offset + 2].toInt() and 0xFF) shl 8) or
            (buf[offset + 3].toInt() and 0xFF)

    private fun writeUint16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeUint32(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (value and 0xFF).toByte()
    }
}
