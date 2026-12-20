package com.realwar.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.realwar.app.AppGraph
import com.realwar.app.ar.ArLinkMode
import com.realwar.app.ar.ArRoomSession
import com.realwar.app.ar.LobbyPlayerRow
import com.realwar.app.ar.arNearbyPermissions
import com.realwar.app.data.Weapons
import com.realwar.app.ui.components.EmberField
import com.realwar.app.ui.components.EmberSheet
import com.realwar.app.ui.components.EmberTopBar
import com.realwar.app.ui.components.FlatTag
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.components.RwBackdrop
import com.realwar.app.ui.components.WeaponThumb
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM
import com.realwar.core.net.LanBeaconListener
import com.realwar.core.net.LanRoom
import com.realwar.core.net.RoomCode
import com.realwar.core.net.UdpTransport
import kotlinx.coroutines.delay
import java.util.Locale

private fun copyRoomCode(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Real War Room", text))
}

private fun shareRoomInvite(context: Context, isFfa: Boolean, code: String) {
    val modeLabel = if (isFfa) "Free For All" else "Teams (2v2)"
    val body = "Join my Real War $modeLabel room!\n1. Join the same Wi-Fi/hotspot\n2. Choose $modeLabel -> JOIN\n3. Paste: $code"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share room invite")) }
}

private fun modeTitle(gameMode: String): String = if (gameMode == "FREE_FOR_ALL") "FREE FOR ALL" else "TEAMS 2V2"

/**
 * Pre-camera Host Setup screen opened by Choose Mode -> CREATE.
 * Shows ONLY host connection methods (Wi-Fi/Hotspot or Nearby), never opens the camera.
 */
@Composable
fun HostSetupScreen(
    graph: AppGraph,
    gameMode: String,
    session: ArRoomSession,
    onCreated: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val isFfa = gameMode == "FREE_FOR_ALL"
    val weapon = graph.settings.weapon
    val primaryIp = remember { UdpTransport.preferredLanIpv4().orEmpty() }
    // Friends on the same Wi-Fi / hotspot use the default port, so the room code is 6 digits.
    val port = UdpTransport.DEFAULT_PORT
    val hostCode = if (primaryIp.isNotEmpty()) RoomCode.encodeNumeric(primaryIp).orEmpty() else ""

    var selectedMode by remember { mutableStateOf(ArLinkMode.UDP_HOST) }
    var permNote by remember { mutableStateOf<String?>(null) }
    var errorNote by remember { mutableStateOf<String?>(null) }
    var copiedAtMs by remember { mutableLongStateOf(0L) }
    val showCopied = copiedAtMs > 0L && (SystemClock.uptimeMillis() - copiedAtMs) < 2200L
    LaunchedEffect(copiedAtMs) { if (copiedAtMs > 0L) { delay(2300L); copiedAtMs = 0L } }

    fun createNow(mode: ArLinkMode) {
        errorNote = null
        val ok = session.start(mode = mode, selectedGameMode = gameMode, port = port, hostCodeForUi = hostCode)
        if (ok) {
            graph.sound.uiTap()
            onCreated()
        } else {
            errorNote = session.state.value.error ?: "Failed to create room."
        }
    }

    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.all { it }) {
            permNote = null
            createNow(ArLinkMode.NEARBY_HOST)
        } else {
            permNote = "Nearby needs Location + Bluetooth/Nearby Wi-Fi permissions (Android 12+)."
        }
    }

    BackHandler { graph.sound.uiTap(); onBack() }

    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            EmberTopBar(
                title = "Create Room",
                subtitle = modeTitle(gameMode),
                onBack = { graph.sound.uiTap(); onBack() },
            )
            Row(
                Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left: Host connection method
                Column(
                    Modifier.weight(1.45f).fillMaxHeight()
                        .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    FlatTag("CHOOSE HOST METHOD", Rw.Cyan)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MethodChoiceTile(
                            title = "WIFI / HOTSPOT",
                            subtitle = "Fastest · 6-digit room code",
                            selected = selectedMode == ArLinkMode.UDP_HOST,
                            modifier = Modifier.weight(1f),
                            onClick = { graph.sound.uiTap(); selectedMode = ArLinkMode.UDP_HOST; permNote = null; errorNote = null },
                        )
                        MethodChoiceTile(
                            title = "NEARBY",
                            subtitle = "Bluetooth · no IP needed",
                            selected = selectedMode == ArLinkMode.NEARBY_HOST,
                            modifier = Modifier.weight(1f),
                            onClick = { graph.sound.uiTap(); selectedMode = ArLinkMode.NEARBY_HOST; permNote = null; errorNote = null },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (selectedMode == ArLinkMode.UDP_HOST) {
                        Column(
                            Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.Line, RwCutSmall)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    FlatTag("ROOM CODE", Rw.Muted)
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        hostCode.ifEmpty { "Enable Wi-Fi or Hotspot" },
                                        style = MonoM.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
                                        color = if (hostCode.isEmpty()) Rw.Amber else Rw.Cyan,
                                        maxLines = 1,
                                    )
                                }
                                if (hostCode.isNotEmpty()) {
                                    SmallActionChip(
                                        label = if (showCopied) "COPIED" else "COPY",
                                        accent = if (showCopied) Rw.Success else Rw.Line,
                                        textColor = if (showCopied) Rw.Success else Rw.Text,
                                    ) {
                                        copyRoomCode(context, hostCode)
                                        copiedAtMs = SystemClock.uptimeMillis()
                                        graph.sound.uiTap()
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    SmallActionChip("SHARE", Rw.Line, Rw.Text) {
                                        shareRoomInvite(context, isFfa, hostCode)
                                        graph.sound.uiTap()
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        StepLine("1", "Use Phone Hotspot (or same Wi-Fi) on both phones.")
                        StepLine("2", "Friends on your Wi-Fi see your room and tap it, or type this code.")
                        StepLine("3", "Note: campus/public Wi-Fi often blocks local games.")
                    } else {
                        Column(
                            Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.Line, RwCutSmall)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            FlatTag("NO WI-FI OR IP REQUIRED", Rw.Cyan)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Bluetooth + Wi-Fi Direct. Friends tap Join -> Nearby Join to connect.",
                                style = BodyS.copy(fontSize = 12.5.sp), color = Rw.TextSoft,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        StepLine("1", "Turn on Bluetooth and Location on all phones.")
                        StepLine("2", "Tap Create Nearby and allow connection permissions.")
                        StepLine("3", "Wait inside the lobby until friends press Ready.")
                    }
                    permNote?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = BodyS.copy(fontSize = 12.sp), color = Rw.Amber)
                    }
                    errorNote?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = BodyS.copy(fontSize = 12.sp), color = Rw.Danger)
                    }
                }

                // Right: Match summary & Create CTA
                Column(
                    Modifier.weight(0.95f).fillMaxHeight()
                        .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        FlatTag("MATCH RULES", Rw.Signal)
                        Spacer(Modifier.height(4.dp))
                        Text(modeTitle(gameMode), style = DisplayL.copy(fontSize = 30.sp, lineHeight = 31.sp), color = Rw.Text)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (isFfa) "Every player for themselves · First to 15 kills · 5 min · Up to 8 players"
                            else "2 squads (Alpha vs Bravo) · First to 25 kills · 5 min · Up to 8 players",
                            style = BodyS.copy(fontSize = 13.sp), color = Rw.TextSoft,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.LineSoft, RwCutSmall)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeaponThumb(weapon.id, Modifier.width(86.dp).height(42.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                FlatTag("YOUR LOADOUT", Rw.Muted)
                                Text(weapon.name, style = TitleM.copy(fontSize = 16.sp), color = Rw.Text)
                                Text("DMG ${weapon.damage} · MAG ${weapon.magSize}", style = MonoM.copy(fontSize = 11.5.sp), color = Rw.Cyan)
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Tip: use Hotspot on one phone, or Nearby if Wi-Fi blocks joining.",
                            style = BodyS.copy(fontSize = 11.5.sp), color = Rw.Muted,
                        )
                        MinButton(
                            text = if (selectedMode == ArLinkMode.UDP_HOST) "Create Room" else "Create Nearby",
                            onClick = {
                                if (selectedMode == ArLinkMode.NEARBY_HOST) {
                                    val perms = arNearbyPermissions()
                                    val missing = perms.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                                    if (missing.isEmpty()) createNow(ArLinkMode.NEARBY_HOST)
                                    else nearbyLauncher.launch(missing.toTypedArray())
                                } else {
                                    createNow(ArLinkMode.UDP_HOST)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            kind = MinButtonKind.PRIMARY,
                            height = 48.dp,
                            fontSize = 19,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pre-camera Join Setup screen opened by Choose Mode -> JOIN.
 * Shows ONLY join options (Wi-Fi/Hotspot IP+Paste or Nearby Join) — no host controls mixed in.
 */
@Composable
fun JoinSetupScreen(
    graph: AppGraph,
    gameMode: String,
    session: ArRoomSession,
    onJoined: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val weapon = graph.settings.weapon
    var selectedMode by remember { mutableStateOf(ArLinkMode.UDP_CLIENT) }
    var hostAddress by remember { mutableStateOf(graph.settings.lastHostAddress) }
    var portText by remember { mutableStateOf(graph.settings.hostPort.toString()) }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }
    var permNote by remember { mutableStateOf<String?>(null) }
    var errorNote by remember { mutableStateOf<String?>(null) }

    fun applyPastedHost(raw: String) {
        val trimmed = raw.trim()
        Regex("""\b(\d{3})\s?(\d{3})\b""").find(trimmed)?.takeIf { !trimmed.contains('.') }?.let { m ->
            hostAddress = "${m.groupValues[1]} ${m.groupValues[2]}"
            pasteFeedback = "Pasted room code $hostAddress"
            errorNote = null
            return
        }
        val match = Regex("""(\d{1,3}(?:\.\d{1,3}){3})(?::(\d{2,5}))?""").find(trimmed)
        if (match != null) {
            hostAddress = match.groupValues[1]
            val p = match.groupValues[2]
            if (p.isNotEmpty()) portText = p
            pasteFeedback = "Pasted ${match.groupValues[1]}" + if (p.isNotEmpty()) ":$p" else ""
            errorNote = null
        } else {
            hostAddress = trimmed.take(40)
            pasteFeedback = "No room code found. It is 6 digits, like 018 068"
        }
    }

    // Rooms announced on this Wi-Fi / hotspot: tap one to join without typing.
    var foundRooms by remember { mutableStateOf<List<LanRoom>>(emptyList()) }
    DisposableEffect(selectedMode) {
        var lock: android.net.wifi.WifiManager.MulticastLock? = null
        var listener: LanBeaconListener? = null
        if (selectedMode == ArLinkMode.UDP_CLIENT) {
            runCatching {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                lock = wm?.createMulticastLock("RealWar:joinScan")?.apply { setReferenceCounted(false); acquire() }
            }
            val l = LanBeaconListener { rooms -> android.os.Handler(android.os.Looper.getMainLooper()).post { foundRooms = rooms } }
            if (l.start()) listener = l
        }
        onDispose {
            listener?.stop()
            runCatching { if (lock?.isHeld == true) lock?.release() }
            foundRooms = emptyList()
        }
    }

    fun joinNow(mode: ArLinkMode) {
        errorNote = null
        val p = portText.toIntOrNull()?.coerceIn(1024, 65000) ?: 47800
        if (mode == ArLinkMode.UDP_CLIENT) {
            graph.settings.lastHostAddress = hostAddress.trim()
            graph.settings.hostPort = p
        }
        val ok = session.start(mode = mode, selectedGameMode = gameMode, hostAddress = hostAddress.trim(), port = p)
        if (ok) {
            graph.sound.uiTap()
            onJoined()
        } else {
            errorNote = session.state.value.error ?: "Could not connect to room."
        }
    }

    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.all { it }) {
            permNote = null
            joinNow(ArLinkMode.NEARBY_CLIENT)
        } else {
            permNote = "Nearby Join needs Location + Bluetooth/Nearby Wi-Fi permissions (Android 12+)."
        }
    }

    BackHandler { graph.sound.uiTap(); onBack() }

    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            EmberTopBar(
                title = "Join Room",
                subtitle = modeTitle(gameMode),
                onBack = { graph.sound.uiTap(); onBack() },
            )
            Row(
                Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left: Join connection method (ONLY join options)
                Column(
                    Modifier.weight(1.45f).fillMaxHeight()
                        .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    FlatTag("CHOOSE JOIN METHOD", Rw.Cyan)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MethodChoiceTile(
                            title = "WIFI / HOTSPOT",
                            subtitle = "Tap a room or type its code",
                            selected = selectedMode == ArLinkMode.UDP_CLIENT,
                            modifier = Modifier.weight(1f),
                            onClick = { graph.sound.uiTap(); selectedMode = ArLinkMode.UDP_CLIENT; permNote = null; errorNote = null },
                        )
                        MethodChoiceTile(
                            title = "NEARBY JOIN",
                            subtitle = "Auto-discover nearby host",
                            selected = selectedMode == ArLinkMode.NEARBY_CLIENT,
                            modifier = Modifier.weight(1f),
                            onClick = { graph.sound.uiTap(); selectedMode = ArLinkMode.NEARBY_CLIENT; permNote = null; errorNote = null },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (selectedMode == ArLinkMode.UDP_CLIENT) {
                        if (foundRooms.isEmpty()) {
                            FlatTag("LOOKING FOR ROOMS ON THIS WI-FI…", Rw.Muted)
                        } else {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                foundRooms.forEach { room ->
                                    val joinable = !room.isFull && room.phase != "PLAYING"
                                    MinButton(
                                        "JOIN ${room.hostName}  ${room.players}/${room.maxPlayers}" + (if (room.phase == "PLAYING") "  LIVE" else ""),
                                        {
                                            if (joinable) {
                                                hostAddress = room.roomCode ?: room.address
                                                portText = room.port.toString()
                                                joinNow(ArLinkMode.UDP_CLIENT)
                                            }
                                        },
                                        kind = if (joinable) MinButtonKind.PRIMARY else MinButtonKind.GHOST, height = 34.dp, fontSize = 14,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FlatTag("OR TYPE THE ROOM CODE", Rw.Muted)
                        Spacer(Modifier.height(5.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmberField(
                                value = hostAddress,
                                onChange = { raw ->
                                    if (raw.contains(":")) applyPastedHost(raw)
                                    else hostAddress = raw.trim().take(40)
                                },
                                modifier = Modifier.weight(1f),
                                placeholder = "6-digit room code",
                                textSize = 15,
                            )
                            SmallActionChip("PASTE", Rw.Line, Rw.Text, verticalPad = 12) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                if (clip.isNotBlank()) applyPastedHost(clip) else pasteFeedback = "Clipboard is empty"
                                graph.sound.uiTap()
                            }
                            EmberField(
                                value = portText,
                                onChange = { portText = it.filter(Char::isDigit).take(5) },
                                modifier = Modifier.width(86.dp),
                                placeholder = "47800",
                                textSize = 15,
                            )
                        }
                        pasteFeedback?.let {
                            Spacer(Modifier.height(4.dp))
                            FlatTag(it, Rw.Cyan)
                        }
                        Spacer(Modifier.height(10.dp))
                        StepLine("1", "Connect to host's Hotspot (or same Wi-Fi).")
                        StepLine("2", "Tap your friend's room above, or type their 6-digit code.")
                        StepLine("3", "If Wi-Fi fails, switch to Nearby Join above.")
                    } else {
                        Column(
                            Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.Line, RwCutSmall)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            FlatTag("AUTO-DISCOVER HOST", Rw.Cyan)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Bluetooth + Wi-Fi Direct auto-connect. No IP typing needed.",
                                style = BodyS.copy(fontSize = 12.5.sp), color = Rw.TextSoft,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        StepLine("1", "Make sure the host tapped Create -> Nearby.")
                        StepLine("2", "Turn on Bluetooth & Location, then tap Join Nearby.")
                        StepLine("3", "Once inside the lobby, tap Ready to signal the host.")
                    }
                    permNote?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = BodyS.copy(fontSize = 12.sp), color = Rw.Amber)
                    }
                    errorNote?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = BodyS.copy(fontSize = 12.sp), color = Rw.Danger)
                    }
                }

                // Right: Loadout & Join CTA
                Column(
                    Modifier.weight(0.95f).fillMaxHeight()
                        .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        FlatTag("JOINING AS", Rw.Signal)
                        Spacer(Modifier.height(4.dp))
                        Text(graph.settings.callsign.ifBlank { "PLAYER" }, style = DisplayL.copy(fontSize = 30.sp, lineHeight = 31.sp), color = Rw.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text("Host controls the final mode and starts the AR match.", style = BodyS.copy(fontSize = 13.sp), color = Rw.TextSoft)
                        Spacer(Modifier.height(14.dp))
                        Row(
                            Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.LineSoft, RwCutSmall)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeaponThumb(weapon.id, Modifier.width(86.dp).height(42.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                FlatTag("EQUIPPED", Rw.Muted)
                                Text(weapon.name, style = TitleM.copy(fontSize = 16.sp), color = Rw.Text)
                                Text("DMG ${weapon.damage} · MAG ${weapon.magSize}", style = MonoM.copy(fontSize = 11.5.sp), color = Rw.Cyan)
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Camera stays off until the host starts the AR match.",
                            style = BodyS.copy(fontSize = 11.5.sp), color = Rw.Muted,
                        )
                        MinButton(
                            text = if (selectedMode == ArLinkMode.UDP_CLIENT) "Join Room" else "Join Nearby",
                            onClick = {
                                if (selectedMode == ArLinkMode.NEARBY_CLIENT) {
                                    val perms = arNearbyPermissions()
                                    val missing = perms.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                                    if (missing.isEmpty()) joinNow(ArLinkMode.NEARBY_CLIENT)
                                    else nearbyLauncher.launch(missing.toTypedArray())
                                } else {
                                    joinNow(ArLinkMode.UDP_CLIENT)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            kind = MinButtonKind.PRIMARY,
                            height = 48.dp,
                            fontSize = 19,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pre-camera Room Lobby (Light Wars style): live player slots, weapon & team badges,
 * READY / NOT READY state sync, room code copy/share, and Host "Start AR Match".
 */
@Composable
fun RoomLobbyScreen(
    graph: AppGraph,
    session: ArRoomSession,
    onEnterAr: (String) -> Unit,
    onLeave: () -> Unit,
) {
    val context = LocalContext.current
    val state by session.state.collectAsState()
    val isFfa = state.gameMode == "FREE_FOR_ALL"
    var leaveConfirm by remember { mutableStateOf(false) }
    var copiedAtMs by remember { mutableLongStateOf(0L) }
    val showCopied = copiedAtMs > 0L && (SystemClock.uptimeMillis() - copiedAtMs) < 2200L
    LaunchedEffect(copiedAtMs) { if (copiedAtMs > 0L) { delay(2300L); copiedAtMs = 0L } }

    // Transition host and all connected clients into AR when the host launches.
    LaunchedEffect(state.enterAr) {
        if (state.enterAr) {
            onEnterAr(state.gameMode)
        }
    }

    BackHandler { if (leaveConfirm) { session.stop(); onLeave() } else leaveConfirm = true }

    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            EmberTopBar(
                title = if (isFfa) "FFA Lobby" else "Teams Lobby",
                subtitle = if (state.isHost) "Host · ${state.players.size}/8 players" else if (state.synced) "Connected" else "Connecting…",
                onBack = { graph.sound.uiTap(); leaveConfirm = true },
                trailing = {
                    if (state.isHost && state.hostCode.isNotEmpty() && state.linkMode?.nearby == false) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(state.hostCode, style = MonoM.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = Rw.Cyan)
                            SmallActionChip(
                                label = if (showCopied) "COPIED" else "COPY",
                                accent = if (showCopied) Rw.Success else Rw.Line,
                                textColor = if (showCopied) Rw.Success else Rw.Text,
                            ) {
                                copyRoomCode(context, state.hostCode)
                                copiedAtMs = SystemClock.uptimeMillis()
                                graph.sound.uiTap()
                            }
                            SmallActionChip("SHARE", Rw.Line, Rw.Text) {
                                shareRoomInvite(context, isFfa, state.hostCode)
                                graph.sound.uiTap()
                            }
                        }
                    } else if (state.linkMode?.nearby == true) {
                        FlatTag("NEARBY LINK", Rw.Cyan)
                    } else {
                        FlatTag(if (state.synced) "LINKED" else "CONNECTING…", if (state.synced) Rw.Success else Rw.Amber)
                    }
                },
            )
            Row(
                Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left: Live Player Roster
                Column(
                    Modifier.weight(1.45f).fillMaxHeight()
                        .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FlatTag("SQUAD ROSTER  ·  ${state.players.size} / 8", Rw.Text)
                        Spacer(Modifier.weight(1f))
                        if (!isFfa && state.isHost) {
                            FlatTag("TAP TEAM TO SWAP", Rw.Muted)
                        } else {
                            FlatTag("${state.readyCount}/${state.players.size} READY", if (state.allReady) Rw.Success else Rw.Amber)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (state.players.isEmpty()) {
                            EmptyLobbySlot(
                                if (state.isHost) "Opening room…" else (state.statusMessage ?: "Connecting to host…"),
                            )
                        } else {
                            state.players.forEach { p ->
                                LobbyRosterRow(
                                    player = p,
                                    isFfa = isFfa,
                                    canSwapTeam = !isFfa && state.isHost,
                                    onSwapTeam = { session.setTeam(p.id, if (p.team == 0) 1 else 0) },
                                )
                            }
                            if (state.players.size < 4) {
                                val openSlots = (4 - state.players.size).coerceAtMost(2)
                                repeat(openSlots) {
                                    EmptyLobbySlot("Waiting for player…")
                                }
                            }
                        }
                    }
                    state.error?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = BodyS.copy(fontSize = 12.sp), color = Rw.Danger, maxLines = 2)
                    }
                }

                // Right: Ready & Start controls
                Column(
                    Modifier.weight(0.95f).fillMaxHeight()
                        .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        FlatTag("MATCH STATUS", Rw.Signal)
                        Spacer(Modifier.height(2.dp))
                        Text(modeTitle(state.gameMode), style = DisplayL.copy(fontSize = 26.sp, lineHeight = 28.sp), color = Rw.Text)
                        Text(
                            if (isFfa) "First to 15 eliminations · 5:00" else "Alpha vs Bravo · First to 25 · 5:00",
                            style = BodyS.copy(fontSize = 12.sp), color = Rw.TextSoft,
                        )
                        Spacer(Modifier.height(10.dp))
                        LobbyInfoRow(
                            "LINK",
                            if (state.linkMode?.nearby == true) "Nearby (BT / Wi-Fi)" else "Wi-Fi / Hotspot",
                            if (state.synced) Rw.Cyan else Rw.Amber,
                        )
                        LobbyInfoRow(
                            "PING",
                            state.clock?.let { if (state.isHost) "HOST" else String.format(Locale.US, "%.0f ms", it.lastRttMs) } ?: "—",
                            Rw.Text,
                        )
                        LobbyInfoRow("READY", "${state.readyCount} / ${state.players.size}", if (state.allReady) Rw.Success else Rw.Amber)
                        if (state.isHost && state.connectedClients == 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Waiting for friends to join this room.",
                                style = BodyS.copy(fontSize = 11.5.sp), color = Rw.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (state.isHost) {
                            val canStart = state.connectedClients >= 1
                            val label = when {
                                !canStart -> "Waiting for Players"
                                state.allReady -> "Start AR Match"
                                else -> "Start AR (${state.readyCount}/${state.players.size})"
                            }
                            MinButton(
                                text = label,
                                onClick = { graph.sound.uiTap(); session.hostLaunchAr() },
                                modifier = Modifier.fillMaxWidth(),
                                kind = MinButtonKind.PRIMARY,
                                enabled = canStart,
                                height = 44.dp,
                                fontSize = 17,
                            )
                            MinButton(
                                text = "Close Room",
                                onClick = { graph.sound.uiTap(); leaveConfirm = true },
                                modifier = Modifier.fillMaxWidth(),
                                kind = MinButtonKind.GHOST,
                                height = 34.dp,
                                fontSize = 14,
                            )
                        } else {
                            MinButton(
                                text = if (state.selfReady) "Ready  ✓" else "Tap When Ready",
                                onClick = { session.toggleReady() },
                                modifier = Modifier.fillMaxWidth(),
                                kind = if (state.selfReady) MinButtonKind.GHOST else MinButtonKind.PRIMARY,
                                enabled = state.synced,
                                height = 44.dp,
                                fontSize = 17,
                            )
                            MinButton(
                                text = "Leave Room",
                                onClick = { graph.sound.uiTap(); leaveConfirm = true },
                                modifier = Modifier.fillMaxWidth(),
                                kind = MinButtonKind.GHOST,
                                height = 34.dp,
                                fontSize = 14,
                            )
                        }
                    }
                }
            }
        }

        if (leaveConfirm) {
            EmberSheet(Modifier.width(420.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (state.isHost) "CLOSE THIS ROOM?" else "LEAVE THIS ROOM?", style = DisplayL.copy(fontSize = 26.sp), color = Rw.Text)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (state.isHost) "Connected players will be returned to their lobby."
                        else "You can rejoin anytime with the same room code.",
                        style = BodyS.copy(fontSize = 13.sp), color = Rw.Muted, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MinButton("Stay", { leaveConfirm = false }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 42.dp, fontSize = 16)
                        MinButton(
                            if (state.isHost) "Close" else "Leave",
                            { graph.sound.uiTap(); leaveConfirm = false; session.stop(); onLeave() },
                            Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.DANGER, height = 42.dp, fontSize = 16,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MethodChoiceTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RwCutSmall)
            .background(if (selected) Rw.PanelHigh else Rw.Ink2)
            .border(if (selected) 2.dp else 1.dp, if (selected) Rw.Signal else Rw.LineSoft, RwCutSmall)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(title, style = DisplayL.copy(fontSize = 20.sp, lineHeight = 22.sp), color = if (selected) Rw.Text else Rw.TextSoft, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = BodyS.copy(fontSize = 11.5.sp), color = if (selected) Rw.Cyan else Rw.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StepLine(number: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(18.dp).clip(CircleShape).background(Rw.Signal.copy(alpha = 0.22f)).border(1.dp, Rw.Signal, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = MicroTech.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = Rw.Signal)
        }
        Spacer(Modifier.width(8.dp))
        Text(text, style = BodyS.copy(fontSize = 12.sp, lineHeight = 14.sp), color = Rw.TextSoft, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    accent: Color,
    textColor: Color,
    verticalPad: Int = 5,
    onClick: () -> Unit,
) {
    Text(
        label,
        style = MicroTech.copy(fontWeight = FontWeight.Bold),
        color = textColor,
        modifier = Modifier
            .clip(RwCutSmall)
            .background(Rw.PanelHigh)
            .border(1.dp, accent, RwCutSmall)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = verticalPad.dp),
    )
}

@Composable
private fun LobbyRosterRow(
    player: LobbyPlayerRow,
    isFfa: Boolean,
    canSwapTeam: Boolean,
    onSwapTeam: () -> Unit,
) {
    val dotColor = if (isFfa) Rw.Signal else if (player.team == 0) Rw.TeamAlpha else Rw.TeamBravo
    Row(
        Modifier.fillMaxWidth()
            .clip(RwCutSmall)
            .background(if (player.isSelf) Rw.PanelHigh else Rw.Ink2)
            .border(1.dp, if (player.isSelf) Rw.Cyan.copy(alpha = 0.6f) else Rw.LineSoft, RwCutSmall)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    player.name + if (player.isSelf) " (YOU)" else "",
                    style = TitleM.copy(fontSize = 15.sp),
                    color = Rw.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (player.isHost) FlatTag("HOST", Rw.Signal)
            }
            Text("#${player.id}  ·  ${player.weaponName}", style = MonoM.copy(fontSize = 11.sp), color = Rw.Muted, maxLines = 1)
        }
        if (!isFfa) {
            val teamLabel = if (player.team == 0) "ALPHA" else "BRAVO"
            Text(
                teamLabel,
                style = MicroTech.copy(fontWeight = FontWeight.Bold),
                color = dotColor,
                modifier = Modifier
                    .clip(RwCutSmall)
                    .background(dotColor.copy(alpha = 0.14f))
                    .border(1.dp, dotColor.copy(alpha = 0.65f), RwCutSmall)
                    .then(if (canSwapTeam) Modifier.clickable(onClick = onSwapTeam) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(8.dp))
        } else {
            FlatTag("FFA", Rw.Signal)
            Spacer(Modifier.width(8.dp))
        }
        val statusText = when {
            !player.linked -> "LINKING"
            player.ready -> "READY"
            else -> "NOT READY"
        }
        val statusColor = when {
            !player.linked -> Rw.Cyan
            player.ready -> Rw.Success
            else -> Rw.Amber
        }
        Text(
            statusText,
            style = MicroTech.copy(fontWeight = FontWeight.Bold),
            color = statusColor,
            modifier = Modifier
                .clip(RwCutSmall)
                .background(statusColor.copy(alpha = 0.16f))
                .border(1.dp, statusColor.copy(alpha = 0.7f), RwCutSmall)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun EmptyLobbySlot(text: String) {
    Box(
        Modifier.fillMaxWidth()
            .clip(RwCutSmall)
            .background(Rw.Ink2.copy(alpha = 0.45f))
            .border(1.dp, Rw.LineSoft.copy(alpha = 0.6f), RwCutSmall)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Text(text, style = BodyS.copy(fontSize = 12.5.sp), color = Rw.Muted)
    }
}

@Composable
private fun LobbyInfoRow(label: String, value: String, valueColor: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MicroTech, color = Rw.Muted, modifier = Modifier.width(56.dp))
        Text(value, style = MonoM.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold), color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
