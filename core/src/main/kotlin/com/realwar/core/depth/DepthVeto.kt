package com.realwar.core.depth

import kotlin.math.abs

/**
 * Crosshair depth sample. [distanceMeters] comes from ARCore Depth (16-bit millimetres / 1000).
 * [confidence] is normalized 0..1 from the raw depth confidence image. [timestampNs] is in the
 * host-synchronised time base of the camera frame.
 */
data class DepthSample(
    val distanceMeters: Float,
    val confidence: Float,
    val valid: Boolean,
    val timestampNs: Long,
    val source: String = "arcore_depth",
    val width: Int = 0,
    val height: Int = 0,
)

data class DepthVetoPolicy(
    val baseMarginMeters: Float = 0.35f,
    /** Margin grows quadratically with target distance because depth error grows quadratically. */
    val quadraticMargin: Float = 0.012f,
    /** At 20 m the quadratic margin is 5.15 m; cap only guards absurd distances. */
    val maxMarginMeters: Float = 6.0f,
    val minConfidence: Float = 0.5f,
    val minValidDepthMeters: Float = 0.15f,
    val maxSampleAgeNs: Long = 200_000_000L,
)

enum class DepthVetoStatus { CLEAR, BLOCKED_OCCLUDER, NO_OPINION }

data class DepthVetoResult(
    val status: DepthVetoStatus,
    val blocking: Boolean,
    val reason: String,
    val targetDistanceMeters: Float,
    val sampledDepthMeters: Float? = null,
    val confidence: Float? = null,
    val marginMeters: Float? = null,
)

object DepthVeto {
    /** Margin(d) = min(maxMargin, baseMargin + quadraticMargin * d^2). */
    fun marginFor(distanceMeters: Float, policy: DepthVetoPolicy = DepthVetoPolicy()): Float {
        val d = distanceMeters.coerceAtLeast(0f)
        return (policy.baseMarginMeters + policy.quadraticMargin * d * d).coerceAtMost(policy.maxMarginMeters)
    }

    /**
     * Veto rule (spec 7.6): block ONLY when sample valid, confidence >= threshold, sample is fresh
     * for the frame, and sampledDepth < targetDistance - margin(targetDistance). Otherwise NO_OPINION.
     * Depth never creates or confirms a hit, and when it has no confident opinion it does not block.
     */
    fun evaluate(
        targetDistanceMeters: Float,
        sample: DepthSample?,
        frameTimeNs: Long,
        policy: DepthVetoPolicy = DepthVetoPolicy(),
    ): DepthVetoResult {
        if (sample == null) {
            return DepthVetoResult(DepthVetoStatus.NO_OPINION, false, "NO_DEPTH_SAMPLE", targetDistanceMeters)
        }
        val d = targetDistanceMeters
        if (!sample.valid || !sample.distanceMeters.isFinite() || sample.distanceMeters <= policy.minValidDepthMeters) {
            return DepthVetoResult(DepthVetoStatus.NO_OPINION, false, "DEPTH_INVALID", d, sample.distanceMeters, sample.confidence)
        }
        val age = com.realwar.core.math.Geometry.absDiffLong(frameTimeNs, sample.timestampNs)
        if (age > policy.maxSampleAgeNs) {
            return DepthVetoResult(DepthVetoStatus.NO_OPINION, false, "DEPTH_STALE_${age / 1_000_000}MS", d, sample.distanceMeters, sample.confidence)
        }
        if (!sample.confidence.isFinite() || sample.confidence < policy.minConfidence) {
            return DepthVetoResult(DepthVetoStatus.NO_OPINION, false, "DEPTH_LOW_CONFIDENCE", d, sample.distanceMeters, sample.confidence)
        }
        val margin = marginFor(d, policy)
        if (sample.distanceMeters < d - margin) {
            return DepthVetoResult(
                DepthVetoStatus.BLOCKED_OCCLUDER, true, "DEPTH_NEARER_THAN_TARGET_BY_MARGIN",
                d, sample.distanceMeters, sample.confidence, margin,
            )
        }
        return DepthVetoResult(DepthVetoStatus.CLEAR, false, "DEPTH_CLEAR", d, sample.distanceMeters, sample.confidence, margin)
    }
}
