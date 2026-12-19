package com.realwar.core.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-typing room discovery for UDP rooms on the same Wi-Fi / hotspot.
 *
 * A hosting phone broadcasts a tiny text beacon once a second on [UdpTransport.DISCOVERY_PORT].
 * Phones on the join screen listen for it and show "tap to join" buttons, so nobody needs to
 * read out a room code. The room code still works when a router blocks broadcasts.
 *
 * Wire format (UTF-8, one line): `RWROOM1|<host name>|<game port>|<players>|<max>|<phase>`
 */
data class LanRoom(
    val hostName: String,
    val address: String,
    val port: Int,
    val players: Int,
    val maxPlayers: Int,
    val phase: String,
    val lastSeenMs: Long,
) {
    val roomCode: String? get() = RoomCode.encodeNumeric(address)
    val joinAddress: String get() = if (port == UdpTransport.DEFAULT_PORT) address else "$address:$port"
    val isFull: Boolean get() = players >= maxPlayers
}

object LanBeacon {
    const val MAGIC = "RWROOM1"
    const val MAX_NAME = 16
    /** A room disappears from the list when no beacon arrived for this long. */
    const val STALE_MS = 3500L

    fun encode(hostName: String, port: Int, players: Int, maxPlayers: Int, phase: String): ByteArray {
        val safeName = hostName.filter { it != '|' && !it.isISOControl() }.trim().take(MAX_NAME).ifEmpty { "HOST" }
        val safePhase = phase.filter { it.isLetterOrDigit() || it == '_' }.take(12).ifEmpty { "LOBBY" }
        return "$MAGIC|$safeName|$port|${players.coerceIn(0, 99)}|${maxPlayers.coerceIn(1, 99)}|$safePhase"
            .toByteArray(Charsets.UTF_8)
    }

    /** Returns null for anything that is not a well-formed beacon. */
    fun decode(bytes: ByteArray, length: Int, fromAddress: String, nowMs: Long): LanRoom? {
        if (length <= 0 || length > 256) return null
        val text = runCatching { String(bytes, 0, length, Charsets.UTF_8) }.getOrNull() ?: return null
        val parts = text.split('|')
        if (parts.size != 6 || parts[0] != MAGIC) return null
        val port = parts[2].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val players = parts[3].toIntOrNull()?.takeIf { it in 0..99 } ?: return null
        val max = parts[4].toIntOrNull()?.takeIf { it in 1..99 } ?: return null
        if (RoomCode.encode(fromAddress) == null) return null
        return LanRoom(parts[1].take(MAX_NAME), fromAddress, port, players, max, parts[5].take(12), nowMs)
    }

    /** Keeps the newest beacon per host address and drops stale rooms; sorted by name. */
    class RoomTable {
        private val rooms = ConcurrentHashMap<String, LanRoom>()
        fun put(room: LanRoom) { rooms[room.address] = room }
        fun live(nowMs: Long): List<LanRoom> {
            rooms.values.removeIf { nowMs - it.lastSeenMs > STALE_MS }
            return rooms.values.sortedWith(compareBy({ it.hostName }, { it.address }))
        }
        fun clear() = rooms.clear()
    }

    /** Broadcast targets: the limited broadcast plus each interface's directed broadcast. */
    fun broadcastTargets(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        runCatching { out += InetAddress.getByName("255.255.255.255") }
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            if (ifaces != null) for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) ia.broadcast?.let { out += it }
            }
        }
        return out.toList()
    }
}

/** Host side: sends a beacon every [intervalMs] until [stop]. */
class LanBeaconBroadcaster(
    private val discoveryPort: Int = UdpTransport.DISCOVERY_PORT,
    private val intervalMs: Long = 1000L,
    private val payload: () -> ByteArray,
) {
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({
            val socket = runCatching { DatagramSocket().apply { broadcast = true } }.getOrNull() ?: return@Thread
            socket.use { s ->
                while (running) {
                    val data = runCatching(payload).getOrNull()
                    if (data != null) for (target in LanBeacon.broadcastTargets()) {
                        runCatching { s.send(DatagramPacket(data, data.size, target, discoveryPort)) }
                    }
                    try { Thread.sleep(intervalMs) } catch (_: InterruptedException) { break }
                }
            }
        }, "rw-lan-beacon").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
    }
}

/** Client side: listens for beacons and reports the live room list after each change. */
class LanBeaconListener(
    private val discoveryPort: Int = UdpTransport.DISCOVERY_PORT,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val onRooms: (List<LanRoom>) -> Unit,
) {
    @Volatile private var running = false
    @Volatile private var socket: DatagramSocket? = null
    private var thread: Thread? = null
    private val table = LanBeacon.RoomTable()

    fun start(): Boolean {
        if (running) return true
        val s = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1000
                bind(InetSocketAddress(discoveryPort))
            }
        }.getOrNull() ?: return false
        socket = s
        running = true
        thread = Thread({
            val buf = ByteArray(512)
            var lastSent: List<LanRoom>? = null
            while (running) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    val from = p.address?.hostAddress
                    if (from != null) LanBeacon.decode(p.data, p.length, from, clockMs())?.let(table::put)
                } catch (_: SocketTimeoutException) {
                } catch (_: Exception) {
                    if (!running) break
                }
                val live = table.live(clockMs())
                val key = live.map { it.copy(lastSeenMs = 0) }
                if (key != lastSent) { lastSent = key; runCatching { onRooms(live) } }
            }
        }, "rw-lan-listen").apply { isDaemon = true; start() }
        return true
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        thread = null
        table.clear()
    }
}
