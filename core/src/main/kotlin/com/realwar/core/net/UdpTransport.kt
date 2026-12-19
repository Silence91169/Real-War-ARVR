package com.realwar.core.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Plain UDP star transport. Host binds [port] and replies to each client's source address;
 * clients bind an ephemeral port and send to [hostAddress] ("ip:port" or "ip" using [port]).
 *
 * All socket I/O (bind, receive, send, DNS) runs on dedicated daemon threads, so start()/send()/
 * stop() are safe from Android's main thread. Sends go through a bounded queue (drops oldest under
 * backpressure). Lifecycle is generation-guarded: a failed receive loop marks the transport dead
 * so start() can recover, and an old receiver/sender thread from a previous generation can never
 * touch a newer session's socket or flags.
 */
class UdpTransport(
    val role: TransportRole,
    private val port: Int = DEFAULT_PORT,
    hostAddress: String? = null,
) : Transport {
    override val kind: String = "udp"
    override var listener: TransportListener? = null
    private val normalizedHost: String? = hostAddress?.let { normalizeAddress(it, port) }
    private val lifecycle = Any()
    @Volatile private var socket: DatagramSocket? = null
    private var receiverThread: Thread? = null
    private var senderThread: Thread? = null
    @Volatile private var started = false
    @Volatile private var running = false
    @Volatile private var generation = 0
    private val knownPeers = ConcurrentHashMap.newKeySet<String>()
    private data class Outgoing(val address: String, val data: ByteArray)
    @Volatile private var sendQueue: LinkedBlockingQueue<Outgoing> = LinkedBlockingQueue(1024)

    override val label: String
        get() = if (role == TransportRole.HOST) {
            "UDP host :$port  [${localIpv4Addresses().joinToString(", ").ifEmpty { "no LAN IPv4" }}]"
        } else "UDP client -> ${normalizedHost ?: "unset"}"

    private fun active(gen: Int): Boolean = running && generation == gen

    override fun start() {
        synchronized(lifecycle) {
            if (started) return
            started = true
            running = true
            val gen = ++generation
            val queue = LinkedBlockingQueue<Outgoing>(1024)
            sendQueue = queue
            val recv = Thread({ openAndReceive(gen) }, "RealWar-UDP-${role.name.lowercase()}-rx").apply { isDaemon = true }
            receiverThread = recv
            val send = Thread({ sendLoop(gen, queue) }, "RealWar-UDP-${role.name.lowercase()}-tx").apply { isDaemon = true }
            senderThread = send
            recv.start(); send.start()
        }
    }

    private fun openAndReceive(gen: Int) {
        try {
            val s = if (role == TransportRole.HOST) {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(this@UdpTransport.port))
                }
            } else DatagramSocket()
            if (!active(gen)) { runCatching { s.close() }; return }
            socket = s
            val buf = ByteArray(4096)
            while (active(gen)) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    if (!active(gen)) break
                    val addr = "${p.address.hostAddress}:${p.port}"
                    if (knownPeers.add(addr)) listener?.onPeerConnected(addr, addr)
                    listener?.onPacket(p.data.copyOfRange(p.offset, p.offset + p.length), addr)
                } catch (e: SocketException) {
                    if (active(gen)) {
                        // Fatal receive failure: mark dead so a later start() can recover.
                        fatal(gen, "UDP socket error: ${e.message}")
                    }
                    break
                } catch (e: Exception) {
                    if (active(gen)) listener?.onError("UDP receive failed: ${e.message}")
                }
            }
        } catch (e: Exception) {
            if (active(gen)) fatal(gen, "UDP start failed: ${e.message}")
        }
    }

    private fun fatal(gen: Int, message: String) {
        synchronized(lifecycle) {
            if (generation != gen) return
            started = false
            running = false
            runCatching { socket?.close() }
            socket = null
        }
        listener?.onError(message)
    }

    private fun sendLoop(gen: Int, queue: LinkedBlockingQueue<Outgoing>) {
        while (active(gen)) {
            val item = try {
                queue.poll(10, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: continue
            var waited = 0
            var interrupted = false
            while (active(gen) && socket == null && waited < 2000) {
                try { Thread.sleep(2) } catch (_: InterruptedException) { interrupted = true; break }
                waited += 2
            }
            if (interrupted) break
            val s = socket ?: continue
            if (!active(gen)) break
            try {
                val (host, p) = splitAddress(item.address, port) ?: continue
                val packet = DatagramPacket(item.data, item.data.size, InetAddress.getByName(host), p)
                s.send(packet)
            } catch (e: Exception) {
                if (active(gen)) listener?.onError("UDP send to ${item.address} failed: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    override fun stop() {
        synchronized(lifecycle) {
            started = false
            running = false
            generation++
            val s = socket
            socket = null
            runCatching { s?.close() }
            receiverThread?.interrupt()
            senderThread?.interrupt()
            receiverThread = null
            senderThread = null
            sendQueue.clear()
            knownPeers.clear()
        }
    }

    override fun sendToHost(data: ByteArray): Boolean {
        if (role == TransportRole.HOST) return false
        val target = normalizedHost ?: return false
        return enqueue(target, data)
    }

    override fun sendTo(address: String, data: ByteArray): Boolean = enqueue(address, data)

    private fun enqueue(address: String, data: ByteArray): Boolean {
        if (!started || !running) return false
        val q = sendQueue
        val copy1 = data.copyOf()
        if (!q.offer(Outgoing(address, copy1))) {
            q.poll()
            q.offer(Outgoing(address, copy1))
        }
        return true
    }

    override fun broadcast(data: ByteArray): Int {
        var n = 0
        for (a in peerAddresses()) if (enqueue(a, data)) n++
        return n
    }

    override fun peerAddresses(): List<String> =
        if (role == TransportRole.HOST) knownPeers.toList() else listOfNotNull(normalizedHost)

    companion object {
        const val DEFAULT_PORT = 47800
        const val DISCOVERY_PORT = 47801

        /** Accepts "192.168.1.5", "192.168.1.5:47800" or "host:port"; returns host:port. */
        fun normalizeAddress(address: String, defaultPort: Int = DEFAULT_PORT): String? {
            val (h, p) = splitAddress(address.trim(), defaultPort) ?: return null
            return "$h:$p"
        }

        fun splitAddress(address: String, defaultPort: Int = DEFAULT_PORT): Pair<String, Int>? {
            val a = address.trim()
            if (a.isEmpty()) return null
            val colon = a.lastIndexOf(':')
            return if (colon > 0 && a.indexOf(':') == colon) {
                val p = a.substring(colon + 1).toIntOrNull() ?: return null
                if (p !in 1..65535) return null
                a.substring(0, colon) to p
            } else a to defaultPort
        }

        /**
         * The address other phones on this Wi-Fi / hotspot can reach: a private LAN address,
         * preferring Wi-Fi and hotspot interfaces over mobile data.
         */
        fun preferredLanIpv4(): String? {
            val found = ArrayList<Pair<String, String>>() // iface name, ip
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.inetAddresses) {
                        if (!addr.isLoopbackAddress && addr.address.size == 4) {
                            addr.hostAddress?.let { found += iface.name.orEmpty() to it }
                        }
                    }
                }
            } catch (_: Exception) {}
            return pickLanAddress(found)
        }

        /** Ranks (interface name, IPv4) pairs: private + Wi-Fi/hotspot first, mobile data last. */
        fun pickLanAddress(candidates: List<Pair<String, String>>): String? {
            fun score(name: String, ip: String): Int {
                var s = 0
                if (RoomCode.isPrivateLan(ip)) s += 10
                val n = name.lowercase()
                if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap") || n.startsWith("eth")) s += 5
                if (n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") || n.startsWith("tun") || n.startsWith("dummy")) s -= 20
                return s
            }
            return candidates.maxByOrNull { (n, ip) -> score(n, ip) }?.second
        }

        fun localIpv4Addresses(): List<String> {
            val out = ArrayList<String>()
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return out
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.inetAddresses) {
                        if (!addr.isLoopbackAddress && addr.address.size == 4) {
                            addr.hostAddress?.let { if (it !in out) out += it }
                        }
                    }
                }
            } catch (_: Exception) {}
            return out
        }
    }
}
