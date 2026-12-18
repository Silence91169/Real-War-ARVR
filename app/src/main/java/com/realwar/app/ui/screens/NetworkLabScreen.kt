package com.realwar.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.realwar.app.AppGraph
import com.realwar.app.data.ShareUtil
import com.realwar.app.net.LabMode
import com.realwar.app.net.LabPeerRow
import com.realwar.app.net.NetLabState
import com.realwar.app.net.NetworkLabController
import com.realwar.app.ui.components.FocusRow
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.Panel
import com.realwar.app.ui.components.PrimaryButton
import com.realwar.app.ui.components.RwTopBar
import com.realwar.app.ui.components.SecondaryButton
import com.realwar.app.ui.components.SectionLabel
import com.realwar.app.ui.components.StatTile
import com.realwar.app.ui.components.Tag
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.core.net.UdpTransport
import java.util.Locale
import kotlin.math.roundToInt

private fun fm(v: Float, digits: Int = 1): String = if (!v.isFinite()) "—" else String.format(Locale.US, "%.${digits}f", v)

private fun nearbyPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.NEARBY_WIFI_DEVICES, Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN,
    )
    Build.VERSION.SDK_INT >= 31 -> arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN,
    )
    else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
}

private fun hasPermissions(context: Context, perms: Array<String>): Boolean =
    perms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

@Composable
fun NetworkLabScreen(graph: AppGraph, onBack: () -> Unit) {
    val context = LocalContext.current
    val controller = remember { NetworkLabController(context, graph.settings, graph.telemetry) }
    val state by controller.state.collectAsState()
    val scroll = rememberScrollState()
    var selected by remember { mutableStateOf(LabMode.LOOPBACK) }
    var hostAddress by remember { mutableStateOf(graph.settings.lastHostAddress.ifBlank { "192.168.1.100" }) }
    var portText by remember { mutableStateOf(graph.settings.hostPort.toString()) }
    var rateHz by remember { mutableIntStateOf(30) }
    var durationMs by remember { mutableStateOf(60_000L) }
    var permNote by remember { mutableStateOf<String?>(null) }

    val curSelected by rememberUpdatedState(selected)
    val curHost by rememberUpdatedState(hostAddress)
    val curPort by rememberUpdatedState(portText)

    fun startMode(mode: LabMode) {
        val p = curPort.toIntOrNull()?.coerceIn(1024, 65000) ?: 47800
        if (mode == LabMode.UDP_CLIENT || mode == LabMode.UDP_HOST) {
            graph.settings.lastHostAddress = curHost.trim()
            graph.settings.hostPort = p
        }
        controller.start(mode, hostAddress = curHost.trim(), port = p)
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val ok = grants.values.all { it }
        if (ok) {
            permNote = null
            startMode(curSelected)
        } else {
            permNote = "Nearby Connections needs location (and Bluetooth/Nearby Wi-Fi on Android 12+) permissions. Nothing leaves the phone."
        }
    }

    fun beginSelected() {
        graph.sound.uiTap()
        val m = selected
        if (m == LabMode.LOOPBACK) return
        if ((m == LabMode.NEARBY_HOST || m == LabMode.NEARBY_CLIENT) && !hasPermissions(context, nearbyPermissions())) {
            permLauncher.launch(nearbyPermissions())
        } else {
            startMode(m)
        }
    }

    DisposableEffect(Unit) { onDispose { controller.stop() } }

    Column(Modifier.fillMaxSize().displayCutoutPadding()) {
        RwTopBar("Network Lab", "M3 transport benchmark · RTT · jitter · loss", onBack = {
            controller.stop(); graph.sound.uiTap(); onBack()
        })
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 10.dp)) {
            // Transport selector
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf(LabMode.LOOPBACK, LabMode.UDP_HOST, LabMode.UDP_CLIENT, LabMode.NEARBY_HOST, LabMode.NEARBY_CLIENT).forEach { m ->
                    val active = selected == m
                    Box(
                        Modifier.clip(RwCutSmall)
                            .background(if (active) Rw.Signal else Rw.Panel)
                            .border(1.dp, if (active) Rw.Signal else Rw.Line, RwCutSmall)
                            .clickable {
                                if (state.mode != null) controller.stop()
                                permNote = null
                                selected = m
                                graph.sound.uiTap()
                            }
                            .padding(horizontal = 11.dp, vertical = 10.dp),
                    ) { Text(m.title, style = LabelCaps, color = if (active) Color.White else Rw.TextSoft) }
                }
            }

            Spacer(Modifier.height(12.dp))
            Panel(Modifier.fillMaxWidth(), accent = Rw.Cyan) {
                Column {
                    Text(selected.title, style = MonoM.copy(fontWeight = FontWeight.Bold), color = Rw.Cyan)
                    Spacer(Modifier.height(5.dp))
                    when (selected) {
                        LabMode.LOOPBACK -> {
                            Text("Starts a real UDP host and client on 127.0.0.1 through the complete RoomNode stack (hello, clock sync, probe echo). Measures localhost RTT and loss without a second phone.", style = BodyS, color = Rw.TextSoft)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("PORT", style = LabelCaps, color = Rw.Muted)
                                Spacer(Modifier.width(8.dp))
                                MonoField(portText, 70.dp) { portText = it.filter(Char::isDigit).take(5) }
                            }
                        }
                        LabMode.UDP_HOST -> {
                            Text("One phone hosts a UDP room on port ${portText.ifBlank { "47800" }}. Everyone joins the same Wi-Fi or the host's hotspot and enters this IPv4 address.", style = BodyS, color = Rw.TextSoft)
                            Spacer(Modifier.height(8.dp))
                            val ips = remember { UdpTransport.localIpv4Addresses() }
                            Text("THIS PHONE'S IPv4: ${ips.joinToString("  ·  ").ifEmpty { "none detected — join Wi-Fi/hotspot" }}", style = LabelS, color = Rw.Amber)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("PORT", style = LabelCaps, color = Rw.Muted); Spacer(Modifier.width(8.dp))
                                MonoField(portText, 70.dp) { portText = it.filter(Char::isDigit).take(5) }
                            }
                        }
                        LabMode.UDP_CLIENT -> {
                            Text("Join a UDP host on the same Wi-Fi or the host phone's hotspot. Ask the host to read the IPv4 shown on their Network Lab screen.", style = BodyS, color = Rw.TextSoft)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("HOST", style = LabelCaps, color = Rw.Muted); Spacer(Modifier.width(8.dp))
                                MonoField(hostAddress, 170.dp) { hostAddress = it.trim().take(40) }
                                Spacer(Modifier.width(8.dp))
                                Text("PORT", style = LabelCaps, color = Rw.Muted); Spacer(Modifier.width(6.dp))
                                MonoField(portText, 64.dp) { portText = it.filter(Char::isDigit).take(5) }
                            }
                        }
                        LabMode.NEARBY_HOST -> Text("Advertises a Nearby Connections P2P_STAR room. Clients discover and connect automatically; no IP addresses, router or internet required. Requires Google Play services for Nearby Connections.", style = BodyS, color = Rw.TextSoft)
                        LabMode.NEARBY_CLIENT -> Text("Discovers the first Nearby STAR host advertising Real War and connects automatically. Requires Google Play services for Nearby Connections.", style = BodyS, color = Rw.TextSoft)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (state.mode == null) {
                        SecondaryButton(
                            text = when (selected) {
                                LabMode.LOOPBACK -> "Run localhost self-test"
                                LabMode.UDP_HOST -> "Open UDP room"
                                LabMode.UDP_CLIENT -> "Join UDP room"
                                LabMode.NEARBY_HOST -> "Advertise Nearby room"
                                LabMode.NEARBY_CLIENT -> "Discover & join"
                            },
                            caption = "opens a link · stays live until stopped",
                            icon = when (selected) { LabMode.UDP_HOST, LabMode.NEARBY_HOST -> IconKind.WIFI; LabMode.UDP_CLIENT, LabMode.NEARBY_CLIENT -> IconKind.NETWORK; else -> IconKind.PULSE },
                            accent = Rw.Cyan,
                            onClick = {
                                if (selected == LabMode.LOOPBACK) {
                                    graph.sound.uiTap()
                                    val p = portText.toIntOrNull()?.coerceIn(1024, 65000) ?: 47800
                                    graph.settings.hostPort = p
                                    controller.start(LabMode.LOOPBACK, port = p)
                                } else beginSelected()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        SecondaryButton("Stop link", { controller.stop(); graph.sound.uiTap() }, Modifier.fillMaxWidth(), accent = Rw.Signal, icon = IconKind.EXIT, caption = "closes sockets and endpoints")
                    }
                    permNote?.let { Text(it, style = BodyS.copy(color = Rw.Amber), modifier = Modifier.padding(top = 8.dp)) }
                }
            }

            // Link state
            if (state.mode != null) {
                Spacer(Modifier.height(14.dp))
                Panel(Modifier.fillMaxWidth(), accent = if (state.synced) Rw.Success else Rw.Amber) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (state.synced) Rw.Success else Rw.Amber))
                            Spacer(Modifier.width(7.dp))
                            Text(state.statusLine, style = LabelCaps, color = if (state.synced) Rw.Success else Rw.Amber, modifier = Modifier.weight(1f))
                            Tag(if (state.isHostSide) "HOST" else "CLIENT", if (state.isHostSide) Rw.Signal else Rw.Cyan)
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(state.transportLabel, style = LabelS, color = Rw.TextSoft)
                        Spacer(Modifier.height(4.dp))
                        FocusRow("Local id / host id", "#${state.localId}  /  ${state.hostId?.let { "#$it" } ?: "—"}", Rw.Text)
                        state.clock?.let { c ->
                            FocusRow("Clock offset / RTT", "${fm(c.offsetNs / 1_000_000f, 1)} ms  /  ${fm(c.lastRttMs, 1)} ms  (${c.samples} samples)", if (c.synced) Rw.Success else Rw.Amber)
                        }
                        state.error?.let { Text("ERROR: $it", style = LabelS, color = Rw.Danger, modifier = Modifier.padding(top = 4.dp)) }
                        Spacer(Modifier.height(6.dp))
                        RosterList(state.peers, state.localId, state.isHostSide)
                    }
                }

                // Benchmark controls
                Spacer(Modifier.height(14.dp))
                SectionLabel("01", "Benchmark", accent = Rw.Signal)
                Spacer(Modifier.height(8.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column {
                        Text("PROBE RATE", style = LabelCaps, color = Rw.Muted)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf(20, 30).forEach { r ->
                                Chip("$r Hz", selected = rateHz == r, accent = Rw.Cyan) { rateHz = r; graph.sound.uiTap() }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("DURATION", style = LabelCaps, color = Rw.Muted)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf(30_000L to "30 s", 60_000L to "60 s", 300_000L to "5 min").forEach { (ms, label) ->
                                Chip(label, selected = durationMs == ms, accent = Rw.Amber) { durationMs = ms; graph.sound.uiTap() }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (state.isHostSide) "Host dispatches the benchmark to all connected clients. Each client probes the host at ${rateHz} Hz and reports RTT, jitter and loss back here."
                            else "This phone sends ${rateHz} Hz probes to the host; the host echoes each one. RTT, jitter and loss are measured locally and reported to the host.",
                            style = BodyS, color = Rw.Muted,
                        )
                        Spacer(Modifier.height(10.dp))
                        val clientCount = state.peers.count { !it.isHost }
                        val canRun = state.mode != null && state.synced && !state.benchActive && (!state.isHostSide || clientCount > 0)
                        PrimaryButton(
                            text = if (state.benchActive) "Stop benchmark" else "Start benchmark",
                            caption = when {
                                state.mode == null -> "open a link first"
                                !state.synced -> "waiting for link + clock sync"
                                state.isHostSide && clientCount == 0 -> "waiting for at least one client"
                                state.benchActive -> "running at $rateHz Hz · ${durationMs / 1000}s"
                                else -> "results logged to session JSONL"
                            },
                            icon = if (state.benchActive) IconKind.PAUSE else IconKind.PULSE,
                            accent = if (state.benchActive) Rw.Signal else Rw.Cyan,
                            enabled = canRun || state.benchActive,
                            onClick = {
                                graph.sound.uiTap()
                                if (state.benchActive) controller.stopBenchmark() else controller.startBenchmark(rateHz, durationMs)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (state.benchActive) {
                            Spacer(Modifier.height(10.dp))
                            val frac = if (state.durationMs > 0) (state.elapsedMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f).height(8.dp).clip(RwCutSmall).background(Rw.Ink2)) {
                                    Box(Modifier.fillMaxWidth(frac).height(8.dp).background(Rw.Signal))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("${state.elapsedMs / 1000}s / ${state.durationMs / 1000}s", style = LabelS, color = Rw.TextSoft)
                            }
                        }
                    }
                }

                // Stats
                Spacer(Modifier.height(14.dp))
                SectionLabel("02", if (state.isHostSide) "Client reports" else "Live stats", accent = Rw.Cyan)
                Spacer(Modifier.height(8.dp))
                val s = state.stats
                if (!state.isHostSide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("p50", fm(s.p50Ms), "ms", Rw.Cyan, Modifier.weight(1f))
                        StatTile("p95", fm(s.p95Ms), "ms", Rw.Amber, Modifier.weight(1f))
                        StatTile("p99", fm(s.p99Ms), "ms", Rw.Signal, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("JITTER", fm(s.jitterMs, 2), "ms", Rw.Success, Modifier.weight(1f))
                        StatTile("LOSS", fm(s.lossRate * 100f, 1), "%", if (s.lossRate <= 0.01f) Rw.Success else Rw.Signal, Modifier.weight(1f))
                        StatTile("PROBES", if (s.sent == 0) "—" else "${s.received}/${s.sent}", null, Rw.TextSoft, Modifier.weight(1f))
                    }
                } else {
                    val r = state.peers.mapNotNull { it.report }
                    if (r.isEmpty()) {
                        Panel(Modifier.fillMaxWidth()) {
                            Column {
                                Text("NO REPORTS YET", style = LabelCaps, color = Rw.Muted)
                                Spacer(Modifier.height(4.dp))
                                Text(if (state.peers.count { !it.isHost } == 0) "Connect a client phone to this room, then start the benchmark. Reports will appear here and in the roster above." else "Start the benchmark. Each client computes p50/p95/p99, jitter and loss and sends its report to the host.", style = BodyS, color = Rw.Muted)
                            }
                        }
                    } else {
                        val avgP95 = r.map { it.p95Ms }.filter { it.isFinite() }.average().toFloat()
                        val maxLoss = r.maxOf { it.lossRate }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("REPORTS", "${r.size}", "clients", Rw.Cyan, Modifier.weight(1f))
                            StatTile("AVG p95", fm(avgP95), "ms", Rw.Amber, Modifier.weight(1f))
                            StatTile("MAX LOSS", fm(maxLoss * 100f, 1), "%", if (maxLoss <= 0.01f) Rw.Success else Rw.Signal, Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Probes are 17-byte datagrams echoed immediately by the host; clock sync piggybacks 33-byte pings 1×/s. Every run is written to the session log (bench_start / bench_result / bench_peer_report).", style = LabelS, color = Rw.Muted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Export session log", {
                        graph.sound.uiTap()
                        graph.telemetry.exportToCache()?.let { ShareUtil.shareFile(context, it, "application/x-ndjson", "Share Real War session log") }
                    }, Modifier.weight(1f), accent = Rw.Cyan, icon = IconKind.CHECK, height = 46.dp)
                    SecondaryButton("Clear error", { controller.clearError() }, Modifier.weight(1f), accent = Rw.Muted, icon = IconKind.CHECK, height = 46.dp)
                }
            } else if (state.error != null) {
                Spacer(Modifier.height(10.dp))
                Panel(Modifier.fillMaxWidth(), accent = Rw.Danger) { Text(state.error ?: "", style = BodyS, color = Rw.Danger) }
            }

            Spacer(Modifier.height(18.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Text("CHOOSING A TRANSPORT (M3 GATE)", style = LabelCaps, color = Rw.Muted)
                    Spacer(Modifier.height(5.dp))
                    Text("Run at least 5 minutes each with 2 and 4 phones, 20 and 30 Hz, line-of-sight and walls, hotspot host vs router. Pick the transport with the lowest p95 RTT and <= 1% loss, then record the decision in docs/measurements.md. Nearby P2P_STAR is the zero-setup fallback; UDP-LAN is the expected winner on a clean hotspot.", style = BodyS, color = Rw.TextSoft)
                }
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun MonoField(value: String, width: androidx.compose.ui.unit.Dp, onChange: (String) -> Unit) {
    Box(
        Modifier.width(width).clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.Line, RwCutSmall).padding(horizontal = 9.dp, vertical = 8.dp),
    ) {
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = MonoM.copy(color = Rw.Text), cursorBrush = SolidColor(Rw.Cyan), modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RwCutSmall).background(if (selected) accent.copy(alpha = 0.2f) else Rw.Ink2)
            .border(1.dp, if (selected) accent else Rw.Line, RwCutSmall).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(label, style = LabelS.copy(fontWeight = FontWeight.Bold), color = if (selected) accent else Rw.Muted) }
}

@Composable
private fun RosterList(peers: List<LabPeerRow>, localId: Int, hostSide: Boolean) {
    if (peers.isEmpty()) {
        Text("No roster yet.", style = LabelS, color = Rw.Muted)
        return
    }
    Column {
        peers.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (p.isHost) Rw.Signal else Rw.Cyan))
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${p.name}  #${p.id}" + (if (p.id == localId) "  (YOU)" else ""),
                        style = MonoM, color = Rw.Text,
                    )
                    p.report?.let { r ->
                        Text(
                            "${r.rateHz} Hz · ${r.received}/${r.sent} probes · p50 ${fm(r.p50Ms)} / p95 ${fm(r.p95Ms)} / p99 ${fm(r.p99Ms)} ms · jitter ${fm(r.jitterMs, 2)} ms · loss ${fm(r.lossRate * 100f, 1)}%",
                            style = LabelS.copy(lineHeight = 15.sp), color = Rw.TextSoft,
                        )
                    }
                }
                Tag(if (p.isHost) "HOST" else if (p.report != null) "REPORT" else "LINKED", if (p.isHost) Rw.Signal else if (p.report != null) Rw.Success else Rw.Cyan)
            }
        }
    }
}
