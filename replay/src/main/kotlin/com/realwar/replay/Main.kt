package com.realwar.replay

import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.Verdict
import com.realwar.core.telemetry.MiniJson
import com.realwar.core.telemetry.ReplayEngine
import com.realwar.core.telemetry.ShotLogRecord
import com.realwar.core.telemetry.str
import com.realwar.core.vision.NoDetectionPolicy
import java.io.File

private fun usage(): String = """
Real War offline replayer — re-runs HitResolver on logged shots (JSONL).

Usage:
  replay <match.jsonl> [options]

Options:
  --no-detection AUTO|STRICT|LENIENT   override policy.detector.noDetectionPolicy
  --strict-distance <m>                strict/lenient distance threshold (default 15)
  --center-gate <norm>                 association center-distance gate (default 0.22)
  --iou-gate <norm>                    association IoU gate (default 0.02)
  --friendly-fire                      allow friendly fire for replay
  --base-margin <m>                    depth veto base margin (default 0.35)
  --quad-margin <m>                    depth veto quadratic margin (default 0.012)
  --min-confidence <0..1>              depth minimum confidence (default 0.5)
  --json                               print one JSON line per replayed shot
  --verbose                            print each shot verdict (before -> after)
""".trimIndent()

fun main(args: Array<String>) {
    if (args.isEmpty() || args.contains("--help") || args.contains("-h")) {
        println(usage())
        return
    }
    val file = File(args[0])
    if (!file.exists()) {
        System.err.println("Log file not found: ${file.path}")
        kotlin.system.exitProcess(2)
    }

    var policyOverride: HitPolicy? = null
    fun policyOf(record: ShotLogRecord): HitPolicy {
        val base = policyOverride ?: return record.policy
        return base
    }

    var jsonOut = false
    var verbose = false
    var i = 1
    var overridesApplied = false
    var overrideNoDetection: NoDetectionPolicy? = null
    var overrideStrictDist: Float? = null
    var overrideCenterGate: Float? = null
    var overrideIouGate: Float? = null
    var overrideFriendly = false
    var overrideBaseMargin: Float? = null
    var overrideQuadMargin: Float? = null
    var overrideMinConfidence: Float? = null

    while (i < args.size) {
        when (val a = args[i]) {
            "--json" -> jsonOut = true
            "--verbose" -> verbose = true
            "--friendly-fire" -> { overrideFriendly = true; overridesApplied = true }
            "--no-detection" -> {
                val v = args.getOrNull(++i)?.uppercase()
                overrideNoDetection = runCatching { NoDetectionPolicy.valueOf(v ?: "") }.getOrNull()
                    ?: run { System.err.println("Invalid --no-detection value"); kotlin.system.exitProcess(2) }
                overridesApplied = true
            }
            "--strict-distance" -> { overrideStrictDist = args.getOrNull(++i)?.toFloatOrNull() ?: run { System.err.println("Invalid --strict-distance"); kotlin.system.exitProcess(2) }; overridesApplied = true }
            "--center-gate" -> { overrideCenterGate = args.getOrNull(++i)?.toFloatOrNull() ?: run { System.err.println("Invalid --center-gate"); kotlin.system.exitProcess(2) }; overridesApplied = true }
            "--iou-gate" -> { overrideIouGate = args.getOrNull(++i)?.toFloatOrNull() ?: run { System.err.println("Invalid --iou-gate"); kotlin.system.exitProcess(2) }; overridesApplied = true }
            "--base-margin" -> { overrideBaseMargin = args.getOrNull(++i)?.toFloatOrNull() ?: run { System.err.println("Invalid --base-margin"); kotlin.system.exitProcess(2) }; overridesApplied = true }
            "--quad-margin" -> { overrideQuadMargin = args.getOrNull(++i)?.toFloatOrNull() ?: run { System.err.println("Invalid --quad-margin"); kotlin.system.exitProcess(2) }; overridesApplied = true }
            "--min-confidence" -> { overrideMinConfidence = args.getOrNull(++i)?.toFloatOrNull() ?: run { System.err.println("Invalid --min-confidence"); kotlin.system.exitProcess(2) }; overridesApplied = true }
            else -> { System.err.println("Unknown option: $a"); kotlin.system.exitProcess(2) }
        }
        i++
    }

    fun buildOverride(record: ShotLogRecord): HitPolicy {
        if (!overridesApplied) return record.policy
        val b = record.policy
        return b.copy(
            friendlyFire = if (overrideFriendly) true else b.friendlyFire,
            detector = b.detector.copy(
                noDetectionPolicy = overrideNoDetection ?: b.detector.noDetectionPolicy,
                strictNoDetectionDistanceMeters = overrideStrictDist ?: b.detector.strictNoDetectionDistanceMeters,
                centerGate = overrideCenterGate ?: b.detector.centerGate,
                iouGate = overrideIouGate ?: b.detector.iouGate,
            ),
            depth = b.depth.copy(
                baseMarginMeters = overrideBaseMargin ?: b.depth.baseMarginMeters,
                quadraticMargin = overrideQuadMargin ?: b.depth.quadraticMargin,
                minConfidence = overrideMinConfidence ?: b.depth.minConfidence,
            ),
        )
    }

    var shotCount = 0
    var telemetryCount = 0
    var otherCount = 0
    var malformed = 0
    var verdictMatches = 0
    var targetMatches = 0
    val before = HashMap<Verdict, Int>()
    val after = HashMap<Verdict, Int>()
    val changed = ArrayList<String>()

    file.forEachLine { raw ->
        val line = raw.trim()
        if (line.isEmpty()) return@forEachLine
        val map = try { MiniJson.parseObject(line) } catch (_: Exception) { malformed++; return@forEachLine }
        when (map.str("kind")) {
            "telemetry" -> telemetryCount++
            "shot" -> {
                val rec = ShotLogRecord.fromMap(map)
                if (rec == null) { malformed++; return@forEachLine }
                shotCount++
                before.merge(rec.resolution.verdict, 1, Int::plus)
                val policy = buildOverride(rec)
                val outcome = ReplayEngine.replay(rec, policy)
                after.merge(outcome.recomputed.verdict, 1, Int::plus)
                if (outcome.verdictMatches) verdictMatches++
                if (outcome.targetMatches) targetMatches++
                if (!outcome.verdictMatches) {
                    changed += "shot #${rec.shot.shotSeq} shooter=${rec.shot.shooterId}: ${rec.resolution.verdict} -> ${outcome.recomputed.verdict} (${outcome.recomputed.summary})"
                }
                if (verbose) {
                    println("shot #${rec.shot.shotSeq} ${rec.resolution.verdict} -> ${outcome.recomputed.verdict} | ${outcome.recomputed.summary}")
                }
                if (jsonOut) {
                    val outMap = LinkedHashMap<String, Any?>()
                    outMap["kind"] = "replay"
                    outMap["shotSeq"] = rec.shot.shotSeq
                    outMap["shooterId"] = rec.shot.shooterId
                    outMap["loggedVerdict"] = rec.resolution.verdict
                    outMap["loggedTargetId"] = rec.resolution.targetId
                    outMap["recomputedVerdict"] = outcome.recomputed.verdict
                    outMap["recomputedTargetId"] = outcome.recomputed.targetId
                    outMap["recomputedSummary"] = outcome.recomputed.summary
                    outMap["verdictMatches"] = outcome.verdictMatches
                    outMap["evidenceFlags"] = outcome.recomputed.evidenceFlags
                    println(MiniJson.stringify(outMap))
                }
            }
            else -> otherCount++
        }
    }

    val pct = if (shotCount == 0) 0.0 else verdictMatches * 100.0 / shotCount
    println("file=${file.name} shots=$shotCount telemetry=$telemetryCount other=$otherCount malformed=$malformed")
    println("replay_match=${verdictMatches}/${shotCount} (${String.format(java.util.Locale.US, "%.2f", pct)}%) target_match=$targetMatches/$shotCount")
    println("logged_verdicts=$before")
    println("recomputed_verdicts=$after")
    if (changed.isNotEmpty()) {
        println("changed_shots=${changed.size}")
        changed.take(25).forEach { println("  $it") }
    }
}
