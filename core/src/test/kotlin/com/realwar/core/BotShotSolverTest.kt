package com.realwar.core

import com.realwar.core.game.BotShotSolver
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class BotShotSolverTest {
    private val ms = 1_000_000L
    private val frameTime = 10_000 * ms
    private val botPose = Pose(Vec3(0f, 1.5f, 0f), Quat.IDENTITY) // bot phone at origin looking -Z
    private val policy = BotShotSolver.shotPolicy()

    private fun targetPeer(bodyCenter: Vec3, alive: Boolean = true, team: Int = 1): PeerHitInput {
        val phone = TestWorld.phonePoseForBodyCenter(bodyCenter, Vec3(0f, 0f, 1f), BodyCalibration.DEFAULT)
        return PeerHitInput(1, team, BodyCalibration.DEFAULT, alive, TestWorld.staticSamples(phone, frameTime))
    }

    private fun fireAt(
        bodyCenter: Vec3,
        yawError: Float = 0f,
        pitchError: Float = 0f,
        peers: List<PeerHitInput> = listOf(targetPeer(bodyCenter)),
        botTeam: Int = 2,
        policyOverride: com.realwar.core.hit.HitPolicy = policy,
    ) = BotShotSolver.fire(
        botPose = botPose, botId = 2, botTeam = botTeam, aimPointWorld = bodyCenter,
        yawErrorRad = yawError, pitchErrorRad = pitchError, frameTimeNs = frameTime, shotSeq = 1,
        weaponId = 0, peers = peers, policy = policyOverride,
    )

    @Test fun zeroAimErrorHitsTargetsAcrossTheArena() {
        for (dist in listOf(5f, 6.5f, 10.5f, 14.5f, 20f)) {
            for (laneDeg in listOf(-15f, 0f, 15f)) {
                val lane = Math.toRadians(laneDeg.toDouble())
                val bodyCenter = Vec3((-Math.sin(lane) * dist).toFloat(), 1.1f, (-Math.cos(lane) * dist).toFloat())
                val res = fireAt(bodyCenter)
                assertTrue("dist=$dist lane=$laneDeg summary=${res.resolution.summary}", res.hit)
                assertEquals(1, res.targetId)
                assertEquals(com.realwar.core.hit.Verdict.HIT, res.resolution.verdict)
            }
        }
    }

    @Test fun aimErrorIsResolvedGeometricallyNotByDice() {
        val center = Vec3(0f, 1.1f, -8f)
        // Small yaw error stays inside the capsule's angular slack; a larger one misses cleanly.
        assertTrue(fireAt(center, yawError = 0.03f).hit)
        val miss = fireAt(center, yawError = 0.25f)
        assertFalse(miss.hit)
        assertNull(miss.targetId)
        assertEquals(com.realwar.core.hit.Verdict.MISS, miss.resolution.verdict)
        // Pitch error beyond the capsule height misses too.
        assertFalse(fireAt(center, pitchError = 0.6f).hit)
        // Yaw error to the left vs right is symmetric in hit/miss.
        assertEquals(fireAt(center, yawError = 0.25f).hit, fireAt(center, yawError = -0.25f).hit)
    }

    @Test fun onlyLiveEligibleGeometricTargetsCanBeHit() {
        val center = Vec3(0f, 1.1f, -8f)
        assertFalse(fireAt(center, peers = emptyList()).hit)
        assertFalse(fireAt(center, peers = listOf(targetPeer(center, alive = false))).hit)
        // Same-team target is excluded unless friendly fire is enabled in the policy.
        assertFalse(fireAt(center, peers = listOf(targetPeer(center, team = 2)), botTeam = 2).hit)
        assertTrue(
            fireAt(center, peers = listOf(targetPeer(center, team = 2)), botTeam = 2, policyOverride = BotShotSolver.shotPolicy(friendlyFire = true)).hit,
        )
        // Out of range.
        assertFalse(fireAt(Vec3(0f, 1.1f, -60f)).hit)
    }

    @Test fun solverIsDeterministicAndAimPoseSignsAreConsistent() {
        val center = Vec3(2f, 1.1f, -8f)
        val a = fireAt(center, yawError = 0.02f, pitchError = -0.01f)
        val b = fireAt(center, yawError = 0.02f, pitchError = -0.01f)
        assertEquals(a.resolution.verdict, b.resolution.verdict)
        assertEquals(a.resolution.targetId, b.resolution.targetId)
        assertEquals(a.resolution.targetDistanceMeters, b.resolution.targetDistanceMeters)
        assertEquals(a.botPose.position, b.botPose.position)
        assertEquals(a.botPose.rotation.x, b.botPose.rotation.x, 0f)
        // Positive yaw error turns view left (negative X) relative to a target straight ahead.
        val straight = Vec3(0f, 1.5f, -8f)
        val base = BotShotSolver.aimPose(botPose, straight, 0f, 0f)
        val left = BotShotSolver.aimPose(botPose, straight, 0.1f, 0f)
        assertTrue(left.forward.x < base.forward.x)
        // Positive pitch error turns view up (positive Y).
        val up = BotShotSolver.aimPose(botPose, straight, 0f, 0.1f)
        assertTrue(up.forward.y > base.forward.y)
    }

    @Test fun angularHalfWidthMatchesEffectiveCapsuleAndClampsSlack() {
        // 8 m: (0.42 radius + 0.04 slack + 8*0.007 angular)/8 = 0.0645 rad
        assertEquals(0.0645f, BotShotSolver.angularHalfWidth(8f, policy), 1e-4f)
        // 40 m: angular slack capped at 0.25 m -> (0.42+0.04+0.25)/40
        assertEquals(0.01775f, BotShotSolver.angularHalfWidth(40f, policy), 1e-4f)
    }

    @Test fun tighterAimGaussianProducesMoreGeometricHits() {
        val center = Vec3(0f, 1.1f, -8f)
        val halfWidth = BotShotSolver.angularHalfWidth(8f, policy)
        fun rate(spreadFactor: Float, seed: Long): Float {
            val rng = Random(seed)
            val sigma = halfWidth * spreadFactor
            var hits = 0
            val n = 600
            repeat(n) {
                val yaw = (rng.nextGaussian() * sigma).toFloat()
                val pitch = (rng.nextGaussian() * sigma).toFloat()
                if (fireAt(center, yaw, pitch).hit) hits++
            }
            return hits.toFloat() / n
        }
        val tight = rate(0.5f, 7L)
        val normal = rate(2.3f, 7L)
        val wide = rate(6.0f, 7L)
        assertTrue("tight=$tight normal=$normal wide=$wide", tight > 0.8f)
        assertTrue("tight=$tight normal=$normal wide=$wide", normal in 0.08f..0.40f)
        assertTrue("tight=$tight normal=$normal wide=$wide", wide < 0.08f)
        assertTrue(tight > normal && normal > wide)
    }
}
