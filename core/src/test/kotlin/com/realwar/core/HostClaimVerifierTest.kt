package com.realwar.core

import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HostClaimVerifier
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.Verdict
import com.realwar.core.math.Pose
import com.realwar.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostClaimVerifierTest {
    private val ms = 1_000_000L
    private val frameTime = 10_000 * ms
    private val camera = TestWorld.camera()

    private fun peer(id: Int = 2, team: Int = 1, pose: Pose = TestWorld.targetPose(0f, -8f), alive: Boolean = true) =
        PeerHitInput(id, team, BodyCalibration.DEFAULT, alive, TestWorld.staticSamples(pose, frameTime))

    private fun rayTo(pose: Pose): Pair<Vec3, Vec3> {
        val center = BodyCalibration.DEFAULT.estimateCapsule(pose).center
        val origin = camera.pose.position
        return origin to (center - origin).normalized()
    }

    private fun verify(
        origin: Vec3,
        direction: Vec3,
        targetId: Int = 2,
        peers: List<PeerHitInput> = listOf(peer()),
        nowHostNs: Long = frameTime + 120 * ms,
        frameNs: Long = frameTime,
        shooterTeam: Int = 0,
        policy: HitPolicy = HitPolicy(),
    ) = HostClaimVerifier.verify(
        claimOrigin = origin, claimDirection = direction, frameTimeNs = frameNs, nowHostNs = nowHostNs,
        shooterId = 1, shooterTeam = shooterTeam, targetId = targetId, shotSeq = 7, weaponId = 0,
        peers = peers, policy = policy,
    )

    @Test fun cleanGeometricClaimIsAcceptedWithGeometryPolicy() {
        val pose = TestWorld.targetPose(0f, -8f)
        val (o, d) = rayTo(pose)
        // Default policy would be strict on missing detector frame; the verifier is geometry-only.
        val check = verify(o, d)
        assertTrue(check.reason, check.accepted)
        assertEquals("GEOMETRY_CONFIRMED", check.reason)
        assertEquals(Verdict.HIT, check.resolution!!.verdict)
        assertEquals(2, check.resolution!!.targetId)
    }

    @Test fun offAxisRayAndMissingTargetAreRejected() {
        val pose = TestWorld.targetPose(0f, -8f)
        val (o, _) = rayTo(pose)
        val away = Vec3(0.5f, 0f, -1f).normalized()
        val miss = verify(o, away)
        assertFalse(miss.accepted)
        assertTrue(miss.reason.contains("NO_GEOMETRIC_CAPSULE_ON_RAY") || miss.reason.startsWith("GEOMETRY_MISS"))

        // Target at 9 m but claimed target id is a third player standing off-axis.
        val nearPose = TestWorld.targetPose(0f, -8f)
        val farOff = TestWorld.targetPose(3f, -12f)
        val (o2, d2) = rayTo(nearPose)
        val wrongTarget = verify(o2, d2, targetId = 3, peers = listOf(peer(2, 1, nearPose), peer(3, 1, farOff)))
        assertFalse(wrongTarget.accepted)
        assertTrue(wrongTarget.reason, wrongTarget.reason.contains("NOT_NEAREST_TARGET"))
    }

    @Test fun nearestCandidateMustMatchClaimedTarget() {
        val nearPose = TestWorld.targetPose(0f, -5f)
        val farPose = TestWorld.targetPose(0f, -9f)
        val (o, d) = rayTo(farPose)
        val peers = listOf(peer(2, 1, nearPose), peer(3, 1, farPose))
        // Claiming the far player behind the near player is rejected: near is nearest.
        val rejected = verify(o, d, targetId = 3, peers = peers)
        assertFalse(rejected.accepted)
        assertTrue(rejected.reason, rejected.reason.contains("NOT_NEAREST_TARGET"))
        // Claiming the near player with a ray through the near capsule is accepted.
        val (oNear, dNear) = rayTo(nearPose)
        assertTrue(verify(oNear, dNear, targetId = 2, peers = peers).accepted)
    }

    @Test fun deadTargetNotClaimableAndFriendlyFireFollowsPolicy() {
        val pose = TestWorld.targetPose(0f, -8f)
        val (o, d) = rayTo(pose)
        assertFalse(verify(o, d, peers = listOf(peer(2, 1, pose, alive = false))).accepted)
        // Teammate (team 0) with default friendlyFire=false is excluded from geometry candidates.
        val teammate = listOf(peer(2, 0, pose))
        assertFalse(verify(o, d, peers = teammate).accepted)
        assertTrue(verify(o, d, peers = teammate, policy = HitPolicy(friendlyFire = true)).accepted)
    }

    @Test fun staleFutureInvalidAndSelfClaimsAreRejectedWithoutThrowing() {
        val pose = TestWorld.targetPose(0f, -8f)
        val (o, d) = rayTo(pose)
        assertEquals("CLAIM_TOO_OLD", verify(o, d, nowHostNs = frameTime + HostClaimVerifier.MAX_CLAIM_AGE_NS + 1).reason)
        assertEquals("CLAIM_FROM_FUTURE", verify(o, d, nowHostNs = frameTime - HostClaimVerifier.MAX_CLAIM_FUTURE_NS - 1).reason)
        // A slightly-ahead claim (clock-sync error) is still allowed.
        assertTrue(verify(o, d, nowHostNs = frameTime - 100 * ms).accepted)
        // Overflowing timestamp differences are treated as stale/future, never wrapped into freshness.
        assertFalse(verify(o, d, nowHostNs = 1_000L, frameNs = Long.MIN_VALUE).accepted)
        assertFalse(verify(o, d, nowHostNs = Long.MIN_VALUE, frameNs = 1_000L).accepted)
        assertEquals("INVALID_RAY", verify(Vec3(Float.NaN, 0f, 0f), d).reason)
        assertEquals("INVALID_RAY", verify(o, Vec3.ZERO).reason)
        assertEquals("SELF_HIT", verify(o, d, targetId = 1, peers = emptyList()).reason)
    }
}
