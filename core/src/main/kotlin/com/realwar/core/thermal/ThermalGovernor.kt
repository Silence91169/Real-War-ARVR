package com.realwar.core.thermal

/** Mirrors android.os.PowerManager thermal status values (API 29+). */
enum class ThermalStatus { NONE, LIGHT, MODERATE, SEVERE, CRITICAL, EMERGENCY, SHUTDOWN, UNKNOWN }

/**
 * [headroom] follows PowerManager.getThermalHeadroom(10): 0 = cool, >= 1 means throttling is
 * predicted within ~10 s. NaN/null means unsupported on this device (API 29 or no sensor).
 */
data class ThermalSnapshot(
    val status: ThermalStatus,
    val headroom: Float? = null,
    val batteryTempC: Float? = null,
    val sampledAtMs: Long = 0L,
)

enum class ThermalLevel { NORMAL, WARM, CRITICAL }

data class ThermalDecision(
    val level: ThermalLevel,
    val cooling: Boolean,
    val label: String,
    val detectorHz: Int,
    val detectorCropSide: Int,
    val depthSampleEveryN: Int,
    val poseRateHz: Int,
    val reason: String,
)

/**
 * Thermal governor (spec 5.5 + M8): before the OS throttles, lower detector rate (10 -> 5 -> 3 Hz),
 * shrink the detector crop (960 -> 640 -> 480), sample depth less often, and at the limit lower the
 * pose broadcast rate (30 -> 20 Hz). Adds hysteresis so the HUD does not flap.
 */
class ThermalGovernor {
    var level: ThermalLevel = ThermalLevel.NORMAL
        private set
    private var upStreak = 0
    private var downStreak = 0
    private var lastReason = "COOL"
    private var lastHeadroom: Float? = null
    private var lastStatus: ThermalStatus = ThermalStatus.UNKNOWN

    val decision: ThermalDecision
        get() = when (level) {
            ThermalLevel.NORMAL -> ThermalDecision(
                ThermalLevel.NORMAL, false, "NOMINAL", 10, 960, 1, 30, lastReason,
            )
            ThermalLevel.WARM -> ThermalDecision(
                ThermalLevel.WARM, true, "COOLING", 5, 640, 2, 30, lastReason,
            )
            ThermalLevel.CRITICAL -> ThermalDecision(
                ThermalLevel.CRITICAL, true, "THERMAL LIMIT", 3, 480, 4, 20, lastReason,
            )
        }

    fun update(snapshot: ThermalSnapshot): ThermalDecision {
        lastStatus = snapshot.status
        lastHeadroom = snapshot.headroom?.takeIf { it.isFinite() }
        val h = lastHeadroom
        val status =
            if (snapshot.status == ThermalStatus.UNKNOWN || snapshot.status.ordinal > ThermalStatus.SHUTDOWN.ordinal) ThermalStatus.NONE
            else snapshot.status

        val desired = when {
            status >= ThermalStatus.SEVERE || (h != null && h >= 0.9f) -> ThermalLevel.CRITICAL
            status >= ThermalStatus.MODERATE || (h != null && h >= 0.7f) -> ThermalLevel.WARM
            else -> ThermalLevel.NORMAL
        }
        lastReason = buildString {
            append("STATUS=").append(status.name)
            if (h != null) append(" HEADROOM=").append(String.format(java.util.Locale.US, "%.2f", h))
            else append(" HEADROOM=N/A")
        }

        if (desired.ordinal > level.ordinal) {
            upStreak++
            downStreak = 0
            val needed = if (desired == ThermalLevel.CRITICAL) 1 else 2
            if (upStreak >= needed) {
                level = desired
                upStreak = 0
            }
        } else if (desired.ordinal < level.ordinal) {
            downStreak++
            upStreak = 0
            if (downStreak >= 3) {
                // Step down one level at a time (CRITICAL -> WARM -> NORMAL).
                level = ThermalLevel.entries[(level.ordinal - 1).coerceAtLeast(0)]
                downStreak = 0
            }
        } else {
            upStreak = 0
            downStreak = 0
        }
        return decision
    }

    fun reset() {
        level = ThermalLevel.NORMAL
        upStreak = 0
        downStreak = 0
        lastReason = "COOL"
        lastHeadroom = null
        lastStatus = ThermalStatus.UNKNOWN
    }

    fun summary(): String = "${decision.label} ($lastReason)"
}
