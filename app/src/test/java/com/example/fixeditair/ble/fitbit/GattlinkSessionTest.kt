package com.example.fixeditair.ble.fitbit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GattlinkSessionTest {

    @Test
    fun resetHandshake_negotiatesWindowsAndTransitionsBothSidesToReady() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var hubReady = false
            var nodeReady = false
            lateinit var hub: GattlinkSession
            lateinit var node: GattlinkSession

            hub = GattlinkSession(
                scope = scope,
                sendRawPacket = { pkt -> node.onRawPacketReceived(pkt) },
                onSessionReady = { hubReady = true },
                desiredMaxRxWindow = 8,
                desiredMaxTxWindow = 8
            )
            node = GattlinkSession(
                scope = scope,
                sendRawPacket = { pkt -> hub.onRawPacketReceived(pkt) },
                onSessionReady = { nodeReady = true },
                desiredMaxRxWindow = 4,
                desiredMaxTxWindow = 6
            )

            hub.reset()

            assertTrue("Hub should reach READY", hubReady)
            assertTrue("Node should reach READY", nodeReady)
            assertEquals(GattlinkSession.State.READY, hub.state)
            assertEquals(GattlinkSession.State.READY, node.state)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun largePayload_fragmentsAcrossSmallMtuAndReassemblesInOrder() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val receivedByNode = ByteArrayOutputStream()
            val receivedByHub = ByteArrayOutputStream()
            val hubToNode = ByteArray(900) { idx -> (idx * 37 and 0xFF).toByte() }
            val nodeToHub = ByteArray(700) { idx -> ((idx * 19 + 5) and 0xFF).toByte() }
            val nodeDone = CountDownLatch(1)
            val hubDone = CountDownLatch(1)

            val hubToNodeQueue = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
            val nodeToHubQueue = java.util.concurrent.LinkedBlockingQueue<ByteArray>()

            lateinit var hub: GattlinkSession
            lateinit var node: GattlinkSession

            hub = GattlinkSession(
                scope = scope,
                sendRawPacket = { pkt -> hubToNodeQueue.offer(pkt) },
                onDataReceived = {
                    receivedByHub.write(it)
                    if (receivedByHub.size() >= nodeToHub.size) hubDone.countDown()
                },
                desiredMaxRxWindow = 8,
                desiredMaxTxWindow = 8,
                ackDelayMs = 20L
            ).apply { setMaxFragmentSize(20) }

            node = GattlinkSession(
                scope = scope,
                sendRawPacket = { pkt -> nodeToHubQueue.offer(pkt) },
                onDataReceived = {
                    receivedByNode.write(it)
                    if (receivedByNode.size() >= hubToNode.size) nodeDone.countDown()
                },
                desiredMaxRxWindow = 8,
                desiredMaxTxWindow = 8,
                ackDelayMs = 20L
            ).apply { setMaxFragmentSize(20) }

            val pumpA = Thread {
                while (!Thread.currentThread().isInterrupted) {
                    val pkt = try { hubToNodeQueue.take() } catch (_: InterruptedException) { break }
                    node.onRawPacketReceived(pkt)
                }
            }.apply { isDaemon = true; start() }

            val pumpB = Thread {
                while (!Thread.currentThread().isInterrupted) {
                    val pkt = try { nodeToHubQueue.take() } catch (_: InterruptedException) { break }
                    hub.onRawPacketReceived(pkt)
                }
            }.apply { isDaemon = true; start() }

            try {
                hub.reset()
                // Wait briefly for reset handshake to complete over the async queues
                val deadline = System.currentTimeMillis() + 2_000L
                while ((hub.state != GattlinkSession.State.READY || node.state != GattlinkSession.State.READY) &&
                    System.currentTimeMillis() < deadline
                ) {
                    Thread.sleep(5)
                }

                // Send > 32 fragments worth of data in both directions (wraps 5-bit PSN across 0..31!)
                hub.sendData(hubToNode)
                node.sendData(nodeToHub)

                assertTrue("Node should receive all 900 bytes", nodeDone.await(3, TimeUnit.SECONDS))
                assertTrue("Hub should receive all 700 bytes", hubDone.await(3, TimeUnit.SECONDS))
                assertArrayEquals(hubToNode, receivedByNode.toByteArray())
                assertArrayEquals(nodeToHub, receivedByHub.toByteArray())
            } finally {
                pumpA.interrupt()
                pumpB.interrupt()
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun droppedPacket_retransmitsAndRecoversStream() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val receivedByNode = ByteArrayOutputStream()
            val allReceived = CountDownLatch(1)
            val expected = ByteArray(60) { it.toByte() }
            var droppedOnce = false

            lateinit var hub: GattlinkSession
            lateinit var node: GattlinkSession

            hub = GattlinkSession(
                scope = scope,
                sendRawPacket = { pkt ->
                    // Drop the very first data packet (psn=0) once
                    val isFirstData = (pkt[0].toInt() and 0x80) == 0 && (pkt[0].toInt() and 0x1F) == 0
                    if (isFirstData && !droppedOnce) {
                        droppedOnce = true
                    } else {
                        node.onRawPacketReceived(pkt)
                    }
                },
                ackDelayMs = 30L,
                retransmitTimeoutMs = 120L
            ).apply { setMaxFragmentSize(20) }

            node = GattlinkSession(
                scope = scope,
                sendRawPacket = { pkt -> hub.onRawPacketReceived(pkt) },
                onDataReceived = {
                    receivedByNode.write(it)
                    if (receivedByNode.size() >= expected.size) {
                        allReceived.countDown()
                    }
                },
                ackDelayMs = 30L,
                retransmitTimeoutMs = 120L
            ).apply { setMaxFragmentSize(20) }

            hub.reset()
            hub.sendData(expected)

            assertTrue("Retransmitted stream should complete", allReceived.await(3, TimeUnit.SECONDS))
            assertTrue(droppedOnce)
            assertArrayEquals(expected, receivedByNode.toByteArray())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun muteTx_preventsReplyingToRemoteResetRequest() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val sentPackets = mutableListOf<ByteArray>()
            var remoteResetSeen = false

            val session = GattlinkSession(
                scope = scope,
                sendRawPacket = { sentPackets.add(it) },
                onRemoteResetRequest = { remoteResetSeen = true }
            )

            session.muteTx()
            session.onRawPacketReceived(byteArrayOf(0x80.toByte()))

            assertTrue(remoteResetSeen)
            assertTrue("No packets should be transmitted after muteTx()", sentPackets.isEmpty())
        } finally {
            scope.cancel()
        }
    }
}
