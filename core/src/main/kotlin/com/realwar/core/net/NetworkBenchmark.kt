package com.realwar.core.net

import kotlin.math.abs
import kotlin.math.ceil

data class LatencyStats(
    val sent: Int,
    val received: Int,
    val lossRate: Float,
    val p50Ms: Float,
    val p95Ms: Float,
    val p99Ms: Float,
    val meanMs: Float,
    val jitterMs: Float,
    val minMs: Float,
    val maxMs: Float,
) {
    companion object {
        val EMPTY = LatencyStats(0, 0, 0f, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN)
    }
}

object Stats {
    /** Nearest-rank percentile on sorted/unsorted finite values. Returns NaN when empty. */
    fun percentileMs(valuesNs: Collection<Long>, percentile: Double): Float {
        if (valuesNs.isEmpty()) return Float.NaN
        val sorted = valuesNs.sorted()
        val rank = ceil(percentile / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1] / 1_000_000f
    }

    fun summarize(sent: Int, rttsNs: List<Long>, jitterValuesNs: List<Long>): LatencyStats {
        if (rttsNs.isEmpty()) {
            return LatencyStats(sent, 0, if (sent > 0) 1f else 0f, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN)
        }
        val mean = rttsNs.average() / 1_000_000.0
        val jitter = if (jitterValuesNs.isEmpty()) 0f else jitterValuesNs.average() / 1_000_000.0
        return LatencyStats(
            sent = sent,
            received = rttsNs.size,
            lossRate = if (sent <= 0) 0f else ((sent - rttsNs.size).coerceAtLeast(0).toFloat() / sent),
            p50Ms = percentileMs(rttsNs, 50.0),
            p95Ms = percentileMs(rttsNs, 95.0),
            p99Ms = percentileMs(rttsNs, 99.0),
            meanMs = mean.toFloat(),
            jitterMs = jitter.toFloat(),
            minMs = rttsNs.minOrNull()!! / 1_000_000f,
            maxMs = rttsNs.maxOrNull()!! / 1_000_000f,
        )
    }
}

/**
 * Sends Probe packets at [rateHz] (20 or 30 Hz by default), matches ProbeEcho replies and reports
 * RTT percentiles, jitter (mean |rtt_i - rtt_{i-1}|) and loss for the probe stream.
 */
class NetworkBenchmark(
    val senderId: Int,
    val rateHz: Int = 30,
    private val clockNs: () -> Long = { System.nanoTime() },
) {
    private val pending = HashMap<Int, Long>()
    private val rtts = ArrayList<Long>()
    private val jitters = ArrayList<Long>()
    private var nextSeq = 1
    private var lastSendNs = Long.MIN_VALUE
    private var lastRttNs = -1L
    private var started = false
    private var startedNs = 0L

    var sent: Int = 0
        private set
    var received: Int = 0
        private set
    var lastSeqAcked: Int = 0
        private set

    val running: Boolean get() = started
    val intervalNs: Long get() = 1_000_000_000L / rateHz.coerceAtLeast(1)

    fun start(nowNs: Long = clockNs()) {
        reset()
        started = true
        startedNs = nowNs
        lastSendNs = nowNs - intervalNs
        // First probe is immediately due.
    }

    fun stop() {
        started = false
        pending.clear()
    }

    fun reset() {
        pending.clear()
        rtts.clear()
        jitters.clear()
        nextSeq = 1
        lastSendNs = Long.MIN_VALUE
        lastRttNs = -1L
        sent = 0
        received = 0
        lastSeqAcked = 0
        started = false
    }

    /** Returns a new probe when due, else null. */
    fun poll(nowNs: Long = clockNs()): ProbePacket? {
        if (!started) return null
        if (sent > 0 && nowNs - lastSendNs < intervalNs) return null
        lastSendNs = nowNs
        val seq = nextSeq++
        pending[seq] = nowNs
        sent++
        // Drop very old pending entries to bound memory on lossy links.
        if (pending.size > 512) {
            val cutoff = nowNs - 14_000_000_000L
            pending.entries.removeIf { it.value < cutoff }
        }
        return ProbePacket(senderId, seq, nowNs)
    }

    fun onEcho(echo: ProbeEchoPacket, nowNs: Long = clockNs()): Boolean {
        val sentAt = pending.remove(echo.seq) ?: return false
        if (sentAt != echo.sentNs) return false
        val rtt = nowNs - sentAt
        if (rtt < 0L || rtt > 5_000_000_000L) return false
        rtts += rtt
        if (lastRttNs >= 0L) jitters += abs(rtt - lastRttNs)
        lastRttNs = rtt
        received++
        lastSeqAcked = echo.seq
        return true
    }

    fun stats(): LatencyStats = Stats.summarize(sent, rtts, jitters)

    fun elapsedMs(nowNs: Long = clockNs()): Long = if (started || startedNs > 0) (nowNs - startedNs) / 1_000_000L else 0L
}
