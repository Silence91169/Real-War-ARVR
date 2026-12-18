package com.realwar.core.math

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Right-handed 3D vector, Y up (same convention as ARCore world space). */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun lengthSquared(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSquared())

    fun normalized(): Vec3 {
        val len = length()
        return if (len < 1e-8f) ZERO else this / len
    }

    /** Drops Y and normalizes; falls back to -Z if degenerate. */
    fun horizontalForward(): Vec3 {
        val n = Vec3(x, 0f, z).normalized()
        return if (n == ZERO) Vec3(0f, 0f, -1f) else n
    }

    fun horizontal(): Vec3 = Vec3(x, 0f, z)

    fun lerp(o: Vec3, t: Float) = Vec3(
        x + (o.x - x) * t,
        y + (o.y - y) * t,
        z + (o.z - z) * t,
    )

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UP = Vec3(0f, 1f, 0f)
        val RIGHT = Vec3(1f, 0f, 0f)
        val FORWARD = Vec3(0f, 0f, -1f)
    }
}

/** Unit quaternion. Identity is (0,0,0,1). */
data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {
    fun normalized(): Quat {
        val n = sqrt(x * x + y * y + z * z + w * w)
        return if (n < 1e-8f) IDENTITY else Quat(x / n, y / n, z / n, w / n)
    }

    fun conjugate() = Quat(-x, -y, -z, w)

    operator fun times(o: Quat): Quat = Quat(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    fun rotate(v: Vec3): Vec3 {
        // v' = q v q*
        val qv = Vec3(x, y, z)
        val t = qv.cross(v) * 2f
        return v + t * w + qv.cross(t)
    }

    fun inverseRotate(v: Vec3): Vec3 = conjugate().rotate(v)

    /** Spherical linear interpolation taking the shortest arc. */
    fun slerp(o: Quat, t: Float): Quat {
        var cosTheta = x * o.x + y * o.y + z * o.z + w * o.w
        var ox = o.x; var oy = o.y; var oz = o.z; var ow = o.w
        if (cosTheta < 0f) {
            cosTheta = -cosTheta
            ox = -ox; oy = -oy; oz = -oz; ow = -ow
        }
        if (cosTheta > 0.9995f) {
            return Quat(x + (ox - x) * t, y + (oy - y) * t, z + (oz - z) * t, w + (ow - w) * t).normalized()
        }
        val theta = acos(cosTheta.coerceIn(-1f, 1f))
        val sinTheta = sin(theta)
        val a = sin((1f - t) * theta) / sinTheta
        val b = sin(t * theta) / sinTheta
        return Quat(
            x * a + ox * b,
            y * a + oy * b,
            z * a + oz * b,
            w * a + ow * b,
        ).normalized()
    }

    /** Angle between orientations in radians. */
    fun angleTo(o: Quat): Float {
        val d = abs(x * o.x + y * o.y + z * o.z + w * o.w).coerceIn(0f, 1f)
        return 2f * acos(d)
    }

    companion object {
        val IDENTITY = Quat(0f, 0f, 0f, 1f)

        fun fromAxisAngle(axis: Vec3, radians: Float): Quat {
            val a = axis.normalized()
            val half = radians * 0.5f
            val s = sin(half)
            return Quat(a.x * s, a.y * s, a.z * s, cos(half)).normalized()
        }

        fun fromYaw(yawRadians: Float): Quat = fromAxisAngle(Vec3.UP, yawRadians)

        fun fromPitch(pitchRadians: Float): Quat = fromAxisAngle(Vec3.RIGHT, pitchRadians)

        /** Yaw around +Y then pitch around local +X. Positive yaw turns left (counter-clockwise viewed from above). */
        fun fromYawPitch(yawRadians: Float, pitchRadians: Float): Quat =
            (fromYaw(yawRadians) * fromPitch(pitchRadians)).normalized()

        /** Builds a rotation whose -Z axis points along [forward] and +Y is as close to world up as possible. */
        fun lookRotation(forward: Vec3, upHint: Vec3 = Vec3.UP): Quat {
            val f = forward.normalized()
            if (f == Vec3.ZERO) return IDENTITY
            val r = f.cross(upHint).normalized()
            if (r == Vec3.ZERO) return IDENTITY
            val u = r.cross(f)
            // Columns are right, up, back(-forward) expressed in world.
            val m00 = r.x; val m01 = u.x; val m02 = -f.x
            val m10 = r.y; val m11 = u.y; val m12 = -f.y
            val m20 = r.z; val m21 = u.z; val m22 = -f.z
            return fromRotationMatrix(m00, m01, m02, m10, m11, m12, m20, m21, m22)
        }

        fun fromRotationMatrix(
            m00: Float, m01: Float, m02: Float,
            m10: Float, m11: Float, m12: Float,
            m20: Float, m21: Float, m22: Float,
        ): Quat {
            val trace = m00 + m11 + m22
            return if (trace > 0f) {
                val s = sqrt(trace + 1f) * 2f
                Quat((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s).normalized()
            } else if (m00 > m11 && m00 > m22) {
                val s = sqrt(1f + m00 - m11 - m22) * 2f
                Quat(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s).normalized()
            } else if (m11 > m22) {
                val s = sqrt(1f + m11 - m00 - m22) * 2f
                Quat((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s).normalized()
            } else {
                val s = sqrt(1f + m22 - m00 - m11) * 2f
                Quat((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s).normalized()
            }
        }
    }
}

/** Rigid pose: position + orientation. Camera/phone looks down local -Z. */
data class Pose(val position: Vec3, val rotation: Quat) {
    fun transformPoint(local: Vec3): Vec3 = position + rotation.rotate(local)

    fun transformDirection(localDir: Vec3): Vec3 = rotation.rotate(localDir)

    val forward: Vec3 get() = rotation.rotate(Vec3.FORWARD)
    val up: Vec3 get() = rotation.rotate(Vec3.UP)
    val right: Vec3 get() = rotation.rotate(Vec3.RIGHT)

    fun inverse(): Pose {
        val invRot = rotation.conjugate()
        return Pose(invRot.rotate(-position), invRot)
    }

    /** Composition: this * other applies [other] first, then this. */
    operator fun times(other: Pose): Pose =
        Pose(transformPoint(other.position), (rotation * other.rotation).normalized())

    fun lerp(o: Pose, t: Float): Pose = Pose(position.lerp(o.position, t), rotation.slerp(o.rotation, t))

    fun yawRadians(): Float {
        val f = forward
        return kotlin.math.atan2(-f.x, -f.z)
    }

    companion object {
        val IDENTITY = Pose(Vec3.ZERO, Quat.IDENTITY)

        fun lookingAt(position: Vec3, target: Vec3): Pose =
            Pose(position, Quat.lookRotation(target - position))
    }
}

data class Ray(val origin: Vec3, val direction: Vec3) {
    init {
        require(direction.lengthSquared() > 1e-12f) { "Ray direction must be non-zero" }
    }

    val unitDirection: Vec3 get() = direction.normalized()
    fun pointAt(t: Float): Vec3 = origin + unitDirection * t
    fun pointAt(t: Double): Vec3 = origin + unitDirection * t.toFloat()
}

data class NormPoint(val x: Float, val y: Float) {
    val isFinite: Boolean get() = x.isFinite() && y.isFinite()
}
