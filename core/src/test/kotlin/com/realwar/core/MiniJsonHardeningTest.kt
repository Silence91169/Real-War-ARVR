package com.realwar.core

import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.net.HitClaimPacket
import com.realwar.core.net.PosePacket
import com.realwar.core.net.WireCodec
import com.realwar.core.telemetry.MiniJson
import com.realwar.core.telemetry.ReplayEngine
import com.realwar.core.telemetry.ShotLogRecord
import com.realwar.core.telemetry.str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniJsonHardeningTest {
    @Test fun deepNestingIsRejectedWithoutStackOverflow() {
        val deep = "[".repeat(5000) + "]".repeat(5000)
        var threw = false
        try {
            MiniJson.parse(deep)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("expected IllegalArgumentException for overly nested JSON", threw)

        // Control packet with 500 nested arrays fits the UDP control budget; decode must return null,
        // not overflow the stack via StackOverflowError (which WireCodec.decode's catch cannot catch).
        val nestedControl = byteArrayOf(0x20) + ("[".repeat(500) + "]".repeat(500)).toByteArray()
        assertNull(WireCodec.decode(nestedControl))
        // Reasonable nesting still parses.
        val ok = "{\"kind\":\"k\",\"from\":1,\"v\":" + "[".repeat(10) + "1" + "]".repeat(10) + "}"
        val decoded = WireCodec.decode(byteArrayOf(0x20) + ok.toByteArray()) as com.realwar.core.net.ControlPacket
        assertEquals("k", decoded.kind)
    }

    @Test fun floatAndDoubleRoundTripExactlyThroughJson() {
        val floats = listOf(0.1f, 1f / 3f, 123456.79f, 1e-7f, 1.2345678E7f, -987.6543f, 0f, 34.34f, 1.4012984e-45f)
        for (v in floats) {
            val text = MiniJson.stringify(mapOf("f" to v))
            val parsed = MiniJson.parseObject(text)
            assertEquals("text=$text", v, (parsed["f"] as Number).toFloat(), 0f)
        }
        val doubles = listOf(0.1, 1.0 / 3.0, 1e-300, 1.7976931348623157E308, Math.PI, 42.0000000001, 0.0)
        for (v in doubles) {
            val text = MiniJson.stringify(mapOf("d" to v))
            val parsed = MiniJson.parseObject(text)
            assertEquals("text=$text", v, (parsed["d"] as Number).toDouble(), 0.0)
        }
        // Non-finite floats still serialize as JSON null.
        assertEquals("{\"f\":null}", MiniJson.stringify(mapOf("f" to Float.NaN)))
        assertEquals("{\"f\":null}", MiniJson.stringify(mapOf("f" to Float.POSITIVE_INFINITY)))
    }

    @Test fun poseAndClaimPacketsWithNonFiniteFieldsAreRejectedAtDecode() {
        val nanPos = WireCodec.encode(PosePacket(1, 1, 1L, Vec3(Float.NaN, 0f, 0f), Quat.IDENTITY))
        assertNull(WireCodec.decode(nanPos))
        val nanQuat = WireCodec.encode(PosePacket(1, 1, 1L, Vec3.ZERO, Quat(0f, Float.NaN, 0f, 1f)))
        assertNull(WireCodec.decode(nanQuat))
        val zeroQuat = WireCodec.encode(PosePacket(1, 1, 1L, Vec3.ZERO, Quat(0f, 0f, 0f, 0f)))
        assertNull(WireCodec.decode(zeroQuat))
        val badClaim = WireCodec.encode(
            HitClaimPacket(2, 3, 1, 1L, Vec3(Float.NaN, 0f, 0f), Vec3.FORWARD, 0, Verdict.HIT, 1, 5f),
        )
        assertNull(WireCodec.decode(badClaim))
        // Valid packets are unaffected.
        assertNotNull(WireCodec.decode(WireCodec.encode(PosePacket(1, 1, 1L, Vec3.ZERO, Quat.IDENTITY))))
    }

    @Test fun replayOfDegenerateCameraRecordReturnsMissWithoutCrashing() {
        val cam = CameraModel(Pose(Vec3(Float.NaN, 1.5f, 0f), Quat.IDENTITY), TestWorld.INTRINSICS)
        val shot = ShotRequest(1, 0, 1, 10_000_000_000L, cam)
        val res = HitResolver.resolve(shot, emptyList(), HitPolicy())
        assertEquals(Verdict.MISS, res.verdict)
        assertEquals("INVALID_SHOT_CAMERA", res.summary)
        val record = ShotLogRecord(
            wallTimeMs = 1L, sessionId = "s", phoneModel = "p", localFrameTimeNs = 1L, hostFrameTimeNs = shot.frameTimeNs,
            shot = shot, peers = emptyList(), policy = HitPolicy(), resolution = res,
        )
        // Direct replay and JSON round-trip replay both complete with a MISS, never throw.
        val direct = ReplayEngine.replay(record, record.policy)
        assertTrue(direct.verdictMatches)
        val parsed = MiniJson.parseObject(record.toJsonLine())
        assertEquals("shot", parsed.str("kind"))
        val decoded = ShotLogRecord.fromMap(parsed)
        assertNotNull(decoded)
        val replay = ReplayEngine.replay(decoded!!, decoded.policy)
        assertEquals(Verdict.MISS, replay.recomputed.verdict)
        assertFalse(replay.recomputed.isHit)
        // Random garbage lines fail gracefully at the parser/decoder boundary.
        assertNull(ShotLogRecord.fromMap(MiniJson.parseObject("{\"kind\":\"shot\",\"shot\":{\"camera\":{}}}")))
    }
}
