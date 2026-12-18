package com.realwar.app.drone

import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3

/**
 * Pure conversion helpers between ARCore's display-space camera data and the core camera model.
 * Kept Android-free so the projection math is covered by JVM unit tests.
 */
object DroneSoloCameraMath {
    /**
     * Extracts pinhole intrinsics from an OpenGL-style display projection matrix (column-major
     * float[16]) and surface size `width x height` in pixels.
     *
     * For clip = P * [x, y, z, 1] with camera looking down -Z:
     *   ndc.x = (P[0]*x + P[8]*z) / (-z) = P[0]*x/(-z) - P[8]
     *   ndc.y = (P[5]*y + P[9]*z) / (-z) = P[5]*y/(-z) - P[9]
     * so fx = P[0]*W/2, fy = P[5]*H/2, cx = W/2*(1 - P[8]), cy = H/2*(1 + P[9]).
     */
    fun intrinsicsFromProjection(proj: FloatArray, width: Int, height: Int): CameraIntrinsics {
        val fallback = CameraIntrinsics.defaultFor(width.coerceAtLeast(1), height.coerceAtLeast(1), 60f)
        if (width <= 0 || height <= 0 || proj.size < 16) return fallback
        val wf = width.toFloat()
        val hf = height.toFloat()
        var fx = proj[0] * wf * 0.5f
        var fy = proj[5] * hf * 0.5f
        var cx = wf * 0.5f * (1f - proj[8])
        var cy = hf * 0.5f * (1f + proj[9])
        val focalOk = fx.isFinite() && fy.isFinite() && fx > 1f && fy > 1f && (fx / fy) in 0.6f..1.7f
        if (!focalOk) return fallback
        if (!cx.isFinite() || cx < 0f || cx > wf) cx = wf * 0.5f
        if (!cy.isFinite() || cy < 0f || cy > hf) cy = hf * 0.5f
        return CameraIntrinsics(fx, fy, cx, cy, width, height)
    }

    /** Converts ARCore pose components into a finite core [Pose], or null if any component is invalid. */
    fun corePose(
        tx: Float, ty: Float, tz: Float,
        qx: Float, qy: Float, qz: Float, qw: Float,
    ): Pose? {
        if (!(tx.isFinite() && ty.isFinite() && tz.isFinite() &&
                qx.isFinite() && qy.isFinite() && qz.isFinite() && qw.isFinite())
        ) return null
        val q = Quat(qx, qy, qz, qw)
        if (q.x == 0f && q.y == 0f && q.z == 0f && q.w == 0f) return null
        return Pose(Vec3(tx, ty, tz), q.normalized())
    }
}
