package com.realwar.core.game

import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolution
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.NormPoint
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy
import kotlin.math.min

data class BotShotResult(
    val resolution: HitResolution,
    val hit: Boolean,
    val targetId: Int?,
    val botPose: Pose,
)

/**
 * Geometry-only bot shot solver for Solo Training. A bot does not roll dice for damage: it forms
 * a real camera pose from its phone pose, aims at the target's body capsule centre with a
 * yaw/pitch aim error, and resolves through the same HitResolver used by AR and replay. Aim error
 * models marksmanship (a bad aim simply misses the capsule); no RNG decides whether a hit lands.
 */
object BotShotSolver {
    val DEFAULT_INTRINSICS = CameraIntrinsics(1505f, 1505f, 540f, 960f, 1080, 1920)

    fun shotPolicy(friendlyFire: Boolean = false): HitPolicy = HitPolicy(
        detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT),
        depth = DepthVetoPolicy(),
        friendlyFire = friendlyFire,
        lenientMinPoseConfidence = 0f,
    )

    /** Camera pose at [botPose] position aimed at [aimPointWorld], rotated by local yaw/pitch error. */
    fun aimPose(botPose: Pose, aimPointWorld: Vec3, yawErrorRad: Float, pitchErrorRad: Float): Pose {
        val toTarget = aimPointWorld - botPose.position
        val baseRotation = if (toTarget.lengthSquared() > 1e-8f) Quat.lookRotation(toTarget) else botPose.rotation
        val error = Quat.fromYawPitch(yawErrorRad, pitchErrorRad)
        return Pose(botPose.position, (baseRotation * error).normalized())
    }

    fun fire(
        botPose: Pose,
        botId: Int,
        botTeam: Int,
        aimPointWorld: Vec3,
        yawErrorRad: Float,
        pitchErrorRad: Float,
        frameTimeNs: Long,
        shotSeq: Int,
        weaponId: Int,
        peers: List<PeerHitInput>,
        policy: HitPolicy = shotPolicy(),
        intrinsics: CameraIntrinsics = DEFAULT_INTRINSICS,
    ): BotShotResult {
        val pose = aimPose(botPose, aimPointWorld, yawErrorRad, pitchErrorRad)
        val shot = ShotRequest(
            shooterId = botId,
            shooterTeam = botTeam,
            shotSeq = shotSeq,
            frameTimeNs = frameTimeNs,
            camera = CameraModel(pose, intrinsics),
            weaponId = weaponId,
            aimPoint = NormPoint(0.5f, 0.5f),
            detectorFrame = null,
            depthSample = null,
        )
        val resolution = HitResolver.resolve(shot, peers, policy)
        val hit = resolution.verdict == Verdict.HIT && resolution.targetId != null
        return BotShotResult(resolution, hit, resolution.targetId, pose)
    }

    /**
     * Horizontal angular half-width (radians) of a target's effective capsule seen from
     * [distanceMeters] under [policy]. Bots scale their aim gaussian to this physical tolerance so
     * hand-tuning aim error changes real geometric hit probability.
     */
    fun angularHalfWidth(distanceMeters: Float, policy: HitPolicy = HitPolicy()): Float {
        val d = distanceMeters.coerceAtLeast(0.01f)
        val radius = BodyCalibration.DEFAULT.radiusMeters + policy.baseRadiusSlackMeters +
            min(d * policy.angularSlackRadians, policy.maxAngularSlackMeters)
        return radius / d
    }
}
