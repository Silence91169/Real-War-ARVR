package com.realwar.core.hit

import com.realwar.core.math.Capsule
import com.realwar.core.math.Pose
import com.realwar.core.math.Vec3

/**
 * Phone-pose-to-body estimate. A phone is not the body: the body centre is estimated by moving
 * back along the phone's horizontal forward direction and down from the phone. Initial guesses
 * follow spec 7.4 and are calibratable per player ("stand still, friend aims at your chest, press
 * calibrate"). Defaults: back 0.50 m, down 0.55 m, height 1.72 m, radius 0.42 m.
 */
data class BodyCalibration(
    val backOffsetMeters: Float = 0.50f,
    val downOffsetMeters: Float = 0.55f,
    val heightMeters: Float = 1.72f,
    val radiusMeters: Float = 0.42f,
) {
    fun sanitized(): BodyCalibration = copy(
        backOffsetMeters = finiteOr(backOffsetMeters, DEFAULT.backOffsetMeters).coerceIn(0.05f, 1.2f),
        downOffsetMeters = finiteOr(downOffsetMeters, DEFAULT.downOffsetMeters).coerceIn(0.05f, 1.2f),
        heightMeters = finiteOr(heightMeters, DEFAULT.heightMeters).coerceIn(1.0f, 2.1f),
        radiusMeters = finiteOr(radiusMeters, DEFAULT.radiusMeters).coerceIn(0.2f, 0.7f),
    )

    private fun finiteOr(value: Float, fallback: Float): Float = if (value.isFinite()) value else fallback

    /** Estimates a world-space vertical capsule from the player's phone pose. */
    fun estimateCapsule(phonePose: Pose): Capsule {
        val c = sanitized()
        val forward = phonePose.forward.horizontalForward()
        val bodyCenter = phonePose.position - forward * c.backOffsetMeters - Vec3.UP * c.downOffsetMeters
        val base = Vec3(bodyCenter.x, bodyCenter.y - c.heightMeters * 0.5f, bodyCenter.z)
        return Capsule(base, c.heightMeters, c.radiusMeters)
    }

    companion object {
        val DEFAULT = BodyCalibration()
    }
}

object BodyModelCalibrator {
    /**
     * Calibrate from a ray aimed at the friend's chest. [chestPoint] is the world point the shooter
     * aimed at (e.g. ray at chest distance). Adjusts only the back and down offsets; clamps to sane
     * ranges so a bad calibration cannot produce an absurd hit volume.
     */
    fun calibrateFromChestPoint(
        friendPhonePose: Pose,
        chestPoint: Vec3,
        current: BodyCalibration = BodyCalibration.DEFAULT,
    ): BodyCalibration {
        val forward = friendPhonePose.forward.horizontalForward()
        val delta = chestPoint - friendPhonePose.position
        val back = (-(delta.x * forward.x + delta.z * forward.z)).coerceIn(0.05f, 1.2f)
        val down = (friendPhonePose.position.y - chestPoint.y).coerceIn(0.05f, 1.2f)
        return current.copy(backOffsetMeters = back, downOffsetMeters = down).sanitized()
    }
}
