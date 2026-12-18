package com.realwar.core

import com.realwar.core.depth.DepthSample
import com.realwar.core.depth.DepthVeto
import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.depth.DepthVetoStatus
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.EvidenceFlags
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Geometry
import com.realwar.core.math.NormPoint
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Ray
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseHistoryBuffer
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HitResolverRobustnessTest {
    private val ms = 1_000_000L
    private val frameTime = 10_000 * ms
    private val lenient = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))

    private fun peer(id: Int = 2, team: Int = 1, pose: Pose = TestWorld.targetPose(0f, -8f)) =
        PeerHitInput(id, team, BodyCalibration.DEFAULT, true, TestWorld.staticSamples(pose, frameTime))

    @Test fun nonFiniteCameraOrAimReturnsMissInsteadOfThrowing() {
        val nanQuatCam = CameraModel(
            Pose(TestWorld.camera().pose.position, Quat(Float.NaN, 0f, 0f, 1f)),
            TestWorld.INTRINSICS,
        )
        val res1 = HitResolver.resolve(ShotRequest(1, 0, 1, frameTime, nanQuatCam), listOf(peer()), lenient)
        assertEquals(Verdict.MISS, res1.verdict)
        assertEquals("INVALID_SHOT_CAMERA", res1.summary)
        assertNull(res1.targetId)
        assertTrue(res1.rayDirection.x.isFinite() && res1.rayDirection.z.isFinite())

        val nanPosCam = CameraModel(
            Pose(Vec3(Float.NaN, 1.5f, 0f), Quat.IDENTITY),
            TestWorld.INTRINSICS,
        )
        val res2 = HitResolver.resolve(ShotRequest(1, 0, 1, frameTime, nanPosCam), listOf(peer()), lenient)
        assertEquals(Verdict.MISS, res2.verdict)
        assertEquals("INVALID_SHOT_CAMERA", res2.summary)

        val badAim = ShotRequest(1, 0, 1, frameTime, TestWorld.camera(), aimPoint = NormPoint(Float.NaN, 0.5f))
        val res3 = HitResolver.resolve(badAim, listOf(peer()), lenient)
        assertEquals(Verdict.MISS, res3.verdict)
        assertEquals("INVALID_AIM_POINT", res3.summary)
    }

    @Test fun geometryRayGoesThroughCrosshairPixelNotOpticalAxis() {
        // Principal point offset by 120 px from image centre: the ray through screen centre
        // (0.5, 0.5) is NOT the phone's optical axis, and the resolver must use the crosshair pixel.
        val intr = CameraIntrinsics(900f, 900f, 760f, 360f, 1280, 720)
        val cam = CameraModel(Pose(Vec3(0f, 1.5f, 0f), Quat.IDENTITY), intr)
        val targetX = -8f * (120f / 900f) // lies on the pixel-centre ray, 1.067 m left of optical axis
        val targetPose = TestWorld.targetPose(targetX, -8f)
        val p = peer(pose = targetPose)
        val cap = p.calibration.estimateCapsule(targetPose)
        val opticalAxis = Ray(cam.pose.position, cam.pose.forward)
        assertNull(Geometry.rayCapsuleIntersection(opticalAxis, cap.copy(radius = 0.516f)))

        val res = HitResolver.resolve(ShotRequest(1, 0, 1, frameTime, cam), listOf(p), lenient)
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
        assertTrue("rayDirection=${res.rayDirection}", res.rayDirection.x < -0.1f)
        assertEquals(1f, res.rayDirection.length(), 1e-4f)
    }

    @Test fun offAxisAimPointHitsTargetAtThatPixel() {
        val cam = TestWorld.camera()
        val targetPose = TestWorld.targetPose(2f, -8f)
        val p = peer(pose = targetPose)
        val cap = p.calibration.estimateCapsule(targetPose)
        // Centre crosshair misses a target 2 m to the right.
        val centre = HitResolver.resolve(ShotRequest(1, 0, 1, frameTime, cam), listOf(p), lenient)
        assertEquals(Verdict.MISS, centre.verdict)
        // Normalized pixel that projects the target capsule centre hits when passed as aimPoint.
        val aim = cam.projectNormalized(cap.center)!!
        val aimed = HitResolver.resolve(
            ShotRequest(1, 0, 1, frameTime, cam, aimPoint = aim), listOf(p), lenient,
        )
        assertEquals(Verdict.HIT, aimed.verdict)
        assertEquals(2, aimed.targetId)
    }

    @Test fun duplicatePeerIdsAreDeduplicatedDeterministically() {
        val nearPose = TestWorld.targetPose(0f, -6f)
        val farPose = TestWorld.targetPose(0f, -9f)
        // Same id twice: the last entry wins (matching associate()) and only one candidate is produced.
        val first = peer(id = 2, pose = nearPose)
        val winner = peer(id = 2, pose = farPose)
        val res = HitResolver.resolve(
            ShotRequest(1, 0, 1, frameTime, TestWorld.camera()), listOf(first, winner), lenient,
        )
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
        assertEquals(1, res.candidates.size)
        assertTrue("distance=${res.candidates[0].distanceMeters}", res.candidates[0].distanceMeters > 8.0f)
    }

    @Test fun detectorTimestampOverflowIsTreatedAsStale() {
        val pose = TestWorld.targetPose(0f, -8f)
        // A peer sample stamped at Long.MIN_VALUE with a detector frame stamped 0: the old
        // abs(0 - Long.MIN) overflowed to Long.MIN (negative <= maxAge) and made the frame "fresh".
        val minRecord = PoseRecord(1, Long.MIN_VALUE, pose.position, pose.rotation)
        val p = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, listOf(minRecord))
        val box = TestWorld.projectedBox(TestWorld.camera(), pose)
        val frame = DetectorFrame(0L, TestWorld.W, TestWorld.H, listOf(TestWorld.detectionFor(box, 0.005f)))
        val shot = ShotRequest(1, 0, 1, Long.MIN_VALUE, TestWorld.camera(), detectorFrame = frame)
        val res = HitResolver.resolve(shot, listOf(p))
        assertEquals(Verdict.BLOCKED_NO_PERSON, res.verdict)
        assertTrue((res.evidenceFlags and EvidenceFlags.DETECTOR_STALE) != 0)
        assertEquals(Long.MAX_VALUE, Geometry.absDiffLong(0L, Long.MIN_VALUE))
    }

    @Test fun depthVetoAndCalibrationHandleOverflowAndNonFiniteValues() {
        val overflow = DepthVeto.evaluate(
            8f, DepthSample(2f, 0.9f, true, timestampNs = 0L), Long.MIN_VALUE, DepthVetoPolicy(),
        )
        assertEquals(DepthVetoStatus.NO_OPINION, overflow.status)
        assertTrue(overflow.reason.startsWith("DEPTH_STALE"))

        val nan = BodyCalibration(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, Float.NEGATIVE_INFINITY).sanitized()
        assertEquals(BodyCalibration.DEFAULT, nan)

        val b = PoseHistoryBuffer()
        b.add(PoseRecord(1, 1_000L, Vec3(Float.NaN, 0f, 0f), Quat.IDENTITY))
        assertEquals(TrackingState.LOST, b.sampleAt(1_000L)!!.tracking)
    }

    @Test fun lowConfidenceLenientAtRangeStillBlocks() {
        val far = TestWorld.targetPose(0f, -20f)
        val lowConfSamples = TestWorld.staticSamples(far, frameTime).map { it.copy(confidence = 0.2f) }
        val p = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, lowConfSamples)
        val res = HitResolver.resolve(
            ShotRequest(1, 0, 1, frameTime, TestWorld.camera()),
            listOf(p),
            HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.AUTO)),
        )
        assertEquals(Verdict.BLOCKED_NO_PERSON, res.verdict)
        assertEquals(0, res.evidenceFlags and EvidenceFlags.DETECTOR_CONFIRMED)
    }
}
