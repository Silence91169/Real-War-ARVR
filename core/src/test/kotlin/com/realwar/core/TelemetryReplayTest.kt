package com.realwar.core

import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.NormPoint
import com.realwar.core.telemetry.MiniJson
import com.realwar.core.telemetry.ReplayEngine
import com.realwar.core.telemetry.ShotLogRecord
import com.realwar.core.telemetry.TelemetrySecond
import com.realwar.core.telemetry.str
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryReplayTest {
    private val ms = 1_000_000L
    private val frameTime = 50_000 * ms

    private fun buildRecord(poseZ: Float, detector: DetectorFrame?, policy: HitPolicy = HitPolicy()): ShotLogRecord {
        val cam = TestWorld.camera()
        val pose = if (poseZ == -18f) TestWorld.targetPose(0f, -18f) else TestWorld.targetPose(0f, poseZ)
        val peer = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, TestWorld.staticSamples(pose, frameTime))
        val shot = ShotRequest(1, 0, 42, frameTime, cam, detectorFrame = detector)
        val res = HitResolver.resolve(shot, listOf(peer), policy)
        return ShotLogRecord(
            wallTimeMs = 1_768_000_000_000L, sessionId = "sess-test", phoneModel = "TestPhone",
            localFrameTimeNs = 123_456_789L, hostFrameTimeNs = frameTime,
            shot = shot, peers = listOf(peer), policy = policy, resolution = res,
            feedbackMs = 3.2f, verdictLatencyMs = 80.5f,
        )
    }

    @Test fun shotLogRoundTripsThroughJsonLineAndReplaysIdentically() {
        val cam = TestWorld.camera()
        val pose = TestWorld.targetPose(0f, -8f)
        val box = TestWorld.projectedBox(cam, pose)
        val frame = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, listOf(TestWorld.detectionFor(box)), latencyMs = 22f)
        val rec = buildRecord(-8f, frame)
        assertEquals(Verdict.HIT, rec.resolution.verdict)
        val line = rec.toJsonLine()
        assertFalse(line.contains("\n"))
        val parsed = MiniJson.parseObject(line)
        assertEquals("shot", parsed.str("kind"))
        val decoded = ShotLogRecord.fromMap(parsed)!!
        assertEquals(rec.shot.shotSeq, decoded.shot.shotSeq)
        assertEquals(rec.shot.frameTimeNs, decoded.shot.frameTimeNs)
        assertEquals(rec.peers.size, decoded.peers.size)
        assertEquals(rec.peers[0].samples.size, decoded.peers[0].samples.size)
        assertEquals(rec.resolution.verdict, decoded.resolution.verdict)
        assertEquals(rec.resolution.targetId, decoded.resolution.targetId)
        // Same policy replay reproduces the logged verdict and target.
        val out = ReplayEngine.replay(decoded, decoded.policy)
        assertTrue(out.verdictMatches); assertTrue(out.targetMatches)
        assertEquals(Verdict.HIT, out.recomputed.verdict)
        // Policy override: strict no-detection on a far lenient shot flips HIT -> BLOCKED_NO_PERSON.
        val farRec = buildRecord(-18f, DetectorFrame(frameTime, TestWorld.W, TestWorld.H, emptyList()))
        assertEquals(Verdict.HIT, farRec.resolution.verdict)
        val strict = ReplayEngine.replay(farRec, farRec.policy.copy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.STRICT)))
        assertFalse(strict.verdictMatches)
        assertEquals(Verdict.BLOCKED_NO_PERSON, strict.recomputed.verdict)
    }

    @Test fun telemetrySecondRoundTripsAndStaysSingleLine() {
        val t = TelemetrySecond(
            wallTimeMs = 1_768_000_000_000L, sessionId = "sess-test", phoneModel = "TestPhone",
            hostTimeNs = 123_456_789_000L, localElapsedNs = 987_654_321_000L,
            tracking = "TRACKING", fps = 29.8f, frameCount = 12345,
            cameraSharedPose = com.realwar.core.math.Pose(com.realwar.core.math.Vec3(0.1f, 1.5f, 0.2f), com.realwar.core.math.Quat.IDENTITY),
            depthEnabled = true, depthAvailable = true, depthSampleMeters = 4.2f, depthConfidence = 0.82f,
            thermalStatus = "LIGHT", thermalHeadroom = 0.42f, thermalLabel = "NOMINAL", governorLevel = "NORMAL",
            detectorHz = 10f, detectorLatencyMsP50 = 21.5f, detectorLatencyMsP95 = 31.2f,
            clockSynced = true, clockOffsetMs = 123.4f, clockRttMs = 18.2f,
            peersTracked = 3, peersTotal = 3, peerPoseAgesMs = mapOf(2 to 33L, 3 to 66L, 4 to 41L),
            rttP50Ms = 18.2f, rttP95Ms = 24.5f, lossRate = 0f,
            sharedFrameCalibrated = true, sharedFrameAnchor = "poster_main", sharedFrameCorrectionM = 0.02f,
            batteryPct = 67, batteryTempC = 36.5f, extra = mapOf("note" to "test"),
        )
        val line = t.toJsonLine()
        assertFalse(line.contains("\n"))
        val back = TelemetrySecond.fromJsonLine(line)!!
        assertEquals(t.sessionId, back.sessionId)
        assertEquals(t.phoneModel, back.phoneModel)
        assertEquals(t.hostTimeNs, back.hostTimeNs)
        assertEquals(t.peerPoseAgesMs, back.peerPoseAgesMs)
        assertEquals(0.82f, back.depthConfidence!!, 0.01f)
        assertEquals("poster_main", back.sharedFrameAnchor)
        assertEquals(67, back.batteryPct)
        val parsed = MiniJson.parseObject(line)
        assertEquals("telemetry", parsed.str("kind"))
        assertNotNull(back.cameraSharedPose)
        assertEquals(NormPoint(0.5f, 0.5f), NormPoint(0.5f, 0.5f))
    }
}
