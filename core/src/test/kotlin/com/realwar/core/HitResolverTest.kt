package com.realwar.core

import com.realwar.core.depth.DepthSample
import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.depth.DepthVetoStatus
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.EvidenceFlags
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.math.Pose
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import com.realwar.core.vision.Detection
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.DetectorVetoStatus
import com.realwar.core.vision.NoDetectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HitResolverTest {
    private val ms = 1_000_000L
    private val frameTime = 10_000 * ms
    private val cam = TestWorld.camera()

    private fun peer(
        id: Int = 2,
        team: Int = 1,
        pose: Pose = TestWorld.targetPose(0f, -8f),
        samples: List<PoseRecord> = TestWorld.staticSamples(pose, frameTime),
        alive: Boolean = true,
        calibration: BodyCalibration = BodyCalibration.DEFAULT,
    ) = PeerHitInput(id, team, calibration, alive, samples)

    private fun frameFor(pose: Pose, timestampNs: Long = frameTime, extra: List<Detection> = emptyList()): DetectorFrame {
        val box = TestWorld.projectedBox(cam, pose)
        return DetectorFrame(
            timestampNs = timestampNs, imageWidth = TestWorld.W, imageHeight = TestWorld.H,
            detections = listOf(TestWorld.detectionFor(box, 0.005f)) + extra,
        )
    }

    private fun shot(
        detector: DetectorFrame? = null,
        depth: DepthSample? = null,
        shooterTeam: Int = 0,
        timeNs: Long = frameTime,
    ) = ShotRequest(
        shooterId = 1, shooterTeam = shooterTeam, shotSeq = 1, frameTimeNs = timeNs,
        camera = cam, detectorFrame = detector, depthSample = depth,
    )

    @Test fun cleanShotConfirmedByMatchingPersonDetectionIsHit() {
        val p = peer()
        val res = HitResolver.resolve(shot(detector = frameFor(p.samples.last().pose)), listOf(p))
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
        assertTrue(res.targetDistanceMeters!! in 7.0f..7.8f)
        assertTrue((res.evidenceFlags and EvidenceFlags.GEOMETRY) != 0)
        assertTrue((res.evidenceFlags and EvidenceFlags.DETECTOR_CONFIRMED) != 0)
        assertEquals(DetectorVetoStatus.CONFIRMED_TARGET, res.detectorVeto!!.status)
    }

    @Test fun personAtCrosshairWithNoGeometricPlayerNeverCreatesHit() {
        // No peers at all, person detection at crosshair.
        val det = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, listOf(Detection(NormRect(0.35f, 0.2f, 0.65f, 0.85f), 0.99f, 0)))
        val res = HitResolver.resolve(shot(detector = det), emptyList())
        assertEquals(Verdict.MISS, res.verdict)
        assertNull(res.targetId)
        assertFalse(res.isHit)
    }

    @Test fun nearBystanderHidesFarPlayerAndBlocks() {
        val pose = TestWorld.targetPose(0f, -15f)
        val p = peer(pose = pose)
        val bystander = Detection(TestWorld.bystanderBoxAt(cam, 5f), 0.96f, 0)
        val det = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, listOf(bystander))
        val res = HitResolver.resolve(shot(detector = det), listOf(p))
        assertEquals(Verdict.BLOCKED_BYSTANDER, res.verdict)
        assertEquals(DetectorVetoStatus.BLOCKED_BYSTANDER, res.detectorVeto!!.status)
        assertTrue((res.evidenceFlags and EvidenceFlags.BLOCKED_BYSTANDER) != 0)
        assertTrue(res.summary.contains("BYSTANDER"))
    }

    @Test fun noDetectionStrictUnder15mAndLenientAtRange() {
        val near = peer(pose = TestWorld.targetPose(0f, -10f))
        val empty = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, emptyList())
        val nearRes = HitResolver.resolve(shot(detector = empty), listOf(near))
        assertEquals(Verdict.BLOCKED_NO_PERSON, nearRes.verdict)
        assertEquals(DetectorVetoStatus.BLOCKED_NO_DETECTION, nearRes.detectorVeto!!.status)

        val far = peer(pose = TestWorld.targetPose(0f, -20f))
        val farFrame = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, emptyList())
        val farRes = HitResolver.resolve(shot(detector = farFrame), listOf(far))
        assertEquals(Verdict.HIT, farRes.verdict)
        assertEquals(DetectorVetoStatus.ALLOWED_LENIENT, farRes.detectorVeto!!.status)
        assertTrue((farRes.evidenceFlags and EvidenceFlags.DETECTOR_LENIENT) != 0)

        // No frame at all with explicit LENIENT policy -> allowed by geometry.
        val lenientPolicy = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))
        val lenientRes = HitResolver.resolve(shot(), listOf(near), lenientPolicy)
        assertEquals(Verdict.HIT, lenientRes.verdict)
        val strictPolicy = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.STRICT))
        val strictFar = HitResolver.resolve(shot(), listOf(far), strictPolicy)
        assertEquals(Verdict.BLOCKED_NO_PERSON, strictFar.verdict)
    }

    @Test fun staleDetectorFrameIsTreatedAsNoDetection() {
        val p = peer(pose = TestWorld.targetPose(0f, -10f))
        val stale = frameFor(p.samples.last().pose, timestampNs = frameTime - 400 * ms)
        val res = HitResolver.resolve(shot(detector = stale), listOf(p))
        assertEquals(Verdict.BLOCKED_NO_PERSON, res.verdict)
        assertTrue((res.evidenceFlags and EvidenceFlags.DETECTOR_STALE) != 0)
        assertFalse(res.detectorVeto!!.frameUsable)
    }

    @Test fun depthVetoBlocksOnlyWhenValidConfidentAndClearlyNearer() {
        val p = peer(pose = TestWorld.targetPose(0f, -6f))
        val hitDist = HitResolver.resolve(shot(), listOf(p), HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))).targetDistanceMeters!!
        val det = frameFor(p.samples.last().pose)

        fun depth(distance: Float, confidence: Float = 0.9f, valid: Boolean = true, ts: Long = frameTime) =
            DepthSample(distance, confidence, valid, ts, "test")

        val blocked = HitResolver.resolve(shot(det, depth(2.0f)), listOf(p))
        assertEquals(Verdict.BLOCKED_OCCLUDER, blocked.verdict)
        assertEquals(DepthVetoStatus.BLOCKED_OCCLUDER, blocked.depthVeto!!.status)
        assertTrue((blocked.evidenceFlags and EvidenceFlags.BLOCKED_OCCLUDER) != 0)

        // Low confidence, invalid, stale, and slightly nearer within margin -> no opinion / clear -> HIT.
        for (sample in listOf(
            depth(2.0f, confidence = 0.3f),
            depth(2.0f, valid = false),
            depth(2.0f, ts = frameTime - 500 * ms),
            depth(hitDist - 0.1f),
            depth(hitDist + 1f),
        )) {
            val res = HitResolver.resolve(shot(det, sample), listOf(p))
            assertEquals("sample=$sample", Verdict.HIT, res.verdict)
            assertFalse(res.depthVeto!!.blocking)
        }
    }

    @Test fun depthMarginGrowsQuadratically() {
        val policy = DepthVetoPolicy()
        val m5 = com.realwar.core.depth.DepthVeto.marginFor(5f, policy)
        val m10 = com.realwar.core.depth.DepthVeto.marginFor(10f, policy)
        val m20 = com.realwar.core.depth.DepthVeto.marginFor(20f, policy)
        assertEquals(0.65f, m5, 1e-4f)
        assertEquals(1.55f, m10, 1e-4f)
        assertEquals(5.15f, m20, 1e-4f)
        assertTrue(m10 > 2 * m5)

        // Target 10m, depth 9.0 (1m nearer, inside 1.55 margin) -> clear; depth 8.0 -> blocked.
        val clear = com.realwar.core.depth.DepthVeto.evaluate(10f, DepthSample(9.0f, 0.9f, true, frameTime), frameTime, policy)
        assertEquals(DepthVetoStatus.CLEAR, clear.status)
        val block = com.realwar.core.depth.DepthVeto.evaluate(10f, DepthSample(8.0f, 0.9f, true, frameTime), frameTime, policy)
        assertEquals(DepthVetoStatus.BLOCKED_OCCLUDER, block.status)
    }

    @Test fun interpolatesPeerPoseToFrameTimestampInsteadOfNewest() {
        // Target at 8m. Samples bracket frameTime(10000ms): x=-1.0 at 9950ms, x=+1.0 at 10050ms.
        val t = frameTime
        val pLeft = TestWorld.targetPose(-1f, -8f)
        val pRight = TestWorld.targetPose(1f, -8f)
        val samples = listOf(
            PoseRecord(1, t - 50 * ms, pLeft.position, pLeft.rotation),
            PoseRecord(2, t + 50 * ms, pRight.position, pRight.rotation),
        )
        val p = peer(pose = TestWorld.targetPose(0f, -8f), samples = samples)
        val oracleAtFrame = TestWorld.targetPose(0f, -8f)
        val res = HitResolver.resolve(shot(detector = frameFor(oracleAtFrame)), listOf(p))
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
        assertTrue(res.candidates[0].distanceMeters < 8f)
    }

    @Test fun extrapolatesCappedUpTo150msThenDropsCandidate() {
        val pose = TestWorld.targetPose(0f, -8f)
        val samples = listOf(
            PoseRecord(1, frameTime - 100 * ms, pose.position, pose.rotation),
            PoseRecord(2, frameTime - 50 * ms, pose.position, pose.rotation),
        )
        val p = peer(pose = pose, samples = samples)
        val frame1050 = frameTime + 100 * ms // 100 ms past newest sample
        val det = frameFor(pose, timestampNs = frame1050)
        val res = HitResolver.resolve(shot(det, timeNs = frame1050), listOf(p))
        assertEquals(Verdict.HIT, res.verdict)
        assertTrue(res.candidates[0].extrapolated)
        assertTrue((res.evidenceFlags and EvidenceFlags.TARGET_EXTRAPOLATED) != 0)

        // 151ms past newest sample -> excluded, even with person at crosshair.
        val frame1101 = frameTime + 151 * ms
        val lateDet = frameFor(pose, timestampNs = frame1101)
        val late = HitResolver.resolve(shot(lateDet, timeNs = frame1101), listOf(p))
        assertEquals(Verdict.MISS, late.verdict)
    }

    @Test fun pausedTrackingOrDeadPeerCannotBeHit() {
        val pose = TestWorld.targetPose(0f, -8f)
        val pausedSamples = TestWorld.staticSamples(pose, frameTime).mapIndexed { i, s ->
            if (i == 3) s.copy(tracking = TrackingState.PAUSED) else s
        }
        val paused = peer(pose = pose, samples = pausedSamples)
        assertEquals(Verdict.MISS, HitResolver.resolve(shot(detector = frameFor(pose)), listOf(paused)).verdict)

        val dead = peer(pose = pose, alive = false)
        assertEquals(Verdict.MISS, HitResolver.resolve(shot(detector = frameFor(pose)), listOf(dead)).verdict)
        // A dead peer is also not projected for association.
        val alive = peer(pose = pose)
        val deadLookalike = peer(id = 3, pose = pose, alive = false)
        val res = HitResolver.resolve(shot(detector = frameFor(pose)), listOf(alive, deadLookalike))
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
    }

    @Test fun friendlyFireOffExcludesTeammateUnlessEnabled() {
        val pose = TestWorld.targetPose(0f, -8f)
        val teammate = peer(team = 0, pose = pose)
        val det = frameFor(pose)
        val res = HitResolver.resolve(shot(det), listOf(teammate))
        assertEquals(Verdict.MISS, res.verdict)
        val allowed = HitResolver.resolve(shot(det), listOf(teammate), HitPolicy(friendlyFire = true))
        assertEquals(Verdict.HIT, allowed.verdict)
    }

    @Test fun nearestGeometricCandidateWinsAndTeammateBlocksLineOfFire() {
        val nearPose = TestWorld.targetPose(0f, -5f)
        val farPose = TestWorld.targetPose(0f, -9f)
        val near = peer(id = 2, pose = nearPose)
        val far = peer(id = 3, pose = farPose)
        // Detector sees both people (overlapping at crosshair).
        val det = DetectorFrame(
            frameTime, TestWorld.W, TestWorld.H,
            listOf(TestWorld.detectionFor(TestWorld.projectedBox(cam, nearPose), 0.005f), TestWorld.detectionFor(TestWorld.projectedBox(cam, farPose), 0.005f)),
        )
        val res = HitResolver.resolve(shot(det), listOf(far, near))
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
        assertEquals(2, res.candidates.size)
        assertTrue(res.candidates[0].distanceMeters < res.candidates[1].distanceMeters)

        // Only nearest tracked: far candidate behind is still hit when near is paused (detector lenient/no person at crosshair treated as bystander if a box remains).
        val nearPaused = near.copy(samples = near.samples.mapIndexed { i, s -> if (i == 3) s.copy(tracking = TrackingState.PAUSED) else s })
        val farOnlyDet = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, listOf(TestWorld.detectionFor(TestWorld.projectedBox(cam, farPose), 0.005f)))
        val farRes = HitResolver.resolve(shot(farOnlyDet), listOf(far, nearPaused))
        assertEquals(Verdict.HIT, farRes.verdict)
        assertEquals(3, farRes.targetId)

        // Teammate at 5m, enemy at 9m: the teammate's body blocks the line of fire geometrically
        // (before any detector evidence is needed), so the enemy behind is never damaged.
        val teammateNear = peer(id = 2, team = 0, pose = nearPose)
        val enemyFar = peer(id = 3, team = 1, pose = farPose)
        val detTeammateOnly = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, listOf(TestWorld.detectionFor(TestWorld.projectedBox(cam, nearPose), 0.005f)))
        val blockRes = HitResolver.resolve(shot(detTeammateOnly), listOf(teammateNear, enemyFar))
        assertEquals(Verdict.MISS, blockRes.verdict)
        assertNull(blockRes.targetId)
        assertTrue(blockRes.summary.contains("BLOCKED_BY_NON_TARGET_BODY"))
        assertTrue(blockRes.summary.contains("teammate"))
    }

    /**
     * Owner rule (A/B/C): B shoots A after A has died. A is still physically standing but out of the
     * game. C must never lose health from that shot, even when C stands right behind A.
     */
    @Test fun shootingDeadPlayerNeverDamagesLivePlayerBehindThem() {
        val aPose = TestWorld.targetPose(0f, -5f)
        val cPose = TestWorld.targetPose(0f, -9f)
        val deadA = peer(id = 2, team = 1, pose = aPose, alive = false)
        val liveC = peer(id = 3, team = 2, pose = cPose)
        // Geometry only (no detector/depth evidence): the host re-verification path.
        val geomOnly = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))
        val res = HitResolver.resolve(shot(), listOf(deadA, liveC), geomOnly)
        assertEquals(Verdict.MISS, res.verdict)
        assertNull(res.targetId)
        assertTrue(res.summary, res.summary.contains("BLOCKED_BY_NON_TARGET_BODY:player=2:dead"))

        // With A alive again (respawned), A is the one who gets hit, never C.
        val aliveA = deadA.copy(alive = true)
        val hitA = HitResolver.resolve(shot(), listOf(aliveA, liveC), geomOnly)
        assertEquals(Verdict.HIT, hitA.verdict)
        assertEquals(2, hitA.targetId)

        // C standing clear of A (off to the side) is unaffected: shooting at C still hits C.
        val cSide = peer(id = 3, team = 2, pose = TestWorld.targetPose(0f, -9f))
        val aAside = peer(id = 2, team = 1, pose = TestWorld.targetPose(3f, -5f), alive = false)
        val hitC = HitResolver.resolve(shot(), listOf(aAside, cSide), geomOnly)
        assertEquals(Verdict.HIT, hitC.verdict)
        assertEquals(3, hitC.targetId)
    }

    @Test fun deadPlayerBehindTargetDoesNotBlock() {
        val target = peer(id = 2, team = 1, pose = TestWorld.targetPose(0f, -5f))
        val deadBehind = peer(id = 3, team = 2, pose = TestWorld.targetPose(0f, -9f), alive = false)
        val geomOnly = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))
        val res = HitResolver.resolve(shot(), listOf(target, deadBehind), geomOnly)
        assertEquals(Verdict.HIT, res.verdict)
        assertEquals(2, res.targetId)
    }

    @Test fun detectorAtCrosshairMustMatchTargetNotSomeoneElse() {
        val nearPose = TestWorld.targetPose(0f, -5f)
        val farPose = TestWorld.targetPose(0f, -9f)
        val near = peer(id = 2, pose = nearPose)
        val far = peer(id = 3, pose = farPose)
        // Detection sized like the FAR player at crosshair, while nearest geometric target is NEAR.
        val farSized = TestWorld.detectionFor(TestWorld.projectedBox(cam, farPose), 0.0f)
        val det = DetectorFrame(frameTime, TestWorld.W, TestWorld.H, listOf(farSized))
        val res = HitResolver.resolve(shot(det), listOf(far, near))
        assertEquals(Verdict.BLOCKED_BYSTANDER, res.verdict)
        assertEquals(2, res.candidates.first().playerId)
    }

    @Test fun zeroOrNegativeExtrapolationNeverCrashesAndAimOffAxisMisses() {
        val pose = TestWorld.targetPose(2f, -8f)
        val p = peer(pose = pose)
        // Target is 2m right of crosshair; centre ray misses.
        val res = HitResolver.resolve(shot(frameFor(pose)), listOf(p))
        assertEquals(Verdict.MISS, res.verdict)
        assertTrue(res.evidenceFlags == 0)
    }

    @Test fun headshotOnlyWhenRayEntersTopOfCapsule() {
        val geomOnly = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))
        // Default world: shooter camera at 1.5 m looking level; target centre at 1.1 m -> body shot.
        val body = HitResolver.resolve(shot(), listOf(peer(pose = TestWorld.targetPose(0f, -8f))), geomOnly)
        assertEquals(Verdict.HIT, body.verdict)
        assertFalse(body.headshot)
        // Lower the target so the level ray crosses its head zone.
        val low = HitResolver.resolve(shot(), listOf(peer(pose = TestWorld.targetPose(0f, -8f, centerY = 0.70f))), geomOnly)
        assertEquals(Verdict.HIT, low.verdict)
        assertTrue(low.summary, low.headshot)
        assertTrue(low.summary.endsWith(":HEADSHOT"))
    }
}
