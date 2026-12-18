package com.realwar.core

import com.realwar.core.depth.DepthSample
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraModel
import com.realwar.core.math.NormRect
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.vision.Detection
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.Random

/**
 * Deterministic Monte-Carlo gate simulation using the REAL core HitResolver, DetectorVetter and
 * DepthVeto. Detection boxes and depth noise are synthetic models (no physical phone involved);
 * these numbers validate logic and tuning, and are labelled SIMULATED in docs/measurements.md.
 */
class GateSimulationTest {
    private val ms = 1_000_000L
    private val sin = { d: Double -> kotlin.math.sin(Math.toRadians(d)) }

    private fun cameraWithJitter(rng: Random, yawSigmaDeg: Float = 1.1f, pitchSigmaDeg: Float = 0.7f): CameraModel {
        val yaw = Math.toRadians(rng.nextGaussian() * yawSigmaDeg.toDouble()).toFloat()
        val pitch = Math.toRadians(rng.nextGaussian() * pitchSigmaDeg.toDouble()).toFloat()
        return CameraModel(Pose(Vec3(0f, 1.5f, 0f), Quat.fromYawPitch(yaw, pitch)), TestWorld.INTRINSICS)
    }

    /**
     * Resolves one clean-shot trial from deterministic [sceneSeed] (camera jitter, target pose noise,
     * detector box noise) and optional [depthSeed] (depth noise). Using independent seeds lets us
     * resolve the exact same scene with and without depth.
     */
    private fun cleanVerdict(
        distance: Float,
        frameTimeNs: Long,
        sceneSeed: Long,
        depthSeed: Long?,
        withDetector: Boolean,
        policy: HitPolicy,
        poseErrorSigma: Float = 0.15f,
    ): Verdict {
        val rng = Random(sceneSeed)
        val cam = cameraWithJitter(rng)
        val truePose = TestWorld.targetPose(0f, -distance)
        val errX = (rng.nextGaussian() * poseErrorSigma).toFloat()
        val errZ = (rng.nextGaussian() * poseErrorSigma * 0.5f).toFloat()
        val receivedPose = Pose(truePose.position + Vec3(errX, 0f, errZ), truePose.rotation)
        val peer = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, TestWorld.staticSamples(receivedPose, frameTimeNs, count = 5))

        val detector: DetectorFrame? = if (withDetector) {
            // Detector sees where the real person actually appears in the jittered camera.
            val trueBox = cam.projectCapsuleBox(BodyCalibration.DEFAULT.estimateCapsule(truePose))
            if (trueBox != null && trueBox.area > 1e-5f) {
                val scale = 1.0f + ((rng.nextDouble() - 0.5) * 0.04).toFloat()
                val cx = trueBox.centerX + ((rng.nextDouble() - 0.5) * 0.01).toFloat()
                val cy = trueBox.centerY + ((rng.nextDouble() - 0.5) * 0.01).toFloat()
                val hw = trueBox.width * scale * 0.5f
                val hh = trueBox.height * scale * 0.5f
                val noisy = NormRect(cx - hw, cy - hh, cx + hw, cy + hh).clamped01()
                DetectorFrame(frameTimeNs, TestWorld.W, TestWorld.H, listOf(Detection(noisy, 0.88f, 0)))
            } else null
        } else null

        val depth: DepthSample? = if (depthSeed != null) {
            val dr = Random(depthSeed)
            val hitT = distance - 0.42f
            // Depth error grows quadratically with distance (synthetic sigma model).
            val sigma = 0.02f + 0.004f * distance * distance
            val depthValue = hitT + (dr.nextGaussian() * sigma).toFloat()
            DepthSample(depthValue.coerceAtLeast(0.2f), 0.9f, true, frameTimeNs, "sim_depth")
        } else null

        val shot = ShotRequest(1, 0, 1, frameTimeNs, cam, detectorFrame = detector, depthSample = depth)
        return HitResolver.resolve(shot, listOf(peer), policy).verdict
    }

    @Test fun m4GeometricRecallAndBystanderFalseHitsWithoutVision() {
        val rng = Random(20261218L)
        val frame = 1_000_000 * ms
        val lenient = HitPolicy(detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))
        println("GATE_SIM M4 geometric-only (no vision/depth), aim sigma 1.1deg yaw/0.7deg pitch, pose noise sigma 0.15m")
        for (d in listOf(5f, 10f, 20f)) {
            val n = 2000
            var hits = 0
            repeat(n) {
                if (cleanVerdict(d, frame, rng.nextLong(), null, withDetector = false, policy = lenient) == Verdict.HIT) hits++
            }
            val recall = hits * 100.0 / n
            println("GATE_SIM M4 recall distance=${d.toInt()}m hits=$hits/$n recall=${fmt(recall)}%")
            if (d <= 10f) assertTrue("sim recall <=10m $recall%", recall >= 90.0)
            else assertTrue("sim recall 20m $recall%", recall >= 75.0)
        }
        // Bystander alone in crosshair, no in-game player on the ray: person detection present, geometry none.
        var falseHits = 0
        val n = 1000
        repeat(n) {
            val cam = cameraWithJitter(rng, 0.2f, 0.2f)
            val byBox = TestWorld.bystanderBoxAt(cam, 5f)
            val det = DetectorFrame(frame, TestWorld.W, TestWorld.H, listOf(Detection(byBox, 0.95f, 0)))
            val res = HitResolver.resolve(ShotRequest(1, 0, 1, frame, cam, detectorFrame = det), emptyList())
            if (res.verdict == Verdict.HIT) falseHits++
        }
        val rate = falseHits * 100.0 / n
        println("GATE_SIM M4 bystander-only falseHits=$falseHits/$n rate=${fmt(rate)}%")
        assertEquals(0, falseHits)
    }

    @Test fun m5BystanderFalseHitRateWithDetectorVeto() {
        val rng = Random(77123L)
        val frame = 1_000_000 * ms
        val policy = HitPolicy() // AUTO strict under 15 m
        println("GATE_SIM M5 bystander scenarios with detector veto (synthetic oracle boxes, no depth)")

        val n = 2000
        var falseA = 0
        repeat(n) {
            val cam = cameraWithJitter(rng, 0.2f, 0.2f)
            val det = DetectorFrame(frame, TestWorld.W, TestWorld.H, listOf(Detection(TestWorld.bystanderBoxAt(cam, 5f), 0.95f, 0)))
            if (HitResolver.resolve(ShotRequest(1, 0, 1, frame, cam, detectorFrame = det), emptyList(), policy).verdict == Verdict.HIT) falseA++
        }
        println("GATE_SIM M5 bystander_alone falseHits=$falseA/$n rate=${fmt(falseA * 100.0 / n)}%")
        assertEquals(0, falseA)

        // In-game player at D behind a bystander 5 m from the shooter; detector returns bystander only.
        for (d in listOf(10f, 15f, 20f)) {
            var falseB = 0
            val m = 1500
            repeat(m) {
                val cam = cameraWithJitter(rng, 0.4f, 0.4f)
                val targetPose = TestWorld.targetPose(0f, -d)
                val peer = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, TestWorld.staticSamples(targetPose, frame, 5))
                val by = TestWorld.bystanderBoxAt(cam, 5f)
                val scale = 1.0f + ((rng.nextDouble() - 0.5) * 0.06).toFloat()
                val cx = by.centerX + ((rng.nextDouble() - 0.5) * 0.02).toFloat()
                val noisyBy = NormRect(cx - by.width * scale / 2, by.top, cx + by.width * scale / 2, by.bottom)
                val det = DetectorFrame(frame, TestWorld.W, TestWorld.H, listOf(Detection(noisyBy, 0.95f, 0)))
                val res = HitResolver.resolve(ShotRequest(1, 0, 1, frame, cam, detectorFrame = det), listOf(peer), policy)
                if (res.verdict == Verdict.HIT) falseB++
            }
            val rateB = falseB * 100.0 / m
            println("GATE_SIM M5 player_behind_bystander target=${d.toInt()}m bystander=5m falseHits=$falseB/$m rate=${fmt(rateB)}%")
            assertTrue("bystander false hit rate $rateB% > 1% at target ${d}m", rateB <= 1.0)
        }

        // Bystander at 5 m hides a 20 m player; detector misses the bystander, depth (T1) is the backstop.
        var falseC = 0
        val k = 1000
        repeat(k) {
            val cam = cameraWithJitter(rng, 0.4f, 0.4f)
            val targetPose = TestWorld.targetPose(0f, -20f)
            val peer = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, TestWorld.staticSamples(targetPose, frame, 5))
            val depth = DepthSample(5.0f + (rng.nextGaussian() * 0.15).toFloat(), 0.9f, true, frame, "sim_depth")
            val det = DetectorFrame(frame, TestWorld.W, TestWorld.H, emptyList())
            val res = HitResolver.resolve(ShotRequest(1, 0, 1, frame, cam, detectorFrame = det, depthSample = depth), listOf(peer), policy)
            if (res.verdict == Verdict.HIT) falseC++
        }
        println("GATE_SIM M5 T1_depth_backstop bystander_missed target=20m bystander=5m falseHits=$falseC/$k rate=${fmt(falseC * 100.0 / k)}%")
        assertEquals(0, falseC)
    }

    @Test fun m6DepthBlocksOccludersAndRarelyBlocksCleanShots() {
        val rng = Random(551234L)
        val frame = 1_000_000 * ms
        val policy = HitPolicy()
        println("GATE_SIM M6 depth veto with detector oracle, depth noise sigma=0.02+0.004*d^2")
        var maxCleanBlock = 0.0
        for (d in listOf(5f, 10f, 20f)) {
            val m = 4000
            var cleanCandidates = 0
            var blockedClean = 0
            var hitThrough = 0
            val occDist = when (d) { 5f -> 2.5f; 10f -> 5f; else -> 8f }
            repeat(m) {
                // Paired clean shot: identical scene seed resolved without and with depth noise.
                val sceneSeed = rng.nextLong()
                val depthSeed = rng.nextLong()
                val base = cleanVerdict(d, frame, sceneSeed, null, withDetector = true, policy = policy)
                if (base == Verdict.HIT) {
                    cleanCandidates++
                    val withDepth = cleanVerdict(d, frame, sceneSeed, depthSeed, withDetector = true, policy = policy)
                    if (withDepth == Verdict.BLOCKED_OCCLUDER) blockedClean++
                }

                // Occluder shot: occluder is half the distance to the target and depth reports it.
                val cam = cameraWithJitter(rng, 1.1f, 0.7f)
                val targetPose = TestWorld.targetPose(0f, -d)
                val peer = PeerHitInput(2, 1, BodyCalibration.DEFAULT, true, TestWorld.staticSamples(targetPose, frame, 5))
                val trueBox = cam.projectCapsuleBox(BodyCalibration.DEFAULT.estimateCapsule(targetPose))
                val det = if (trueBox != null) DetectorFrame(
                    frame, TestWorld.W, TestWorld.H,
                    listOf(Detection(trueBox.expanded(0.02f, 0.02f), 0.9f, 0)),
                ) else null
                val depth = DepthSample(occDist + (rng.nextGaussian() * 0.1).toFloat(), 0.9f, true, frame, "sim_depth")
                val res = HitResolver.resolve(ShotRequest(1, 0, 1, frame, cam, detectorFrame = det, depthSample = depth), listOf(peer), policy)
                // Any HIT with an occluder in front (depth says occDist) is a hit-through-occluder failure.
                if (res.verdict == Verdict.HIT) hitThrough++
            }
            val cleanBlockRate = if (cleanCandidates == 0) 0.0 else blockedClean * 100.0 / cleanCandidates
            val hitThroughRate = hitThrough * 100.0 / m
            if (cleanBlockRate > maxCleanBlock) maxCleanBlock = cleanBlockRate
            println("GATE_SIM M6 distance=${d.toInt()}m occluder=${occDist}m cleanShotBlock=$blockedClean/$cleanCandidates (${fmt(cleanBlockRate)}%) hitThroughOccluder=$hitThrough/$m (${fmt(hitThroughRate)}%)")
            assertTrue("hit-through-occluder $hitThroughRate% > 2% at ${d}m", hitThroughRate <= 2.0)
            assertTrue("clean-shot block $cleanBlockRate% > 2% at ${d}m", cleanBlockRate <= 2.0)
        }
        assertTrue(maxCleanBlock <= 2.0)
    }

    @Test fun r3TrueHitRecallAndM2DriftHypothesisSimulation() {
        val rng = Random(42L)
        val frame = 1_000_000 * ms
        println("GATE_SIM R3 clean-shot recall with geometry + detector + depth (valid noisy depth)")
        for (d in listOf(5f, 10f, 20f)) {
            val n = 2000
            var hits = 0
            repeat(n) {
                if (cleanVerdict(d, frame, rng.nextLong(), rng.nextLong(), withDetector = true, policy = HitPolicy()) == Verdict.HIT) hits++
            }
            println("GATE_SIM R3 recall distance=${d.toInt()}m hits=$hits/$n recall=${fmt(hits * 100.0 / n)}%")
        }

        // M2: purely analytical drift sensitivity, NOT an ARCore measurement. Assumes yaw drift
        // 0.3 deg/min and position drift 0.02 m/min; ghost error for a target 10 m from the poster.
        val driftDegPerMin = 0.3
        val posDriftPerMin = 0.02
        val errNoResync = 10.0 * sin(driftDegPerMin * 5.0) + posDriftPerMin * 5.0
        val errResync60 = 10.0 * sin(driftDegPerMin) + posDriftPerMin
        println("GATE_SIM M2 analytical only: assumed yaw drift 0.3deg/min, pos 0.02m/min -> 10m ghost error at 5min (no resync)=${fmt(errNoResync)}m, with 60s resync=${fmt(errResync60)}m")
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
