package com.realwar.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.ar.core.ArCoreApk
import com.realwar.app.AppGraph
import com.realwar.app.ar.ArController
import com.realwar.app.ar.ArGameSnapshot
import com.realwar.app.ar.ArFoundRoom
import com.realwar.app.ar.ArLinkMode
import com.realwar.app.ar.ArMarkerKind
import com.realwar.app.ar.ArPlayerUi
import com.realwar.app.ar.ArRoomSession
import com.realwar.app.ar.ArUiState
import com.realwar.app.ar.arNearbyPermissions
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.EmberField
import com.realwar.app.ui.components.EmberSheet
import com.realwar.app.ui.components.EmberTabs
import com.realwar.app.ui.components.EmberTopBar
import com.realwar.app.ui.components.FlatTag
import com.realwar.app.ui.components.GhostIconButton
import com.realwar.app.ui.components.Hairline
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.components.RwSheet

import com.realwar.app.data.Weapons
import com.realwar.app.ui.components.LwButton
import com.realwar.app.ui.components.LwSquareButton
import com.realwar.app.ui.components.CornerBrackets
import com.realwar.app.ui.components.GlassPanel
import com.realwar.app.ui.components.MicroLabel
import com.realwar.app.ui.components.PulseDot
import com.realwar.app.ui.components.WeaponThumb
import com.realwar.app.ui.gl.WeaponViewmodel3D
import com.realwar.app.ui.gl.weaponAccent
import com.realwar.app.ui.gl.weaponAdsAnchor
import com.realwar.app.ui.gl.weaponEquipMs
import com.realwar.app.ui.gl.weaponModelAsset
import com.realwar.app.ui.components.MonoBadge
import com.realwar.app.ui.components.Panel
import com.realwar.app.ui.components.PrimaryButton
import com.realwar.app.ui.components.RwBackdrop
import com.realwar.app.ui.components.RwTopBar
import com.realwar.app.ui.components.ScanBar
import com.realwar.app.ui.components.SecondaryButton
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.components.Tag
import com.realwar.app.ui.theme.BodyM
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.Chakra
import com.realwar.app.ui.theme.DisplayXL
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.TitleM
import com.realwar.app.ui.theme.MonoL
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.core.game.GamePhase
import com.realwar.core.net.UdpTransport
import com.realwar.core.net.RoomCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ceil

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun ArScreen(
    graph: AppGraph,
    initialGameMode: String = "TEAM_DEATHMATCH",
    preferHost: Boolean = true,
    session: ArRoomSession? = null,
    onBackToLobby: (() -> Unit)? = null,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    var cameraGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var cameraAsked by remember { mutableStateOf(false) }
    var gate by remember { mutableStateOf("CHECKING") } // CHECKING, READY, NEEDS_INSTALL, UNSUPPORTED, ERROR
    var gateMessage by remember { mutableStateOf("") }
    var recheck by remember { mutableIntStateOf(0) }
    var lifecycleResumeTick by remember { mutableIntStateOf(0) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraAsked = true
        cameraGranted = granted
    }

    // Re-check ARCore availability whenever the user returns to the app (e.g. after installing ARCore).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) lifecycleResumeTick++ }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(cameraGranted, recheck, lifecycleResumeTick) {
        if (!cameraGranted) return@LaunchedEffect
        // Never tear down / re-check an already-running AR session on ON_RESUME (that would destroy
        // the live controller, room and match). Re-check only while the gate is not READY.
        if (gate == "READY") return@LaunchedEffect
        gate = "CHECKING"
        val avail = withContext(Dispatchers.IO) {
            runCatching { ArCoreApk.getInstance().checkAvailability(context) }.getOrElse { ArCoreApk.Availability.UNKNOWN_ERROR }
        }
        when {
            avail == ArCoreApk.Availability.SUPPORTED_INSTALLED -> { gate = "READY"; gateMessage = "" }
            avail == ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED || avail == ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> {
                val act = activity
                if (act != null) {
                    val status = runCatching { ArCoreApk.getInstance().requestInstall(act, true) }.getOrNull()
                    if (status?.name == "INSTALLED") { gate = "READY"; gateMessage = "" }
                    else { gate = "NEEDS_INSTALL"; gateMessage = "Google Play Services for AR is required. Install or update it, then return and press Re-check." }
                } else { gate = "NEEDS_INSTALL"; gateMessage = "Google Play Services for AR is required on this phone." }
            }
            avail.isTransient || avail == ArCoreApk.Availability.UNKNOWN_CHECKING -> {
                gate = "CHECKING"; gateMessage = "Waiting for ARCore availability check…"
                delay(700); recheck++
            }
            else -> {
                gate = "UNSUPPORTED"
                gateMessage = "This phone is not ARCore-certified (availability: ${avail.name}). AR matches need ARCore; Solo Training, Network Lab and Device Check still work."
            }
        }
    }

    when {
        !cameraGranted -> {
            BackHandler { graph.sound.uiTap(); onExit() }
            RwBackdrop {
                Column(Modifier.fillMaxSize()) {
                    EmberTopBar("AR Match", subtitle = "Camera permission", onBack = { graph.sound.uiTap(); onExit() })
                    Box(Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 24.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                        Row(
                            Modifier.fillMaxWidth(0.9f).clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut).padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Column(Modifier.weight(1.3f)) {
                                FlatTag("OPTICAL SENSOR REQUIRED", Rw.Signal)
                                Spacer(Modifier.height(4.dp))
                                Text("CAMERA ACCESS", style = DisplayL.copy(fontSize = 28.sp), color = Rw.Text)
                                Spacer(Modifier.height(6.dp))
                                Text("Real War uses the back camera for ARCore tracking, poster calibration, person-detection veto and depth veto. Frames stay on-device and are never uploaded.", style = BodyS, color = Rw.TextSoft)
                                Spacer(Modifier.height(8.dp))
                                Text("Solo Training Sim runs offline without camera or ARCore.", style = BodyS.copy(fontSize = 12.5.sp), color = Rw.Muted)
                            }
                            Column(Modifier.weight(0.9f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                MinButton(
                                    if (cameraAsked) "Ask for camera again" else "Grant camera permission",
                                    { graph.sound.uiTap(); cameraLauncher.launch(Manifest.permission.CAMERA) },
                                    Modifier.fillMaxWidth(), kind = MinButtonKind.PRIMARY, height = 46.dp, fontSize = 17,
                                )
                                if (cameraAsked) {
                                    MinButton("Open app settings", {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                        context.startActivity(intent)
                                    }, Modifier.fillMaxWidth(), kind = MinButtonKind.GHOST, height = 42.dp, fontSize = 16)
                                }
                            }
                        }
                    }
                }
            }
        }
        gate != "READY" -> {
            BackHandler { graph.sound.uiTap(); onExit() }
            RwBackdrop {
                Column(Modifier.fillMaxSize()) {
                    EmberTopBar("AR Match", subtitle = "ARCore check", onBack = { graph.sound.uiTap(); onExit() })
                    Box(Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 24.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                        Row(
                            Modifier.fillMaxWidth(0.9f).clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut).padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Column(Modifier.weight(1.3f)) {
                                FlatTag(
                                    when (gate) { "CHECKING" -> "Checking"; "NEEDS_INSTALL" -> "ARCore not installed"; "UNSUPPORTED" -> "Tier T3"; else -> "ARCore error" },
                                    if (gate == "CHECKING") Rw.Amber else Rw.Danger,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    when (gate) {
                                        "CHECKING" -> "CHECKING ARCORE"
                                        "NEEDS_INSTALL" -> "INSTALL PLAY SERVICES FOR AR"
                                        "UNSUPPORTED" -> "THIS PHONE CANNOT SHOOT IN AR"
                                        else -> "AR SESSION UNAVAILABLE"
                                    },
                                    style = DisplayL.copy(fontSize = 25.sp, lineHeight = 27.sp), color = Rw.Text,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(gateMessage.ifBlank { "Checking camera hardware and Google Play Services for AR…" }, style = BodyS, color = Rw.TextSoft)
                                if (gate == "CHECKING") {
                                    Spacer(Modifier.height(10.dp))
                                    Box(Modifier.fillMaxWidth().height(3.dp).background(Rw.LineSoft)) {
                                        Box(Modifier.fillMaxWidth(0.45f).fillMaxHeight().background(Rw.Signal))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Run Device Check to view full M0 classification and export CSV/JSON.", style = BodyS.copy(fontSize = 12.5.sp), color = Rw.Muted)
                            }
                            Column(Modifier.weight(0.85f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                MinButton("Re-check ARCore", {
                                    graph.sound.uiTap()
                                    if (gate == "UNSUPPORTED") {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.ar.core"))
                                        runCatching { context.startActivity(intent) }
                                    } else recheck++
                                }, Modifier.fillMaxWidth(), kind = MinButtonKind.PRIMARY, height = 46.dp, fontSize = 18)
                                MinButton("Back to base", { graph.sound.uiTap(); onExit() }, Modifier.fillMaxWidth(), kind = MinButtonKind.GHOST, height = 42.dp, fontSize = 16)
                            }
                        }
                    }
                }
            }
        }
        else -> {
            val controller = remember { ArController(context, graph) }
            val state by controller.state.collectAsState()
            val owner = LocalLifecycleOwner.current
            DisposableEffect(owner, controller, session) {
                if (session != null) controller.attachRoomSession(session)
                val obs = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> controller.resume()
                        Lifecycle.Event.ON_PAUSE -> controller.pause()
                        else -> {}
                    }
                }
                owner.lifecycle.addObserver(obs)
                controller.resume()
                onDispose {
                    owner.lifecycle.removeObserver(obs)
                    controller.destroy()
                }
            }
            ArHud(
                graph = graph, controller = controller, state = state,
                initialGameMode = initialGameMode, preferHost = preferHost,
                onBackToLobby = onBackToLobby, onExit = onExit,
            )
        }
    }
}

@Composable
private fun ArHud(
    graph: AppGraph,
    controller: ArController,
    state: ArUiState,
    initialGameMode: String,
    preferHost: Boolean,
    onBackToLobby: (() -> Unit)? = null,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    var exitConfirm by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var paperChanged by remember { mutableStateOf(false) }
    var selectedLink by remember { mutableStateOf(if (preferHost) ArLinkMode.UDP_HOST else ArLinkMode.UDP_CLIENT) }
    var hostAddress by remember { mutableStateOf(graph.settings.lastHostAddress) }
    var portText by remember { mutableStateOf(graph.settings.hostPort.toString()) }
    var permNote by remember { mutableStateOf<String?>(null) }
    var pendingNearby by remember { mutableStateOf<ArLinkMode?>(null) }
    val gameMode = initialGameMode
    val isFfa = gameMode == "FREE_FOR_ALL"
    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val m = pendingNearby
        pendingNearby = null
        if (m != null) {
            if (grants.values.all { it }) {
                permNote = null
                controller.startRoom(m, hostAddress.trim(), portText.toIntOrNull()?.coerceIn(1024, 65000) ?: 47800)
            } else permNote = "Nearby Connections needs location + Bluetooth/Nearby Wi-Fi permissions (Android 12+)."
        }
    }
    // Listen for rooms on this Wi-Fi while the join tab is open and we are not in a room yet.
    DisposableEffect(selectedLink, state.roomActive) {
        if (selectedLink == ArLinkMode.UDP_CLIENT && !state.roomActive) controller.startLanScan() else controller.stopLanScan()
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { controller.stopLanScan() } }
    var matchSeqSeen by remember { mutableStateOf(-1) }
    var matchPhaseSeen by remember { mutableStateOf<GamePhase?>(null) }

    LaunchedEffect(state.matchRunning, state.game?.phase, state.game?.matchSequence) {
        val g = state.game ?: return@LaunchedEffect
        if (g.matchSequence != matchSeqSeen || g.phase != matchPhaseSeen) {
            if (g.phase == GamePhase.PLAYING && (g.matchSequence != matchSeqSeen || matchPhaseSeen != GamePhase.PLAYING)) graph.sound.matchStart()
            if (g.phase == GamePhase.ENDED && matchPhaseSeen != GamePhase.ENDED) graph.sound.matchEnd()
            matchSeqSeen = g.matchSequence
            matchPhaseSeen = g.phase
        }
    }
    LaunchedEffect(state.matchRunning) {
        if (!state.matchRunning) { matchPhaseSeen = null; matchSeqSeen = -1 }
    }
    BackHandler { if (exitConfirm) { controller.stopRoom(); onExit() } else exitConfirm = true }

    Box(Modifier.fillMaxSize().background(Rw.Ink)) {
        AndroidView(factory = { controller.glView }, modifier = Modifier.fillMaxSize())

        if (state.colorMode && !state.matchRunning) ArColorBanner(state)
        if (!state.calibrated && !state.colorMode) {
            Box(Modifier.fillMaxSize().background(Color(0x66050709)))
            ArAlignPrompt(state, onAlign = { graph.sound.uiTap(); controller.requestWallAlign() }, onHelp = { graph.sound.uiTap(); showGuide = true })
            val lowLight = state.trackingReason?.contains("light", ignoreCase = true) == true
            Column(
                Modifier.align(Alignment.Center).offset(y = (-54).dp).width(390.dp)
                    .clip(RwCut).background(RwSheet).border(1.dp, Rw.Line, RwCut)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("SET START SPOT", style = DisplayL.copy(fontSize = 24.sp, lineHeight = 25.sp), color = Rw.Text)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Stand beside your friend facing the same wall, then tap below. No poster needed.",
                    style = BodyS.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                    color = Rw.TextSoft,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MinButton(
                        text = "Set Spot & Play",
                        onClick = { controller.calibrateHere() },
                        modifier = Modifier.weight(1.45f),
                        kind = MinButtonKind.PRIMARY,
                        height = 42.dp,
                        fontSize = 16,
                    )
                    MinButton(
                        text = "Poster",
                        onClick = { graph.sound.uiTap(); showPosterGuide = true },
                        modifier = Modifier.weight(0.75f),
                        kind = MinButtonKind.GHOST,
                        height = 42.dp,
                        fontSize = 14,
                    )
                }
                if (lowLight) {
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TacticalIcon(IconKind.WARNING, Rw.Amber, size = 14.dp)
                        Text("Tip: turn on a light for better tracking.", style = BodyS.copy(fontSize = 11.5.sp), color = Rw.Amber)
                    }
                }
            } else {
                Text(
                    if (state.tracking == "TRACKING") "Camera ready" else "ARCore tracking: ${state.tracking}" + (state.trackingReason?.let { " (${it.lowercase()})" } ?: ""),
                    style = BodyS.copy(fontSize = 12.sp), color = Rw.TextSoft, maxLines = 1,
                    modifier = Modifier.align(Alignment.Center).offset(y = 110.dp).background(Color(0xCC0E2B57)).padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }

        if ((state.calibrated || state.colorMode) && state.game?.phase != GamePhase.ENDED) ArReticle(state, Modifier.fillMaxSize())

        // Damage flash
        val nowMs = SystemClock.uptimeMillis()
        val sinceDamage = nowMs - state.damageFlashAtMs
        if (state.damageFlashAtMs > 0 && sinceDamage in 0..500) {
            Box(Modifier.fillMaxSize().background(Rw.Pink.copy(alpha = (1f - sinceDamage / 500f) * 0.22f)))
            Box(Modifier.fillMaxSize().border(6.dp, Rw.Pink.copy(alpha = (1f - sinceDamage / 500f) * 0.8f)))
        }

        // ---------- Minimal top strip (telemetry stays behind DBG) ----------
        Column(Modifier.fillMaxWidth().displayCutoutPadding()) {
            Row(
                Modifier.fillMaxWidth().height(44.dp).padding(start = 8.dp, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GhostIconButton(IconKind.BACK, { graph.sound.uiTap(); exitConfirm = true }, size = 40.dp, backing = true)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (state.matchRunning) "AR MATCH" else if (isFfa) "FREE FOR ALL" else "TEAMS 2V2", style = DisplayL.copy(fontSize = 22.sp, lineHeight = 23.sp), color = Rw.Text, maxLines = 1)
                    val statusText = when {
                        state.phase == "INITIALIZING" -> "STARTING ARCORE…"
                        state.phase == "ERROR" -> "ARCORE ERROR"
                        state.matchRunning -> "MATCH LIVE"
                        state.colorMode && !state.roomActive -> "CAMERA HITS · HOST OR JOIN A GAME"
                        !state.calibrated && !state.colorMode -> "STEP 1 OF 2 · LINE UP (ALIGN HERE)"
                        state.roomActive -> if (state.isHost) "STEP 2 OF 2 · WAIT FOR FRIENDS, THEN START" else "STEP 2 OF 2 · WAITING FOR HOST"
                        else -> "STEP 2 OF 2 · HOST OR JOIN A GAME"
                    }
                    Text(statusText, style = MicroTech, color = if (state.phase == "ERROR") Rw.Danger else Rw.Muted, maxLines = 1)
                }
                if (state.calibrated || state.colorMode) {
                    Text(
                        if (state.resyncRequested) "ARMED…" else if (!state.calibrated) "ALIGN (MEDKITS)" else "RE-ALIGN", style = MicroTech, color = Rw.TextSoft,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                            graph.sound.uiTap()
                            if (state.calibrationAnchor == "wall_align" || state.calibrationAnchor == null) controller.requestWallAlign() else controller.requestResync()
                        }.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
                Text(
                    "HELP", style = MicroTech, color = Rw.Cyan,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { graph.sound.uiTap(); showGuide = true }.padding(horizontal = 10.dp, vertical = 10.dp),
                )
                Text(
                    if (graph.settings.debugOverlay) "DBG ON" else "DBG",
                    style = MicroTech, color = if (graph.settings.debugOverlay) Rw.Signal else Rw.Muted,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { graph.settings.debugOverlay = !graph.settings.debugOverlay }.padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
            if (state.phase == "ERROR") {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 2.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(RwSheet).padding(8.dp)) {
                    Text(state.error ?: "ARCore error", style = BodyS.copy(fontSize = 13.sp), color = Rw.Danger)
                }
            }
            if (graph.settings.debugOverlay) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoBadge("fps", String.format(Locale.US, "%.0f", state.fps), if (state.fps >= 24f) Rw.Text else Rw.Danger)
                    MonoBadge("track", if (state.tracking == "TRACKING") "OK" else state.tracking, if (state.tracking == "TRACKING") Rw.Text else Rw.Amber)
                    MonoBadge("depth", if (!state.depthSupported) "N/A" else if (state.depthAvailable) String.format(Locale.US, "%.1fm", state.depthMeters ?: 0f) else "WAIT", Rw.TextSoft)
                    MonoBadge("thermal", state.thermalLabel, if (state.cooling) Rw.Amber else Rw.TextSoft)
                    MonoBadge("det", if (graph.settings.detectorEnabled) "${state.detectorHz}Hz ${state.detectorPersons}p ${state.detectorLatencyMs?.let { String.format(Locale.US, "%.0f", it) } ?: "—"}ms" else "OFF", if (state.detectorError == null) Rw.TextSoft else Rw.Amber)
                    if (state.clock != null) MonoBadge("rtt", String.format(Locale.US, "%.1fms", state.clock.lastRttMs), Rw.TextSoft)
                    if (state.calibrated) MonoBadge("anchor", if (state.calibrationAnchor == "poster_far") "B" else "A", Rw.TextSoft)
                }
                Spacer(Modifier.height(3.dp))
                Box(Modifier.padding(horizontal = 12.dp)) { DebugPanel(state) }
            }
        }

        // ---------- Feed (left edge, plain lines) ----------
        Column(Modifier.align(Alignment.CenterStart).padding(start = 16.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            state.feed.takeLast(2).forEach { line ->
                Text(
                    line, style = BodyS.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 15.sp), color = Rw.Text, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x99080A0D)).padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }

        // ---------- Bottom: match HUD or lobby ----------
        if (state.matchRunning && state.game != null) {
            ArMatchHud(graph, controller, state, gameMode, onExit = { exitConfirm = true })
        } else {
            ArLobbyHud(
                graph, controller, state, gameMode, isFfa,
                selectedLink = selectedLink,
                onSelectLink = { selectedLink = it; permNote = null },
                hostAddress = hostAddress, onHostAddress = { hostAddress = it.trim().take(40) },
                portText = portText, onPortText = { portText = it.filter(Char::isDigit).take(5) },
                permNote = permNote,
                onStartUdp = { found ->
                    val p = portText.toIntOrNull()?.coerceIn(1024, 65000) ?: 47800
                    if (found != null) {
                        // Tapped a room heard on this Wi-Fi: no typing needed.
                        hostAddress = found.roomCode
                        graph.settings.lastHostAddress = found.roomCode
                        controller.startRoom(ArLinkMode.UDP_CLIENT, found.joinAddress, p)
                    } else {
                        graph.settings.lastHostAddress = hostAddress.trim(); graph.settings.hostPort = p
                        controller.startRoom(selectedLink, hostAddress.trim(), p)
                    }
                },
                onStartNearby = {
                    val perms = arNearbyPermissions()
                    val missing = perms.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                    if (missing.isEmpty()) controller.startRoom(selectedLink, hostAddress.trim(), portText.toIntOrNull() ?: 47800)
                    else { pendingNearby = selectedLink; nearbyLauncher.launch(missing.toTypedArray()) }
                },
                onBackToLobby = onBackToLobby,
                onExit = onExit,
            )
        }

        // Respawn banner
        if (state.matchRunning && state.game?.phase == GamePhase.PLAYING) {
            val self = state.game?.players?.firstOrNull { it.id == state.localId }
            if (self != null && !self.alive) {
                Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(10.dp)).background(RwSheet).padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SIGNAL LOST", style = DisplayL.copy(fontSize = 28.sp, lineHeight = 29.sp), color = Rw.Danger)
                        FlatTag("REDEPLOYING — HOLD YOUR POSITION", Rw.Muted)
                    }
                }
            }
        }

        if (state.matchRunning && state.game?.phase == GamePhase.ENDED) {
            ArMatchEndOverlay(state.game!!, state, graph, controller, gameMode, onLeave = { controller.stopRoom(); onExit() }, onBackToLobby = { controller.hostCloseMatch() })
        }

        if (paperChanged && !showGuide) {
            Text(
                "Paper size changed. Go back and open the game again to use it.",
                style = BodyS.copy(fontSize = 12.sp), color = Rw.Amber,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 52.dp).background(Color(0xEE0E2B57)).padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        if (showGuide) ArSetupGuide(graph, onClose = { showGuide = false }, onPaperChanged = { paperChanged = true })

        if (exitConfirm) {
            EmberSheet(Modifier.width(440.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (state.matchRunning) "LEAVE LIVE MATCH?" else if (onBackToLobby != null) "RETURN TO LOBBY?" else "LEAVE AR SESSION?",
                        style = DisplayL.copy(fontSize = 26.sp, lineHeight = 27.sp), color = Rw.Text,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (state.matchRunning) "Leaving aborts this phone's view of the match. The room closes if you are host. Session logs stay saved."
                        else if (onBackToLobby != null) "Your room connection stays active so you can check Ready status and relaunch AR anytime."
                        else "The AR session, camera and any open room will be closed. Logs stay on this phone.",
                        style = BodyS.copy(fontSize = 13.5.sp), color = Rw.Muted, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MinButton("Stay", { exitConfirm = false }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 17)
                        if (onBackToLobby != null && !state.matchRunning) {
                            MinButton("Lobby", { graph.sound.uiTap(); exitConfirm = false; onBackToLobby() }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 17)
                        }
                        MinButton("Leave", { graph.sound.uiTap(); controller.stopRoom(); onExit() }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.DANGER, height = 44.dp, fontSize = 17)
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugPanel(state: ArUiState) {
    Box(
        Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink.copy(alpha = 0.72f)).border(1.dp, Rw.LineSoft, RwCutSmall).padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("CPU ${state.cpuImage}  ·  INTR ${state.intrinsicsSource}  ·  TIME ${state.timestampSource}", style = LabelCaps, color = Rw.TextSoft, maxLines = 1, modifier = Modifier.weight(1f))
                Text("DEPTH ${state.depthMode} ${state.depthMeters?.let { String.format(Locale.US, "%.2fm", it) } ?: "—"} c=${state.depthConfidence?.let { String.format(Locale.US, "%.2f", it) } ?: "—"}", style = LabelCaps, color = Rw.Muted, maxLines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("THERMAL ${state.thermalStatus} ${state.thermalHeadroom?.let { String.format(Locale.US, "h=%.2f", it) } ?: "h=N/A"}  ·  GOV ${state.governorReason}", style = LabelCaps, color = Rw.Muted, maxLines = 1, modifier = Modifier.weight(1f))
                Text("DET ${state.detectorBackend.take(18)} · age ${state.detectorAgeMs ?: -1}ms  ·  FRAMES ${state.frameCount}", style = LabelCaps, color = Rw.Muted, maxLines = 1)
            }
            state.lastVetoSummary?.let { Text("LAST ${it.take(120)}", style = LabelCaps, color = Rw.Amber, maxLines = 1) }
        }
    }
}

@Composable
internal fun ArLobbyHud(
    graph: AppGraph, controller: ArController?, state: ArUiState, gameMode: String, isFfa: Boolean,
    selectedLink: ArLinkMode, onSelectLink: (ArLinkMode) -> Unit,
    hostAddress: String, onHostAddress: (String) -> Unit, portText: String, onPortText: (String) -> Unit,
    permNote: String?, onStartUdp: (ArFoundRoom?) -> Unit, onStartNearby: () -> Unit,
    onBackToLobby: (() -> Unit)? = null,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val weapon = graph.settings.weapon
    val localIps = remember { UdpTransport.localIpv4Addresses() }
    val primaryIp = localIps.firstOrNull().orEmpty()
    val cleanPort = portText.ifBlank { "47800" }
    val hostCode = if (primaryIp.isNotEmpty()) "$primaryIp:$cleanPort" else ""
    var copiedAtMs by remember { mutableLongStateOf(0L) }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Real War Room", text))
        copiedAtMs = SystemClock.uptimeMillis()
        graph.sound.uiTap()
    }
    fun shareInvite(code: String) {
        val modeLabel = if (isFfa) "Free For All" else "Teams (2v2)"
        val body = "Join my Real War $modeLabel room!\n1. Join the same Wi-Fi/hotspot\n2. Choose $modeLabel -> JOIN\n3. Paste: $code"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share room invite")) }
        graph.sound.uiTap()
    }
    fun applyPastedHost(raw: String) {
        val trimmed = raw.trim()
        val match = Regex("""(\d{1,3}(?:\.\d{1,3}){3})(?::(\d{2,5}))?""").find(trimmed)
        if (match != null) {
            onHostAddress(match.groupValues[1])
            val p = match.groupValues[2]
            if (p.isNotEmpty()) onPortText(p)
            pasteFeedback = "Pasted ${match.groupValues[1]}" + if (p.isNotEmpty()) ":$p" else ""
        } else {
            onHostAddress(trimmed.take(40))
            pasteFeedback = "No IPv4 found — paste e.g. 192.168.43.1:47800"
        }
    }
    val showCopied = copiedAtMs > 0L && (SystemClock.uptimeMillis() - copiedAtMs) < 2200L
    LaunchedEffect(copiedAtMs) {
        if (copiedAtMs > 0L) { delay(2300L); copiedAtMs = 0L }
    }

    Box(Modifier.fillMaxSize()) {
        if (state.calibrated || state.colorMode) {
            if (graph.settings.showGunInAr) WeaponThumb(weapon.id, Modifier.align(Alignment.BottomStart).padding(start = 504.dp, bottom = 18.dp).width(182.dp).height(84.dp).graphicsLayer { alpha = 0.92f })
            Box(Modifier.align(Alignment.BottomEnd).displayCutoutPadding().padding(end = 20.dp, bottom = 14.dp)) {
                val lobbyReady = state.phase == "ACTIVE" && state.tracking == "TRACKING" && (!state.roomActive || state.roomSynced)
                ArCircleFire(
                    enabled = lobbyReady,
                    progress = state.cooldownFraction,
                    ready = lobbyReady && state.cooldownFraction <= 0f,
                    size = 64,
                    onPress = { if (weapon.autoFire) controller?.setTriggerHeld(true) else controller?.fire() },
                    onRelease = { if (weapon.autoFire) controller?.setTriggerHeld(false) },
                )
            }
        }
        // Clear tactical multiplayer lobby sheet, bottom-left
        Column(
            Modifier.align(Alignment.BottomStart).displayCutoutPadding().padding(start = 16.dp, bottom = 10.dp).width(512.dp)
                .clip(RwCut).background(RwSheet).border(1.dp, Rw.Line, RwCut).padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (!state.roomActive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FlatTag(if (isFfa) "FREE FOR ALL  ·  EVERYONE VS EVERYONE" else "TEAMS  ·  ALPHA VS BRAVO", Rw.TextSoft)
                    Spacer(Modifier.weight(1f))
                    if (state.colorMode) FlatTag("CAMERA HITS ✓ NO LINE-UP", Rw.Success)
                    else FlatTag(if (state.calibrated) "ALIGNED ✓" else "STEP 1: ALIGN FIRST", if (state.calibrated) Rw.Success else Rw.Signal)
                }
                Spacer(Modifier.height(2.dp))
                val hosting = selectedLink.isHost
                val nearby = selectedLink.nearby
                fun pick(host: Boolean, nb: Boolean) = when {
                    host && nb -> ArLinkMode.NEARBY_HOST
                    host -> ArLinkMode.UDP_HOST
                    nb -> ArLinkMode.NEARBY_CLIENT
                    else -> ArLinkMode.UDP_CLIENT
                }
                EmberTabs(listOf("HOST GAME", "JOIN GAME"), if (hosting) 0 else 1, { onSelectLink(pick(it == 0, nearby)) })
                Spacer(Modifier.height(4.dp))
                when (selectedLink) {
                    ArLinkMode.UDP_HOST -> {
                        val ip = remember { UdpTransport.preferredLanIpv4() }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                val code = ip?.let { RoomCode.encodeNumeric(it) }
                                Text(
                                    if (code != null) "ROOM CODE  $code" else "Turn on Wi-Fi or your hotspot first",
                                    style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                                    color = if (code == null) Rw.Amber else Rw.Signal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                FlatTag("Friends on your Wi-Fi / hotspot see your room and tap it", Rw.Muted)
                            }
                            Spacer(Modifier.width(8.dp))
                            MinButton("Open Room", { graph.sound.uiTap(); onStartUdp(null) }, Modifier.width(150.dp), kind = MinButtonKind.PRIMARY, height = 40.dp, fontSize = 17)
                        }
                    }
                    ArLinkMode.UDP_CLIENT -> {
                        if (state.foundRooms.isEmpty()) {
                            FlatTag("LOOKING FOR ROOMS ON THIS WI-FI…  or type the 6-digit code", Rw.Muted)
                        } else {
                            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                                state.foundRooms.forEach { room ->
                                    val joinable = room.players < room.maxPlayers && room.phase != "PLAYING"
                                    MinButton(
                                        "JOIN ${room.hostName}  ${room.players}/${room.maxPlayers}" + (if (room.phase == "PLAYING") "  LIVE" else ""),
                                        { if (joinable) { graph.sound.uiTap(); onStartUdp(room) } },
                                        Modifier.padding(end = 6.dp),
                                        kind = if (joinable) MinButtonKind.PRIMARY else MinButtonKind.GHOST, height = 34.dp, fontSize = 14,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EmberField(hostAddress, onHostAddress, Modifier.weight(1f), placeholder = "6-digit room code", textSize = 14)
                            Spacer(Modifier.width(8.dp))
                            MinButton("Join", { graph.sound.uiTap(); onStartUdp(null) }, Modifier.width(120.dp), kind = MinButtonKind.GHOST, height = 40.dp, fontSize = 17)
                        }
                    }
                    ArLinkMode.NEARBY_HOST -> {
                        Text(
                            "No Wi-Fi or IP typing (uses Bluetooth + Wi-Fi Direct).",
                            style = BodyS.copy(fontSize = 11.5.sp), color = Rw.Cyan, maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (hosting) "No-Wi-Fi mode: phones connect directly over Bluetooth + Wi-Fi Direct. Friends pick JOIN GAME in this mode too."
                                else "No-Wi-Fi mode: joins the first host nearby that is also in this mode.",
                                style = BodyS.copy(fontSize = 12.5.sp), color = Rw.Muted, modifier = Modifier.weight(1f), maxLines = 2,
                            )
                            Spacer(Modifier.width(8.dp))
                            MinButton(if (hosting) "Open Room" else "Join", { graph.sound.uiTap(); onStartNearby() }, Modifier.width(130.dp), kind = MinButtonKind.PRIMARY, height = 40.dp, fontSize = 17)
                        }
                    }
                }
                Text(
                    if (nearby) "‹ Back to Wi-Fi mode" else "No Wi-Fi? Use direct phone-to-phone mode ›",
                    style = BodyS.copy(fontSize = 11.5.sp), color = Rw.Cyan,
                    modifier = Modifier.clickable { graph.sound.uiTap(); onSelectLink(pick(hosting, !nearby)) }.padding(vertical = 3.dp),
                )
                permNote?.let { Text(it, style = BodyS.copy(fontSize = 12.sp), color = Rw.Amber, maxLines = 1) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (state.roomSynced) Rw.Success else Rw.Amber))
                    Spacer(Modifier.width(6.dp))
                    FlatTag(
                        when { state.isHost -> "YOUR ROOM IS OPEN"; state.roomSynced -> "CONNECTED TO HOST"; else -> "CONNECTING…" },
                        if (state.roomSynced || state.isHost) Rw.Success else Rw.Amber,
                    )
                    Spacer(Modifier.weight(1f))
                    if (graph.settings.debugOverlay) {
                        state.clock?.let { FlatTag(String.format(Locale.US, "RTT %.1fms", it.lastRttMs), Rw.Muted) }
                        Spacer(Modifier.width(8.dp))
                    }
                    FlatTag("${state.roomPlayers.size}/8 PLAYERS", Rw.TextSoft)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    state.roomCode?.let { code ->
                        Text("ROOM CODE  $code", style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp), color = Rw.Signal, maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.colorMode) Text(
                        "CHANGE MY COLOUR ›", style = MicroTech, color = Rw.Cyan,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { graph.sound.uiTap(); controller?.cycleMyColor() }.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        state.roomPlayers.forEachIndexed { i, p ->
                            Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                                val dot = if (isFfa) Rw.Signal else if (p.team == 0) Rw.TeamAlpha else Rw.TeamBravo
                                val shirt = state.playerColors[p.id]
                                if (state.colorMode && shirt != null) Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(Color(shirt.argb)))
                                else Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    lobbyPlayerName(p.name, i) + (if (p.isSelf) " (YOU)" else "") + (if (p.isHost) " ★" else ""),
                                    style = MonoM.copy(fontSize = 11.5.sp), color = Rw.Text, modifier = Modifier.width(150.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (!isFfa) Text(if (p.team == 0) "ALPHA" else "BRAVO", style = MicroTech, color = dot, modifier = Modifier.width(44.dp))
                                if (state.colorMode) FlatTag(shirt?.let { "WEARS ${it.label}" } ?: "PICKING…", shirt?.let { Color(it.argb) } ?: Rw.Muted)
                                else FlatTag(if (p.linked) "READY ✓" else "NOT ALIGNED YET", if (p.linked) Rw.Success else Rw.Amber)
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    if (state.isHost) {
                        val hasFriend = state.roomPlayers.count { !it.isHost } >= 1
                        val canStart = hasFriend && state.calibrated
                        Column(horizontalAlignment = Alignment.End) {
                            val ready = if (state.colorMode) state.roomPlayers.size >= 2 else state.linkedPeers >= 1
                            val notReady = if (state.colorMode) 0 else state.roomPlayers.count { !it.linked }
                            FlatTag(
                                when {
                                    ready -> "EVERYONE READY"
                                    state.roomPlayers.size < 2 -> "WAITING FOR FRIENDS TO JOIN"
                                    else -> "$notReady NOT ALIGNED YET"
                                },
                                if (ready) Rw.Success else Rw.Amber,
                            )
                            Spacer(Modifier.height(3.dp))
                            MinButton(
                                if (ready) "Start" else "Waiting…",
                                { graph.sound.uiTap(); controller?.hostStartMatch(gameMode) },
                                Modifier.width(170.dp), kind = MinButtonKind.PRIMARY, enabled = ready, height = 42.dp, fontSize = 18,
                            )
                            Spacer(Modifier.height(4.dp))
                            MinButton(if (onBackToLobby != null) "Back to Lobby" else "Close Room", { graph.sound.uiTap(); if (onBackToLobby != null) onBackToLobby() else controller?.stopRoom() }, Modifier.width(170.dp), kind = MinButtonKind.GHOST, height = 32.dp, fontSize = 14)
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.End) {
                            FlatTag("HOST WILL START THE MATCH", Rw.Muted)
                            Spacer(Modifier.height(4.dp))
                            MinButton(if (onBackToLobby != null) "Back to Lobby" else "Leave Room", { graph.sound.uiTap(); if (onBackToLobby != null) onBackToLobby() else controller?.stopRoom() }, Modifier.width(150.dp), kind = MinButtonKind.GHOST, height = 32.dp, fontSize = 14)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArCircleFire(
    enabled: Boolean,
    progress: Float,
    ready: Boolean,
    label: String = "FIRE",
    size: Int = 76,
    onPress: () -> Unit,
    onRelease: () -> Unit = {},
) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(if (ready) Rw.Signal else Rw.PanelHigh)
            .border(2.dp, if (ready) Color(0xFFFF9B63) else Rw.Line, CircleShape)
            .pointerInput(enabled) {
                if (enabled) {
                    detectTapGestures(
                        onPress = {
                            onPress()
                            try {
                                tryAwaitRelease()
                            } finally {
                                onRelease()
                            }
                        },
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (progress > 0f && !ready) {
                drawArc(
                    if (label == "RELOAD") Rw.Amber.copy(alpha = 0.85f) else Rw.Text.copy(alpha = 0.75f),
                    -90f, 360f * progress.coerceIn(0f, 1f), false,
                    topLeft = Offset(4.dp.toPx(), 4.dp.toPx()), size = Size(this.size.width - 8.dp.toPx(), this.size.height - 8.dp.toPx()),
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Text(
            label,
            style = DisplayL.copy(fontSize = if (label.length > 4) 12.sp else 17.sp, lineHeight = 19.sp),
            color = if (ready) Rw.OnAccent else if (enabled) Rw.Text else Rw.Muted,
        )
    }
}

@Composable
private fun ArReloadChip(urgent: Boolean, onClick: () -> Unit) {
    val ring = if (urgent) Rw.Danger else Rw.Text
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(Color(0xAA0B0D0F)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 1.7.dp.toPx()
            drawCircle(ring, radius = size.minDimension / 2f - sw, style = Stroke(sw))
            val r = size.minDimension * 0.22f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawArc(ring, -60f, 280f, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(2.0.dp.toPx(), cap = StrokeCap.Round))
            val a = Math.toRadians(-60.0)
            val tip = Offset(c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat())
            val tx = -kotlin.math.sin(a).toFloat(); val ty = kotlin.math.cos(a).toFloat()
            val nx = kotlin.math.cos(a).toFloat(); val ny = kotlin.math.sin(a).toFloat()
            drawLine(ring, tip, Offset(tip.x + tx * (-6.5.dp.toPx()) + nx * 4.5.dp.toPx(), tip.y + ty * (-6.5.dp.toPx()) + ny * 4.5.dp.toPx()), 2.0.dp.toPx(), StrokeCap.Round)
            drawLine(ring, tip, Offset(tip.x + tx * (-6.5.dp.toPx()) - nx * 4.5.dp.toPx(), tip.y + ty * (-6.5.dp.toPx()) - ny * 4.5.dp.toPx()), 2.0.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun BoxScope.ArMatchHud(graph: AppGraph, controller: ArController, state: ArUiState, gameMode: String, onExit: () -> Unit) {
    val g = state.game ?: return
    val self = g.players.firstOrNull { it.id == state.localId }
    // Host-assigned loadout for this player (falls back to the local settings weapon before snapshot).
    val weapon = Weapons.byIndex(self?.weaponId ?: Weapons.indexOf(graph.settings.weaponId))
    val isFfa = g.rules.mode == "FREE_FOR_ALL"
    val cooldown = state.cooldownFraction
    val hostNowNs = SystemClock.elapsedRealtimeNanos() + (state.clock?.offsetNs ?: 0L)
    val magSize = self?.magSize ?: 0
    val ammoLeft = self?.ammoLeft ?: 0
    val reloading = self != null && magSize > 0 && self.reloadEndHostNs > hostNowNs
    val emptyMag = magSize > 0 && !reloading && ammoLeft <= 0
    val reloadElapsed = if (reloading && self != null) {
        ((hostNowNs - self.reloadStartHostNs).toFloat() / (self.reloadEndHostNs - self.reloadStartHostNs).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    } else 0f
    val canAct = g.phase == GamePhase.PLAYING && self?.alive == true && (state.colorMode || (state.tracking == "TRACKING" && state.calibrated)) &&
        state.roomSynced && state.phase == "ACTIVE"
    val canFire = canAct && !reloading && (magSize == 0 || ammoLeft > 0)
    val canPress = canFire
    val fireReady = canFire && cooldown <= 0f

    // Tactical scoreboard top-centre
    Row(
        Modifier.align(Alignment.TopCenter).displayCutoutPadding().padding(top = 6.dp)
            .clip(RwCutSmall).background(RwSheet).border(1.dp, Rw.Line, RwCutSmall).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isFfa) {
            Text(formatClockMs(g.remainingMs), style = MonoL.copy(fontSize = 22.sp, lineHeight = 23.sp), color = if (g.remainingMs < 30_000) Rw.Danger else Rw.Text)
            Spacer(Modifier.width(10.dp))
            FlatTag("FIRST TO ${g.rules.killsToWin}", Rw.Muted)
        } else {
            FlatTag("ALPHA", Rw.Muted)
            Spacer(Modifier.width(6.dp))
            Text("${g.teamScores[0] ?: 0}", style = DisplayL.copy(fontSize = 24.sp, lineHeight = 25.sp), color = Rw.Text)
            Spacer(Modifier.width(14.dp))
            Text(formatClockMs(g.remainingMs), style = MonoL.copy(fontSize = 22.sp, lineHeight = 23.sp), color = if (g.remainingMs < 30_000) Rw.Danger else Rw.Text)
            Spacer(Modifier.width(14.dp))
            Text("${g.teamScores[1] ?: 0}", style = DisplayL.copy(fontSize = 24.sp, lineHeight = 25.sp), color = Rw.Text)
            Spacer(Modifier.width(6.dp))
            FlatTag("BRAVO", Rw.Muted)
        }
    }

    // Left health rail
    val hp = self?.health ?: 0
    val hpColor = when { hp > 55 -> Rw.Success; hp > 30 -> Rw.Amber; else -> Rw.Danger }
    Column(Modifier.align(Alignment.CenterStart).displayCutoutPadding().padding(start = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$hp", style = MonoL.copy(fontSize = 22.sp, lineHeight = 24.sp), color = hpColor)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(8.dp).height(88.dp).background(Rw.LineSoft).border(1.dp, Rw.Line)) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight((hp / 100f).coerceIn(0f, 1f)).background(hpColor))
        }
        Spacer(Modifier.height(4.dp))
        FlatTag("K ${self?.kills ?: 0} · D ${self?.deaths ?: 0}", Rw.Muted)
    }

    // Live 3D viewmodel (full-screen transparent layer under the HUD) + FIRE/reload controls
    var arRecoil by remember { mutableIntStateOf(0) }
    var arLastFire by remember { mutableLongStateOf(0L) }
    if (state.firePulseAtMs != arLastFire) {
        arLastFire = state.firePulseAtMs
        if (state.firePulseAtMs > 0L) arRecoil++
    }
    if (graph.settings.showGunInAr && self?.alive == true && g.phase != GamePhase.ENDED) {
        val ads = remember(weapon.id) { weaponAdsAnchor(weapon.id) }
        val reloadStartedUptime = if (reloading && self != null) {
            (SystemClock.uptimeMillis() - (hostNowNs - self.reloadStartHostNs) / 1_000_000L).coerceAtLeast(0L)
        } else 0L
        WeaponViewmodel3D(
            assetPath = weaponModelAsset(weapon.id),
            recoilSignal = arRecoil,
            aiming = false,
            modifier = Modifier.fillMaxSize(),
            fov = 40.0,
            reloadSignal = ((self?.reloadStartHostNs ?: 0L) / 1_000_000L).toInt(),
            reloadStartedAtMs = reloadStartedUptime,
            reloadDurationMs = self?.reloadMs ?: 0L,
            reloadEmpty = ammoLeft <= 0,
            aimMs = weapon.aimMs,
            cooldownMs = self?.fireCooldownMs ?: weapon.cooldownMs,
            autoFire = weapon.autoFire,
            recoilScale = weapon.recoilScale,
            adsX = ads.x,
            adsY = ads.y,
            adsScale = ads.scale,
            equipMs = weaponEquipMs(weapon.id),
        )
    }
    // Ammo readout + reload chip above FIRE
    val lowThreshold = if (magSize > 0) max(1, (magSize * 0.3f).roundToInt()) else 1
    val lowAmmo = magSize > 0 && !reloading && ammoLeft in 1..lowThreshold
    Column(Modifier.align(Alignment.BottomEnd).displayCutoutPadding().padding(end = 20.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (magSize > 0) {
            Row(verticalAlignment = Alignment.Bottom) {
                val reserve = self?.reserveAmmo ?: -1
                Text(
                    when {
                        reloading -> "RELOADING"
                        reserve >= 0 -> "$ammoLeft / $reserve"
                        else -> "$ammoLeft / $magSize"
                    },
                    style = if (reloading) MonoM.copy(fontSize = 12.sp) else MonoL.copy(fontSize = 17.sp, lineHeight = 18.sp),
                    color = when {
                        reloading -> Rw.Amber
                        emptyMag -> Rw.Danger
                        lowAmmo -> Rw.Amber
                        else -> Rw.Text
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val canReload = canAct && magSize > 0 && !reloading && ammoLeft < magSize && (self?.reserveAmmo ?: -1) != 0
            if (canReload) {
                ArReloadChip(urgent = ammoLeft <= 0, onClick = { controller.reload() })
            }
            ArCircleFire(
                enabled = canPress,
                progress = if (reloading) reloadElapsed else cooldown,
                ready = fireReady,
                label = if (reloading) "RELOAD" else "FIRE",
                size = 74,
                onPress = {
                    if (weapon.autoFire) controller.setTriggerHeld(true) else controller.fire()
                },
                onRelease = { if (weapon.autoFire) controller.setTriggerHeld(false) },
            )
        }
        Spacer(Modifier.height(3.dp))
        FlatTag(if (self?.alive != true) "DOWN" else weapon.name, Rw.Muted)
    }
    Column(Modifier.align(Alignment.BottomStart).displayCutoutPadding().padding(start = 16.dp, bottom = 12.dp)) {
        state.feed.takeLast(2).forEach { line -> Text(line, style = BodyS.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 15.sp), color = Rw.Text, maxLines = 1) }
        val lockReasons = listOfNotNull(
            if (!state.calibrated && !state.colorMode) "line up" else null,
            if (state.tracking != "TRACKING" && !state.colorMode) "tracking" else null,
            if (!state.roomSynced) "clock sync" else null,
            if (g.phase != GamePhase.PLAYING) "awaiting start" else null,
        )
        FlatTag(if (lockReasons.isEmpty()) "AIM AT TARGET  ·  TAP FIRE" else "FIRE LOCKED: ${lockReasons.joinToString(" · ")}", if (lockReasons.isEmpty()) Rw.Muted else Rw.Signal)
    }
    // Pickup compass: nearest medkit / ammo crate you can use, with a turn arrow.
    if (g.phase == GamePhase.PLAYING && self?.alive == true) {
        state.pickupHint?.let { hint ->
            val bearing = state.pickupBearingDeg ?: 0f
            val arrow = when {
                bearing < -100f || bearing > 100f -> "↓"
                bearing < -20f -> "←"
                bearing > 20f -> "→"
                else -> "↑"
            }
            val isMed = hint.startsWith("MEDKIT")
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 52.dp).clip(RwCutSmall).background(RwSheet)
                    .border(1.dp, if (isMed) Rw.Success else Rw.Amber, RwCutSmall).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(arrow, style = MonoL.copy(fontSize = 16.sp, lineHeight = 17.sp), color = if (isMed) Rw.Success else Rw.Amber)
                Spacer(Modifier.width(6.dp))
                Text(hint, style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp), color = Rw.Text)
            }
        }
    }
    val flashAge = SystemClock.uptimeMillis() - state.pickupFlashAtMs
    if (state.pickupFlashText != null && flashAge in 0..1600) {
        val med = state.pickupFlashText.startsWith("MEDKIT")
        Text(
            state.pickupFlashText,
            style = DisplayL.copy(fontSize = 24.sp, lineHeight = 25.sp),
            color = (if (med) Rw.Success else Rw.Amber).copy(alpha = (1f - flashAge / 1600f).coerceIn(0f, 1f)),
            modifier = Modifier.align(Alignment.Center).padding(bottom = 120.dp),
        )
    }
    state.marker?.let { m ->
        val col = when (m.kind) {
            com.realwar.app.ar.ArMarkerKind.KILL -> Rw.Signal
            com.realwar.app.ar.ArMarkerKind.HIT -> Rw.Text
            com.realwar.app.ar.ArMarkerKind.BLOCKED -> Rw.Danger
        }
        Text(m.text, style = DisplayL.copy(fontSize = 20.sp, lineHeight = 21.sp), color = col, modifier = Modifier.align(Alignment.Center).padding(top = 88.dp))
    }
}

@Composable
private fun ArMatchEndOverlay(g: ArGameSnapshot, state: ArUiState, graph: AppGraph, controller: ArController, gameMode: String, onLeave: () -> Unit, onBackToLobby: () -> Unit) {
    val self = g.players.firstOrNull { it.id == state.localId }
    val selfTeam = self?.team ?: 0
    val isFfa = g.rules.mode == "FREE_FOR_ALL"
    val won = if (isFfa) g.winnerPlayerId == state.localId else g.winnerTeam == selfTeam
    val draw = g.winnerTeam == null && g.winnerPlayerId == null
    EmberSheet(Modifier.fillMaxWidth(0.86f).height(286.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Column(Modifier.weight(1f)) {
                Box(Modifier.width(32.dp).height(3.dp).background(if (won) Rw.Success else if (draw) Rw.Amber else Rw.Danger))
                Spacer(Modifier.height(8.dp))
                Text(
                    if (draw) "DRAW" else if (won) "VICTORY" else "DEFEATED",
                    style = DisplayL.copy(fontSize = 36.sp, lineHeight = 37.sp),
                    color = if (won) Rw.Success else if (draw) Rw.Amber else Rw.Danger,
                )
                Spacer(Modifier.height(6.dp))
                FlatTag(
                    if (isFfa) "FREE FOR ALL  ·  ${formatClockMs(g.elapsedMs)}" else "ALPHA ${g.teamScores[0] ?: 0} — ${g.teamScores[1] ?: 0} BRAVO  ·  ${formatClockMs(g.elapsedMs)}",
                    Rw.Muted,
                )
                if (self != null) {
                    Spacer(Modifier.height(10.dp))
                    FlatTag("YOUR MATCH REPORT", Rw.TextSoft)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ArStat("${self.kills}/${self.deaths}", "K / D")
                        ArStat("${self.accuracyPct}%", "ACCURACY")
                        ArStat("${self.damageDealt}", "DMG DEALT")
                        ArStat("${self.damageTaken}", "DMG TAKEN")
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ArStat("${self.headshots}", "HEADSHOTS")
                        ArStat("${self.bestStreak}", "BEST STREAK")
                        ArStat("${self.medkitsUsed}", "MEDKITS")
                        ArStat("${self.ammoPacksUsed}", "AMMO PACKS")
                    }
                }
                Spacer(Modifier.weight(1f))
                if (state.isHost) {
                    Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MinButton("Rematch", { graph.sound.uiTap(); controller.hostStartMatch(gameMode) }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 44.dp, fontSize = 20)
                        MinButton("Lobby", { graph.sound.uiTap(); onBackToLobby() }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 18)
                    }
                } else {
                    FlatTag("WAITING FOR HOST TO REMATCH", Rw.Muted)
                    Spacer(Modifier.height(6.dp))
                    MinButton("Leave Match", { graph.sound.uiTap(); onLeave() }, Modifier.fillMaxWidth(), kind = MinButtonKind.DANGER, height = 40.dp, fontSize = 18)
                }
            }
            Spacer(Modifier.width(20.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().background(Rw.LineSoft))
            Spacer(Modifier.width(18.dp))
            Column(Modifier.width(270.dp).fillMaxHeight()) {
                FlatTag("STANDINGS", Rw.Muted)
                Spacer(Modifier.height(5.dp))
                g.players
                    .sortedWith(if (isFfa) compareByDescending<ArPlayerUi> { it.kills } else compareBy<ArPlayerUi> { it.team }.thenByDescending { it.kills })
                    .take(8).forEachIndexed { i, p ->
                        if (i > 0) Hairline(Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().height(27.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("#${i + 1}", style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = if (i == 0) Rw.Signal else Rw.Muted, modifier = Modifier.width(24.dp))
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (p.team == 0) Rw.TeamAlpha else Rw.TeamBravo))
                            Spacer(Modifier.width(6.dp))
                            Text(p.name + if (p.id == state.localId) " (YOU)" else "", style = BodyS.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 14.sp), color = Rw.Text, modifier = Modifier.weight(1f), maxLines = 1)
                            Text("${p.kills} K · ${p.deaths} D · ${p.damageDealt} DMG", style = MonoM.copy(fontSize = 11.sp), color = Rw.Muted)
                        }
                    }
            }
        }
    }
}

@Composable
private fun ArStat(value: String, label: String) {
    Column(Modifier.width(78.dp)) {
        Text(value, style = MonoL.copy(fontSize = 16.sp, lineHeight = 17.sp), color = Rw.Text, maxLines = 1)
        Text(label, style = MicroTech, color = Rw.Muted, maxLines = 1)
    }
}

@Composable
private fun ArReticle(state: ArUiState, modifier: Modifier = Modifier) {
    val marker = state.marker
    val now = SystemClock.uptimeMillis()
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val col = Color.White.copy(alpha = 0.92f)
        val gap = 10.dp.toPx(); val len = 10.dp.toPx(); val sw = 1.8.dp.toPx()
        for (pass in 0..1) {
            val cc = if (pass == 0) Rw.Black.copy(alpha = 0.55f) else col
            val w = if (pass == 0) sw + 2.dp.toPx() else sw
            drawLine(cc, Offset(c.x - gap - len, c.y), Offset(c.x - gap, c.y), w, StrokeCap.Round)
            drawLine(cc, Offset(c.x + gap, c.y), Offset(c.x + gap + len, c.y), w, StrokeCap.Round)
            drawLine(cc, Offset(c.x, c.y - gap - len), Offset(c.x, c.y - gap), w, StrokeCap.Round)
            drawLine(cc, Offset(c.x, c.y + gap), Offset(c.x, c.y + gap + len), w, StrokeCap.Round)
        }
        drawCircle(col, 1.8.dp.toPx(), c)
        val sinceShot = now - state.firePulseAtMs
        if (sinceShot in 0..130) {
            val a = 1f - sinceShot / 130f
            drawLine(Rw.Signal.copy(alpha = 0.75f * a), Offset(size.width * 0.5f + 30.dp.toPx(), size.height), c, 3.dp.toPx() * a + 1f)
        }
        if (marker != null) {
            val age = now - marker.atMs
            if (age in 0..1100) {
                val p = age / 1100f
                val a = (1f - p * p).coerceIn(0f, 1f)
                val mc = when (marker.kind) {
                    com.realwar.app.ar.ArMarkerKind.KILL -> Rw.Orange
                    com.realwar.app.ar.ArMarkerKind.HIT -> Color.White
                    com.realwar.app.ar.ArMarkerKind.BLOCKED -> Rw.Amber
                }
                if (marker.kind == com.realwar.app.ar.ArMarkerKind.BLOCKED) {
                    val r = 22.dp.toPx()
                    drawLine(mc.copy(alpha = a), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), 3.5.dp.toPx())
                    drawLine(mc.copy(alpha = a), Offset(c.x + r, c.y - r), Offset(c.x - r, c.y + r), 3.5.dp.toPx())
                } else {
                    val inner = 9.dp.toPx() + p * 4.dp.toPx(); val outer = 22.dp.toPx() + p * 7.dp.toPx()
                    for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                        drawLine(mc.copy(alpha = a), Offset(c.x + sx * inner, c.y + sy * inner), Offset(c.x + sx * outer, c.y + sy * outer), (if (marker.kind == com.realwar.app.ar.ArMarkerKind.KILL) 4.dp else 3.dp).toPx())
                    }
                }
            }
        }
    }
}

@Composable
private fun ArMonoField(value: String, width: androidx.compose.ui.unit.Dp, onChange: (String) -> Unit) {
    Box(Modifier.width(width).clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.Line, RwCutSmall).padding(horizontal = 7.dp, vertical = 8.dp)) {
        BasicTextField(value, onChange, singleLine = true, textStyle = MonoM.copy(color = Rw.Text, fontSize = 13.sp), cursorBrush = SolidColor(Rw.Cyan), modifier = Modifier.fillMaxWidth())
    }
}

private fun LabelLSmall() = LabelCaps

private fun formatClockMs(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}


/** Shows "PLAYER 2" instead of the generic default callsign, so rows are easy to tell apart. */
internal fun lobbyPlayerName(name: String, index: Int): String =
    if (name.isBlank() || name.equals("OPERATOR", ignoreCase = true)) "PLAYER ${index + 1}" else name


/** No-print line-up prompt shown until this phone is aligned (or sees Poster A). */
@Composable
internal fun BoxScope.ArAlignPrompt(state: ArUiState, onAlign: () -> Unit, onHelp: () -> Unit) {
    // Alignment: no-print "stand on the spot and aim at the mark", or scan Poster A.
    Box(Modifier.align(Alignment.Center).size(34.dp)) { // exact screen centre = camera aim
        Box(Modifier.align(Alignment.Center).width(34.dp).height(2.dp).background(Rw.Signal))
        Box(Modifier.align(Alignment.Center).width(2.dp).height(34.dp).background(Rw.Signal))
    }
    Column(
        Modifier.align(Alignment.TopCenter).padding(top = 56.dp).width(430.dp)
            .clip(RwCut).background(Color(0xE60E2B57)).border(1.dp, Rw.Line, RwCut).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("LINE UP WITH YOUR FRIENDS", style = TitleM.copy(fontSize = 16.sp, lineHeight = 18.sp), color = Rw.Text)
        Text(
            "Everyone stands on the same spot, 2 steps from a wall, and aims the + at the same mark (a switch or door handle). Then tap ALIGN HERE.",
            style = BodyS.copy(fontSize = 11.5.sp, lineHeight = 14.sp), color = Rw.TextSoft,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
    Column(Modifier.align(Alignment.Center).offset(y = 82.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MinButton(
            "Align here", onAlign,
            Modifier.width(190.dp), kind = MinButtonKind.PRIMARY, height = 42.dp, fontSize = 18,
            enabled = state.tracking == "TRACKING",
        )
        Text(
            "Printed Poster A? Just point at it.  ·  HELP", style = MicroTech, color = Rw.Cyan,
            modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onHelp).padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}


/** Colour-hit mode banner: which colour you wear and how hits work. */
@Composable
internal fun BoxScope.ArColorBanner(state: ArUiState) {
    val mine = state.playerColors[state.localId]
    Row(
        Modifier.align(Alignment.TopCenter).padding(top = 52.dp).clip(RwCut).background(Color(0xE60E2B57))
            .border(1.dp, Rw.Line, RwCut).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mine != null && state.roomActive) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).background(Color(mine.argb)).border(2.dp, Color.White, RoundedCornerShape(5.dp)))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("YOU WEAR ${mine.label}", style = TitleM.copy(fontSize = 16.sp, lineHeight = 18.sp), color = Rw.Text)
                Text("Put on something ${mine.label.lowercase()} (shirt, bib or armband). Shoot players by their colour.", style = BodyS.copy(fontSize = 11.sp), color = Rw.TextSoft, maxLines = 1)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("CAMERA HITS · NO LINE-UP", style = TitleM.copy(fontSize = 15.sp, lineHeight = 17.sp), color = Rw.Text)
                Text("Every player wears one bright colour. Aim at a person and fire: their colour tells the game who you hit.", style = BodyS.copy(fontSize = 11.sp), color = Rw.TextSoft, maxLines = 1)
            }
        }
    }
}
