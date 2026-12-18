package com.realwar.core.pose

import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3

enum class TrackingState { TRACKING, PAUSED, STOPPED, LOST }

/** One pose sample stamped in host-synchronised monotonic nanoseconds. */
data class PoseRecord(
    val seq: Int,
    val timeNs: Long,
    val position: Vec3,
    val rotation: Quat,
    val tracking: TrackingState = TrackingState.TRACKING,
    val confidence: Float = 1f,
    val driftFlag: Boolean = false,
) {
    val pose: Pose get() = Pose(position, rotation)

    fun sanitized(): PoseRecord {
        val p = position
        val q = rotation
        val posOk = p.x.isFinite() && p.y.isFinite() && p.z.isFinite()
        val rotOk = q.x.isFinite() && q.y.isFinite() && q.z.isFinite() && q.w.isFinite() &&
            (q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w) > 1e-8f
        if (!posOk || !rotOk) return copy(tracking = TrackingState.LOST, confidence = 0f)
        val c = if (confidence.isFinite()) confidence.coerceIn(0f, 1f) else 0f
        return copy(rotation = q.normalized(), confidence = c)
    }
}

data class SampledPose(
    val pose: Pose,
    val tracking: TrackingState,
    val confidence: Float,
    val driftFlag: Boolean,
    val extrapolated: Boolean,
)

/**
 * Per-peer pose history (spec 5.3): keeps ~1 s, interpolates to the camera frame timestamp, and
 * extrapolates beyond the newest sample with capped linear velocity (<= 150 ms).
 */
class PoseHistoryBuffer(
    private val capacityNs: Long = 1_000_000_000L,
    private val maxExtrapolationNs: Long = 150_000_000L,
    private val maxInterpolationGapNs: Long = 400_000_000L,
    private val maxSpeedMps: Float = 3.0f,
) {
    private val samples = ArrayList<PoseRecord>(64)

    val size: Int get() = samples.size
    val latestTimeNs: Long? get() = samples.lastOrNull()?.timeNs

    @Synchronized
    fun add(record: PoseRecord) {
        val r = record.sanitized()
        // Guard against timestamp poisoning: a single packet far in the future (bad clock offset,
        // host switch) would otherwise move the pruning cutoff ahead and erase every valid later
        // sample. A forward jump larger than the whole history window starts a fresh history; a
        // packet older than the window behind our earliest sample is ignored as a stale outlier.
        if (samples.isNotEmpty()) {
            val latest = samples.last().timeNs
            val earliest = samples.first().timeNs
            if (forwardJumpExceeds(r.timeNs, latest, capacityNs)) samples.clear()
            else if (behindWindow(earliest, r.timeNs, capacityNs)) return
        }
        // Replace an existing timestamp (duplicate/replayed packet).
        val existing = samples.indexOfFirst { it.timeNs == r.timeNs }
        if (existing >= 0) {
            samples[existing] = r
        } else {
            var i = samples.size
            while (i > 0 && samples[i - 1].timeNs > r.timeNs) i--
            samples.add(i, r)
        }
        val latest = samples.last().timeNs
        val cutoff = if (latest < Long.MIN_VALUE + capacityNs) Long.MIN_VALUE else latest - capacityNs
        while (samples.isNotEmpty() && samples.first().timeNs < cutoff) samples.removeAt(0)
        while (samples.size > 512) samples.removeAt(0)
    }

    /** True when r is more than [limit] ahead of latest, including when r - latest overflows. */
    private fun forwardJumpExceeds(r: Long, latest: Long, limit: Long): Boolean {
        if (r <= latest) return false
        val d = r - latest
        return d < 0L || d > limit
    }

    /** True when r lies more than capacity behind earliest (overflow-safe; ignores future jumps). */
    private fun behindWindow(earliest: Long, r: Long, capacity: Long): Boolean {
        if (r >= earliest) return false
        val d = earliest - r
        return d < 0L || d > capacity
    }

    @Synchronized
    fun clear() = samples.clear()

    @Synchronized
    fun snapshot(): List<PoseRecord> = ArrayList(samples)

    @Synchronized
    fun latest(): PoseRecord? = samples.lastOrNull()

    @Synchronized
    fun sampleAt(timeNs: Long): SampledPose? {
        if (samples.isEmpty()) return null
        val first = samples.first()
        val last = samples.last()

        if (timeNs < first.timeNs) return null

        if (timeNs > last.timeNs) {
            val delta = timeNs - last.timeNs
            if (delta < 0L || delta > maxExtrapolationNs) return null
            if (last.tracking != TrackingState.TRACKING) return null
            var pos = last.position
            var rot = last.rotation
            // Any sample used beyond the newest timestamp is flagged as extrapolated (uncertain),
            // even when velocity is unknown (single sample / large gap) and the pose is held as-is.
            val extrapolated = delta > 0
            if (delta > 0 && samples.size >= 2) {
                val prev = samples[samples.size - 2]
                val span = last.timeNs - prev.timeNs
                if (prev.tracking == TrackingState.TRACKING && span in 1..300_000_000L) {
                    val dtSec = span / 1_000_000_000.0
                    var v = (last.position - prev.position) / dtSec.toFloat()
                    val speed = v.length()
                    if (speed > maxSpeedMps) v = v * (maxSpeedMps / speed)
                    pos = last.position + v * (delta / 1_000_000_000.0).toFloat()
                    rot = last.rotation
                }
            }
            return SampledPose(
                pose = Pose(pos, rot),
                tracking = last.tracking,
                confidence = last.confidence,
                driftFlag = last.driftFlag,
                extrapolated = extrapolated,
            )
        }

        // Find rightmost sample with time <= timeNs. Linear scan from end is fine for <= 64 samples.
        var hi = samples.size - 1
        while (hi >= 0 && samples[hi].timeNs > timeNs) hi--
        if (hi < 0) return null
        val prev = samples[hi]
        if (prev.timeNs == timeNs) {
            return SampledPose(prev.pose, prev.tracking, prev.confidence, prev.driftFlag, extrapolated = false)
        }
        if (hi + 1 >= samples.size) return null
        val next = samples[hi + 1]
        if (prev.tracking != TrackingState.TRACKING || next.tracking != TrackingState.TRACKING) return null
        val gap = next.timeNs - prev.timeNs
        if (gap <= 0 || gap > maxInterpolationGapNs) return null
        val alpha = ((timeNs - prev.timeNs).toDouble() / gap.toDouble()).toFloat().coerceIn(0f, 1f)
        val pose = Pose(
            prev.position.lerp(next.position, alpha),
            prev.rotation.slerp(next.rotation, alpha),
        )
        return SampledPose(
            pose = pose,
            tracking = TrackingState.TRACKING,
            confidence = prev.confidence + (next.confidence - prev.confidence) * alpha,
            driftFlag = prev.driftFlag || next.driftFlag,
            extrapolated = false,
        )
    }

    companion object {
        fun fromSamples(samples: List<PoseRecord>): PoseHistoryBuffer {
            val b = PoseHistoryBuffer()
            // Insert in chronological order after sorting so out-of-order logs replay correctly.
            samples.sortedBy { it.timeNs }.forEach { b.add(it) }
            return b
        }
    }
}
