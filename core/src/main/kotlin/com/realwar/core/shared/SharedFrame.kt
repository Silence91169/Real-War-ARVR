package com.realwar.core.shared

import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import kotlin.math.PI

/**
 * A physical poster in the shared arena. [sharedPose] is where this poster's centre sits in the
 * shared coordinate frame (its local +X right, +Y up, +Z normal pointing out of the poster).
 * The primary poster is the origin. A re-sync poster placed at a measured arena landmark has a
 * preset sharedPose; both anchors then produce the same shared frame.
 */
data class PosterAnchor(
    val name: String,
    val widthMeters: Float,
    val heightMeters: Float,
    val sharedPose: Pose = Pose.IDENTITY,
    val isPrimary: Boolean = true,
)

data class SharedFrameEvent(
    val kind: Kind,
    val anchorName: String,
    val correctionMeters: Float,
    val correctionDegrees: Float,
    val worldFromAr: Pose,
) {
    enum class Kind { INITIAL_SNAP, RESYNC_SNAP, SMOOTHED, UNCHANGED, REJECTED }
}

/**
 * Computes AR-world -> shared-world transforms from ARCore Augmented Image poses. Pure math, so it
 * is identical on-device and in tests. `worldFromAr = anchor.sharedPose * imagePoseInAr^-1`.
 */
class SharedFrameEstimator(
    val anchors: List<PosterAnchor>,
    private val smoothFactor: Float = 0.15f,
    private val correctionThresholdMeters: Float = 0.01f,
    private val correctionThresholdRadians: Float = 0.004f,
    private val minSmoothIntervalNs: Long = 200_000_000L,
    /** Corrections larger than this are rejected as poster outliers unless the user explicitly re-syncs. */
    private val maxAutoCorrectionMeters: Float = 1.5f,
    private val maxAutoCorrectionRadians: Float = 0.44f, // ~25 degrees
) {
    private val byName = anchors.associateBy { it.name }
    private var worldFromAr: Pose? = null
    private var lastSmoothNs = Long.MIN_VALUE

    var activeAnchorName: String? = null
        private set
    var calibrationTimeNs: Long = 0L
        private set
    var lastCorrectionMeters: Float = 0f
        private set
    var lastCorrectionDegrees: Float = 0f
        private set
    var resyncCount: Int = 0
        private set

    val isCalibrated: Boolean get() = worldFromAr != null

    fun currentTransform(): Pose? = worldFromAr

    fun anchor(name: String): PosterAnchor? = byName[name]

    /**
     * Feed a tracked poster pose. When uncalibrated the first observation snaps the frame. While
     * calibrated, small corrections are exponentially smoothed (unless [resync] is true, which
     * snaps immediately — e.g. player pressed Re-sync while looking at a poster).
     */
    @Synchronized
    fun observe(anchorName: String, imagePoseInAr: Pose, nowNs: Long, resync: Boolean = false): SharedFrameEvent? {
        val anchor = byName[anchorName] ?: return null
        val candidate = anchor.sharedPose * imagePoseInAr.inverse()
        val current = worldFromAr
        if (current == null) {
            worldFromAr = candidate
            activeAnchorName = anchorName
            calibrationTimeNs = nowNs
            lastCorrectionMeters = 0f
            lastCorrectionDegrees = 0f
            lastSmoothNs = nowNs
            return SharedFrameEvent(SharedFrameEvent.Kind.INITIAL_SNAP, anchorName, 0f, 0f, candidate)
        }

        // Correction expressed in shared space: delta * current = candidate.
        val delta = current.inverse() * candidate
        val errorM = delta.position.length()
        val errorRad = delta.rotation.angleTo(Quat.IDENTITY)
        val errorDeg = Math.toDegrees(errorRad.toDouble()).toFloat()
        lastCorrectionMeters = errorM
        lastCorrectionDegrees = errorDeg

        if (resync) {
            worldFromAr = candidate
            activeAnchorName = anchorName
            calibrationTimeNs = nowNs
            lastSmoothNs = nowNs
            resyncCount++
            return SharedFrameEvent(SharedFrameEvent.Kind.RESYNC_SNAP, anchorName, errorM, errorDeg, candidate)
        }

        if (errorM > maxAutoCorrectionMeters || errorRad > maxAutoCorrectionRadians) {
            // A huge automatic correction usually means a false/partial poster detection. Do not let
            // one bad observation yank the shared frame for everyone; require an explicit RE-SYNC.
            return SharedFrameEvent(SharedFrameEvent.Kind.REJECTED, anchorName, errorM, errorDeg, current)
        }

        if (errorM < correctionThresholdMeters && errorRad < correctionThresholdRadians) {
            return SharedFrameEvent(SharedFrameEvent.Kind.UNCHANGED, anchorName, errorM, errorDeg, current)
        }
        if (lastSmoothNs != Long.MIN_VALUE && nowNs - lastSmoothNs < minSmoothIntervalNs) {
            return SharedFrameEvent(SharedFrameEvent.Kind.UNCHANGED, anchorName, errorM, errorDeg, current)
        }
        val t = smoothFactor.coerceIn(0f, 1f)
        val newPos = current.position.lerp(candidate.position, t)
        val newRot = current.rotation.slerp(candidate.rotation, t)
        val updated = Pose(newPos, newRot)
        worldFromAr = updated
        activeAnchorName = anchorName
        lastSmoothNs = nowNs
        return SharedFrameEvent(SharedFrameEvent.Kind.SMOOTHED, anchorName, errorM, errorDeg, updated)
    }

    /**
     * No-print alignment. Every player stands on the same marked spot, faces the same wall and
     * aims the crosshair at the same mark, then taps ALIGN. The shared origin is placed
     * [wallDistanceMeters] straight ahead at eye height (roughly where a wall poster would be),
     * with +Y up (gravity), +Z pointing back from the wall toward the players, matching the poster
     * frame. Only the camera's heading is used, so tilting the phone up or down does not matter.
     * Returns null when the phone points almost straight up or down (heading undefined).
     */
    @Synchronized
    fun alignFromStandingPose(cameraPoseInAr: Pose, nowNs: Long, wallDistanceMeters: Float = WALL_ALIGN_DISTANCE_M): SharedFrameEvent? {
        val f = cameraPoseInAr.forward
        val h = Vec3(f.x, 0f, f.z)
        if (h.length() < 0.35f) return null
        val fh = h.normalized()
        val wallPose = Pose(cameraPoseInAr.position + fh * wallDistanceMeters, Quat.fromYaw(kotlin.math.atan2(-fh.x, -fh.z)))
        val candidate = wallPose.inverse()
        val current = worldFromAr
        val kind = if (current == null) SharedFrameEvent.Kind.INITIAL_SNAP else SharedFrameEvent.Kind.RESYNC_SNAP
        val errM = current?.let { (it.inverse() * candidate).position.length() } ?: 0f
        val errDeg = current?.let { Math.toDegrees((it.inverse() * candidate).rotation.angleTo(Quat.IDENTITY).toDouble()).toFloat() } ?: 0f
        if (current != null) resyncCount++
        worldFromAr = candidate
        activeAnchorName = WALL_ALIGN_ANCHOR
        calibrationTimeNs = nowNs
        lastSmoothNs = nowNs
        lastCorrectionMeters = errM
        lastCorrectionDegrees = errDeg
        return SharedFrameEvent(kind, WALL_ALIGN_ANCHOR, errM, errDeg, candidate)
    }

    @Synchronized
    fun reset() {
        worldFromAr = null
        activeAnchorName = null
        calibrationTimeNs = 0L
        lastCorrectionMeters = 0f
        lastCorrectionDegrees = 0f
        resyncCount = 0
        lastSmoothNs = Long.MIN_VALUE
    }

    fun arToShared(arPose: Pose): Pose? = worldFromAr?.times(arPose)
    fun sharedToAr(sharedPose: Pose): Pose? = worldFromAr?.inverse()?.times(sharedPose)

    companion object {
        const val WALL_ALIGN_ANCHOR = "wall_align"
        /** Players stand about two big steps (1.5 m) from the wall they aim at. */
        const val WALL_ALIGN_DISTANCE_M = 1.5f

        /**
         * ARCore's AugmentedImage centre pose has +Y as the image normal and +Z toward the
         * image's bottom edge. The shared frame wants poster +Y up and +Z out of the poster, so
         * rotate -90 degrees about X: poster pose = centerPose * this.
         */
        val ARCORE_IMAGE_TO_POSTER: Quat = Quat.fromAxisAngle(Vec3.RIGHT, (-PI / 2).toFloat())

        const val A3_WIDTH_M = 0.297f
        const val A3_HEIGHT_M = 0.420f
        const val A4_WIDTH_M = 0.210f
        const val A4_HEIGHT_M = 0.297f

        /**
         * Default two-poster arena: primary at origin, re-sync poster 8 m away facing the same way.
         * [a4] = the posters were printed on A4 instead of A3. ARCore needs the true printed
         * width to measure distance, so every phone in a match must use the same paper size.
         */
        fun defaultAnchors(farDistanceMeters: Float = 8f, a4: Boolean = false): List<PosterAnchor> {
            val w = if (a4) A4_WIDTH_M else A3_WIDTH_M
            val h = if (a4) A4_HEIGHT_M else A3_HEIGHT_M
            return listOf(
            PosterAnchor("poster_main", w, h, Pose.IDENTITY, isPrimary = true),
            PosterAnchor(
                "poster_far", w, h,
                Pose(Vec3(0f, 0f, -farDistanceMeters), Quat.IDENTITY), isPrimary = false,
            ),
            )
        }
    }
}
