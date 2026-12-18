package com.realwar.app.drone

import com.realwar.core.math.Ray
import com.realwar.core.math.Vec3
import kotlin.math.sqrt

/** Bounding sphere used for hitscan tests. */
data class DroneTarget(
    val id: Int,
    val center: Vec3,
    val radius: Float = DroneSoloSim.HIT_RADIUS_M,
)

data class DroneRayHit(
    val id: Int,
    val distance: Float,
    val point: Vec3,
)

/**
 * Pure hitscan geometry for Drone Assault. Hits are decided only by ray/sphere intersection and
 * depth ordering; there is no random spread, aim assist cone or probabilistic hit roll.
 */
object DroneHitMath {
    /**
     * Distance along [ray] to the nearest intersection with the sphere, or null on miss.
     * An origin inside the sphere returns 0.
     */
    fun raySphere(ray: Ray, center: Vec3, radius: Float): Float? {
        if (!(radius > 0f)) return null
        val d = ray.unitDirection
        val oc = ray.origin - center
        val c = oc.lengthSquared() - radius * radius
        if (c <= 0f) return 0f
        val b = oc.dot(d)
        if (b > 0f) return null // outside and pointing away
        val disc = b * b - c
        if (disc < 0f) return null
        val s = sqrt(disc)
        val t = -b - s
        return if (t >= 0f) t else null
    }

    /** Nearest intersected target within [maxRangeMeters], or null when the ray misses everything in range. */
    fun nearestTarget(
        ray: Ray,
        targets: List<DroneTarget>,
        maxRangeMeters: Float = DroneSoloSim.MAX_HIT_RANGE_M,
    ): DroneRayHit? {
        if (!(maxRangeMeters > 0f) || targets.isEmpty()) return null
        var bestT = Float.POSITIVE_INFINITY
        var best: DroneTarget? = null
        for (t in targets) {
            if (!(t.radius > 0f)) continue
            val hit = raySphere(ray, t.center, t.radius) ?: continue
            if (hit > maxRangeMeters) continue
            if (hit < bestT || (hit == bestT && best != null && t.id < best.id)) {
                bestT = hit
                best = t
            }
        }
        val hitTarget = best ?: return null
        return DroneRayHit(hitTarget.id, bestT, ray.pointAt(bestT))
    }
}
