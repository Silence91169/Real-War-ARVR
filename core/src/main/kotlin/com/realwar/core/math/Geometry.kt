package com.realwar.core.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Vertical body capsule. [base] is the bottom of the rounded capsule, [height] is total height
 * including both caps, [radius] is radius. The core segment runs from base+r to base+height-r.
 */
data class Capsule(val base: Vec3, val height: Float, val radius: Float) {
    private val capRadius: Float get() = min(radius, height * 0.5f).coerceAtLeast(0.01f)
    val segmentStart: Vec3 get() = base + Vec3.UP * capRadius
    val segmentEnd: Vec3 get() = base + Vec3.UP * (height - capRadius).coerceAtLeast(capRadius)
    val center: Vec3 get() = base + Vec3.UP * (height * 0.5f)
}

data class PixelPoint(val x: Float, val y: Float)

data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom

    fun contains(p: NormPoint): Boolean = contains(p.x, p.y)

    fun clamped01(): NormRect = NormRect(
        left.coerceIn(0f, 1f), top.coerceIn(0f, 1f),
        right.coerceIn(0f, 1f), bottom.coerceIn(0f, 1f),
    )

    fun iou(other: NormRect): Float {
        val il = max(left, other.left)
        val it = max(top, other.top)
        val ir = min(right, other.right)
        val ib = min(bottom, other.bottom)
        val iw = (ir - il).coerceAtLeast(0f)
        val ih = (ib - it).coerceAtLeast(0f)
        val inter = iw * ih
        val union = area + other.area - inter
        return if (union <= 1e-9f) 0f else inter / union
    }

    /** Euclidean distance between box centers in normalized image units. */
    fun centerDistance(other: NormRect): Float {
        val dx = centerX - other.centerX
        val dy = centerY - other.centerY
        return sqrt(dx * dx + dy * dy)
    }

    /** IoU after expanding this box by [dx],[dy] on every side (clamped). */
    fun expanded(dx: Float, dy: Float): NormRect =
        NormRect(left - dx, top - dy, right + dx, bottom + dy).clamped01()

    fun toList(): List<Float> = listOf(left, top, right, bottom)

    companion object {
        fun fromEdges(a: Float, b: Float, c: Float, d: Float): NormRect =
            NormRect(min(a, c), min(b, d), max(a, c), max(b, d))

        fun fromPixels(left: Float, top: Float, right: Float, bottom: Float, width: Int, height: Int): NormRect =
            NormRect(left / width, top / height, right / width, bottom / height)

        fun fromList(v: List<Float>): NormRect = NormRect(v[0], v[1], v[2], v[3])
    }
}

data class CameraIntrinsics(
    val fx: Float,
    val fy: Float,
    val cx: Float,
    val cy: Float,
    val width: Int,
    val height: Int,
) {
    companion object {
        /** Sensible fallback when device intrinsics are unavailable: ~60 degree horizontal FOV. */
        fun defaultFor(width: Int, height: Int, horizontalFovDeg: Float = 60f): CameraIntrinsics {
            val f = (width * 0.5f) / kotlin.math.tan(Math.toRadians(horizontalFovDeg * 0.5).toFloat())
            return CameraIntrinsics(f, f, width * 0.5f, height * 0.5f, width, height)
        }
    }
}

/**
 * Pinhole camera at [pose] (camera-to-world, looks down -Z) with ARCore-style image intrinsics.
 * Pixel origin is top-left, +u right, +v down. Works in any image orientation because both
 * projected expected boxes and detector boxes are normalized in the same CPU image space.
 */
class CameraModel(val pose: Pose, val intrinsics: CameraIntrinsics) {
    private val inversePose = pose.inverse()

    fun project(worldPoint: Vec3): PixelPoint? {
        val c = inversePose.transformPoint(worldPoint)
        val depth = -c.z
        if (depth <= 0.05f) return null
        val u = intrinsics.cx + intrinsics.fx * (c.x / depth)
        val v = intrinsics.cy - intrinsics.fy * (c.y / depth)
        if (!u.isFinite() || !v.isFinite()) return null
        return PixelPoint(u, v)
    }

    fun projectNormalized(worldPoint: Vec3): NormPoint? {
        val p = project(worldPoint) ?: return null
        return NormPoint(p.x / intrinsics.width, p.y / intrinsics.height)
    }

    /** Unprojects normalized image coordinates at a given positive depth (metres) into world space. */
    fun unprojectNormalized(nx: Float, ny: Float, depthMeters: Float): Vec3 {
        val u = nx * intrinsics.width
        val v = ny * intrinsics.height
        val local = Vec3(
            (u - intrinsics.cx) / intrinsics.fx * depthMeters,
            -(v - intrinsics.cy) / intrinsics.fy * depthMeters,
            -depthMeters,
        )
        return pose.transformPoint(local)
    }

    /**
     * Projects a capsule to an axis-aligned normalized box. Returns null when the capsule is
     * entirely behind the camera. The box is clamped to the image; visible-part boxes are
     * sufficient for association with detections.
     */
    fun projectCapsuleBox(capsule: Capsule): NormRect? {
        val points = ArrayList<Vec3>(30)
        val a = capsule.segmentStart
        val b = capsule.segmentEnd
        val r = capsule.radius
        for (ringCenter in floatArrayOf(0f, 0.5f, 1f)) {
            val c = a.lerp(b, ringCenter)
            for (k in 0 until 8) {
                val angle = k * (Math.PI.toFloat() / 4f)
                points += c + Vec3(kotlin.math.cos(angle) * r, 0f, kotlin.math.sin(angle) * r)
            }
        }
        // End caps
        points += a + Vec3(0f, r, 0f)
        points += a - Vec3(0f, r, 0f)
        points += b + Vec3(0f, r, 0f)
        points += b - Vec3(0f, r, 0f)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var any = false
        for (pt in points) {
            val p = project(pt) ?: continue
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
            any = true
        }
        if (!any) return null
        return NormRect(
            (minX / intrinsics.width).coerceIn(0f, 1f),
            (minY / intrinsics.height).coerceIn(0f, 1f),
            (maxX / intrinsics.width).coerceIn(0f, 1f),
            (maxY / intrinsics.height).coerceIn(0f, 1f),
        )
    }

    val ray: Ray get() = Ray(pose.position, pose.forward)

    /**
     * World-space ray from the camera centre through a normalized image point (0,0 top-left,
     * 1,1 bottom-right: the on-screen crosshair pixel). Returns null when the pose, intrinsics or
     * normalized point are non-finite/degenerate so callers can treat the shot as invalid
     * instead of throwing. For a centred principal point (0.5, 0.5) this equals [ray].
     */
    fun rayThroughNormalized(nx: Float, ny: Float): Ray? {
        if (!nx.isFinite() || !ny.isFinite()) return null
        val p = pose.position
        if (!p.x.isFinite() || !p.y.isFinite() || !p.z.isFinite()) return null
        val r = pose.rotation
        if (!r.x.isFinite() || !r.y.isFinite() || !r.z.isFinite() || !r.w.isFinite()) return null
        val u = nx * intrinsics.width
        val v = ny * intrinsics.height
        val lx = (u - intrinsics.cx) / intrinsics.fx
        val ly = -(v - intrinsics.cy) / intrinsics.fy
        if (!lx.isFinite() || !ly.isFinite()) return null
        val dir = pose.transformDirection(Vec3(lx, ly, -1f))
        val len2 = dir.lengthSquared()
        if (!len2.isFinite() || len2 <= 1e-12f) return null
        return Ray(p, dir)
    }
}

/** Region of a source camera image that was cropped for the detector. All values in source pixels. */
data class RoiCrop(val left: Int, val top: Int, val width: Int, val height: Int, val sourceWidth: Int, val sourceHeight: Int) {
    /** Maps a box normalized inside the crop to normalized coordinates of the full source image. */
    fun mapBoxToSource(box: NormRect): NormRect = NormRect(
        (left + box.left * width) / sourceWidth,
        (top + box.top * height) / sourceHeight,
        (left + box.right * width) / sourceWidth,
        (top + box.bottom * height) / sourceHeight,
    ).clamped01()

    /** Maps a point normalized in the source image to normalized coordinates inside the crop. */
    fun sourcePointIntoCrop(nx: Float, ny: Float): NormPoint = NormPoint(
        (nx * sourceWidth - left) / width,
        (ny * sourceHeight - top) / height,
    )

    companion object {
        /** Square crop centred on the crosshair (image centre), capped at [maxSide] pixels. */
        fun centered(sourceWidth: Int, sourceHeight: Int, maxSide: Int): RoiCrop {
            val side = min(min(sourceWidth, sourceHeight), maxSide.coerceAtLeast(64))
            return RoiCrop((sourceWidth - side) / 2, (sourceHeight - side) / 2, side, side, sourceWidth, sourceHeight)
        }

        /** Full frame crop; useful for full-view HUD passes. */
        fun full(sourceWidth: Int, sourceHeight: Int): RoiCrop = RoiCrop(0, 0, sourceWidth, sourceHeight, sourceWidth, sourceHeight)
    }
}

object Geometry {
    private const val EPS = 1e-7

    fun distanceSquaredPointSegment(p: Vec3, a: Vec3, b: Vec3): Float {
        val ab = b - a
        val len2 = ab.lengthSquared()
        if (len2 < EPS) return (p - a).lengthSquared()
        val t = ((p - a).dot(ab) / len2).coerceIn(0f, 1f)
        return (p - (a + ab * t)).lengthSquared()
    }

    private fun raySphere(ray: Ray, center: Vec3, radius: Float): Float? {
        val d = ray.unitDirection
        val oc = ray.origin - center
        val b = oc.dot(d)
        val c = oc.lengthSquared() - radius * radius
        if (c > 0f && b > 0f) return null
        val disc = b * b - c
        if (disc < 0f) return null
        val s = sqrt(disc)
        var t = -b - s
        if (t < 0f) t = -b + s
        return if (t >= 0f) t else null
    }

    /** Nearest positive ray parameter where the ray enters the capsule, or null on miss. */
    fun rayCapsuleIntersection(ray: Ray, capsule: Capsule): Float? {
        val r = capsule.radius
        if (distanceSquaredPointSegment(ray.origin, capsule.segmentStart, capsule.segmentEnd) <= r * r) return 0f
        val d = ray.unitDirection
        val a = capsule.segmentStart
        val b = capsule.segmentEnd
        var best = Float.POSITIVE_INFINITY

        // Cylinder body.
        val ba = b - a
        val oa = ray.origin - a
        val baba = ba.dot(ba)
        if (baba > EPS) {
            val bard = ba.dot(d)
            val baoa = ba.dot(oa)
            val rdoa = d.dot(oa)
            val oaoa = oa.dot(oa)
            val qa = baba - bard * bard
            val qb = baba * rdoa - baoa * bard
            val qc = baba * oaoa - baoa * baoa - r * r * baba
            val h = qb * qb - qa * qc
            if (h >= 0f && abs(qa) > EPS) {
                val s = sqrt(h)
                for (sign in intArrayOf(-1, 1)) {
                    val t = (-qb + sign * s) / qa
                    if (t < 0f) continue
                    val y = baoa + t * bard
                    if (y > 0f && y < baba) best = min(best, t)
                }
            }
        }
        // Spherical caps.
        raySphere(ray, a, r)?.let { if (it < best) best = it }
        raySphere(ray, b, r)?.let { if (it < best) best = it }
        return if (best.isFinite()) best else null
    }

    /** Ray parameter of closest approach to a point (clamped to >= 0). */
    fun rayParameterToPoint(ray: Ray, point: Vec3): Float =
        ((point - ray.origin).dot(ray.unitDirection)).coerceAtLeast(0f)

    /**
     * Overflow-safe |a - b| for nanosecond timestamps. Returns Long.MAX_VALUE when the true
     * difference does not fit in a Long (e.g. one timestamp near Long.MIN_VALUE).
     */
    fun absDiffLong(a: Long, b: Long): Long {
        val hi = if (a >= b) a else b
        val lo = if (a >= b) b else a
        val d = hi - lo
        return if (d < 0L) Long.MAX_VALUE else d
    }

    /** Angle in radians between a ray and the direction to a point. */
    fun angleToPoint(ray: Ray, point: Vec3): Float {
        val to = (point - ray.origin).normalized()
        if (to == Vec3.ZERO) return 0f
        return kotlin.math.acos(ray.unitDirection.dot(to).coerceIn(-1f, 1f))
    }
}
