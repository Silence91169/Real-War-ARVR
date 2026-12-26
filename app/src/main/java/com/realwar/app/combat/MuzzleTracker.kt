package com.realwar.app.combat

import android.os.SystemClock

/**
 * Screen position (0..1 of the full-screen viewmodel layer) of the visible 3D gun's muzzle, written
 * every rendered frame by the viewmodel stage and read when a shot is presented, so the cosmetic
 * flash and tracer start at the rendered barrel instead of a fixed anchor. Falls back to the
 * caller's anchor when no viewmodel has reported recently (gun hidden, no GPU, turntable views).
 * Visual only: hit results never read this.
 */
object MuzzleTracker {
    @Volatile private var x = 0f
    @Volatile private var y = 0f
    @Volatile private var atMs = 0L

    /** Called by the viewmodel renderer after it positioned the camera for the frame. */
    fun report(nx: Float, ny: Float, nowMs: Long = SystemClock.uptimeMillis()) {
        if (!nx.isFinite() || !ny.isFinite()) return
        x = nx; y = ny; atMs = nowMs
    }

    /** Viewmodel removed / hidden: stop using its last position. */
    fun clear() { atMs = 0L }

    /** The tracked muzzle when fresh (within [maxAgeMs]), else ([fallbackX], [fallbackY]). */
    fun resolve(fallbackX: Float, fallbackY: Float, nowMs: Long = SystemClock.uptimeMillis(), maxAgeMs: Long = 250L): Pair<Float, Float> {
        val t = atMs
        return if (t != 0L && nowMs - t in 0..maxAgeMs) x to y else fallbackX to fallbackY
    }

    /**
     * Projects model-space point (mx, my, mz) with column-major view and projection matrices to
     * normalized screen coordinates (y down). Returns null behind the camera.
     */
    fun project(view: DoubleArray, proj: DoubleArray, mx: Double, my: Double, mz: Double): Pair<Float, Float>? {
        val vx = view[0] * mx + view[4] * my + view[8] * mz + view[12]
        val vy = view[1] * mx + view[5] * my + view[9] * mz + view[13]
        val vz = view[2] * mx + view[6] * my + view[10] * mz + view[14]
        val vw = view[3] * mx + view[7] * my + view[11] * mz + view[15]
        val cx = proj[0] * vx + proj[4] * vy + proj[8] * vz + proj[12] * vw
        val cy = proj[1] * vx + proj[5] * vy + proj[9] * vz + proj[13] * vw
        val cw = proj[3] * vx + proj[7] * vy + proj[11] * vz + proj[15] * vw
        if (cw <= 1e-6) return null
        return ((cx / cw + 1.0) * 0.5).toFloat() to ((1.0 - cy / cw) * 0.5).toFloat()
    }
}
