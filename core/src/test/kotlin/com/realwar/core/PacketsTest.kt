package com.realwar.core

import com.realwar.core.hit.Verdict
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.net.ClockPingPacket
import com.realwar.core.net.ClockPongPacket
import com.realwar.core.net.ControlPacket
import com.realwar.core.net.HitAckPacket
import com.realwar.core.net.HitClaimPacket
import com.realwar.core.net.PosePacket
import com.realwar.core.net.ProbeEchoPacket
import com.realwar.core.net.ProbePacket
import com.realwar.core.net.ShotEventPacket
import com.realwar.core.net.WireCodec
import com.realwar.core.pose.TrackingState
import com.realwar.core.telemetry.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketsTest {
    @Test fun posePacketIs48BytesAndRoundTrips() {
        val p = PosePacket(
            senderId = 3, seq = 123456, timeNs = 9_876_543_210L,
            position = Vec3(1.25f, -0.5f, -7.75f), rotation = Quat(0.1f, 0.2f, 0.3f, 0.927f).normalized(),
            tracking = TrackingState.TRACKING, confidence = 0.8f, driftFlag = true,
        )
        val bytes = WireCodec.encode(p)
        assertEquals(48, bytes.size)
        val d = WireCodec.decode(bytes) as PosePacket
        assertEquals(p.senderId, d.senderId); assertEquals(p.seq, d.seq); assertEquals(p.timeNs, d.timeNs)
        assertEquals(p.position, d.position)
        assertEquals(p.rotation.x, d.rotation.x, 1e-5f); assertEquals(p.rotation.w, d.rotation.w, 1e-5f)
        assertEquals(p.confidence, d.confidence, 0.01f)
        assertTrue(d.driftFlag)
    }

    @Test fun allBinaryPacketsRoundTrip() {
        val packets = listOf(
            ClockPingPacket(2, 77, 1_000_000_000L),
            ClockPongPacket(1, 77, 1_000_000_000L, 1_005_000_000L, 1_006_000_000L),
            ProbePacket(2, 9, 555L),
            ProbeEchoPacket(2, 9, 555L, 600L, 610L),
            ShotEventPacket(2, 42, 1234L, Vec3(1f, 2f, 3f), Vec3(0f, 0f, -1f), 7),
            HitClaimPacket(2, 3, 42, 1234L, Vec3(1f, 2f, 3f), Vec3(0f, 0f, -1f), 0, Verdict.HIT, 7, 5.5f),
            HitAckPacket(1, 2, 42, true, 34, 66),
            HitAckPacket(1, 2, 43, true, 34, 66, shooterId = 3),
        )
        for (p in packets) {
            val bytes = WireCodec.encode(p)
            assertTrue("${p::class.simpleName} too big: ${bytes.size}", bytes.size <= WireCodec.MAX_PACKET_BYTES)
            assertEquals(p, WireCodec.decode(bytes))
        }
        // HitAck carries the shooter separately from the host sender so targets see the right attacker.
        val ack = WireCodec.decode(WireCodec.encode(HitAckPacket(1, 2, 43, true, 50, 50, shooterId = 3))) as HitAckPacket
        assertEquals(1, ack.senderId)
        assertEquals(3, ack.shooterId)
        assertEquals(16, WireCodec.encode(ack).size)
        val control = ControlPacket(4, "hello", mapOf("name" to "ARYAN", "version" to 1))
        val decodedControl = WireCodec.decode(WireCodec.encode(control)) as ControlPacket
        assertEquals(4, decodedControl.senderId)
        assertEquals("hello", decodedControl.kind)
        assertEquals("ARYAN", decodedControl.data["name"])
        assertEquals(1L, decodedControl.data["version"])
    }

    @Test fun corruptedTruncatedAndUnknownPacketsReturnNull() {
        val good = WireCodec.encode(PosePacket(1, 1, 1L, Vec3.ZERO, Quat.IDENTITY))
        assertNull(WireCodec.decode(good.copyOf(20)))
        val badMagic = good.copyOf().also { it[0] = 0 }
        assertNull(WireCodec.decode(badMagic))
        val unknownType = good.copyOf().also { it[3] = 99 }
        assertNull(WireCodec.decode(unknownType))
        assertNull(WireCodec.decode(byteArrayOf()))
        assertNull(WireCodec.decode(byteArrayOf(0x20, 0x7b, 0x7d))) // "{}" control -> no kind
        assertNull(WireCodec.decode(byteArrayOf(0x20, 0x7b))) // malformed JSON
    }

    @Test fun miniJsonRoundTripsAndHandlesEscapes() {
        val value = mapOf(
            "s" to "quote\" backslash\\ newline\n tab\t unicode\u00e9",
            "i" to 42, "neg" to -7, "f" to 3.5, "b" to true, "n" to null,
            "list" to listOf(1, 2.25, "x", false),
            "nested" to mapOf("a" to 1L, "b" to listOf(mapOf("k" to "v"))),
        )
        val text = MiniJson.stringify(value)
        val parsed = MiniJson.parseObject(text)
        assertEquals("quote\" backslash\\ newline\n tab\t unicode\u00e9", parsed["s"])
        assertEquals(42L, parsed["i"]); assertEquals(-7L, parsed["neg"]); assertEquals(3.5, parsed["f"] as Double, 1e-9)
        assertEquals(true, parsed["b"]); assertEquals(null, parsed["n"])
        val nested = parsed["nested"] as Map<*, *>
        assertEquals(1L, nested["a"])
    }

    @Test fun packetSizesAreCompact() {
        val pose = WireCodec.encode(PosePacket(1, 1, 1, Vec3.ZERO, Quat.IDENTITY))
        val shot = WireCodec.encode(ShotEventPacket(1, 1, 1, Vec3.ZERO, Vec3.FORWARD, 0))
        val claim = WireCodec.encode(HitClaimPacket(1, 2, 1, 1, Vec3.ZERO, Vec3.FORWARD, 0, Verdict.HIT, 3, 4f))
        assertEquals(48, pose.size)
        assertEquals(42, shot.size)
        assertEquals(50, claim.size)
        assertNotNull(WireCodec.decode(shot))
        // Flags above 255 (e.g. TARGET_EXTRAPOLATED = 256) must survive the wire.
        val flagged = HitClaimPacket(1, 2, 7, 99L, Vec3.ZERO, Vec3.FORWARD, 0, Verdict.HIT, 0x1FF, 12.5f)
        val back = WireCodec.decode(WireCodec.encode(flagged)) as HitClaimPacket
        assertEquals(0x1FF, back.evidenceFlags)
    }
}
