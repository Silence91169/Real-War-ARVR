package com.realwar.core.net

import kotlin.math.abs

data class ClockSyncState(
    val synced: Boolean,
    val offsetNs: Long,
    val lastRttMs: Float,
    val bestRttMs: Float,
    val jitterMs: Float,
    val samples: Int,
) {
    val stable: Boolean get() = synced && samples >= 3 && bestRttMs < 100f
}

/**
 * NTP-style 4-timestamp clock sync against the host clock (spec 5.4).
 *
 * t0 = client send (client local), t1 = host receive (host local),
 * t2 = host send (host local), t3 = client receive (client local).
 * offset = ((t1 - t0) + (t2 - t3)) / 2, rtt = (t3 - t0) - (t2 - t1).
 * The applied offset is the median of the last [windowSize] valid samples.
 */
class ClockSyncClient(
    private val windowSize: Int = 11,
    private val maxRttNs: Long = 1_000_000_000L,
    private val maxPendingPings: Int = 32,
) {
    private val offsets = ArrayDeque<Long>()
    private val pending = LinkedHashMap<Int, Long>()
    private var nextPingId = 1

    var offsetNs: Long = 0L
        private set
    var lastRttNs: Long = 0L
        private set
    var bestRttNs: Long = Long.MAX_VALUE
        private set
    var jitterNs: Long = 0L
        private set

    val samples: Int get() = offsets.size
    val synced: Boolean get() = offsets.isNotEmpty()

    @Synchronized
    fun createPing(senderId: Int, nowLocalNs: Long): ClockPingPacket {
        val id = nextPingId++
        pending[id] = nowLocalNs
        while (pending.size > maxPendingPings) {
            val first = pending.keys.first()
            pending.remove(first)
        }
        return ClockPingPacket(senderId, id, nowLocalNs)
    }

    /** Returns true when the pong was valid and updated the offset estimate. */
    @Synchronized
    fun onPong(pong: ClockPongPacket, nowLocalNs: Long): Boolean {
        val t0 = pending.remove(pong.pingId) ?: return false
        if (t0 != pong.t0Ns) return false
        val t3 = nowLocalNs
        val hostDwell = pong.t2Ns - pong.t1Ns
        val rtt = (t3 - t0) - hostDwell
        if (rtt < 0L || rtt > maxRttNs || hostDwell < 0L) return false
        val offset = ((pong.t1Ns - t0) + (pong.t2Ns - t3)) / 2L
        if (offsets.isNotEmpty()) jitterNs = abs(rtt - lastRttNs)
        offsets.addLast(offset)
        while (offsets.size > windowSize) offsets.removeFirst()
        offsetNs = median(offsets)
        lastRttNs = rtt
        if (rtt < bestRttNs) bestRttNs = rtt
        return true
    }

    @Synchronized
    fun reset() {
        offsets.clear()
        pending.clear()
        offsetNs = 0L
        lastRttNs = 0L
        bestRttNs = Long.MAX_VALUE
        jitterNs = 0L
    }

    @Synchronized
    fun state(): ClockSyncState = ClockSyncState(
        synced = synced,
        offsetNs = offsetNs,
        lastRttMs = lastRttNs / 1_000_000f,
        bestRttMs = if (bestRttNs == Long.MAX_VALUE) Float.NaN else bestRttNs / 1_000_000f,
        jitterMs = jitterNs / 1_000_000f,
        samples = offsets.size,
    )

    fun toHostTime(localNs: Long): Long = localNs + offsetNs
    fun toLocalTime(hostNs: Long): Long = hostNs - offsetNs

    private fun median(values: Collection<Long>): Long {
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2L
    }
}

object ClockSyncHost {
    fun respond(ping: ClockPingPacket, hostReceiveNs: Long, hostSendNs: Long, hostId: Int): ClockPongPacket =
        ClockPongPacket(hostId, ping.pingId, ping.t0Ns, hostReceiveNs, hostSendNs.coerceAtLeast(hostReceiveNs))
}
