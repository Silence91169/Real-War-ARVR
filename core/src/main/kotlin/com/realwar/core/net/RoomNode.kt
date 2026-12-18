package com.realwar.core.net

import com.realwar.core.telemetry.asJsonList
import com.realwar.core.telemetry.asJsonMap
import com.realwar.core.telemetry.bool
import com.realwar.core.telemetry.int
import com.realwar.core.telemetry.list
import com.realwar.core.telemetry.str
import java.util.concurrent.CopyOnWriteArrayList

data class RoomPlayer(
    val id: Int,
    val name: String,
    val team: Int,
    val isHost: Boolean,
    val connected: Boolean = true,
)

data class RoomState(
    val hostId: Int,
    val localId: Int,
    val roomName: String,
    val players: List<RoomPlayer>,
    val matchRunning: Boolean = false,
)

interface RoomListener {
    fun onRoomState(state: RoomState) {}
    fun onPacket(packet: Packet, senderId: Int) {}
    fun onClockSync(state: ClockSyncState) {}
    fun onSyncChanged(synced: Boolean, hostId: Int?) {}
    fun onError(message: String) {}
}

/**
 * Star-topology room session on top of a [Transport]. Pure Kotlin, no Android dependencies.
 *
 * Host responsibilities: hello/welcome assignment, roster + team state, liveness timeout, relay of
 * pose/shot/claim/ack packets between clients, immediate clock-pong and probe-echo replies.
 * Client responsibilities: hello/heartbeat, welcome/room application, NTP-style clock sync, host
 * timeout/reconnect. All high-rate packets are relayed as raw bytes to keep forwarding cheap.
 */
class RoomNode(
    val transport: Transport,
    initialLocalId: Int,
    val callsign: String,
    val isHost: Boolean,
    val roomName: String = "REAL WAR",
    private val clockNs: () -> Long = { System.nanoTime() },
    /** Host: maximum total players (including host). New hellos are ignored once the room is full. */
    private val maxPlayers: Int = 254,
) {
    var localId: Int = initialLocalId
        private set
    var localName: String = callsign.trim().ifEmpty { "PLAYER $initialLocalId" }.take(16)
        private set

    val clockSync: ClockSyncClient = ClockSyncClient()
    private val listeners = CopyOnWriteArrayList<RoomListener>()

    private data class HostPeer(
        val id: Int,
        var name: String,
        var team: Int,
        var address: String?,
        var lastSeenNs: Long,
        val isHost: Boolean = false,
    )

    // Host state
    private val hostPeers = LinkedHashMap<Int, HostPeer>()
    private val addressToId = HashMap<String, Int>()
    private val idToAddress = HashMap<Int, String>()
    private var matchRunning = false
    private var lastRoomBroadcastNs = 0L

    // Client state
    @Volatile private var joined = false
    @Volatile private var synced = false
    @Volatile private var hostId: Int? = null
    private var lastWelcomeState: RoomState? = null
    private var lastHelloSentNs = Long.MIN_VALUE
    private var lastPingSentNs = Long.MIN_VALUE
    private var lastHostSeenNs = Long.MIN_VALUE
    private var hostTransportAddress: String? = null
    @Volatile private var lastSyncNotified = false

    private val started = java.util.concurrent.atomic.AtomicBoolean(false)

    private val bridge = object : TransportListener {
        override fun onPacket(data: ByteArray, fromAddress: String) = handleIncoming(data, fromAddress)
        override fun onError(message: String) {
            listeners.forEach { it.onError(message) }
        }
    }

    fun addListener(l: RoomListener) { if (l !in listeners) listeners.add(l) }
    fun removeListener(l: RoomListener) { listeners.remove(l) }

    val isSynced: Boolean get() = if (isHost) true else synced
    val hostPlayerId: Int? get() = if (isHost) localId else hostId

    /** Local monotonic nanoseconds -> host clock nanoseconds. */
    fun hostTime(localNs: Long): Long = if (isHost) localNs else clockSync.toHostTime(localNs)
    fun localTime(hostNs: Long): Long = if (isHost) hostNs else clockSync.toLocalTime(hostNs)
    fun localNowHostSynced(): Long = hostTime(clockNs())

    fun clockState(): ClockSyncState =
        if (isHost) ClockSyncState(true, 0L, 0f, 0f, 0f, 1) else clockSync.state()

    @Synchronized
    fun start() {
        if (!started.compareAndSet(false, true)) return
        transport.listener = bridge
        transport.start()
        val now = clockNs()
        if (isHost) {
            hostPeers[localId] = HostPeer(localId, localName, 0, null, now, isHost = true)
            broadcastRoomLocked(now)
            emitRoomStateLocked()
        } else {
            sendHelloLocked(now)
        }
    }

    @Synchronized
    fun stop() {
        if (!started.compareAndSet(true, false)) return
        transport.listener = null
        transport.stop()
    }

    // ------------------------------------------------------------------ sending

    /** Sends a packet to the rest of the room (host broadcasts to clients; client sends to host). */
    @Synchronized
    fun send(packet: Packet): Boolean {
        val bytes = try { WireCodec.encode(packet) } catch (_: Exception) { return false }
        return sendEncoded(packet.senderId, bytes)
    }

    /** Host: sends only to [playerId]. Client: sends to host. */
    @Synchronized
    fun sendTo(playerId: Int, packet: Packet): Boolean {
        if (!isHost) return send(packet)
        val addr = idToAddress[playerId] ?: return false
        val bytes = try { WireCodec.encode(packet) } catch (_: Exception) { return false }
        return transport.sendTo(addr, bytes)
    }

    private fun sendEncoded(senderId: Int, bytes: ByteArray): Boolean {
        return if (isHost) {
            var sent = 0
            for ((id, addr) in idToAddress) {
                if (id == senderId) continue
                if (transport.sendTo(addr, bytes)) sent++
            }
            sent > 0
        } else {
            transport.sendToHost(bytes)
        }
    }

    fun broadcastControl(kind: String, data: Map<String, Any?> = emptyMap()): Boolean {
        return send(ControlPacket(localId, kind, data))
    }

    // ------------------------------------------------------------------ host controls

    @Synchronized
    fun hostSetTeam(playerId: Int, team: Int): Boolean {
        if (!isHost) return false
        val p = hostPeers[playerId] ?: return false
        if (p.isHost) return false
        p.team = team.coerceIn(0, 3)
        broadcastRoomLocked(clockNs())
        emitRoomStateLocked()
        return true
    }

    @Synchronized
    fun hostSetMatchRunning(running: Boolean) {
        if (!isHost) return
        matchRunning = running
        broadcastRoomLocked(clockNs())
        emitRoomStateLocked()
    }

    @Synchronized
    fun hostRemovePlayer(playerId: Int) {
        if (!isHost) return
        val p = hostPeers.remove(playerId) ?: return
        p.address?.let { addressToId.remove(it) }
        idToAddress.remove(playerId)
        broadcastRoomLocked(clockNs())
        emitRoomStateLocked()
    }

    fun hostStateLocked(): RoomState = RoomState(
        hostId = localId,
        localId = localId,
        roomName = roomName,
        players = hostPeers.values.map { RoomPlayer(it.id, it.name, it.team, it.isHost, true) }.sortedBy { it.id },
        matchRunning = matchRunning,
    )

    @Synchronized
    fun currentRoomState(): RoomState? = if (isHost) hostStateLocked() else lastWelcomeState

    // ------------------------------------------------------------------ tick

    /** Call every 100-250 ms from app/NetSession loop with local monotonic nanoseconds. */
    @Synchronized
    fun tick(localNowNs: Long = clockNs()) {
        if (!started.get()) return
        if (isHost) {
            val timeout = localNowNs - PEER_TIMEOUT_NS
            var changed = false
            val it = hostPeers.values.iterator()
            while (it.hasNext()) {
                val p = it.next()
                if (!p.isHost && p.lastSeenNs < timeout) {
                    it.remove()
                    p.address?.let { addressToId.remove(it) }
                    idToAddress.remove(p.id)
                    changed = true
                }
            }
            if (changed || localNowNs - lastRoomBroadcastNs >= ROOM_BROADCAST_INTERVAL_NS) {
                broadcastRoomLocked(localNowNs)
                if (changed) emitRoomStateLocked()
            }
        } else {
            // Host timeout / reconnect: forget the host clock and fall back to fast hello probes.
            if (joined && localNowNs - lastHostSeenNs > HOST_TIMEOUT_NS) {
                joined = false
                synced = false
                lastSyncNotified = false
                hostId = null
                hostTransportAddress = null
                lastWelcomeState = null
                clockSync.reset()
                listeners.forEach { it.onSyncChanged(false, null) }
            }
            // Resend hello quickly while not joined, once a second as heartbeat once joined.
            val helloInterval = if (joined) 1_000_000_000L else 400_000_000L
            if (localNowNs - lastHelloSentNs >= helloInterval) sendHelloLocked(localNowNs)

            // Clock pings start as soon as the host welcomes us; "synced" only becomes true after
            // the first valid pong, so hostTime() never runs silently on offset 0.
            if (joined && localNowNs - lastPingSentNs >= CLOCK_PING_INTERVAL_NS) {
                lastPingSentNs = localNowNs
                val ping = clockSync.createPing(localId, localNowNs)
                transport.sendToHost(WireCodec.encode(ping))
            }
        }
    }

    // ------------------------------------------------------------------ incoming

    @Synchronized
    private fun handleIncoming(data: ByteArray, fromAddress: String) {
        val packet = WireCodec.decode(data) ?: return
        val now = clockNs()
        if (isHost) handleHostIncoming(packet, data, fromAddress, now)
        else handleClientIncoming(packet, fromAddress, now)
    }

    private fun handleHostIncoming(packet: Packet, raw: ByteArray, fromAddress: String, now: Long) {
        if (packet is ControlPacket && packet.kind == "hello") {
            handleHelloLocked(packet, fromAddress, now)
            return
        }
        val senderId = addressToId[fromAddress] ?: return
        if (packet.senderId != senderId) return
        val peer = hostPeers[senderId] ?: return
        peer.lastSeenNs = now

        when (packet) {
            is ClockPingPacket -> {
                val pong = ClockSyncHost.respond(packet, now, clockNs(), localId)
                transport.sendTo(fromAddress, WireCodec.encode(pong))
            }
            is ProbePacket -> {
                val hostRx = now
                val echo = ProbeEchoPacket(packet.senderId, packet.seq, packet.sentNs, hostRx, clockNs())
                transport.sendTo(fromAddress, WireCodec.encode(echo))
            }
            is ControlPacket -> {
                listeners.forEach { it.onPacket(packet, senderId) }
            }
            is PosePacket, is ShotEventPacket, is HitClaimPacket -> {
                // Relay raw bytes to every other known client.
                for ((id, addr) in idToAddress) {
                    if (id == senderId) continue
                    transport.sendTo(addr, raw)
                }
                listeners.forEach { it.onPacket(packet, senderId) }
            }
            // HitAck is host-originated only (broadcast via send()); never relay a client's ack.
            is HitAckPacket -> listeners.forEach { it.onPacket(packet, senderId) }
            else -> {}
        }
    }

    private fun handleHelloLocked(hello: ControlPacket, fromAddress: String, now: Long) {
        var id = addressToId[fromAddress]
        if (id == null) {
            val requested = hello.senderId
            val requestedPeer = if (requested != localId) hostPeers[requested] else null
            // A restarted client reconnects from a new UDP source port. If the requested id belongs
            // to a peer that has gone quiet (>1.5 s, about to time out), rebind that slot instead of
            // creating a duplicate player id while the stale entry lingers.
            val reclaim = requestedPeer != null && !requestedPeer.isHost &&
                now - requestedPeer.lastSeenNs > 1_500_000_000L
            // Late joiners wait outside an in-progress match: a fresh peer gets no id/welcome until
            // the host reopens the room (matchRunning=false), so nobody enters a running match
            // without an engine slot. Existing clients re-helloing are handled below.
            if (matchRunning) return
            if (!reclaim && hostPeers.size >= maxPlayers.coerceAtLeast(1)) return
            id = when {
                requested in 1..254 && requested != localId && requestedPeer == null -> requested
                reclaim -> requested
                else -> {
                    var candidate = 2
                    while (candidate in hostPeers || candidate == localId) candidate++
                    if (candidate > 254) return
                    candidate
                }
            }
            val name = hello.data.str("name").trim().ifEmpty { "PLAYER $id" }.take(16)
            // Auto-balance teams on join; reclaim keeps the existing team (engine slots stay stable).
            val team = if (reclaim) requestedPeer!!.team
            else if (hostPeers.values.count { it.team == 0 } <= hostPeers.values.count { it.team == 1 }) 0 else 1
            if (reclaim) requestedPeer!!.address?.let { addressToId.remove(it) }
            hostPeers[id!!] = HostPeer(id, name, team, fromAddress, now)
            addressToId[fromAddress] = id
            idToAddress[id] = fromAddress
            sendWelcomeLocked(id, fromAddress)
            broadcastRoomLocked(now)
            emitRoomStateLocked()
        } else {
            val p = hostPeers.getValue(id)
            p.lastSeenNs = now
            val newName = hello.data.str("name").trim()
            if (newName.isNotEmpty() && newName.take(16) != p.name) {
                p.name = newName.take(16)
                broadcastRoomLocked(now)
                emitRoomStateLocked()
            }
            // Re-send welcome so a client that missed it can sync/reconnect.
            sendWelcomeLocked(id, fromAddress)
        }
    }

    private fun sendWelcomeLocked(playerId: Int, address: String) {
        val state = hostStateLocked()
        val welcome = ControlPacket(
            senderId = localId,
            kind = "welcome",
            data = mapOf(
                "you" to playerId,
                "host" to localId,
                "room" to roomName,
                "matchRunning" to matchRunning,
                "players" to rosterJson(state.players),
            ),
        )
        transport.sendTo(address, WireCodec.encode(welcome))
    }

    private fun broadcastRoomLocked(now: Long) {
        lastRoomBroadcastNs = now
        val state = hostStateLocked()
        val room = ControlPacket(
            senderId = localId,
            kind = "room",
            data = mapOf(
                "host" to localId,
                "room" to roomName,
                "matchRunning" to matchRunning,
                "players" to rosterJson(state.players),
            ),
        )
        val bytes = WireCodec.encode(room)
        for ((id, addr) in idToAddress) {
            if (id == localId) continue
            transport.sendTo(addr, bytes)
        }
    }

    private fun emitRoomStateLocked() {
        val state = hostStateLocked()
        listeners.forEach { it.onRoomState(state) }
    }

    private fun handleClientIncoming(packet: Packet, fromAddress: String, now: Long) {
        if (hostTransportAddress == null) hostTransportAddress = fromAddress
        if (hostTransportAddress != fromAddress) return
        lastHostSeenNs = now
        when (packet) {
            is ControlPacket -> when (packet.kind) {
                "welcome" -> {
                    val assigned = packet.data.int("you", localId)
                    if (assigned in 1..254) localId = assigned
                    hostId = packet.data.int("host", packet.senderId)
                    val players = parseRoster(packet.data.list("players"))
                    val state = RoomState(
                        hostId = hostId!!,
                        localId = localId,
                        roomName = packet.data.str("room", roomName),
                        players = players,
                        matchRunning = packet.data.bool("matchRunning"),
                    )
                    lastWelcomeState = state
                    joined = true
                    listeners.forEach { it.onRoomState(state) }
                    // Get a clock sample immediately on first welcome. synced flips to true only when
                    // a valid pong arrives (NTP offset established).
                    if (lastPingSentNs == Long.MIN_VALUE || now - lastPingSentNs > 100_000_000L) {
                        lastPingSentNs = now
                        transport.sendToHost(WireCodec.encode(clockSync.createPing(localId, now)))
                    }
                }
                "room" -> {
                    val players = parseRoster(packet.data.list("players"))
                    val hid = hostId ?: packet.data.int("host", packet.senderId)
                    val state = RoomState(
                        hostId = hid,
                        localId = localId,
                        roomName = packet.data.str("room", roomName),
                        players = players,
                        matchRunning = packet.data.bool("matchRunning"),
                    )
                    lastWelcomeState = state
                    joined = true
                    listeners.forEach { it.onRoomState(state) }
                }
                else -> {
                    // Client-to-client control isn't routed by the host; only host-originated controls arrive here.
                    listeners.forEach { it.onPacket(packet, packet.senderId) }
                }
            }
            is ClockPongPacket -> {
                if (clockSync.onPong(packet, now)) {
                    val becameSynced = !synced
                    synced = true
                    if (becameSynced || !lastSyncNotified) {
                        lastSyncNotified = true
                        listeners.forEach { it.onSyncChanged(true, hostId) }
                    }
                    listeners.forEach { it.onClockSync(clockSync.state()) }
                }
            }
            is ProbeEchoPacket -> listeners.forEach { it.onPacket(packet, packet.senderId) }
            is PosePacket, is ShotEventPacket, is HitClaimPacket, is HitAckPacket ->
                listeners.forEach { it.onPacket(packet, packet.senderId) }
            else -> {}
        }
    }

    private fun sendHelloLocked(now: Long) {
        lastHelloSentNs = now
        val hello = ControlPacket(localId, "hello", mapOf("name" to localName, "version" to 1))
        transport.sendToHost(WireCodec.encode(hello))
    }

    private fun rosterJson(players: List<RoomPlayer>): List<Map<String, Any?>> = players.map {
        mapOf("id" to it.id, "name" to it.name, "team" to it.team, "isHost" to it.isHost)
    }

    private fun parseRoster(raw: List<Any?>): List<RoomPlayer> = raw.mapNotNull { item ->
        val m = item.asJsonMap()
        val id = m.int("id", 0)
        if (id <= 0) return@mapNotNull null
        RoomPlayer(
            id = id,
            name = m.str("name", "PLAYER $id").take(16),
            team = m.int("team", 0),
            isHost = m.bool("isHost"),
        )
    }.sortedBy { it.id }

    companion object {
        const val PEER_TIMEOUT_NS = 4_000_000_000L
        const val CLOCK_PING_INTERVAL_NS = 1_000_000_000L
        const val ROOM_BROADCAST_INTERVAL_NS = 1_000_000_000L
        const val HOST_TIMEOUT_NS = 5_000_000_000L
    }
}
