package com.realwar.core

import com.realwar.core.net.RoomCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
