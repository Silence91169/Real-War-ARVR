package com.realwar.core.hit

import com.realwar.core.depth.DepthSample
import com.realwar.core.depth.DepthVeto
import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.depth.DepthVetoResult
import com.realwar.core.depth.DepthVetoStatus
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Capsule
import com.realwar.core.math.Geometry
import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.math.Ray
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseHistoryBuffer
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.DetectorVetoResult
import com.realwar.core.vision.DetectorVetoStatus
import com.realwar.core.vision.DetectorVetter
import kotlin.math.abs
import kotlin.math.min

data class PeerHitInput(
    val playerId: Int,
    val team: Int,
    val calibration: BodyCalibration = BodyCalibration.DEFAULT,
    val alive: Boolean = true,
    /** Pose samples (host timestamps) for this peer, e.g. the last ~1 s plus lookahead. */
    val samples: List<PoseRecord>,
)

data class ShotRequest(
    val shooterId: Int,
    val shooterTeam: Int,
    val shotSeq: Int,
    /** Host-synchronised timestamp of the camera frame the shot was taken on. */
    val frameTimeNs: Long,
    val camera: CameraModel,
    val weaponId: Int = 0,
    val aimPoint: NormPoint = NormPoint(0.5f, 0.5f),
    val detectorFrame: DetectorFrame? = null,
    val depthSample: DepthSample? = null,
)

data class HitPolicy(
    val detector: DetectorVetoPolicy = DetectorVetoPolicy(),
    val depth: DepthVetoPolicy = DepthVetoPolicy(),
    val friendlyFire: Boolean = false,
    val maxDetectorAgeNs: Long = 250_000_000L,
    val verdictWindowMs: Int = 80,
    val baseRadiusSlackMeters: Float = 0.04f,
    val angularSlackRadians: Float = 0.007f,
    val maxAngularSlackMeters: Float = 0.25f,
    val driftSlackMeters: Float = 0.06f,
    val lowConfidenceSlackMeters: Float = 0.05f,
    val lowConfidenceThreshold: Float = 0.8f,
    val lenientMinPoseConfidence: Float = 0.5f,
    val minTargetDistanceMeters: Float = 0.2f,
    val maxTargetDistanceMeters: Float = 40f,
)

data class GeometryCandidate(
    val playerId: Int,
    val distanceMeters: Float,
    val effectiveRadiusMeters: Float,
    val confidence: Float,
    val driftFlag: Boolean,
    val extrapolated: Boolean,
    val capsule: Capsule,
)

enum class Verdict {
    HIT,
    MISS,
    BLOCKED_BYSTANDER,
    BLOCKED_NO_PERSON,
    BLOCKED_OCCLUDER,
}

object EvidenceFlags {
    const val GEOMETRY = 1
    const val DETECTOR_CONFIRMED = 2
    const val DETECTOR_LENIENT = 4
    const val DEPTH_CLEAR = 8
    const val DETECTOR_STALE = 16
    const val BLOCKED_BYSTANDER = 32
    const val BLOCKED_NO_PERSON = 64
    const val BLOCKED_OCCLUDER = 128
    const val TARGET_EXTRAPOLATED = 256
    /** Camera colour hit: the shooter's phone saw the target's shirt colour under the crosshair. */
    const val COLOR_ID = 512
    /** Camera colour hit on the head zone of the person box. */
    const val COLOR_HEAD = 1024
}

data class HitResolution(
    val verdict: Verdict,
    val targetId: Int?,
    val targetDistanceMeters: Float?,
    val candidates: List<GeometryCandidate>,
    val detectorVeto: DetectorVetoResult?,
    val depthVeto: DepthVetoResult?,
    val rayOrigin: Vec3,
    val rayDirection: Vec3,
    val evidenceFlags: Int,
    val detectorFrameAgeMs: Long?,
    val summary: String,
    /** True when the ray enters the target's capsule in its top [HitResolver.HEAD_ZONE_METERS] (the head). */
    val headshot: Boolean = false,
) {
    val isHit: Boolean get() = verdict == Verdict.HIT
    val blocked: Boolean get() = verdict == Verdict.BLOCKED_BYSTANDER || verdict == Verdict.BLOCKED_NO_PERSON || verdict == Verdict.BLOCKED_OCCLUDER
}

/**
 * The single source of truth for whether a shot hits.
 *
 * CORE PRINCIPLE: player identity comes from shared phone poses. Geometry (ray vs interpolated body
 * capsule) is the ONLY way a hit is created. Person detection and depth can only VETO:
 *   - no geometric candidate -> MISS, regardless of what the camera sees;
 *   - geometric candidate + person at crosshair matching target -> continue;
 *   - geometric candidate + person at crosshair matching nobody -> bystander block;
 *   - geometric candidate + no person at crosshair -> strict under 15 m / lenient at range;
 *   - geometric candidate + confident nearer depth -> occluder block.
 */
object HitResolver {
    fun resolve(
        shot: ShotRequest,
        peers: List<PeerHitInput>,
        policy: HitPolicy = HitPolicy(),
    ): HitResolution {
        // The shot ray goes through the aim pixel (the on-screen crosshair). Invalid/degenerate
        // camera poses or aim points produce an explicit MISS instead of throwing (matters for
        // replay of malformed logs and corrupted pose quaternions).
        val ray = shot.camera.rayThroughNormalized(shot.aimPoint.x, shot.aimPoint.y)
            ?: return invalidShot(shot)
        // Deduplicate peer ids deterministically (last entry wins, matching associate()).
        val uniquePeers = LinkedHashMap<Int, PeerHitInput>(peers.size)
        for (p in peers) uniquePeers[p.playerId] = p
        val peerList = uniquePeers.values.toList()
        val histories = peerList.associate { it.playerId to PoseHistoryBuffer.fromSamples(it.samples) }

        // 1. Geometric stage — the only hit generator.
        val candidates = ArrayList<GeometryCandidate>()
        for (peer in peerList) {
            if (peer.playerId == shot.shooterId || !peer.alive) continue
            if (!policy.friendlyFire && peer.team == shot.shooterTeam) continue
            val buffer = histories.getValue(peer.playerId)
            val sampled = buffer.sampleAt(shot.frameTimeNs) ?: continue
            if (sampled.tracking != TrackingState.TRACKING) continue
            val baseCapsule = peer.calibration.estimateCapsule(sampled.pose)
            val coarseDist = Geometry.rayParameterToPoint(ray, baseCapsule.center)
            if (coarseDist > policy.maxTargetDistanceMeters) continue
            val angularSlack = min(coarseDist * policy.angularSlackRadians, policy.maxAngularSlackMeters)
            val uncertainSlack = (if (sampled.driftFlag) policy.driftSlackMeters else 0f) +
                (if (sampled.confidence < policy.lowConfidenceThreshold) policy.lowConfidenceSlackMeters else 0f)
            val effectiveRadius = baseCapsule.radius + policy.baseRadiusSlackMeters + angularSlack + uncertainSlack
            val effectiveCapsule = baseCapsule.copy(radius = effectiveRadius)
            val hitT = Geometry.rayCapsuleIntersection(ray, effectiveCapsule) ?: continue
            if (hitT < policy.minTargetDistanceMeters || hitT > policy.maxTargetDistanceMeters) continue
            candidates += GeometryCandidate(
                playerId = peer.playerId,
                distanceMeters = hitT,
                effectiveRadiusMeters = effectiveRadius,
                confidence = sampled.confidence,
                driftFlag = sampled.driftFlag,
                extrapolated = sampled.extrapolated,
                capsule = effectiveCapsule,
            )
        }
        candidates.sortWith(compareBy<GeometryCandidate> { it.distanceMeters }.thenBy { it.playerId })

        // 1b. Non-target bodies still physically block the shot. A dead player (still standing in
        // the room, out of the game) or a teammate (friendly fire off) can never take damage, but the
        // ray must not pass through them and damage a live enemy standing behind them. Blockers use
        // the strict body capsule (no aim slack) so only a genuine line-through-the-body blocks.
        if (candidates.isNotEmpty()) {
            val nearest = candidates[0].distanceMeters
            for (peer in peerList) {
                if (peer.playerId == shot.shooterId) continue
                val nonTarget = !peer.alive || (!policy.friendlyFire && peer.team == shot.shooterTeam)
                if (!nonTarget) continue
                val sampled = histories.getValue(peer.playerId).sampleAt(shot.frameTimeNs) ?: continue
                if (sampled.tracking != TrackingState.TRACKING) continue
                val body = peer.calibration.estimateCapsule(sampled.pose)
                val t = Geometry.rayCapsuleIntersection(ray, body) ?: continue
                if (t >= policy.minTargetDistanceMeters && t < nearest) {
                    return HitResolution(
                        verdict = Verdict.MISS,
                        targetId = null,
                        targetDistanceMeters = null,
                        candidates = candidates,
                        detectorVeto = null,
                        depthVeto = null,
                        rayOrigin = ray.origin,
                        rayDirection = ray.unitDirection,
                        evidenceFlags = EvidenceFlags.GEOMETRY,
                        detectorFrameAgeMs = null,
                        summary = "MISS_BLOCKED_BY_NON_TARGET_BODY:player=${peer.playerId}" +
                            (if (!peer.alive) ":dead" else ":teammate"),
                    )
                }
            }
        }

        if (candidates.isEmpty()) {
            return HitResolution(
                verdict = Verdict.MISS,
                targetId = null,
                targetDistanceMeters = null,
                candidates = emptyList(),
                detectorVeto = null,
                depthVeto = null,
                rayOrigin = ray.origin,
                rayDirection = ray.unitDirection,
                evidenceFlags = 0,
                detectorFrameAgeMs = null,
                summary = "MISS_NO_GEOMETRIC_CAPSULE_ON_RAY",
            )
        }

        val target = candidates.first()

        // Expected boxes for every tracked, alive peer other than the shooter (including teammates)
        // so the detector association knows which people in frame are players.
        val expectedBoxes = HashMap<Int, NormRect>()
        for (peer in peerList) {
            if (peer.playerId == shot.shooterId || !peer.alive) continue
            val sampled = histories.getValue(peer.playerId).sampleAt(shot.frameTimeNs) ?: continue
            if (sampled.tracking != TrackingState.TRACKING) continue
            val capsule = peer.calibration.estimateCapsule(sampled.pose)
            val box = shot.camera.projectCapsuleBox(capsule)
            if (box != null && box.area > 1e-5f) expectedBoxes[peer.playerId] = box
        }

        // 2. Detector veto.
        val frame = shot.detectorFrame
        val frameAgeNs = frame?.let { Geometry.absDiffLong(it.timestampNs, shot.frameTimeNs) }
        val frameUsable = frame != null && frameAgeNs != null && frameAgeNs <= policy.maxDetectorAgeNs
        val lenientConfidenceOk = target.confidence >= policy.lenientMinPoseConfidence
        val detectorResult = DetectorVetter.evaluate(
            targetId = target.playerId,
            expectedBoxes = expectedBoxes,
            frame = frame,
            aimPoint = shot.aimPoint,
            targetDistanceMeters = target.distanceMeters,
            frameUsable = frameUsable,
            lenientConfidenceOk = lenientConfidenceOk,
            policy = policy.detector,
        )

        // 3. Depth veto (always computed as evidence once geometry has a candidate).
        val depthResult = DepthVeto.evaluate(target.distanceMeters, shot.depthSample, shot.frameTimeNs, policy.depth)

        var flags = EvidenceFlags.GEOMETRY
        if (target.extrapolated) flags = flags or EvidenceFlags.TARGET_EXTRAPOLATED
        if (frame != null && !frameUsable) flags = flags or EvidenceFlags.DETECTOR_STALE
        when (detectorResult.status) {
            DetectorVetoStatus.CONFIRMED_TARGET -> flags = flags or EvidenceFlags.DETECTOR_CONFIRMED
            DetectorVetoStatus.ALLOWED_LENIENT -> flags = flags or EvidenceFlags.DETECTOR_LENIENT
            DetectorVetoStatus.BLOCKED_BYSTANDER -> flags = flags or EvidenceFlags.BLOCKED_BYSTANDER
            DetectorVetoStatus.BLOCKED_NO_DETECTION -> flags = flags or EvidenceFlags.BLOCKED_NO_PERSON
            DetectorVetoStatus.NOT_EVALUATED -> {}
        }
        when (depthResult.status) {
            DepthVetoStatus.CLEAR -> flags = flags or EvidenceFlags.DEPTH_CLEAR
            DepthVetoStatus.BLOCKED_OCCLUDER -> flags = flags or EvidenceFlags.BLOCKED_OCCLUDER
            DepthVetoStatus.NO_OPINION -> {}
        }

        val verdict: Verdict
        val summary: String
        when {
            detectorResult.status == DetectorVetoStatus.BLOCKED_BYSTANDER -> {
                verdict = Verdict.BLOCKED_BYSTANDER
                summary = "BLOCKED_BYSTANDER:${detectorResult.reason}"
            }
            detectorResult.status == DetectorVetoStatus.BLOCKED_NO_DETECTION -> {
                verdict = Verdict.BLOCKED_NO_PERSON
                summary = "BLOCKED_DETECTOR:${detectorResult.reason}"
            }
            depthResult.status == DepthVetoStatus.BLOCKED_OCCLUDER -> {
                verdict = Verdict.BLOCKED_OCCLUDER
                summary = "BLOCKED_OCCLUDER:${depthResult.reason}"
            }
            else -> {
                verdict = Verdict.HIT
                summary = "HIT:${detectorResult.reason}:${depthResult.reason}"
            }
        }

        val hitY = ray.origin.y + ray.unitDirection.y * target.distanceMeters
        val headshot = verdict == Verdict.HIT &&
            hitY >= target.capsule.base.y + target.capsule.height - HEAD_ZONE_METERS
        return HitResolution(
            verdict = verdict,
            targetId = target.playerId,
            targetDistanceMeters = target.distanceMeters,
            candidates = candidates,
            detectorVeto = detectorResult,
            depthVeto = depthResult,
            rayOrigin = ray.origin,
            rayDirection = ray.unitDirection,
            evidenceFlags = flags,
            detectorFrameAgeMs = frameAgeNs?.div(1_000_000L),
            summary = if (headshot) "$summary:HEADSHOT" else summary,
            headshot = headshot,
        )
    }

    /** Top of the body capsule that counts as the head (≈ crown to chin, plus a little slack). */
    const val HEAD_ZONE_METERS = 0.28f

    private fun invalidShot(shot: ShotRequest): HitResolution {
        val p = shot.camera.pose.position
        val origin = Vec3(if (p.x.isFinite()) p.x else 0f, if (p.y.isFinite()) p.y else 0f, if (p.z.isFinite()) p.z else 0f)
        val f = shot.camera.pose.forward
        val dir = if (f.x.isFinite() && f.y.isFinite() && f.z.isFinite() && f.lengthSquared() > 1e-12f) f.normalized() else Vec3.FORWARD
        return HitResolution(
            verdict = Verdict.MISS,
            targetId = null,
            targetDistanceMeters = null,
            candidates = emptyList(),
            detectorVeto = null,
            depthVeto = null,
            rayOrigin = origin,
            rayDirection = dir,
            evidenceFlags = 0,
            detectorFrameAgeMs = null,
            summary = if (shot.aimPoint.isFinite) "INVALID_SHOT_CAMERA" else "INVALID_AIM_POINT",
        )
    }
}
