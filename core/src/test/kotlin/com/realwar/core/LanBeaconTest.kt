package com.realwar.core

import com.realwar.core.net.LanBeacon
import com.realwar.core.net.LanBeaconListener
import com.realwar.core.net.LanRoom
import com.realwar.core.net.UdpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class LanBeaconTest {
    private fun decode(bytes: ByteArray, from: String = "192.168.1.20", now: Long = 1000L) =
        LanBeacon.decode(bytes, bytes.size, from, now)

    @Test fun roundTripsABeacon() {
        val room = decode(LanBeacon.encode("NOVA", UdpTransport.DEFAULT_PORT, 3, 8, "LOBBY"))!!
        assertEquals("NOVA", room.hostName)
        assertEquals("192.168.1.20", room.address)
        assertEquals(3, room.players)
        assertEquals(8, room.maxPlayers)
        assertEquals("LOBBY", room.phase)
        assertEquals("192.168.1.20", room.joinAddress)
        assertEquals(RoomCode.encode("192.168.1.20"), room.roomCode)
        assertFalse(room.isFull)
    }

    @Test fun customPortIsPartOfJoinAddress() {
        val room = decode(LanBeacon.encode("A", 50000, 8, 8, "PLAYING"))!!
        assertEquals("192.168.1.20:50000", room.joinAddress)
        assertTrue(room.isFull)
    }

    @Test fun pipesAndControlCharsInNamesCannotBreakTheFormat() {
        val room = decode(LanBeacon.encode("A|B\nC-very-long-callsign-name", 47800, 1, 8, "LO|BBY"))!!
        assertEquals("ABC-very-long-ca", room.hostName)
        assertTrue(room.hostName.length <= LanBeacon.MAX_NAME)
        assertEquals("LOBBY", room.phase)
        assertEquals("HOST", decode(LanBeacon.encode("  ", 47800, 1, 8, ""))!!.hostName)
    }

    @Test fun rejectsGarbageAndForeignPackets() {
        assertNull(decode("hello".toByteArray()))
        assertNull(decode("RWROOM2|X|47800|1|8|LOBBY".toByteArray()))
        assertNull(decode("RWROOM1|X|0|1|8|LOBBY".toByteArray()))
        assertNull(decode("RWROOM1|X|47800|-1|8|LOBBY".toByteArray()))
        assertNull(decode("RWROOM1|X|47800|1|0|LOBBY".toByteArray()))
        assertNull(decode("RWROOM1|X|47800|1|8".toByteArray()))
        assertNull(decode(LanBeacon.encode("X", 47800, 1, 8, "LOBBY"), from = "fe80::1"))
        assertNull(LanBeacon.decode(ByteArray(300), 300, "192.168.1.2", 0))
    }

    @Test fun tableKeepsNewestPerHostAndExpiresStaleRooms() {
        val t = LanBeacon.RoomTable()
        fun r(name: String, ip: String, players: Int, at: Long) = LanRoom(name, ip, 47800, players, 8, "LOBBY", at)
        t.put(r("ZED", "10.0.0.2", 1, 0))
        t.put(r("ACE", "10.0.0.3", 1, 0))
        t.put(r("ZED", "10.0.0.2", 4, 1000))
        val live = t.live(1000)
        assertEquals(listOf("ACE", "ZED"), live.map { it.hostName })
        assertEquals(4, live[1].players)
        assertEquals(listOf("ZED"), t.live(LanBeacon.STALE_MS + 500).map { it.hostName })
        assertTrue(t.live(LanBeacon.STALE_MS * 3).isEmpty())
    }

    @Test fun listenerReportsABeaconSentToItsPort() {
        val port = ServerSocket(0).use { it.localPort } // a free port number
        val seen = AtomicReference<List<LanRoom>>()
        val latch = CountDownLatch(1)
        val listener = LanBeaconListener(discoveryPort = port) { rooms ->
            if (rooms.isNotEmpty()) { seen.set(rooms); latch.countDown() }
        }
        assertTrue(listener.start())
        try {
            val data = LanBeacon.encode("HOSTY", 47800, 2, 8, "LOBBY")
            DatagramSocket().use { s ->
                repeat(3) { s.send(DatagramPacket(data, data.size, InetAddress.getLoopbackAddress(), port)) }
            }
            assertTrue("listener saw no beacon", latch.await(3, TimeUnit.SECONDS))
            val room = seen.get().single()
            assertEquals("HOSTY", room.hostName)
            assertEquals(2, room.players)
            assertNotNull(room.roomCode)
        } finally {
            listener.stop()
        }
    }

    @Test fun broadcasterReachesAListenerOnTheSameMachine() {
        // End-to-end over the real broadcast path. Some CI sandboxes drop broadcast packets;
        // in that case the test is skipped rather than failed.
        val port = ServerSocket(0).use { it.localPort }
        val latch = CountDownLatch(1)
        val listener = LanBeaconListener(discoveryPort = port) { if (it.any { r -> r.hostName == "BCAST" }) latch.countDown() }
        assertTrue(listener.start())
        val b = com.realwar.core.net.LanBeaconBroadcaster(discoveryPort = port, intervalMs = 200) {
            LanBeacon.encode("BCAST", 47800, 1, 8, "LOBBY")
        }
        b.start()
        try {
            val got = latch.await(3, TimeUnit.SECONDS)
            org.junit.Assume.assumeTrue("broadcast not delivered in this sandbox", got)
        } finally {
            b.stop(); listener.stop()
        }
    }

    private object RoomCode { fun encode(ip: String) = com.realwar.core.net.RoomCode.encode(ip) }
}
