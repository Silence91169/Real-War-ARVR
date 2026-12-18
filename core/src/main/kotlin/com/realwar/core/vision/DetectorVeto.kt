package com.realwar.core.vision

import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect

enum class NoDetectionPolicy { AUTO, STRICT, LENIENT }

enum class DetectorVetoStatus {
    CONFIRMED_TARGET,
    ALLOWED_LENIENT,
    BLOCKED_BYSTANDER,
    BLOCKED_NO_DETECTION,
    NOT_EVALUATED,
}

data class DetectorVetoPolicy(
    val noDetectionPolicy: NoDetectionPolicy = NoDetectionPolicy.AUTO,
    /** Below this distance a missing person detection blocks; at/above it, lenient applies. */
    val strictNoDetectionDistanceMeters: Float = 15f,
    val iouGate: Float = 0.02f,
    /** Center distance gate in normalized image units (0.22 ~ 22% of image width). */
    val centerGate: Float = 0.22f,
    val centerCostWeight: Float = 0.5f,
    /** Detection/expected box height ratio must be within [1/gate, gate]; stops a near bystander's
     *  huge box from matching a far player's tiny expected box just because they overlap at centre. */
    val sizeRatioGate: Float = 1.8f,
    val sizeCostWeight: Float = 0.08f,
    val lenientMinPoseConfidence: Float = 0.5f,
)

data class Association(
    val playerId: Int,
    val detectionIndex: Int,
    val detection: Detection,
    val iou: Float,
    val centerDistance: Float,
    val cost: Float,
)

data class DetectorVetoResult(
    val status: DetectorVetoStatus,
    val blocking: Boolean,
    val targetId: Int? = null,
    val associatedTargetIndex: Int? = null,
    val blockingDetectionIndex: Int? = null,
    val crosshairDetectionIndices: List<Int> = emptyList(),
    val associations: List<Association> = emptyList(),
    val reason: String = "",
    val usedLenientPolicy: Boolean = false,
    val frameUsable: Boolean = true,
)

object DetectorVetter {
    /**
     * Associates person detections to expected capsule boxes using Hungarian assignment with cost
     * (1 - IoU) + centerCostWeight * centerDistance. Edges failing the IoU/center gate are forbidden.
     */
    fun associate(
        expectedBoxes: Map<Int, NormRect>,
        detections: List<Detection>,
        policy: DetectorVetoPolicy,
    ): List<Association> {
        if (expectedBoxes.isEmpty() || detections.isEmpty()) return emptyList()
        val players = expectedBoxes.keys.sorted()
        val personIndices = detections.indices.filter { detections[it].classId == 0 && detections[it].box.area > 1e-6f }
        if (personIndices.isEmpty()) return emptyList()

        val n = players.size
        val m = personIndices.size
        val total = maxOf(n, m) + n // extra dummy columns give every candidate an optional "no match"
        val big = 1e6
        val dummyCost = 1e3
        val cost = Array(total) { DoubleArray(total) { 0.0 } }
        val rawIou = Array(n) { FloatArray(m) }
        val rawCenter = Array(n) { FloatArray(m) }
        val rawCost = Array(n) { FloatArray(m) { Float.NaN } }

        for (i in 0 until n) {
            val expected = expectedBoxes.getValue(players[i])
            for (j in 0 until m) {
                val d = detections[personIndices[j]]
                val iou = expected.iou(d.box)
                val center = expected.centerDistance(d.box)
                val heightRatio = d.box.height / expected.height.coerceAtLeast(1e-5f)
                val sizeOk = heightRatio in (1f / policy.sizeRatioGate)..policy.sizeRatioGate
                val allowed = sizeOk && (iou >= policy.iouGate || center <= policy.centerGate)
                rawIou[i][j] = iou
                rawCenter[i][j] = center
                if (allowed) {
                    val c = (1f - iou) + policy.centerCostWeight * center +
                        policy.sizeCostWeight * kotlin.math.abs(kotlin.math.ln(heightRatio.coerceAtLeast(1e-4f)))
                    rawCost[i][j] = c
                    cost[i][j] = c.toDouble()
                } else {
                    cost[i][j] = big.toDouble()
                }
            }
            for (j in m until total) cost[i][j] = dummyCost.toDouble()
        }
        // Rows n..total are dummy rows. Columns m..total are dummy columns. Already zero cost.

        val assignment = Hungarian.solve(cost)
        val result = ArrayList<Association>()
        for (i in 0 until n) {
            val j = assignment[i]
            if (j in 0 until m && !rawCost[i][j].isNaN() && rawCost[i][j] < 100f) {
                result += Association(
                    playerId = players[i],
                    detectionIndex = personIndices[j],
                    detection = detections[personIndices[j]],
                    iou = rawIou[i][j],
                    centerDistance = rawCenter[i][j],
                    cost = rawCost[i][j],
                )
            }
        }
        return result
    }

    /**
     * Applies the spec 7.5 rules. This NEVER creates a hit; it only confirms or vetoes an existing
     * geometric candidate.
     */
    fun evaluate(
        targetId: Int,
        expectedBoxes: Map<Int, NormRect>,
        frame: DetectorFrame?,
        aimPoint: NormPoint,
        targetDistanceMeters: Float,
        frameUsable: Boolean,
        lenientConfidenceOk: Boolean,
        policy: DetectorVetoPolicy = DetectorVetoPolicy(),
    ): DetectorVetoResult {
        if (frame == null || !frameUsable) {
            val (status, blocking, reason) = noDetectionDecision(
                targetDistanceMeters, lenientConfidenceOk, policy, "NO_FRESH_DETECTOR_FRAME",
            )
            return DetectorVetoResult(
                status = status, blocking = blocking, targetId = targetId, reason = reason,
                usedLenientPolicy = status == DetectorVetoStatus.ALLOWED_LENIENT, frameUsable = false,
            )
        }

        val persons = frame.detections
        val associations = associate(expectedBoxes, persons, policy)
        val crosshair = persons.indices.filter { persons[it].classId == 0 && persons[it].containsAim(aimPoint) }
        val targetAssoc = associations.firstOrNull { it.playerId == targetId }

        if (targetAssoc != null && persons[targetAssoc.detectionIndex].containsAim(aimPoint)) {
            // Even when the target is seen at the crosshair, a second, distinct person who matches
            // no expected player box and also covers the crosshair (e.g. a bystander overlapping
            // in front of the target) must block. NMS has already removed duplicate boxes.
            val unassociatedBlocker = crosshair.firstOrNull { idx ->
                idx != targetAssoc.detectionIndex && associations.none { it.detectionIndex == idx }
            }
            if (unassociatedBlocker != null) {
                return DetectorVetoResult(
                    status = DetectorVetoStatus.BLOCKED_BYSTANDER,
                    blocking = true,
                    targetId = targetId,
                    associatedTargetIndex = targetAssoc.detectionIndex,
                    blockingDetectionIndex = unassociatedBlocker,
                    crosshairDetectionIndices = crosshair,
                    associations = associations,
                    reason = "PERSON_AT_CROSSHAIR_MATCHES_NO_PLAYER_BYSTANDER_OVERLAP",
                )
            }
            return DetectorVetoResult(
                status = DetectorVetoStatus.CONFIRMED_TARGET,
                blocking = false,
                targetId = targetId,
                associatedTargetIndex = targetAssoc.detectionIndex,
                crosshairDetectionIndices = crosshair,
                associations = associations,
                reason = "PERSON_AT_CROSSHAIR_MATCHES_TARGET",
            )
        }

        if (crosshair.isNotEmpty()) {
            // Any person at the crosshair that is not the confirmed target is a blocker. Most often
            // this is a bystander (matches no expected box); it also covers another person who is
            // not the selected nearest geometric target.
            val unassociatedAtCrosshair = crosshair.firstOrNull { idx -> associations.none { it.detectionIndex == idx } }
            val blockingIdx = unassociatedAtCrosshair ?: crosshair.first()
            val reason = if (unassociatedAtCrosshair != null) {
                "PERSON_AT_CROSSHAIR_MATCHES_NO_PLAYER_BYSTANDER"
            } else {
                "OTHER_PLAYER_AT_CROSSHAIR"
            }
            return DetectorVetoResult(
                status = DetectorVetoStatus.BLOCKED_BYSTANDER,
                blocking = true,
                targetId = targetId,
                associatedTargetIndex = targetAssoc?.detectionIndex,
                blockingDetectionIndex = blockingIdx,
                crosshairDetectionIndices = crosshair,
                associations = associations,
                reason = reason,
            )
        }

        val (status, blocking, reason) = noDetectionDecision(
            targetDistanceMeters, lenientConfidenceOk, policy, "NO_PERSON_DETECTION_AT_CROSSHAIR",
        )
        return DetectorVetoResult(
            status = status,
            blocking = blocking,
            targetId = targetId,
            associatedTargetIndex = targetAssoc?.detectionIndex,
            crosshairDetectionIndices = emptyList(),
            associations = associations,
            reason = reason,
            usedLenientPolicy = status == DetectorVetoStatus.ALLOWED_LENIENT,
            frameUsable = true,
        )
    }

    private fun noDetectionDecision(
        distance: Float,
        lenientConfidenceOk: Boolean,
        policy: DetectorVetoPolicy,
        baseReason: String,
    ): Triple<DetectorVetoStatus, Boolean, String> {
        return when (policy.noDetectionPolicy) {
            NoDetectionPolicy.STRICT ->
                Triple(DetectorVetoStatus.BLOCKED_NO_DETECTION, true, "${baseReason}:STRICT_POLICY")
            NoDetectionPolicy.LENIENT -> if (lenientConfidenceOk) {
                Triple(DetectorVetoStatus.ALLOWED_LENIENT, false, "${baseReason}:LENIENT_POLICY")
            } else {
                Triple(DetectorVetoStatus.BLOCKED_NO_DETECTION, true, "${baseReason}:LENIENT_LOW_CONFIDENCE")
            }
            NoDetectionPolicy.AUTO -> if (distance < policy.strictNoDetectionDistanceMeters) {
                Triple(DetectorVetoStatus.BLOCKED_NO_DETECTION, true, "${baseReason}:AUTO_STRICT_UNDER_${policy.strictNoDetectionDistanceMeters.toInt()}M")
            } else if (lenientConfidenceOk) {
                Triple(DetectorVetoStatus.ALLOWED_LENIENT, false, "${baseReason}:AUTO_LENIENT_AT_RANGE")
            } else {
                Triple(DetectorVetoStatus.BLOCKED_NO_DETECTION, true, "${baseReason}:AUTO_LENIENT_LOW_CONFIDENCE")
            }
        }
    }
}

/** Classic Hungarian algorithm for minimum-cost square assignment. Returns row -> column. */
object Hungarian {
    fun solve(cost: Array<DoubleArray>): IntArray {
        val n = cost.size
        if (n == 0) return IntArray(0)
        val m = cost[0].size
        require(m >= n) { "Hungarian requires columns >= rows" }
        val u = DoubleArray(n + 1)
        val v = DoubleArray(m + 1)
        val p = IntArray(m + 1)
        val way = IntArray(m + 1)
        val inf = 1e18

        for (i in 1..n) {
            p[0] = i
            var j0 = 0
            val minv = DoubleArray(m + 1) { inf }
            val used = BooleanArray(m + 1)
            do {
                used[j0] = true
                val i0 = p[j0]
                var delta = inf
                var j1 = 0
                for (j in 1..m) {
                    if (!used[j]) {
                        val cur = cost[i0 - 1][j - 1] - u[i0] - v[j]
                        if (cur < minv[j]) {
                            minv[j] = cur
                            way[j] = j0
                        }
                        if (minv[j] < delta) {
                            delta = minv[j]
                            j1 = j
                        }
                    }
                }
                for (j in 0..m) {
                    if (used[j]) {
                        u[p[j]] += delta
                        v[j] -= delta
                    } else {
                        minv[j] -= delta
                    }
                }
                j0 = j1
            } while (p[j0] != 0)
            do {
                val j1 = way[j0]
                p[j0] = p[j1]
                j0 = j1
            } while (j0 != 0)
        }
        val result = IntArray(n) { -1 }
        for (j in 1..m) {
            val i = p[j]
            if (i in 1..n) result[i - 1] = j - 1
        }
        return result
    }
}
