package com.realwar.core.hit

import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Geometry
import com.realwar.core.math.NormPoint
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy

data class HostClaimCheck(
    val accepted: Boolean,
    val reason: String,
    val resolution: HitResolution? = null,
)

/**
 * Host-side re-verification of a client hit claim. A client's phone is trusted for detector/depth
 * evidence, but the host never takes the client's word for the hit itself: the claim ray
 * (origin + unit direction at the claimed camera frame time) is re-resolved against the host's own
 * pose histories with the same nearest-capsule geometry. Vision/depth vetoes are disabled for
 * this check (the client already applied them; geometry is the only thing that can confirm a hit),
 * so a claim is accepted only when the claimed target is the nearest alive geometric candidate
 * along the ray at that frame time.
 */
object HostClaimVerifier {
    /** Claims older than this (host clock) are stale replays. */
    const val MAX_CLAIM_AGE_NS = 3_000_000_000L
    /** Allow a small clock-sync error for claims slightly ahead of host time. */
    const val MAX_CLAIM_FUTURE_NS = 500_000_000L

    private val DUMMY_INTRINSICS = CameraIntrinsics(1000f, 1000f, 500f, 500f, 1000, 1000)

    /** Geometry-only copy of a hit policy: no veto can block and pose confidence never blocks. */
    fun geometryPolicy(policy: HitPolicy = HitPolicy()): HitPolicy = policy.copy(
        detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT),
        depth = DepthVetoPolicy(),
        lenientMinPoseConfidence = 0f,
    )

    fun verify(
        claimOrigin: Vec3,
        claimDirection: Vec3,
        frameTimeNs: Long,
        nowHostNs: Long,
        shooterId: Int,
        shooterTeam: Int,
        targetId: Int,
        shotSeq: Int,
        weaponId: Int = 0,
        peers: List<PeerHitInput>,
        policy: HitPolicy = HitPolicy(),
    ): HostClaimCheck {
        if (shooterId == targetId) return HostClaimCheck(false, "SELF_HIT")
        if (!finite(claimOrigin) || !finite(claimDirection)) return HostClaimCheck(false, "INVALID_RAY")
        val len = claimDirection.length()
        if (!len.isFinite() || len < 1e-4f) return HostClaimCheck(false, "INVALID_RAY")
        if (nowHostNs >= frameTimeNs) {
            val age = nowHostNs - frameTimeNs
            if (age < 0L || age > MAX_CLAIM_AGE_NS) return HostClaimCheck(false, "CLAIM_TOO_OLD")
        } else {
            val future = Geometry.absDiffLong(frameTimeNs, nowHostNs)
            if (future > MAX_CLAIM_FUTURE_NS) return HostClaimCheck(false, "CLAIM_FROM_FUTURE")
        }
        val camera = CameraModel(Pose(claimOrigin, Quat.lookRotation(claimDirection)), DUMMY_INTRINSICS)
        val shot = ShotRequest(
            shooterId = shooterId,
            shooterTeam = shooterTeam,
            shotSeq = shotSeq,
            frameTimeNs = frameTimeNs,
            camera = camera,
            weaponId = weaponId,
            aimPoint = NormPoint(0.5f, 0.5f),
            detectorFrame = null,
            depthSample = null,
        )
        val resolution = HitResolver.resolve(shot, peers, geometryPolicy(policy))
        val ok = resolution.verdict == Verdict.HIT && resolution.targetId == targetId
        val reason = when {
            ok -> "GEOMETRY_CONFIRMED"
            resolution.verdict != Verdict.HIT -> "GEOMETRY_MISS:${resolution.summary}"
            else -> "NOT_NEAREST_TARGET:claimed=$targetId actual=${resolution.targetId}"
        }
        return HostClaimCheck(ok, reason, resolution)
    }

    private fun finite(v: Vec3): Boolean = v.x.isFinite() && v.y.isFinite() && v.z.isFinite()
}
