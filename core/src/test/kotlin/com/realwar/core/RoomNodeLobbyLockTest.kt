package com.realwar.core

import com.realwar.core.net.HitAckPacket
import com.realwar.core.net.InMemoryNetworkHub
import com.realwar.core.net.Packet
import com.realwar.core.net.RoomListener
import com.realwar.core.net.RoomNode
import com.realwar.core.net.RoomState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomNodeLobbyLockTest {
    private class Capture : RoomListener {
        val rooms = ArrayList<RoomState>()
        val packets = ArrayList<Pair<Packet, Int>>()
        override fun onRoomState(state: RoomState) { rooms += state }
        override fun onPacket(packet: Packet, senderId: Int) { packets += packet to senderId }
    }

    private inner class Net {
        val hub = InMemoryNetworkHub(latencyMs = 10.0, seed = 3L)
        var hostNs = 1_000_000_000L
        var c2Ns = 100_000_000L
        var c3Ns = 200_000_000L
        var c4Ns = 300_000_000L
        var c5Ns = 400_000_000L
        val hostT = hub.endpoint("host", host = true)
        val c2T = hub.endpoint("c2", host = false, hostAddress = "host")
        val c3T = hub.endpoint("c3", host = false, hostAddress = "host")
        val c4T = hub.endpoint("c4", host = false, hostAddress = "host")
        val c5T = hub.endpoint("c5", host = false, hostAddress = "host")
        val host = RoomNode(hostT, 1, "HOST", isHost = true, clockNs = { hostNs }, maxPlayers = 8)
        val c2 = RoomNode(c2T, 2, "C2", isHost = false, clockNs = { c2Ns })
        val c3 = RoomNode(c3T, 3, "C3", isHost = false, clockNs = { c3Ns })
        val c4 = RoomNode(c4T, 4, "C4", isHost = false, clockNs = { c4Ns })
        val c5 = RoomNode(c5T, 5, "C5", isHost = false, clockNs = { c5Ns })
        val hostCap = Capture().also { host.addListener(it) }
        val c2Cap = Capture().also { c2.addListener(it) }
        val c3Cap = Capture().also { c3.addListener(it) }

        fun step(ms: Long = 5) {
            val ns = ms * 1_000_000L
            hostNs += ns; c2Ns += ns; c3Ns += ns; c4Ns += ns; c5Ns += ns
            hub.pump(ns)
            host.tick(hostNs); c2.tick(c2Ns); c3.tick(c3Ns); c4.tick(c4Ns); c5.tick(c5Ns)
            hub.pump(0)
        }

        fun run(ms: Long) {
            var elapsed = 0L
            while (elapsed < ms) { step(5); elapsed += 5 }
        }
    }

    @Test fun newJoinerWaitsWhileMatchRunningAndJoinsAfterReopen() {
        val n = Net()
        n.host.start(); n.c2.start(); n.c3.start()
        n.run(900)
        assertEquals(setOf(1, 2, 3), n.host.currentRoomState()!!.players.map { it.id }.toSet())
        n.host.hostSetMatchRunning(true)
        n.c4.start()
        n.run(1_400)
        // Late joiner is ignored while the match is running: no roster slot, no welcome, no clock sync.
        assertEquals(setOf(1, 2, 3), n.host.currentRoomState()!!.players.map { it.id }.toSet())
        assertNull(n.c4.currentRoomState())
        assertFalse(n.c4.isSynced)
        // Existing clients re-helloing keep their slot.
        assertEquals(setOf(1, 2, 3), n.host.currentRoomState()!!.players.map { it.id }.toSet())
        // Reopening the room lets the waiter in.
        n.host.hostSetMatchRunning(false)
        n.run(1_400)
        assertEquals(setOf(1, 2, 3, 4), n.host.currentRoomState()!!.players.map { it.id }.toSet())
        assertNotNull(n.c4.currentRoomState())
        assertTrue(n.c4.isSynced)
    }

    @Test fun maxPlayersCapRejectsExtraPeersAndOpensSlotOnLeave() {
        // Dedicated small hub: host maxPlayers=2 accepts host + one client; extra peers wait.
        val h2 = InMemoryNetworkHub(latencyMs = 10.0, seed = 5L)
        val ht = h2.endpoint("host", host = true)
        val t2 = h2.endpoint("c2", host = false, hostAddress = "host")
        val t3 = h2.endpoint("c3", host = false, hostAddress = "host")
        val t4 = h2.endpoint("c4", host = false, hostAddress = "host")
        var hostNs = 1_000_000_000L
        var c2Ns = 100_000_000L
        var c3Ns = 200_000_000L
        var c4Ns = 300_000_000L
        val host = RoomNode(ht, 1, "HOST", isHost = true, clockNs = { hostNs }, maxPlayers = 2)
        val c2 = RoomNode(t2, 2, "C2", isHost = false, clockNs = { c2Ns })
        val c3 = RoomNode(t3, 3, "C3", isHost = false, clockNs = { c3Ns })
        val c4 = RoomNode(t4, 4, "C4", isHost = false, clockNs = { c4Ns })
        fun step() {
            val ns = 5_000_000L
            hostNs += ns; c2Ns += ns; c3Ns += ns; c4Ns += ns
            h2.pump(ns); host.tick(hostNs); c2.tick(c2Ns); c3.tick(c3Ns); c4.tick(c4Ns); h2.pump(0)
        }
        host.start(); c2.start(); c3.start(); c4.start()
        repeat(250) { step() }
        val roster = host.currentRoomState()!!.players
        assertEquals(2, roster.size) // host + exactly one client accepted
        assertEquals(1, roster.count { it.isHost })
        val accepted = roster.first { !it.isHost }
        // Freeing the client slot lets one waiting client join.
        host.hostRemovePlayer(accepted.id)
        repeat(250) { step() }
        val after = host.currentRoomState()!!.players
        assertEquals(2, after.size)
        assertEquals(1, after.count { it.isHost })
        assertTrue(after.none { it.id == accepted.id })
    }

    @Test fun clientHitAckIsNotRelayedButHostAckBroadcasts() {
        val n = Net()
        n.host.start(); n.c2.start(); n.c3.start()
        n.run(700)
        assertTrue(n.c2.send(HitAckPacket(2, 3, 9, true, 34, 66)))
        n.run(250)
        assertTrue(n.hostCap.packets.any { (p, s) -> p is HitAckPacket && s == 2 })
        assertFalse(n.c3Cap.packets.any { (p, _) -> p is HitAckPacket && p.senderId == 2 })
        assertTrue(n.host.send(HitAckPacket(1, 2, 9, true, 34, 66)))
        n.run(250)
        for (cap in listOf(n.c2Cap, n.c3Cap)) {
            val ack = cap.packets.mapNotNull { it.first as? HitAckPacket }.lastOrNull { it.senderId == 1 && it.shotSeq == 9 }
            assertNotNull(ack)
            assertTrue(ack!!.accepted)
            assertEquals(34, ack.damage)
        }
    }
}
