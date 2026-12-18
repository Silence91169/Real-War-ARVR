package com.realwar.core.net

import java.util.PriorityQueue
import java.util.Random

interface TransportListener {
    fun onPacket(data: ByteArray, fromAddress: String)
    fun onPeerConnected(address: String, label: String = address) {}
    fun onPeerDisconnected(address: String) {}
    fun onError(message: String) {}
}

/**
 * Minimal star-oriented datagram transport. [address] is an opaque transport endpoint
 * ("ip:port" for UDP, endpointId for Nearby Connections). Clients send to the host; the host
 * sends to individual client addresses or broadcasts to all known client addresses.
 */
interface Transport {
    val kind: String
    val label: String
    var listener: TransportListener?
    fun start()
    fun stop()
    fun sendToHost(data: ByteArray): Boolean
    fun sendTo(address: String, data: ByteArray): Boolean
    fun broadcast(data: ByteArray): Int
    fun peerAddresses(): List<String>
}

enum class TransportRole { HOST, CLIENT }

/**
 * Deterministic in-memory network for unit tests and offline simulation. Messages are queued and
 * delivered only when [pump] is called, so tests can inject latency, jitter, loss and reordering.
 */
class InMemoryNetworkHub(
    var latencyMs: Double = 0.0,
    var jitterMs: Double = 0.0,
    var lossRate: Double = 0.0,
    seed: Long = 1L,
) {
    private val random = Random(seed)
    private val endpoints = LinkedHashMap<String, InMemoryTransport>()
    private val queue = PriorityQueue<Delivery>(compareBy<Delivery> { it.dueNs }.thenBy { it.order })
    private var order = 0L
    var nowNs: Long = 0L
        private set

    data class Delivery(val dueNs: Long, val order: Long, val from: String, val to: String, val data: ByteArray)

    fun endpoint(name: String, host: Boolean = false, hostAddress: String? = null): InMemoryTransport {
        val t = InMemoryTransport(this, name, host, hostAddress)
        endpoints[name] = t
        return t
    }

    fun isConnected(name: String): Boolean = endpoints[name]?.isStarted == true

    internal fun send(from: String, to: String, data: ByteArray) {
        val target = endpoints[to] ?: return
        if (!target.isStarted) return
        if (from == to) return
        if (lossRate > 0.0 && random.nextDouble() < lossRate) return
        var delay = latencyMs
        if (jitterMs > 0.0) delay += (random.nextDouble() * 2.0 - 1.0) * jitterMs
        if (delay < 0.0) delay = 0.0
        val due = nowNs + (delay * 1_000_000.0).toLong()
        queue.add(Delivery(due, order++, from, to, data.copyOf()))
    }

    internal fun endpointNames(exclude: String): List<String> =
        endpoints.values.filter { it.name != exclude && !it.isHost && it.isStarted }.map { it.name }

    internal fun targetNames(exclude: String): List<String> = endpoints.keys.filter { it != exclude }

    /** Advances simulated time and delivers everything due. Returns number of packets delivered. */
    fun pump(advanceNs: Long = 0L): Int {
        nowNs += advanceNs
        var delivered = 0
        var guard = 0
        while (queue.isNotEmpty() && queue.peek().dueNs <= nowNs && guard++ < 100_000) {
            val d = queue.poll()
            val target = endpoints[d.to] ?: continue
            if (!target.isStarted) continue
            target.deliver(d.data, d.from)
            delivered++
        }
        return delivered
    }

    fun pendingCount(): Int = queue.size

    fun randomNextDouble(): Double = random.nextDouble()
}

class InMemoryTransport internal constructor(
    private val hub: InMemoryNetworkHub,
    val name: String,
    val isHost: Boolean,
    private val hostAddress: String?,
) : Transport {
    override val kind: String = "memory"
    override val label: String get() = "memory:$name"
    override var listener: TransportListener? = null
    var isStarted: Boolean = false
        private set

    override fun start() {
        if (isStarted) return
        isStarted = true
        listener?.onPeerConnected(name, name)
    }

    override fun stop() {
        isStarted = false
    }

    override fun sendToHost(data: ByteArray): Boolean {
        if (isHost) return false
        val host = hostAddress ?: return false
        hub.send(name, host, data)
        return true
    }

    override fun sendTo(address: String, data: ByteArray): Boolean {
        hub.send(name, address, data)
        return true
    }

    override fun broadcast(data: ByteArray): Int {
        val targets = if (isHost) hub.endpointNames(name) else listOfNotNull(hostAddress)
        targets.forEach { hub.send(name, it, data) }
        return targets.size
    }

    override fun peerAddresses(): List<String> =
        if (isHost) hub.endpointNames(name) else listOfNotNull(hostAddress)

    internal fun deliver(data: ByteArray, from: String) {
        listener?.onPacket(data, from)
    }
}
