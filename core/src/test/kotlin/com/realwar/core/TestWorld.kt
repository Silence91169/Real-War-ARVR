package com.realwar.core

import com.realwar.core.hit.BodyCalibration
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.NormRect
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseRecord
import com.realwar.core.vision.Detection

/** Shared deterministic geometry helpers for core tests. World: Y up, camera at (0,1.5,0) looks -Z. */
object TestWorld {
    const val W = 1280
    const val H = 720
    const val MS = 1_000_000L
    const val FPS_NS = 33_333_333L
    val INTRINSICS = CameraIntrinsics(900f, 900f, 640f, 360f, W, H)

    fun camera(
        position: Vec3 = Vec3(0f, 1.5f, 0f),
        yaw: Float = 0f,
        pitch: Float = 0f,
        intrinsics: CameraIntrinsics = INTRINSICS,
    ): CameraModel = CameraModel(Pose(position, Quat.fromYawPitch(yaw, pitch)), intrinsics)

    /** Builds a phone pose whose estimated capsule body-centre is [bodyCenter] and phone forward is [forwardH]. */
    fun phonePoseForBodyCenter(
        bodyCenter: Vec3,
        forwardH: Vec3,
        calibration: BodyCalibration = BodyCalibration.DEFAULT,
    ): Pose {
        val f = forwardH.horizontalForward()
        val phonePos = bodyCenter + f * calibration.backOffsetMeters + Vec3.UP * calibration.downOffsetMeters
        return Pose(phonePos, Quat.lookRotation(f))
    }

    /** Target standing at (x, z) facing the shooter, body centre at y=[centerY]. */
    fun targetPose(
        x: Float,
        z: Float,
        centerY: Float = 1.1f,
        shooterPos: Vec3 = Vec3(0f, 1.5f, 0f),
        calibration: BodyCalibration = BodyCalibration.DEFAULT,
    ): Pose {
        val toShooter = Vec3(shooterPos.x - x, 0f, shooterPos.z - z).normalized()
        return phonePoseForBodyCenter(Vec3(x, centerY, z), toShooter, calibration)
    }

    /** Target standing sideways-relative to world so its phone forward is -Z, for simple test vectors. */
    fun targetPoseFacing(center: Vec3, forwardH: Vec3, calibration: BodyCalibration = BodyCalibration.DEFAULT): Pose =
        phonePoseForBodyCenter(center, forwardH, calibration)

    fun staticSamples(pose: Pose, frameTimeNs: Long, count: Int = 4, stepNs: Long = 33_333_333L, trackingOrdinal: Int? = null): List<PoseRecord> {
        val out = ArrayList<PoseRecord>()
        for (i in count - 1 downTo 0) {
            val t = frameTimeNs - i * stepNs
            out += PoseRecord(i, t, pose.position, pose.rotation)
        }
        return out
    }

    fun projectedBox(camera: CameraModel, targetPhonePose: Pose, calibration: BodyCalibration = BodyCalibration.DEFAULT): NormRect =
        camera.projectCapsuleBox(calibration.estimateCapsule(targetPhonePose))
            ?: error("Target does not project into view")

    fun detectionFor(box: NormRect, expand: Float = 0.03f, score: Float = 0.9f): Detection =
        Detection(box.expanded(expand, expand), score, 0)

    /**
     * A synthetic bystander box standing at [distanceMeters] in front of a level camera on the
     * crosshair. Box centre sits slightly below the optical axis, like a standing person's torso.
     */
    fun bystanderBoxAt(camera: CameraModel, distanceMeters: Float, widthMeters: Float = 0.55f, heightMeters: Float = 1.72f): NormRect {
        val intr = camera.intrinsics
        val cxNorm = intr.cx / intr.width
        val cyNorm = (intr.cy + intr.fy * 0.35f / distanceMeters) / intr.height
        val halfW = (widthMeters / distanceMeters) * (intr.fx / intr.width) * 0.5f
        val halfH = (heightMeters / distanceMeters) * (intr.fy / intr.height) * 0.5f
        return NormRect(cxNorm - halfW, cyNorm - halfH, cxNorm + halfW, cyNorm + halfH).clamped01()
    }
}
