package com.realwar.core

import com.realwar.core.net.ClockSyncClient
import com.realwar.core.net.ClockSyncHost
import com.realwar.core.net.ClockPingPacket
import com.realwar.core.net.ClockPongPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockSyncTest {
    private val ms = 1_000_000L

    @Test fun symmetricLinkComputesExactOffsetAndRtt() {
        val hostClockOffset = 5_000 * ms.toLong() // host is 5s ahead
        val fwd = 9 * ms; val dwell = 2 * ms; val back = 9 * ms
        val client = ClockSyncClient(windowSize = 11)
        val ping = client.createPing(2, 1_000 * ms)
        val hostT1 = ping.t0Ns + hostClockOffset + fwd
        val pong = ClockSyncHost.respond(ping, hostT1, hostT1 + dwell, hostId = 1)
        val t3 = ping.t0Ns + fwd + dwell + back
        assertTrue(client.onPong(pong, t3))
        assertEquals(hostClockOffset, client.offsetNs)
        assertEquals(18 * ms, client.lastRttNs)
        assertEquals(6_000 * ms, client.toHostTime(1_000 * ms))
        assertEquals(1_000 * ms, client.toLocalTime(client.toHostTime(1_000 * ms)))
        val state = client.state()
        assertTrue(state.synced)
        assertEquals(18f, state.lastRttMs, 1e-3f)
    }

    @Test fun medianRejectsAsymmetricOutlier() {
        val hostOffset = 2_000 * ms.toLong()
        val client = ClockSyncClient(windowSize = 5)
        fun exchange(pingId: Int, fwdMs: Long, backMs: Long, dwellMs: Long = 1) {
            val t0 = (1_000 + pingId * 100) * ms
            val ping = client.createPing(2, t0)
            val t1 = t0 + hostOffset + fwdMs * ms
            val pong = ClockSyncHost.respond(ping, t1, t1 + dwellMs * ms, 1)
            client.onPong(pong, t0 + (fwdMs + backMs + dwellMs) * ms)
        }
        exchange(1, 10, 10)
        exchange(2, 11, 11)
        exchange(3, 200, 10) // huge asymmetric outlier (offset biased by -95 ms)
        exchange(4, 9, 9)
        exchange(5, 10, 10)
        assertTrue("offset error ${client.offsetNs - hostOffset}", kotlin.math.abs(client.offsetNs - hostOffset) <= 2 * ms)
    }

    @Test fun rejectsForgedStaleAndInvalidPongs() {
        val client = ClockSyncClient()
        assertFalse(client.onPong(ClockPongPacket(1, 1234, 0, 0, 0), 1000))
        val ping = client.createPing(2, 100 * ms)
        val wrongT0 = ClockPongPacket(1, ping.pingId, ping.t0Ns + 1, 200 * ms, 201 * ms)
        assertFalse(client.onPong(wrongT0, 120 * ms))
        // Negative RTT (host dwell longer than client-observed elapsed) is rejected.
        val ping2 = client.createPing(2, 100 * ms)
        val bogusDwell = ClockPongPacket(1, ping2.pingId, ping2.t0Ns, 200 * ms, 300 * ms)
        assertFalse(client.onPong(bogusDwell, 150 * ms))
        // A valid response is accepted.
        val ping3 = client.createPing(2, 100 * ms)
        val pong = ClockSyncHost.respond(ping3, 200 * ms, 201 * ms, 1)
        assertTrue(client.onPong(pong, 120 * ms))
        assertTrue(client.synced)
    }

    @Test fun resetClearsSync() {
        val client = ClockSyncClient()
        val ping = client.createPing(2, 0)
        val pong = ClockSyncHost.respond(ping, 10 * ms, 10 * ms, 1)
        client.onPong(pong, 20 * ms)
        assertTrue(client.synced)
        client.reset()
        assertFalse(client.synced)
        assertEquals(0L, client.offsetNs)
        assertNotNull(pong)
    }
}
