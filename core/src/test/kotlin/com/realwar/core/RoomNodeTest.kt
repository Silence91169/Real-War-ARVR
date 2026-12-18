package com.realwar.core

import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.net.ClockSyncState
import com.realwar.core.net.InMemoryNetworkHub
import com.realwar.core.net.NetworkBenchmark
import com.realwar.core.net.Packet
import com.realwar.core.net.PosePacket
import com.realwar.core.net.ProbeEchoPacket
import com.realwar.core.net.RoomListener
import com.realwar.core.net.RoomNode
import com.realwar.core.net.RoomState
import com.realwar.core.net.UdpTransport
import com.realwar.core.pose.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RoomNodeTest {
    private class Capture : RoomListener {
        val rooms = ArrayList<RoomState>()
        val packets = ArrayList<Pair<Packet, Int>>()
        val clockStates = ArrayList<ClockSyncState>()
        val syncChanges = ArrayList<Pair<Boolean, Int?>>()
        val errors = ArrayList<String>()
        override fun onRoomState(state: RoomState) { rooms += state }
        override fun onPacket(packet: Packet, senderId: Int) { packets += packet to senderId }
        override fun onClockSync(state: ClockSyncState) { clockStates += state }
        override fun onSyncChanged(synced: Boolean, hostId: Int?) { syncChanges += synced to hostId }
        override fun onError(message: String) { errors += message }
    }

    private inner class Harness(latencyMs: Double = 10.0, seed: Long = 1L) {
        val hub = InMemoryNetworkHub(latencyMs = latencyMs, seed = seed)
        // Local clocks are independent monotonic clocks; host is 900 ms ahead of c2, 700 ms ahead of c3.
        var hostNs = 1_000_000_000L
        var c2Ns = 100_000_000L
        var c3Ns = 300_000_000L
        val hostT = hub.endpoint("host", host = true)
        val c2T = hub.endpoint("c2", host = false, hostAddress = "host")
        val c3T = hub.endpoint("c3", host = false, hostAddress = "host")
        val hostNode = RoomNode(hostT, 1, "ARYAN", isHost = true, clockNs = { hostNs })
        val c2Node = RoomNode(c2T, 2, "DEV", isHost = false, clockNs = { c2Ns })
        val c3Node = RoomNode(c3T, 3, "KAI", isHost = false, clockNs = { c3Ns })
        val hostCap = Capture().also { hostNode.addListener(it) }
        val c2Cap = Capture().also { c2Node.addListener(it) }
        val c3Cap = Capture().also { c3Node.addListener(it) }

        init {
            hostNode.start()
            c2Node.start()
            c3Node.start()
        }

        fun step(ms: Long = 5, tickHost: Boolean = true, tickC2: Boolean = true, tickC3: Boolean = true) {
            val ns = ms * 1_000_000L
            hostNs += ns; c2Ns += ns; c3Ns += ns
            hub.pump(ns)
            if (tickHost) hostNode.tick(hostNs)
            if (tickC2) c2Node.tick(c2Ns)
            if (tickC3) c3Node.tick(c3Ns)
            hub.pump(0)
        }

        fun run(ms: Long, stepMs: Long = 5) {
            var elapsed = 0L
            while (elapsed < ms) { step(stepMs); elapsed += stepMs }
        }
    }

    @Test fun threeClientsHandshakeRosterAndClockSync() {
        val h = Harness()
        h.run(3_000)
        for (cap in listOf(h.hostCap, h.c2Cap, h.c3Cap)) assertTrue("errors=${cap.errors}", cap.errors.isEmpty())

        val hostRoom = h.hostNode.currentRoomState()!!
        assertEquals(setOf(1, 2, 3), hostRoom.players.map { it.id }.toSet())
        assertTrue(h.hostNode.isSynced)
        assertTrue(h.c2Node.isSynced); assertTrue(h.c3Node.isSynced)
        assertEquals(1, h.c2Node.hostPlayerId); assertEquals(1, h.c3Node.hostPlayerId)
        val c2Room = h.c2Node.currentRoomState()!!
        assertEquals(hostRoom.players.map { it.id }, c2Room.players.map { it.id })
        assertEquals("ARYAN", c2Room.players.first().name)
        assertTrue(c2Room.players.first { it.id == 2 }.name == "DEV")

        val c2Clock = h.c2Node.clockState()
        val c3Clock = h.c3Node.clockState()
        assertTrue(c2Clock.synced); assertTrue(c2Clock.samples >= 3)
        assertTrue("c2 offset ${c2Clock.offsetNs}", abs(c2Clock.offsetNs - 900_000_000L) <= 2_000_000L)
        assertTrue("c3 offset ${c3Clock.offsetNs}", abs(c3Clock.offsetNs - 700_000_000L) <= 2_000_000L)
        assertEquals(20f, c2Clock.lastRttMs, 6f)
        // Host time conversion helpers agree.
        assertTrue(abs(h.c2Node.hostTime(h.c2Ns) - (h.c2Ns + 900_000_000L)) <= 2_000_000L)
        assertTrue(h.c2Cap.clockStates.isNotEmpty())
        // Only clients receive onSyncChanged(true), once during initial sync.
        assertEquals(1, h.c2Cap.syncChanges.size)
        assertEquals(true, h.c2Cap.syncChanges[0].first)
        assertEquals(1, h.c2Cap.syncChanges[0].second)
    }

    @Test fun idCollisionIsReassignedByHost() {
        val h = Harness()
        // New client tries to claim host id 1 (and later id 2/3 are taken); must be reassigned to 4.
        h.run(1000)
        var c4Ns = 50_000_000L
        val c4T = h.hub.endpoint("c4", host = false, hostAddress = "host")
        val c4 = RoomNode(c4T, 1, "RO", isHost = false, clockNs = { c4Ns })
        val cap = Capture(); c4.addListener(cap)
        c4.start()
        repeat(200) {
            c4Ns += 5_000_000L; h.hostNs += 5_000_000L; h.c2Ns += 5_000_000L; h.c3Ns += 5_000_000L
            h.hub.pump(5_000_000L)
            h.hostNode.tick(h.hostNs); h.c2Node.tick(h.c2Ns); h.c3Node.tick(h.c3Ns); c4.tick(c4Ns)
            h.hub.pump(0)
        }
        assertTrue(c4.isSynced)
        assertEquals(4, c4.localId)
        assertTrue(h.hostNode.currentRoomState()!!.players.any { it.id == 4 && it.name == "RO" })
        assertEquals(listOf(4), cap.rooms.last().players.map { it.id }.filter { it == 4 })
    }

    @Test fun hostRelaysPoseToOthersAndNotBackToSender() {
        val h = Harness()
        h.run(500)
        val pose = PosePacket(2, 7, h.c2Node.hostTime(h.c2Ns), Vec3(1f, 2f, -3f), Quat.IDENTITY, TrackingState.TRACKING, 0.9f)
        assertTrue(h.c2Node.send(pose))
        h.run(100)
        val hostPoses = h.hostCap.packets.mapNotNull { it.first as? PosePacket }
        val c3Poses = h.c3Cap.packets.mapNotNull { it.first as? PosePacket }
        val c2Poses = h.c2Cap.packets.mapNotNull { it.first as? PosePacket }
        assertTrue(hostPoses.any { it.senderId == 2 && it.seq == 7 })
        assertTrue(c3Poses.any { it.senderId == 2 && it.seq == 7 })
        assertTrue(c2Poses.none { it.seq == 7 && it.senderId == 2 })
        // Host-originated pose reaches clients.
        assertTrue(h.hostNode.send(PosePacket(1, 1, h.hostNs, Vec3.ZERO, Quat.IDENTITY)))
        h.run(100)
        assertTrue(h.c2Cap.packets.any { (p, _) -> p is PosePacket && p.senderId == 1 })
        assertTrue(h.c3Cap.packets.any { (p, _) -> p is PosePacket && p.senderId == 1 })
    }

    @Test fun spoofedSenderIdFromClientIsDropped() {
        val h = Harness()
        h.run(500)
        // Client 2 tries to send a pose claiming senderId 3.
        val forged = PosePacket(3, 99, 0, Vec3.ZERO, Quat.IDENTITY)
        h.c2Node.send(forged)
        h.run(100)
        assertFalse(h.hostCap.packets.any { (p, _) -> p is PosePacket && p.seq == 99 })
        assertFalse(h.c3Cap.packets.any { (p, _) -> p is PosePacket && p.seq == 99 })
    }

    @Test fun hostTeamChangeIsBroadcastToClients() {
        val h = Harness()
        h.run(500)
        assertTrue(h.hostNode.hostSetTeam(2, 1))
        h.run(100)
        assertEquals(1, h.c2Node.currentRoomState()!!.players.first { it.id == 2 }.team)
        assertEquals(1, h.c3Node.currentRoomState()!!.players.first { it.id == 2 }.team)
        // Host cannot change its own team via hostSetTeam (UI/team balance handles host).
        assertFalse(h.hostNode.hostSetTeam(1, 1))
    }

    @Test fun silentClientTimedOutAndCanReconnect() {
        val h = Harness()
        h.run(1000)
        // Client 3 stops ticking (radio silent); host still ticks.
        var elapsed = 0L
        while (elapsed < 4_500) { h.step(5, tickC3 = false); elapsed += 5 }
        val ids = h.hostNode.currentRoomState()!!.players.map { it.id }.toSet()
        assertFalse("timed-out client should be removed: $ids", ids.contains(3))
        assertTrue(ids.containsAll(listOf(1, 2)))
        // Resume ticking client 3: hello re-adds it automatically.
        h.run(2_000)
        assertTrue(h.c3Node.isSynced)
        assertTrue(h.hostNode.currentRoomState()!!.players.any { it.id == 3 })
    }

    @Test fun clientDetectsHostLossAndReconnects() {
        val h = Harness()
        h.run(1000)
        assertTrue(h.c3Node.isSynced)
        // Host goes away entirely.
        h.hostNode.stop()
        var elapsed = 0L
        while (elapsed < 8_000) {
            h.c2Ns += 5_000_000L; h.c3Ns += 5_000_000L; h.hostNs += 5_000_000L
            h.hub.pump(5_000_000L)
            h.c2Node.tick(h.c2Ns); h.c3Node.tick(h.c3Ns)
            h.hub.pump(0)
            elapsed += 5
        }
        assertFalse(h.c2Node.isSynced)
        assertTrue(h.c2Cap.syncChanges.any { it.first == false })
        assertTrue(h.c2Node.clockState().samples == 0)
        // Host returns; clients re-handshake automatically.
        h.hostNode.start()
        h.run(2_000)
        assertTrue(h.c2Node.isSynced)
        assertTrue(h.c3Node.isSynced)
        assertTrue(h.hostNode.currentRoomState()!!.players.map { it.id }.containsAll(listOf(1, 2, 3)))
    }

    @Test fun benchmarkThroughHostEchoMeasuresRttAndLoss() {
        val h = Harness(latencyMs = 10.0)
        h.run(500)
        val bench = NetworkBenchmark(senderId = 2, rateHz = 30, clockNs = { h.c2Ns })
        val benchListener = object : RoomListener {
            override fun onPacket(packet: Packet, senderId: Int) {
                if (packet is ProbeEchoPacket) bench.onEcho(packet, h.c2Ns)
            }
        }
        h.c2Node.addListener(benchListener)
        bench.start(h.c2Ns)
        var elapsed = 0L
        while (elapsed < 4_000) {
            val probe = bench.poll(h.c2Ns)
            if (probe != null) h.c2Node.send(probe)
            h.step(5)
            elapsed += 5
        }
        h.run(100) // let tail echoes arrive while benchmark still accepts echoes
        bench.stop()
        val stats = bench.stats()
        // 4s at 30 Hz with 5 ms poll cadence (~35 ms spacing) => ~114 probes.
        assertTrue("sent=${stats.sent}", stats.sent in 108..125)
        assertEquals(stats.sent, stats.received)
        assertEquals(0f, stats.lossRate, 1e-6f)
        assertTrue("p50=${stats.p50Ms}", stats.p50Ms in 15f..26f)
        assertTrue("p95=${stats.p95Ms}", stats.p95Ms in 15f..28f)
        assertTrue("p99=${stats.p99Ms}", stats.p99Ms in 15f..30f)
        assertTrue("jitter=${stats.jitterMs}", stats.jitterMs < 10f)
    }
}
