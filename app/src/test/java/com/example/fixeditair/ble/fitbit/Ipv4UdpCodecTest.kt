package com.example.fixeditair.ble.fitbit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class Ipv4UdpCodecTest {

    @Test
    fun encodeAndDecodeUncompressedUdpPacket_roundTripsAccurately() {
        val payload = "hello fitbit air dtls".toByteArray(Charsets.UTF_8)
        val ipFrame = Ipv4UdpCodec.encodeUdpPacket(
            payload = payload,
            srcIp = Ipv4UdpCodec.DEFAULT_HUB_IP,
            srcPort = 5684,
            dstIp = Ipv4UdpCodec.DEFAULT_NODE_IP,
            dstPort = 5684
        )

        val decoded = Ipv4UdpCodec.decodeUdpPacket(ipFrame)
        assertNotNull(decoded)
        assertEquals(Ipv4UdpCodec.DEFAULT_HUB_IP, decoded!!.srcIp)
        assertEquals(5684, decoded.srcPort)
        assertEquals(Ipv4UdpCodec.DEFAULT_NODE_IP, decoded.dstIp)
        assertEquals(5684, decoded.dstPort)
        assertArrayEquals(payload, decoded.payload)
    }

    @Test
    fun decodeCompressedGoldenGateUdpPacket_usesDefaultIpsAndPort5684() {
        // Golden Gate compressed header:
        // flags = 0x8040 (COMPRESSED=0x8000 | PROTOCOL_UDP=0x0040 | SRC_PORT_A=0 | DST_PORT_A=0)
        // totalLen = 6 + payload.size
        // identification = 0x0001
        val payload = byteArrayOf(0x16, 0xFE.toByte(), 0xFD.toByte(), 0x00, 0x01)
        val totalLen = 6 + payload.size
        val compressedFrame = byteArrayOf(
            0x80.toByte(), 0x40,
            ((totalLen ushr 8) and 0xFF).toByte(), (totalLen and 0xFF).toByte(),
            0x00, 0x01,
            *payload
        )

        val decoded = Ipv4UdpCodec.decodeUdpPacket(compressedFrame)
        assertNotNull(decoded)
        assertEquals(Ipv4UdpCodec.DEFAULT_NODE_IP, decoded!!.srcIp)
        assertEquals(Ipv4UdpCodec.DEFAULT_HUB_IP, decoded.dstIp)
        assertEquals(Ipv4UdpCodec.DEFAULT_DTLS_PORT, decoded.srcPort)
        assertEquals(Ipv4UdpCodec.DEFAULT_DTLS_PORT, decoded.dstPort)
        assertArrayEquals(payload, decoded.payload)
    }

    @Test
    fun frameAssembler_reassemblesMultiplePacketsAcrossArbitraryChunks() {
        val p1 = Ipv4UdpCodec.encodeUdpPacket(byteArrayOf(1, 2, 3, 4, 5))
        val p2 = Ipv4UdpCodec.encodeUdpPacket(byteArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1))
        val stream = p1 + p2

        val assembler = Ipv4UdpCodec.FrameAssembler()
        val received = mutableListOf<Ipv4UdpCodec.UdpPacket>()

        // Feed in awkward 7-byte slices
        var idx = 0
        while (idx < stream.size) {
            val end = minOf(idx + 7, stream.size)
            assembler.feed(stream.copyOfRange(idx, end)) { received.add(it) }
            idx = end
        }

        assertEquals(2, received.size)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), received[0].payload)
        assertArrayEquals(byteArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1), received[1].payload)
    }
}
