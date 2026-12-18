package com.realwar.app.net

import android.content.Context
import android.os.SystemClock
import com.realwar.app.data.AppSettings
import com.realwar.app.data.TelemetryStore
import com.realwar.core.net.ClockSyncState
import com.realwar.core.net.ControlPacket
import com.realwar.core.net.LatencyStats
import com.realwar.core.net.NetworkBenchmark
import com.realwar.core.net.Packet
import com.realwar.core.net.ProbeEchoPacket
import com.realwar.core.net.RoomListener
import com.realwar.core.net.RoomNode
import com.realwar.core.net.RoomState
import com.realwar.core.net.Transport
import com.realwar.core.net.TransportRole
import com.realwar.core.net.UdpTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

enum class LabMode(val title: String, val transport: String) {
    UDP_HOST("UDP HOST", "udp"),
    UDP_CLIENT("UDP JOIN", "udp"),
    NEARBY_HOST("NEARBY HOST", "nearby"),
    NEARBY_CLIENT("NEARBY JOIN", "nearby"),
    LOOPBACK("LOCALHOST SELF-TEST", "udp-loopback"),
}

data class PeerBenchReport(
    val rateHz: Int, val durationMs: Long, val sent: Int, val received: Int,
    val lossRate: Float, val p50Ms: Float, val p95Ms: Float, val p99Ms: Float, val jitterMs: Float,
)

data class LabPeerRow(
    val id: Int, val name: String, val team: Int, val isHost: Boolean,
    val report: PeerBenchReport? = null,
)

data class NetLabState(
    val mode: LabMode? = null,
    val statusLine: String = "Choose a transport to begin",
    val transportLabel: String = "",
    val localId: Int = 0,
    val hostId: Int? = null,
    val synced: Boolean = false,
    val clock: ClockSyncState? = null,
    val peers: List<LabPeerRow> = emptyList(),
    val benchActive: Boolean = false,
    val elapsedMs: Long = 0L,
    val durationMs: Long = 60_000L,
    val rateHz: Int = 30,
    val stats: LatencyStats = LatencyStats.EMPTY,
    val error: String? = null,
    val logs: Int = 0,
    val isHostSide: Boolean = false,
)

/**
 * Network Lab controller (M3): UDP host/client, Nearby STAR host/client and a localhost self-test
 * running the complete RoomNode + UDP stack. Clients measure RTT p50/p95/p99, jitter and loss via
 * 20/30 Hz Probe probes echoed by the host; hosts collect reports from clients. Every run is logged.
 */
class NetworkLabController(
    private val context: Context,
    private val settings: AppSettings,
    private val telemetry: TelemetryStore,
) {
    private val _state = MutableStateFlow(NetLabState())
    val state: StateFlow<NetLabState> = _state.asStateFlow()

    @Volatile private var mode: LabMode? = null
    @Volatile private var running = false
    @Volatile private var transport: Transport? = null
    @Volatile private var hostTransport: Transport? = null
    @Volatile private var room: RoomNode? = null
    @Volatile private var hostRoom: RoomNode? = null
    @Volatile private var ticker: ScheduledExecutorService? = null
    @Volatile private var bench: NetworkBenchmark? = null
    @Volatile private var benchActive = false
    @Volatile private var benchRateHz = 30
    @Volatile private var benchDurationNs = 60_000_000_000L
    @Volatile private var benchStartNs = 0L
    @Volatile private var latestStats: LatencyStats = LatencyStats.EMPTY
    @Volatile private var roomState: RoomState? = null
    @Volatile private var synced = false
    @Volatile private var clockState: ClockSyncState? = null
    @Volatile private var lastError: String? = null
    @Volatile private var pendingAutoStart: Pair<Int, Long>? = null

    private val reports = ConcurrentHashMap<Int, PeerBenchReport>()
    private val benchLock = Any()
    private var lastPublishNs = 0L

    private val listener = object : RoomListener {
        override fun onRoomState(state: RoomState) {
            roomState = state
            // Host is its own clock reference. Clients become "synced" only in onSyncChanged(true),
            // which RoomNode fires after the first valid clock pong (offset established).
            if (state.localId != 0) synced = state.localId == state.hostId
        }

        override fun onSyncChanged(synced: Boolean, hostId: Int?) {
            this@NetworkLabController.synced = synced
        }

        override fun onClockSync(state: ClockSyncState) {
            clockState = state
        }

        override fun onPacket(packet: Packet, senderId: Int) {
            when (packet) {
                is ProbeEchoPacket -> {
                    synchronized(benchLock) {
                        bench?.onEcho(packet, SystemClock.elapsedRealtimeNanos())
                    }
                }
                is ControlPacket -> {
                    if (packet.kind == "bench_start") {
                        val rate = ((packet.data["rateHz"] as? Number)?.toInt() ?: 30).coerceIn(1, 120)
                        val durationMs = ((packet.data["durationMs"] as? Number)?.toLong() ?: 60_000L).coerceAtLeast(1_000L)
                        pendingAutoStart = rate to durationMs
                    } else if (packet.kind == "bench_report") {
                        val d = packet.data
                        val report = PeerBenchReport(
                            rateHz = (d["rateHz"] as? Number)?.toInt() ?: 30,
                            durationMs = (d["durationMs"] as? Number)?.toLong() ?: 0L,
                            sent = (d["sent"] as? Number)?.toInt() ?: 0,
                            received = (d["received"] as? Number)?.toInt() ?: 0,
                            lossRate = (d["lossRate"] as? Number)?.toFloat() ?: 0f,
                            p50Ms = (d["p50Ms"] as? Number)?.toFloat() ?: Float.NaN,
                            p95Ms = (d["p95Ms"] as? Number)?.toFloat() ?: Float.NaN,
                            p99Ms = (d["p99Ms"] as? Number)?.toFloat() ?: Float.NaN,
                            jitterMs = (d["jitterMs"] as? Number)?.toFloat() ?: Float.NaN,
                        )
                        reports[senderId] = report
                        telemetry.logEvent("bench_peer_report", mapOf("peerId" to senderId, "report" to d))
                    }
                }
                else -> {}
            }
        }

        override fun onError(message: String) {
            lastError = message
            telemetry.logEvent("netlab_error", mapOf("message" to message))
        }
    }

    fun start(mode: LabMode, hostAddress: String = "", port: Int = settings.hostPort) {
        stop()
        this.mode = mode
        lastError = null
        roomState = null
        synced = false
        clockState = null
        reports.clear()
        latestStats = LatencyStats.EMPTY
        benchActive = false
        bench = null
        pendingAutoStart = null
        running = true
        if (mode == LabMode.UDP_CLIENT && hostAddress.isBlank()) {
            lastError = "Enter the host IPv4 address shown on the host phone"
            running = false
            publish()
            return
        }
        val localId = if (mode == LabMode.UDP_HOST || mode == LabMode.NEARBY_HOST) 1 else (2 + Random().nextInt(200))
        try {
            when (mode) {
                LabMode.UDP_HOST, LabMode.UDP_CLIENT -> {
                    val host = mode == LabMode.UDP_HOST
                    val t = if (host) UdpTransport(TransportRole.HOST, port)
                    else UdpTransport(TransportRole.CLIENT, port, hostAddress)
                    transport = t
                    val r = RoomNode(t, localId, settings.callsign, isHost = host, clockNs = { SystemClock.elapsedRealtimeNanos() })
                    r.addListener(listener)
                    room = r
                    r.start()
                }
                LabMode.NEARBY_HOST, LabMode.NEARBY_CLIENT -> {
                    val host = mode == LabMode.NEARBY_HOST
                    val t = NearbyTransport(context.applicationContext, if (host) TransportRole.HOST else TransportRole.CLIENT, settings.callsign)
                    transport = t
                    val r = RoomNode(t, localId, settings.callsign, isHost = host, clockNs = { SystemClock.elapsedRealtimeNanos() })
                    r.addListener(listener)
                    room = r
                    r.start()
                }
                LabMode.LOOPBACK -> {
                    // Real UDP sockets on 127.0.0.1 with an embedded host + client node.
                    val hostT = UdpTransport(TransportRole.HOST, port)
                    val clientT = UdpTransport(TransportRole.CLIENT, port, "127.0.0.1:$port")
                    hostTransport = hostT
                    transport = clientT
                    val hr = RoomNode(hostT, 1, "LAB-HOST", isHost = true, clockNs = { SystemClock.elapsedRealtimeNanos() })
                    val cr = RoomNode(clientT, localId, settings.callsign, isHost = false, clockNs = { SystemClock.elapsedRealtimeNanos() })
                    // Host node needs no listener: hello/welcome, clock and probe echo are built in.
                    cr.addListener(listener)
                    hostRoom = hr
                    room = cr
                    hr.start()
                    cr.start()
                }
            }
            val ex = Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "RealWar-NetLab").apply { isDaemon = true }
            }
            ticker = ex
            ex.scheduleAtFixedRate({ tick() }, 0L, 10L, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            lastError = "Start failed: ${t.message}"
            publish()
        }
    }

    fun startBenchmark(rateHz: Int, durationMs: Long) {
        val r = room ?: return
        benchRateHz = rateHz
        benchDurationNs = durationMs * 1_000_000L
        latestStats = LatencyStats.EMPTY
        reports.clear()
        val now = SystemClock.elapsedRealtimeNanos()
        if (mode == LabMode.UDP_HOST || mode == LabMode.NEARBY_HOST) {
            benchActive = true
            benchStartNs = now
            telemetry.logEvent("bench_start", mapOf("mode" to mode?.name, "rateHz" to rateHz, "durationMs" to durationMs, "side" to "host_dispatches_to_clients"))
            r.broadcastControl("bench_start", mapOf("rateHz" to rateHz, "durationMs" to durationMs))
        } else {
            startClientBench(rateHz, durationMs, now)
        }
        publish()
    }

    private fun startClientBench(rateHz: Int, durationMs: Long, nowNs: Long) {
        val id = room?.localId ?: return
        val b = NetworkBenchmark(senderId = id, rateHz = rateHz, clockNs = { SystemClock.elapsedRealtimeNanos() })
        synchronized(benchLock) {
            bench = b
            b.start(nowNs)
        }
        benchActive = true
        benchStartNs = nowNs
        benchDurationNs = durationMs * 1_000_000L
        telemetry.logEvent("bench_start", mapOf("mode" to mode?.name, "rateHz" to rateHz, "durationMs" to durationMs, "side" to "client", "senderId" to id))
    }

    fun stopBenchmark() {
        val b = bench
        if (benchActive && b != null) {
            // Finalize an early-stopped benchmark with the samples collected so far.
            finishClientBenchmark(b, SystemClock.elapsedRealtimeNanos())
        } else {
            benchActive = false
            synchronized(benchLock) { bench = null }
        }
        publish()
    }

    private fun finishClientBenchmark(b: NetworkBenchmark, nowNs: Long) {
        val stats = synchronized(benchLock) { b.stats() }
        latestStats = stats
        benchActive = false
        synchronized(benchLock) { if (bench === b) bench = null }
        val durationMs = (nowNs - benchStartNs) / 1_000_000L
        val fields = linkedMapOf<String, Any?>(
            "mode" to mode?.name, "transport" to mode?.transport, "rateHz" to benchRateHz, "durationMs" to durationMs,
            "sent" to stats.sent, "received" to stats.received, "lossRate" to stats.lossRate,
            "p50Ms" to stats.p50Ms, "p95Ms" to stats.p95Ms, "p99Ms" to stats.p99Ms, "jitterMs" to stats.jitterMs,
            "meanMs" to stats.meanMs, "minMs" to stats.minMs, "maxMs" to stats.maxMs,
            "phoneModel" to telemetry.phoneModel,
        )
        telemetry.logEvent("bench_result", fields)
        room?.broadcastControl("bench_report", fields.filterKeys { it != "mode" && it != "transport" && it != "phoneModel" })
    }

    private fun tick() {
        if (!running) return
        val now = SystemClock.elapsedRealtimeNanos()
        val r = room
        val hr = hostRoom
        try {
            hr?.tick(now)
            r?.tick(now)
            pendingAutoStart?.let { (rate, durationMs) ->
                pendingAutoStart = null
                if (mode != LabMode.UDP_HOST && mode != LabMode.NEARBY_HOST && !benchActive) {
                    startClientBench(rate, durationMs, now)
                }
            }
            val b = bench
            if (benchActive) {
                if (b != null) {
                    val probe = synchronized(benchLock) { b.poll(now) }
                    if (probe != null) r?.send(probe)
                }
                val elapsed = (now - benchStartNs).coerceAtLeast(0L)
                if (elapsed >= benchDurationNs) {
                    if (b != null) finishClientBenchmark(b, now) else { benchActive = false }
                }
            }
            if (now - lastPublishNs >= 120_000_000L) {
                lastPublishNs = now
                publish(now)
            }
        } catch (t: Throwable) {
            lastError = "tick: ${t.message}"
        }
    }

    private fun publish(nowNs: Long = SystemClock.elapsedRealtimeNanos()) {
        val r = room
        val m = mode
        val active = benchActive
        val elapsed = if (active) ((nowNs - benchStartNs) / 1_000_000L).coerceAtLeast(0L).coerceAtMost(benchDurationNs / 1_000_000L) else 0L
        val st = if (m == LabMode.UDP_HOST || m == LabMode.NEARBY_HOST) {
            // Host view: aggregate reports are shown per peer; stats tile mirrors the latest report if only one.
            reports.values.lastOrNull()?.let { rep ->
                LatencyStats(rep.sent, rep.received, rep.lossRate, rep.p50Ms, rep.p95Ms, rep.p99Ms, rep.p50Ms, rep.jitterMs, Float.NaN, Float.NaN)
            } ?: LatencyStats.EMPTY
        } else latestStats
        val rs = roomState
        val hostSide = m == LabMode.UDP_HOST || m == LabMode.NEARBY_HOST
        val hostId = if (hostSide) r?.localId else (rs?.hostId ?: (r?.hostPlayerId ?: if (m == LabMode.LOOPBACK) 1 else null))
        val rows = if (rs != null) {
            rs.players.map { p -> LabPeerRow(p.id, p.name, p.team, p.isHost, reports[p.id]) }
        } else if (r != null) {
            listOf(LabPeerRow(r.localId, settings.callsign, 0, hostSide))
        } else emptyList()
        val status = when {
            lastError != null -> "ERROR"
            !running -> "IDLE"
            m == LabMode.UDP_HOST || m == LabMode.NEARBY_HOST -> if (rows.size <= 1) "WAITING FOR CLIENTS" else if (active) "BENCHMARKING ${rows.count { !it.isHost }} CLIENT(S)" else "ROOM OPEN"
            m == LabMode.LOOPBACK || m == LabMode.UDP_CLIENT || m == LabMode.NEARBY_CLIENT -> if (synced) (if (active) "BENCHMARKING" else "LINKED — READY") else "CONNECTING…"
            else -> "IDLE"
        }
        _state.value = NetLabState(
            mode = m, statusLine = status, transportLabel = (r?.let { transport?.label } ?: ""), localId = r?.localId ?: 0,
            hostId = hostId, synced = synced, clock = if (m == LabMode.UDP_HOST || m == LabMode.NEARBY_HOST) null else clockState,
            peers = rows, benchActive = active, elapsedMs = elapsed, durationMs = benchDurationNs / 1_000_000L,
            rateHz = benchRateHz, stats = st, error = lastError, logs = telemetry.totalLinesLogged().toInt(), isHostSide = hostSide,
        )
    }

    fun stop() {
        running = false
        try { ticker?.shutdownNow() } catch (_: Exception) {}
        ticker = null
        val r = room; val hr = hostRoom
        room = null; hostRoom = null
        runCatching { r?.stop() }; runCatching { hr?.stop() }
        runCatching { transport?.stop() }; runCatching { hostTransport?.stop() }
        transport = null; hostTransport = null
        benchActive = false
        synchronized(benchLock) { bench = null }
        if (mode != null) telemetry.logEvent("netlab_stop", mapOf("mode" to mode?.name))
        mode = null
        synced = false
        roomState = null
        clockState = null
        reports.clear()
        latestStats = LatencyStats.EMPTY
        lastError = null
        _state.value = NetLabState(logs = telemetry.totalLinesLogged().toInt())
    }

    fun clearError() { lastError = null }

    companion object {
        const val DEFAULT_DURATION_MS = 60_000L
    }
}
