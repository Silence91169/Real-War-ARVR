package com.realwar.core

import com.realwar.core.net.RoomCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomCodeTest {
    @Test fun roundTripsCommonLanAddresses() {
        for (ip in listOf("192.168.1.100", "192.168.43.1", "10.0.0.5", "172.20.10.2", "0.0.0.0", "255.255.255.255")) {
            val code = RoomCode.encode(ip)!!
            assertEquals(8, code.length)
            assertEquals(ip, RoomCode.decode(code))
            assertEquals(ip, RoomCode.resolveJoinInput(code.lowercase().replace("-", " ")))
        }
    }

    @Test fun foldsLookAlikesAndRejectsJunk() {
        val code = RoomCode.encode("192.168.1.100")!!
        val spoken = code.replace('0', 'O').replace('1', 'I')
        assertEquals("192.168.1.100", RoomCode.decode(spoken))
        assertNull(RoomCode.decode("ABC"))
        assertNull(RoomCode.decode("ZZZZ-ZZZ")) // > 32 bits
        assertNull(RoomCode.encode("300.1.1.1"))
        assertNull(RoomCode.resolveJoinInput("hello"))
        assertEquals("192.168.1.7:47800", RoomCode.resolveJoinInput(" 192.168.1.7:47800 "))
    }

    @Test fun numericCodeIsSixDigitsFromTheLastTwoParts() {
        assertEquals("018 068", RoomCode.encodeNumeric("10.7.18.68"))
        assertEquals("043 001", RoomCode.encodeNumeric("192.168.43.1"))
        assertNull(RoomCode.encodeNumeric("10.7.18"))
        assertNull(RoomCode.encodeNumeric("10.7.18.256"))
    }

    @Test fun numericCodeUsesJoinersOwnNetworkPrefix() {
        assertEquals("10.7.18.68", RoomCode.decodeNumeric("018 068", "10.7.18.120"))
        assertEquals("192.168.43.1", RoomCode.resolveJoinInput("043001", "192.168.43.77"))
        assertEquals("192.168.43.1", RoomCode.resolveJoinInput(" 043-001 ", "192.168.43.77"))
        // Exactly 6 digits are required.
        assertNull(RoomCode.decodeNumeric("43001", "192.168.43.77"))
        assertNull(RoomCode.decodeNumeric("300 001", "192.168.43.77"))
        // Without a Wi-Fi address a numeric code cannot be resolved.
        assertNull(RoomCode.resolveJoinInput("043 001", null))
        // Older letter codes and plain IPs still work.
        assertEquals("192.168.1.100", RoomCode.resolveJoinInput("30AG-0B4", "10.0.0.2"))
        assertEquals("10.0.0.9", RoomCode.resolveJoinInput("10.0.0.9", null))
    }

    @Test fun lanAddressPrefersWifiOverMobileData() {
        val picked = com.realwar.core.net.UdpTransport.pickLanAddress(
            listOf("rmnet_data0" to "10.120.4.9", "wlan0" to "192.168.1.23", "dummy0" to "10.0.0.1"),
        )
        assertEquals("192.168.1.23", picked)
        assertEquals("192.168.43.1", com.realwar.core.net.UdpTransport.pickLanAddress(listOf("ap0" to "192.168.43.1")))
        assertNull(com.realwar.core.net.UdpTransport.pickLanAddress(emptyList()))
        assertTrue(RoomCode.isPrivateLan("172.20.10.2"))
        assertFalse(RoomCode.isPrivateLan("8.8.8.8"))
    }
}
