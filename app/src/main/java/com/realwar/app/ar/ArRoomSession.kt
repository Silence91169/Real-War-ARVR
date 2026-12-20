package com.realwar.app.ar

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.realwar.app.AppGraph
import com.realwar.app.data.Weapons
import com.realwar.app.net.NearbyTransport
import com.realwar.core.net.ClockSyncState
import com.realwar.core.net.ControlPacket
import com.realwar.core.net.Packet
import com.realwar.core.net.RoomListener
import com.realwar.core.net.RoomNode
import com.realwar.core.net.RoomState
import com.realwar.core.net.Transport
import com.realwar.core.net.TransportRole
import com.realwar.core.net.LanBeacon
import com.realwar.core.net.LanBeaconBroadcaster
import com.realwar.core.net.RoomCode
import com.realwar.core.net.UdpTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

fun arNearbyPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.NEARBY_WIFI_DEVICES,
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
    )
    Build.VERSION.SDK_INT >= 31 -> arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
    )
    else -> arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )
}

data class LobbyPlayerRow(
    val id: Int,
    val name: String,
    val team: Int,
    val isHost: Boolean,
    val isSelf: Boolean,
    val weaponId: String,
    val weaponName: String,
    val ready: Boolean,
    val linked: Boolean,
)

data class LobbyRoomState(
    val active: Boolean = false,
    val linkMode: ArLinkMode? = null,
    val gameMode: String = "TEAM_DEATHMATCH",
    val isHost: Boolean = false,
    val localId: Int = 0,
    val hostId: Int? = null,
    val transportLabel: String = "",
    val hostCode: String = "",
    val synced: Boolean = false,
    val selfReady: Boolean = false,
    val clock: ClockSyncState? = null,
    val players: List<LobbyPlayerRow> = emptyList(),
    val statusMessage: String? = null,
    val error: String? = null,
    val enterAr: Boolean = false,
) {
    val connectedClients: Int get() = players.count { !it.isHost }
    val readyCount: Int get() = players.count { it.ready }
    val allReady: Boolean get() = players.isNotEmpty() && players.all { it.ready }
}

/**
 * Lightweight pre-camera multiplayer room session (no ARCore, no camera permission, no GLView).
 *
 * Powers Host Setup -> Room Lobby -> Join Setup -> Room Lobby, then hands the exact same live
 * [RoomNode] and [Transport] directly to [ArController] when the host starts the AR match so
 * players never have to reconnect or re-enter IP addresses.
 */
class ArRoomSession(
    context: Context,
    private val graph: AppGraph,
) {
    private val appContext = context.applicationContext
    private val settings = graph.settings
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val _state = MutableStateFlow(LobbyRoomState())
    val state: StateFlow<LobbyRoomState> = _state.asStateFlow()

    @Volatile var room: RoomNode? = null
        private set
    @Volatile var transport: Transport? = null
        private set
    @Volatile var linkMode: ArLinkMode? = null
        private set
    @Volatile var gameMode: String = "TEAM_DEATHMATCH"
        private set
    @Volatile var hostAddressUsed: String = ""
        private set
    @Volatile var portUsed: Int = 47800
        private set

    val peerWeaponIds = ConcurrentHashMap<Int, String>()
    private val peerReady = ConcurrentHashMap<Int, Boolean>()

    @Volatile private var roomState: RoomState? = null
    @Volatile private var clockState: ClockSyncState? = null
    @Volatile private var synced = false
    @Volatile private var selfReady = false
    @Volatile private var statusMessage: String? = null
    @Volatile private var errorMessage: String? = null
    @Volatile private var enterArRequested = false
    @Volatile private var enterArBroadcastUntilNs = 0L
    @Volatile private var lastBroadcastAnnounceNs = 0L
    @Volatile private var attachedToAr = false

    private var ticker: ScheduledExecutorService? = null
    private var beacon: LanBeaconBroadcaster? = null

    /** Host: tells phones on this Wi-Fi / hotspot about the room so they can tap to join. */
    private fun startBeaconLocked() {
        beacon?.stop()
        beacon = LanBeaconBroadcaster {
            val players = (roomState ?: room?.currentRoomState())?.players?.size ?: 1
            LanBeacon.encode(settings.callsign, portUsed, players, 8, if (attachedToAr) "PLAYING" else "LOBBY")
        }.also { it.start() }
    }

    private val listener = object : RoomListener {
        override fun onRoomState(state: RoomState) {
            roomState = state
            if (linkMode?.isHost == true) {
                val present = state.players.map { it.id }.toSet()
                peerReady.keys.retainAll(present)
                peerWeaponIds.keys.retainAll(present)
                // Re-announce mode + ready state briefly when roster changes so joiners sync fast.
                broadcastHostLobbySnapshot()
            } else {
                announceClientLoadoutAndReady()
            }
            mainHandler.post { publish() }
        }

        override fun onSyncChanged(synced: Boolean, hostId: Int?) {
            this@ArRoomSession.synced = synced
            if (synced && linkMode?.isHost == false) {
                announceClientLoadoutAndReady()
                statusMessage = null
            }
            mainHandler.post { publish() }
        }

        override fun onClockSync(state: ClockSyncState) {
            clockState = state
            mainHandler.post { publish() }
        }

        override fun onError(message: String) {
            errorMessage = message
            graph.telemetry.logEvent("lobby_room_error", mapOf("message" to message))
            mainHandler.post { publish() }
        }

        override fun onPacket(packet: Packet, senderId: Int) {
            if (packet is ControlPacket) {
                mainHandler.post { handleControl(packet, senderId) }
            }
        }
    }

    fun start(
        mode: ArLinkMode,
        selectedGameMode: String,
        hostAddress: String = "",
        port: Int = settings.hostPort,
        hostCodeForUi: String = "",
    ): Boolean {
        synchronized(lock) {
            stopLocked()
            val cleanMode = if (selectedGameMode == "FREE_FOR_ALL") "FREE_FOR_ALL" else "TEAM_DEATHMATCH"
            if (!mode.isHost && !mode.nearby && hostAddress.isBlank()) {
                errorMessage = "Type the host's 6-digit room code first."
                publish()
                return false
            }
            // Clients may type the host's 6-digit room code or a plain IPv4 (optionally ip:port).
            val joinAddress = if (!mode.isHost && !mode.nearby) {
                val local = UdpTransport.preferredLanIpv4()
                RoomCode.resolveJoinInput(hostAddress, local) ?: run {
                    errorMessage = if (local == null) "Join the host's Wi-Fi or hotspot first." else "Room code not recognised. It is 6 digits."
                    publish()
                    return false
                }
            } else hostAddress.trim()
            linkMode = mode
            gameMode = cleanMode
            hostAddressUsed = joinAddress
            portUsed = port.coerceIn(1024, 65000)
            synced = mode.isHost
            selfReady = mode.isHost // Host is ready by default; clients toggle Ready in the lobby.
            statusMessage = if (mode.isHost) {
                if (mode.nearby) "Advertising nearby room…" else "Waiting for players to join…"
            } else {
                if (mode.nearby) "Searching for nearby host…" else "Connecting to $hostAddressUsed:$portUsed…"
            }
            errorMessage = null
            enterArRequested = false
            enterArBroadcastUntilNs = 0L
            attachedToAr = false

            val localId = if (mode.isHost) 1 else 2 + Random().nextInt(200)
            return try {
                val t: Transport = if (mode.nearby) {
                    NearbyTransport(appContext, if (mode.isHost) TransportRole.HOST else TransportRole.CLIENT, settings.callsign)
                } else {
                    if (mode.isHost) UdpTransport(TransportRole.HOST, portUsed)
                    else UdpTransport(TransportRole.CLIENT, portUsed, hostAddressUsed)
                }
                val node = RoomNode(
                    t, localId, settings.callsign, isHost = mode.isHost,
                    clockNs = { SystemClock.elapsedRealtimeNanos() }, maxPlayers = 8,
                )
                node.addListener(listener)
                transport = t
                room = node
                peerReady[localId] = selfReady
                peerWeaponIds[localId] = Weapons.byId(settings.weaponId).id
                node.start()
                if (mode == ArLinkMode.UDP_HOST) startBeaconLocked()
                startTickerLocked()
                graph.telemetry.logEvent(
                    "lobby_room_start",
                    mapOf("link" to mode.name, "gameMode" to cleanMode, "localId" to localId, "host" to hostAddressUsed, "port" to portUsed),
                )
                _state.value = _state.value.copy(hostCode = hostCodeForUi)
                publish()
                true
            } catch (t: Throwable) {
                errorMessage = "Could not start room: ${t.message ?: t.javaClass.simpleName}"
                stopLocked(clearError = false)
                publish()
                false
            }
        }
    }

    fun toggleReady() {
        val r = room ?: return
        selfReady = !selfReady
        peerReady[r.localId] = selfReady
        r.broadcastControl("lobby_ready", mapOf("ready" to selfReady))
        r.broadcastControl("loadout", mapOf("weaponId" to Weapons.byId(settings.weaponId).id))
        graph.sound.uiTap()
        publish()
    }

    fun setTeam(playerId: Int, team: Int) {
        val r = room ?: return
        if (linkMode?.isHost != true) return
        r.hostSetTeam(playerId, if (team == 0) 0 else 1)
        graph.sound.uiTap()
    }

    fun hostLaunchAr(): Boolean {
        val r = room ?: return false
        if (linkMode?.isHost != true) return false
        enterArRequested = true
        enterArBroadcastUntilNs = SystemClock.elapsedRealtimeNanos() + 2_500_000_000L
        r.broadcastControl("room_mode", mapOf("mode" to gameMode))
        r.broadcastControl("enter_ar", mapOf("mode" to gameMode))
        graph.telemetry.logEvent("lobby_launch_ar", mapOf("mode" to gameMode, "players" to (roomState?.players?.size ?: 1)))
        publish()
        return true
    }

    fun clearEnterArFlag() {
        enterArRequested = false
        publish()
    }

    /** Called by ArScreen when entering AR camera so ArController takes over ticking the RoomNode. */
    fun setAttachedToAr(attached: Boolean) {
        synchronized(lock) {
            attachedToAr = attached
            if (attached) {
                stopTickerLocked()
            } else if (room != null) {
                enterArRequested = false
                enterArBroadcastUntilNs = 0L
                startTickerLocked()
                if (linkMode?.isHost == true) broadcastHostLobbySnapshot()
                else announceClientLoadoutAndReady()
                publish()
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
            publish()
        }
    }

    private fun stopLocked(clearError: Boolean = true) {
        stopTickerLocked()
        runCatching { beacon?.stop() }
        beacon = null
        val r = room
        val t = transport
        room = null
        transport = null
        linkMode = null
        roomState = null
        clockState = null
        synced = false
        selfReady = false
        enterArRequested = false
        enterArBroadcastUntilNs = 0L
        attachedToAr = false
        peerReady.clear()
        peerWeaponIds.clear()
        statusMessage = null
        if (clearError) errorMessage = null
        runCatching { r?.removeListener(listener) }
        runCatching { r?.stop() }
        runCatching { t?.stop() }
    }

    private fun startTickerLocked() {
        if (ticker != null || attachedToAr) return
        val ex = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "RealWar-LobbyTicker").apply { isDaemon = true }
        }
        ticker = ex
        ex.scheduleAtFixedRate({ tick() }, 0L, 50L, TimeUnit.MILLISECONDS)
    }

    private fun stopTickerLocked() {
        runCatching { ticker?.shutdownNow() }
        ticker = null
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtimeNanos()
        val r = room ?: return
        if (attachedToAr) return
        runCatching { r.tick(now) }
        if (linkMode?.isHost == true) {
            if (enterArBroadcastUntilNs > now && now - lastBroadcastAnnounceNs >= 300_000_000L) {
                lastBroadcastAnnounceNs = now
                r.broadcastControl("enter_ar", mapOf("mode" to gameMode))
            } else if (now - lastBroadcastAnnounceNs >= 1_200_000_000L) {
                lastBroadcastAnnounceNs = now
                broadcastHostLobbySnapshot()
            }
        }
    }

    private fun announceClientLoadoutAndReady() {
        val r = room ?: return
        if (linkMode?.isHost == true) return
        val wid = Weapons.byId(settings.weaponId).id
        peerWeaponIds[r.localId] = wid
        peerReady[r.localId] = selfReady
        r.broadcastControl("loadout", mapOf("weaponId" to wid))
        r.broadcastControl("lobby_ready", mapOf("ready" to selfReady))
    }

    private fun broadcastHostLobbySnapshot() {
        val r = room ?: return
        if (linkMode?.isHost != true) return
        val wid = Weapons.byId(settings.weaponId).id
        peerWeaponIds[r.localId] = wid
        peerReady[r.localId] = selfReady
        r.broadcastControl("room_mode", mapOf("mode" to gameMode))
        r.broadcastControl("loadout", mapOf("weaponId" to wid))
        r.broadcastControl("lobby_ready", mapOf("ready" to selfReady))
        r.broadcastControl(
            "lobby_state",
            mapOf(
                "ready" to peerReady.mapKeys { it.key.toString() },
                "weapons" to peerWeaponIds.mapKeys { it.key.toString() },
            ),
        )
    }

    private fun handleControl(packet: ControlPacket, senderId: Int) {
        val r = room ?: return
        when (packet.kind) {
            "loadout" -> {
                val wid = packet.data["weaponId"] as? String ?: return
                if (Weapons.all.none { it.id == wid }) return
                peerWeaponIds[senderId] = wid
                if (linkMode?.isHost == true) broadcastHostLobbySnapshot()
                publish()
            }
            "lobby_ready" -> {
                val ready = (packet.data["ready"] as? Boolean) ?: return
                peerReady[senderId] = ready
                if (linkMode?.isHost == true) broadcastHostLobbySnapshot()
                publish()
            }
            "lobby_state" -> if (linkMode?.isHost == false) {
                (packet.data["ready"] as? Map<*, *>)?.forEach { (k, v) ->
                    val id = k?.toString()?.toIntOrNull() ?: return@forEach
                    val ready = v as? Boolean ?: return@forEach
                    if (id != r.localId) peerReady[id] = ready
                }
                (packet.data["weapons"] as? Map<*, *>)?.forEach { (k, v) ->
                    val id = k?.toString()?.toIntOrNull() ?: return@forEach
                    val wid = v as? String ?: return@forEach
                    if (Weapons.all.any { it.id == wid }) peerWeaponIds[id] = wid
                }
                publish()
            }
            "room_mode" -> if (linkMode?.isHost == false) {
                val m = packet.data["mode"] as? String ?: return
                if (m == "FREE_FOR_ALL" || m == "TEAM_DEATHMATCH") {
                    gameMode = m
                    publish()
                }
            }
            "enter_ar" -> if (linkMode?.isHost == false && !attachedToAr) {
                val m = packet.data["mode"] as? String
                if (m == "FREE_FOR_ALL" || m == "TEAM_DEATHMATCH") gameMode = m
                if (!enterArRequested) {
                    enterArRequested = true
                    graph.sound.matchStart()
                    publish()
                }
            }
        }
    }

    private fun publish() {
        val r = room
        val mode = linkMode
        val st = roomState ?: r?.currentRoomState()
        val localId = r?.localId ?: 0
        val hostId = r?.hostPlayerId
        val hostCodeExisting = _state.value.hostCode
        val rows = (st?.players ?: emptyList()).map { p ->
            val isSelf = p.id == localId && r != null
            val wid = if (isSelf) Weapons.byId(settings.weaponId).id else (peerWeaponIds[p.id] ?: Weapons.MK17.id)
            val w = Weapons.byId(wid)
            LobbyPlayerRow(
                id = p.id,
                name = p.name,
                team = p.team,
                isHost = p.id == hostId || p.isHost,
                isSelf = isSelf,
                weaponId = w.id,
                weaponName = w.name.substringBefore(" "),
                ready = if (isSelf) selfReady else (peerReady[p.id] ?: false),
                linked = isSelf || (mode?.isHost == true) || synced,
            )
        }
        _state.value = LobbyRoomState(
            active = r != null,
            linkMode = mode,
            gameMode = gameMode,
            isHost = mode?.isHost == true,
            localId = localId,
            hostId = hostId,
            transportLabel = transport?.label ?: "",
            hostCode = hostCodeExisting,
            synced = if (r == null) false else if (mode?.isHost == true) true else synced,
            selfReady = selfReady,
            clock = clockState ?: r?.clockState(),
            players = rows,
            statusMessage = statusMessage,
            error = errorMessage,
            enterAr = enterArRequested,
        )
    }
}
