package com.realwar.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.ar.core.ArCoreApk
import com.realwar.app.AppGraph
import com.realwar.app.data.WeaponSpec
import com.realwar.app.drone.DroneBannerKind
import com.realwar.app.drone.DroneSoloController
import com.realwar.app.drone.DroneSoloPhase
import com.realwar.app.drone.DroneSoloSim
import com.realwar.app.drone.DroneSoloState
import com.realwar.app.drone.DroneSoloUiState
import com.realwar.app.drone.drawDroneArScene
import com.realwar.app.ui.components.EmberSheet
import com.realwar.app.ui.components.EmberStat
import com.realwar.app.ui.components.EmberTopBar
import com.realwar.app.ui.components.FlatTag
import com.realwar.app.ui.components.GhostIconButton
import com.realwar.app.ui.components.Hairline
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.components.RwBackdrop
import com.realwar.app.ui.components.RwSheet
import com.realwar.app.ui.gl.WeaponViewmodel3D
import com.realwar.app.ui.gl.weaponAdsAnchor
import com.realwar.app.ui.gl.weaponEquipMs
import com.realwar.app.ui.gl.weaponModelAsset
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.DisplayXL
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.MonoL
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val SoloHudShadow = Shadow(Color.Black.copy(alpha = 0.72f), Offset(0f, 2f), 8f)

private fun soloOpenAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }
}

private fun soloFormatClock(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L)
}

private fun soloFormatScore(score: Int): String = String.format(Locale.US, "%,d", score)

private fun soloFormatSeconds(ms: Long): String = String.format(Locale.US, "%.1f", ms.coerceAtLeast(0L) / 1000f)

// ====================================================================== entry gate

/**
 * Drone Assault entry: AR drones in the real room when ARCore is installed + camera is granted,
 * the existing offline Solo sim as fallback on unsupported/denied/camera-unavailable devices.
 */
@Composable
fun ArSoloScreen(
    graph: AppGraph,
    onExit: () -> Unit,
    onSimFallback: () -> Unit = onExit,
) {
    val context = LocalContext.current

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraDenied by remember { mutableStateOf(false) }
    var autoRequested by remember { mutableStateOf(false) }

    // CHECKING, READY, UNSUPPORTED
    var gate by remember { mutableStateOf("CHECKING") }
    var gateMessage by remember { mutableStateOf("Checking camera hardware and Google Play Services for AR…") }
    var recheck by remember { mutableIntStateOf(0) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var fallbackSent by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        cameraDenied = !granted
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                if (granted && !cameraGranted) {
                    cameraGranted = true
                    cameraDenied = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ARCore availability flow. Runs before asking for camera so unsupported / non-ARCore phones
    // (T3, emulator) fall back to Offline Sim automatically without an unnecessary permission dialog.
    LaunchedEffect(recheck, resumeTick) {
        if (gate == "READY" || fallbackSent) return@LaunchedEffect
        gate = "CHECKING"
        gateMessage = "Checking camera hardware and Google Play Services for AR…"
        var attempt = 0
        while (attempt < 8) {
            attempt++
            val avail = withContext(Dispatchers.IO) {
                runCatching { ArCoreApk.getInstance().checkAvailability(context) }
                    .getOrElse { ArCoreApk.Availability.UNKNOWN_ERROR }
            }
            when {
                avail == ArCoreApk.Availability.SUPPORTED_INSTALLED -> {
                    gate = "READY"
                    gateMessage = ""
                    return@LaunchedEffect
                }
                avail.isTransient || avail == ArCoreApk.Availability.UNKNOWN_CHECKING -> {
                    gate = "CHECKING"
                    gateMessage = "Checking camera hardware and Google Play Services for AR…"
                    delay(450)
                }
                avail == ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED || avail == ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> {
                    gate = "UNSUPPORTED"
                    gateMessage = "Google Play Services for AR is not installed or is out of date. Switching to Offline Sim…"
                    fallbackSent = true
                    onSimFallback()
                    return@LaunchedEffect
                }
                else -> {
                    gate = "UNSUPPORTED"
                    gateMessage = "ARCore is not available on this phone (${avail.name}). Switching to Offline Sim…"
                    fallbackSent = true
                    onSimFallback()
                    return@LaunchedEffect
                }
            }
        }
        gate = "UNSUPPORTED"
        gateMessage = "ARCore availability check timed out. Switching to Offline Sim…"
        fallbackSent = true
        onSimFallback()
    }

    // Once ARCore is ready (and the activity is actually resumed), ask for the camera once automatically;
    // then show a clear denied gate with retry.
    LaunchedEffect(gate, cameraGranted, autoRequested, resumeTick) {
        if (gate == "READY" && !cameraGranted && !autoRequested &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            autoRequested = true
            cameraLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    when {
        gate != "READY" -> {
            val busy = gate == "CHECKING"
            val actions = buildList {
                if (gate == "UNSUPPORTED") {
                    add(SoloGateAction("Try again", MinButtonKind.PRIMARY) {
                        graph.sound.uiTap()
                        fallbackSent = false
                        recheck++
                    })
                }
                add(SoloGateAction("Use Offline Sim", MinButtonKind.GHOST) { graph.sound.uiTap(); fallbackSent = true; onSimFallback() })
                add(SoloGateAction("Back", MinButtonKind.TEXT) { graph.sound.uiTap(); onExit() })
            }
            ArSoloGate(
                graph = graph,
                tag = if (gate == "UNSUPPORTED") "AR UNAVAILABLE" else "CHECKING ARCORE",
                tagTone = if (gate == "UNSUPPORTED") Rw.Danger else Rw.Amber,
                title = if (gate == "UNSUPPORTED") "SWITCHING TO OFFLINE SIM" else "SCANNING FOR ARCORE",
                message = gateMessage,
                busy = busy,
                actions = actions,
                onBack = onExit,
            )
        }
        !cameraGranted -> {
            val actions = buildList {
                add(SoloGateAction(if (cameraDenied) "Ask again" else "Grant camera", MinButtonKind.PRIMARY) {
                    graph.sound.uiTap()
                    cameraLauncher.launch(Manifest.permission.CAMERA)
                })
                if (cameraDenied) {
                    add(SoloGateAction("Open app settings", MinButtonKind.GHOST) { graph.sound.uiTap(); soloOpenAppSettings(context) })
                }
                add(SoloGateAction("Use Offline Sim", MinButtonKind.GHOST) { graph.sound.uiTap(); onSimFallback() })
                add(SoloGateAction("Back", MinButtonKind.TEXT) { graph.sound.uiTap(); onExit() })
            }
            ArSoloGate(
                graph = graph,
                tag = if (cameraDenied) "CAMERA PERMISSION DENIED" else "OPTICAL SENSOR REQUIRED",
                tagTone = if (cameraDenied) Rw.Danger else Rw.Amber,
                title = if (cameraDenied) "CAMERA ACCESS NEEDED" else "CAMERA ACCESS",
                message = if (cameraDenied) {
                    "Camera permission was denied. Drone Assault needs the back camera and ARCore to anchor drones in your real room. Grant access and retry, or continue in Offline Sim."
                } else {
                    "Drone Assault uses the back camera with ARCore to place hostile drones in your real room. Frames stay on-device and are never uploaded."
                },
                busy = false,
                actions = actions,
                onBack = onExit,
            )
        }
        else -> ArSoloLive(graph = graph, onExit = onExit, onSimFallback = onSimFallback)
    }
}

private data class SoloGateAction(
    val label: String,
    val kind: MinButtonKind,
    val onClick: () -> Unit,
)

@Composable
private fun ArSoloGate(
    graph: AppGraph,
    tag: String,
    tagTone: Color,
    title: String,
    message: String,
    busy: Boolean,
    actions: List<SoloGateAction>,
    onBack: () -> Unit,
) {
    BackHandler { graph.sound.uiTap(); onBack() }
    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            EmberTopBar("Drone Assault", subtitle = "AR room defense", onBack = { graph.sound.uiTap(); onBack() })
            Box(
                Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 28.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.fillMaxWidth(0.92f).clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1.25f)) {
                        FlatTag(tag, tagTone)
                        Spacer(Modifier.height(4.dp))
                        Text(title, style = DisplayL.copy(fontSize = 30.sp, lineHeight = 31.sp), color = Rw.Text)
                        Spacer(Modifier.height(6.dp))
                        Text(message, style = BodyS, color = Rw.TextSoft)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "AR mode: hostile quadcopters hover in your real room. Offline Sim: the original bot arena, unchanged.",
                            style = BodyS.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Rw.Muted,
                        )
                        if (busy) {
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.fillMaxWidth().height(3.dp).background(Rw.LineSoft)) {
                                Box(Modifier.fillMaxWidth(0.42f).fillMaxHeight().background(Rw.Signal))
                            }
                        }
                    }
                    Column(Modifier.weight(0.75f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        actions.forEach { action ->
                            val primary = action.kind == MinButtonKind.PRIMARY
                            MinButton(
                                text = action.label,
                                onClick = action.onClick,
                                modifier = Modifier.fillMaxWidth(),
                                kind = action.kind,
                                height = if (primary) 46.dp else 40.dp,
                                fontSize = if (primary) 18 else 15,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ====================================================================== live AR screen

@Composable
private fun ArSoloLive(graph: AppGraph, onExit: () -> Unit, onSimFallback: () -> Unit) {
    val context = LocalContext.current
    val controller = remember { DroneSoloController(context, graph) }
    val ui by controller.state.collectAsState()
    val weapon = controller.weaponSpec
    val adsAnchor = remember(weapon.id) { weaponAdsAnchor(weapon.id) }
    var confirmExit by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current

    DisposableEffect(owner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> controller.resume()
                Lifecycle.Event.ON_PAUSE -> {
                    controller.onHostPause()
                    controller.pause()
                }
                else -> {}
            }
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) controller.resume()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            controller.destroy()
        }
    }

    LaunchedEffect(controller) {
        while (isActive) {
            withFrameNanos { frameNs -> controller.step(frameNs) }
        }
    }
    LaunchedEffect(ui.paused) { if (!ui.paused) confirmExit = false }
    LaunchedEffect(ui.sim.phase) { if (ui.sim.phase == DroneSoloPhase.ENDED) confirmExit = false }

    val sim = ui.sim
    val phase = sim.phase
    val active = phase == DroneSoloPhase.PLAYING || phase == DroneSoloPhase.INTERMISSION
    val error = ui.error
    val showBanner = error == null && active && !ui.paused && !confirmExit
    val showWeapon = showBanner && ui.trackingOk

    BackHandler {
        when {
            error != null -> {
                graph.sound.uiTap()
                controller.bankRun("exit")
                onExit()
            }
            confirmExit -> { graph.sound.uiTap(); confirmExit = false }
            ui.paused -> { graph.sound.uiTap(); confirmExit = true }
            active -> { graph.sound.uiTap(); controller.setPaused(true) }
            else -> { graph.sound.uiTap(); onExit() }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Live ARCore camera background.
        AndroidView(factory = { controller.glView }, modifier = Modifier.fillMaxSize(), update = {})

        // 2. Drones, shield rings, tracers, hit markers, reticle and damage effects.
        Canvas(Modifier.fillMaxSize()) { drawDroneArScene(ui) }

        // 3. First-person gun viewmodel — full-screen transparent layer with the shared
        // reload choreography / ADS / recoil / sway engine (hidden while tracking is lost or paused).
        if (showWeapon) {
            val nowUptime = SystemClock.uptimeMillis()
            val reloading = sim.reloading
            // Stage3D derives reload progress from uptime; sim time excludes pauses, so recompute
            // the wall-clock start each frame as (now - active reload elapsed).
            val reloadStartedUptime = if (reloading) {
                (nowUptime - (sim.simTimeMs - sim.reloadStartMs).coerceAtLeast(0L)).coerceAtLeast(0L)
            } else 0L
            if (graph.settings.showGunInAr) WeaponViewmodel3D(
                assetPath = weaponModelAsset(weapon.id),
                recoilSignal = sim.shotsFired,
                aiming = sim.aiming && !reloading,
                modifier = Modifier.fillMaxSize(),
                fov = 40.0,
                reloadSignal = (sim.reloadStartMs / 100L).toInt(),
                reloadStartedAtMs = reloadStartedUptime,
                reloadDurationMs = if (reloading) (sim.reloadEndMs - sim.reloadStartMs).coerceAtLeast(1L) else 0L,
                reloadEmpty = sim.ammoLeft <= 0,
                aimMs = weapon.aimMs,
                cooldownMs = weapon.cooldownMs,
                autoFire = weapon.autoFire,
                recoilScale = weapon.recoilScale * controller.combat.recoilKick,
                adsX = adsAnchor.x,
                adsY = adsAnchor.y,
                adsScale = adsAnchor.scale,
                equipMs = weaponEquipMs(weapon.id),
            )
        }

        // 3b. Cinematic tracers, muzzle flash and drone impact particles (shared combat FX pool).
        com.realwar.app.ui.fx.CombatFxLayer(controller.combat.fx, Modifier.fillMaxSize())

        // 4. Wave / wave-clear banner.
        if (showBanner) WaveBannerOverlay(sim)

        // 5. Tactical Slate HUD.
        when {
            error == null && active -> DroneSoloHud(ui, controller, graph, weapon)
            error == null && phase == DroneSoloPhase.READY -> ReadyOverlay(ui) {
                graph.sound.uiTap()
                onExit()
            }
        }

        // 6. Tracking-lost hint (camera feed stays visible, simulation is frozen).
        if (error == null && active && !ui.trackingOk && !ui.paused && !confirmExit) TrackingPausedOverlay(ui)

        // 7. Sheets / overlays.
        if (error != null) {
            DroneSoloErrorOverlay(
                error = error,
                onRetry = { graph.sound.uiTap(); controller.retry() },
                onSimFallback = { graph.sound.uiTap(); onSimFallback() },
                onExit = {
                    graph.sound.uiTap()
                    controller.bankRun("exit")
                    onExit()
                },
            )
        } else {
            if (phase == DroneSoloPhase.ENDED) {
                DroneSoloEndOverlay(
                    state = sim,
                    weapon = weapon,
                    onRedeploy = { graph.sound.uiTap(); controller.restart() },
                    onExit = {
                        graph.sound.uiTap()
                        controller.bankRun("eliminated")
                        onExit()
                    },
                )
            }
            if (active && ui.paused) {
                DroneSoloPauseSheet(
                    state = sim,
                    onResume = { graph.sound.uiTap(); controller.setPaused(false) },
                    onRestart = { graph.sound.uiTap(); controller.restart() },
                    onBankExit = { graph.sound.uiTap(); confirmExit = true },
                )
                if (confirmExit) {
                    DroneSoloConfirmLeaveSheet(
                        state = sim,
                        onStay = { graph.sound.uiTap(); confirmExit = false },
                        onLeave = {
                            graph.sound.uiTap()
                            controller.bankRun("exit")
                            onExit()
                        },
                    )
                }
            }
        }
    }
}

// ====================================================================== HUD

@Composable
private fun BoxScope.DroneSoloHud(
    ui: DroneSoloUiState,
    controller: DroneSoloController,
    graph: AppGraph,
    weapon: WeaponSpec,
) {
    val s = ui.sim
    val playing = s.phase == DroneSoloPhase.PLAYING
    val controls = ui.trackingOk && !ui.paused
    val armed = controls && playing

    // Pause (top-left).
    Box(Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(start = 18.dp, top = 10.dp)) {
        GhostIconButton(
            icon = IconKind.PAUSE,
            onClick = { graph.sound.uiTap(); controller.setPaused(true) },
            size = 42.dp,
            backing = true,
        )
    }

    // Health number + vertical rail on the left, tucked under pause.
    val hp = s.health
    val hpColor = when {
        hp > 55 -> Rw.Success
        hp > 30 -> Rw.Amber
        else -> Rw.Danger
    }
    Column(
        Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(start = 20.dp, top = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$hp", style = MonoL.copy(fontSize = 27.sp, lineHeight = 27.sp, shadow = SoloHudShadow), color = hpColor)
            Spacer(Modifier.width(2.dp))
            Text(
                "HP",
                style = MicroTech.copy(color = Rw.TextSoft.copy(alpha = 0.85f), shadow = SoloHudShadow),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.width(7.dp).height(76.dp).clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.46f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(4.dp)),
        ) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .fillMaxHeight(s.healthFraction.coerceIn(0f, 1f)).background(hpColor),
            )
        }
    }

    // Wave + score top-centre.
    Column(
        Modifier.align(Alignment.TopCenter).displayCutoutPadding().padding(top = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).background(Rw.Signal))
            Spacer(Modifier.width(6.dp))
            Text(
                "DRONE SOLO  ·  AR ROOM DEFENSE",
                style = MicroTech.copy(shadow = SoloHudShadow, letterSpacing = 1.4.sp),
                color = Rw.TextSoft.copy(alpha = 0.9f),
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "WAVE ${s.wave}",
                style = DisplayL.copy(fontSize = 28.sp, lineHeight = 28.sp, shadow = SoloHudShadow),
                color = Rw.Text,
            )
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.35f)))
            Spacer(Modifier.width(10.dp))
            Text(
                "SCORE",
                style = MicroTech.copy(shadow = SoloHudShadow, letterSpacing = 1.2.sp),
                color = Rw.TextSoft.copy(alpha = 0.8f),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                soloFormatScore(s.score),
                style = MonoL.copy(fontSize = 26.sp, lineHeight = 26.sp, shadow = SoloHudShadow),
                color = Rw.Signal,
            )
        }
        Spacer(Modifier.height(2.dp))
        val statusText = when {
            s.phase == DroneSoloPhase.INTERMISSION -> "NEXT WAVE IN ${soloFormatSeconds(s.intermissionRemainingMs)}s"
            s.aiming -> "ADS  ·  HOSTILES ${s.hostilesLeft}  ·  KILLS ${s.kills}"
            else -> "HOSTILES ${s.hostilesLeft}  ·  KILLS ${s.kills}"
        }
        Text(
            statusText,
            style = MicroTech.copy(shadow = SoloHudShadow, letterSpacing = 1.2.sp),
            color = if (s.phase == DroneSoloPhase.INTERMISSION) Rw.Amber else Rw.TextSoft.copy(alpha = 0.82f),
        )
    }

    // Ammo counter + vertical segmented tick column top-right.
    val reloading = s.reloading
    val empty = s.ammoLeft <= 0
    val lowAmmo = s.ammoLeft > 0 && s.ammoLeft <= max(1, floor(s.magSize * 0.30f).toInt())
    val ammoColor = when {
        empty -> Rw.Danger
        reloading || lowAmmo -> Rw.Amber
        else -> Rw.Text
    }
    Column(
        Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(end = 22.dp, top = 8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${s.ammoLeft}",
                style = MonoL.copy(fontSize = 34.sp, lineHeight = 33.sp, shadow = SoloHudShadow),
                color = ammoColor,
            )
            Text(
                " / ${s.magSize}",
                style = MonoM.copy(fontSize = 15.sp, lineHeight = 16.sp, shadow = SoloHudShadow),
                color = Rw.TextSoft,
                modifier = Modifier.padding(start = 2.dp, bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        val segs = s.magSize.coerceIn(1, 24)
        val fillCount = if (s.magSize > 0) ((s.ammoLeft.toFloat() / s.magSize) * segs).roundToInt().coerceIn(0, segs) else 0
        val lowCut = max(1, floor(segs * 0.30f).toInt())
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.End) {
            for (idx in segs downTo 1) {
                val filled = idx <= fillCount
                val segColor = when {
                    empty -> Rw.Danger.copy(alpha = 0.34f)
                    reloading && filled -> Rw.Amber.copy(alpha = 0.92f)
                    reloading -> Color.White.copy(alpha = 0.14f)
                    filled && idx <= lowCut -> Rw.Amber
                    filled -> Rw.Text
                    idx <= lowCut -> Rw.Amber.copy(alpha = 0.24f)
                    else -> Color.White.copy(alpha = 0.18f)
                }
                Box(Modifier.width(if (idx == lowCut) 18.dp else 13.dp).height(3.dp).background(segColor))
            }
        }
        Spacer(Modifier.height(4.dp))
        when {
            reloading -> {
                Text(
                    "RELOADING  ${(s.reloadProgress * 100f).roundToInt()}%",
                    style = MicroTech.copy(shadow = SoloHudShadow, letterSpacing = 1.2.sp),
                    color = Rw.Amber,
                )
                Spacer(Modifier.height(2.dp))
                Box(Modifier.width(66.dp).height(2.dp).background(Color.White.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(s.reloadProgress.coerceIn(0f, 1f)).fillMaxHeight().background(Rw.Amber))
                }
            }
            empty -> FlatTag("EMPTY · RELOAD", Rw.Danger)
            lowAmmo -> FlatTag("LOW AMMO", Rw.Amber)
            else -> FlatTag("${weapon.name}  ·  ${s.magSize} RDS", Rw.TextSoft.copy(alpha = 0.78f))
        }
    }

    // AIM hold (bottom-left).
    Box(
        Modifier.align(Alignment.BottomStart).displayCutoutPadding().padding(start = 26.dp, bottom = 16.dp),
    ) {
        SoloAimButton(
            active = s.aiming,
            enabled = armed,
            onPress = { controller.setAiming(true) },
            onRelease = { controller.setAiming(false) },
        )
    }

    // Reload chip when the magazine is partial and no reload is running.
    if (controls && s.canReload) {
        SoloReloadChip(controller)
    }

    // FIRE disc (bottom-right). Label switches to RELOAD while reloading; HORNET supports hold-to-fire.
    Box(
        Modifier.align(Alignment.BottomEnd).displayCutoutPadding().padding(end = 26.dp, bottom = 16.dp),
    ) {
        SoloFireButton(
            label = if (reloading) "RELOAD" else "FIRE",
            armed = armed,
            ready = armed && s.canFire,
            reloading = reloading,
            cooldownFraction = s.cooldownFraction,
            reloadProgress = s.reloadProgress,
            onPress = { controller.onTriggerDown() },
            onRelease = { controller.onTriggerUp() },
        )
    }
}

@Composable
private fun SoloAimButton(
    active: Boolean,
    enabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) pressed = false }
    val scale by animateFloatAsState(if (pressed && enabled) 0.94f else 1f, tween(80), label = "soloAimScale")
    val gesture = if (enabled) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(onPress = {
                pressed = true
                onPress()
                tryAwaitRelease()
                pressed = false
                onRelease()
            })
        }
    } else Modifier

    Box(
        Modifier.size(68.dp).graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(if (active) Rw.Signal.copy(alpha = 0.30f) else Color(0xB3101822))
            .border(1.6.dp, if (active) Rw.Signal else Color.White.copy(alpha = 0.72f), CircleShape)
            .then(gesture),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                if (active) Rw.Signal else Color.White.copy(alpha = 0.22f),
                radius = size.minDimension / 2f - 6.dp.toPx(),
                style = Stroke(1.dp.toPx()),
            )
            if (active) {
                drawCircle(
                    Rw.Signal.copy(alpha = 0.9f),
                    radius = size.minDimension / 2f - 2.dp.toPx(),
                    style = Stroke(2.2.dp.toPx()),
                )
            }
        }
        Text("AIM", style = DisplayL.copy(fontSize = 17.sp, lineHeight = 18.sp), color = if (active) Rw.Signal else Rw.Text)
    }
}

@Composable
private fun SoloFireButton(
    label: String,
    armed: Boolean,
    ready: Boolean,
    reloading: Boolean,
    cooldownFraction: Float,
    reloadProgress: Float,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (!armed) pressed = false }
    val scale by animateFloatAsState(if (pressed && armed) 0.93f else 1f, tween(70), label = "soloFireScale")
    val gesture = if (armed) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(onPress = {
                pressed = true
                onPress()
                tryAwaitRelease()
                pressed = false
                onRelease()
            })
        }
    } else Modifier

    val bg = when {
        reloading -> Color(0xE61A1F27)
        armed && ready -> Rw.Signal
        armed -> Color(0xFFB24A16)
        else -> Color(0xB3121820)
    }
    val ring = when {
        reloading -> Rw.Amber
        armed && ready -> Color(0xFFFFB27A)
        armed -> Rw.Signal
        else -> Color.White.copy(alpha = 0.35f)
    }
    val textColor = when {
        reloading -> Rw.Amber
        armed && ready -> Rw.OnAccent
        armed -> Color.White
        else -> Color.White.copy(alpha = 0.5f)
    }

    Box(
        Modifier.size(88.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (armed || reloading) 1f else 0.62f }
            .then(gesture)
            .clip(CircleShape)
            .background(bg)
            .border(2.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 5.dp.toPx()
            val r = size.minDimension / 2f - inset
            val tl = Offset(inset, inset)
            val sz = Size(r * 2f, r * 2f)
            if (reloading) {
                drawArc(Color.White.copy(alpha = 0.18f), -90f, 360f, false, tl, sz, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                drawArc(Rw.Amber, -90f, 360f * reloadProgress.coerceIn(0f, 1f), false, tl, sz, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
            } else if (armed && cooldownFraction > 0f) {
                drawArc(Color.White.copy(alpha = 0.20f), -90f, 360f, false, tl, sz, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                val sweep = 360f * cooldownFraction.coerceIn(0f, 1f)
                drawArc(Rw.Amber, -90f + (360f - sweep), sweep, false, tl, sz, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
            }
            drawCircle(
                if (armed && ready) Color.Black.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.10f),
                radius = size.minDimension / 2f - 10.dp.toPx(),
                style = Stroke(1.dp.toPx()),
            )
        }
        Text(
            label,
            style = DisplayL.copy(fontSize = if (label.length > 4) 14.sp else 21.sp, lineHeight = 22.sp),
            color = textColor,
        )
    }
}

@Composable
private fun BoxScope.SoloReloadChip(controller: DroneSoloController) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.align(Alignment.BottomEnd).displayCutoutPadding().padding(end = 26.dp, bottom = 118.dp)
            .clip(RwCutSmall).background(RwSheet).border(1.dp, Rw.Amber.copy(alpha = 0.85f), RwCutSmall)
            .clickable(interactionSource = interaction, indication = null) { controller.reload() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(14.dp)) {
            val stroke = 2.dp.toPx()
            drawArc(
                Rw.Amber,
                startAngle = 35f,
                sweepAngle = 280f,
                useCenter = false,
                topLeft = Offset(stroke, stroke),
                size = Size(size.width - stroke * 2f, size.height - stroke * 2f),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val r = (size.minDimension - stroke * 2f) * 0.5f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val a = Math.toRadians(35.0)
            val p = Offset(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r)
            drawLine(Rw.Amber, p, Offset(p.x - 4.5.dp.toPx(), p.y - 1.dp.toPx()), stroke, StrokeCap.Round)
            drawLine(Rw.Amber, p, Offset(p.x + 0.5.dp.toPx(), p.y + 4.5.dp.toPx()), stroke, StrokeCap.Round)
        }
        Spacer(Modifier.width(6.dp))
        Text("RELOAD", style = DisplayL.copy(fontSize = 15.sp, lineHeight = 16.sp), color = Rw.Amber)
    }
}

// ====================================================================== overlays / sheets

private data class WaveBannerSpec(
    val kicker: String,
    val title: String,
    val subtitle: String,
    val duration: Long,
)

@Composable
private fun WaveBannerOverlay(state: DroneSoloState) {
    val kind = state.bannerKind ?: return
    if (state.bannerAtMs == Long.MIN_VALUE) return
    val age = state.simTimeMs - state.bannerAtMs
    val spec = when {
        kind == DroneBannerKind.WAVE_START && state.phase == DroneSoloPhase.PLAYING && age in 0L until DroneSoloSim.WAVE_BANNER_MS ->
            WaveBannerSpec(
                kicker = "INCOMING",
                title = "WAVE ${state.wave}",
                subtitle = "${state.waveTotal} HOSTILES  ·  POINT TO AIM  ·  TAP FIRE",
                duration = DroneSoloSim.WAVE_BANNER_MS,
            )
        kind == DroneBannerKind.WAVE_CLEAR && state.phase == DroneSoloPhase.INTERMISSION && age in 0L until DroneSoloSim.WAVE_CLEAR_BANNER_MS ->
            WaveBannerSpec(
                kicker = "SECTOR CLEAR",
                title = "WAVE ${state.wave} CLEAR",
                subtitle = "+${state.lastWaveBonus} BONUS  ·  +${DroneSoloSim.WAVE_CLEAR_HEAL} HP  ·  NEXT ${soloFormatSeconds(state.intermissionRemainingMs)}s",
                duration = DroneSoloSim.WAVE_CLEAR_BANNER_MS,
            )
        else -> return
    }
    val p = (age / spec.duration.toFloat()).coerceIn(0f, 1f)
    val enter = (age / 200f).coerceIn(0f, 1f)
    val exit = ((spec.duration - age) / 240f).coerceIn(0f, 1f)
    val alpha = minOf(enter, exit)
    val scale = 0.92f + 0.08f * enter + 0.025f * p

    Box(Modifier.fillMaxSize().padding(bottom = 66.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(48.dp).height(2.dp).background(Rw.Signal))
                Spacer(Modifier.width(10.dp))
                Text(
                    spec.kicker,
                    style = MicroTech.copy(shadow = SoloHudShadow, letterSpacing = 2.2.sp),
                    color = Rw.TextSoft,
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(48.dp).height(2.dp).background(Rw.Signal))
            }
            Spacer(Modifier.height(2.dp))
            Text(
                spec.title,
                style = DisplayXL.copy(
                    fontSize = 68.sp,
                    lineHeight = 68.sp,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 1.5.sp,
                    shadow = Shadow(Color.Black.copy(alpha = 0.65f), Offset(0f, 4f), 14f),
                ),
                color = Rw.Text,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                spec.subtitle,
                style = MicroTech.copy(shadow = SoloHudShadow, letterSpacing = 1.4.sp),
                color = Rw.Signal,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReadyOverlay(ui: DroneSoloUiState, onExit: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xA6060A10))) {
        Box(Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(start = 18.dp, top = 10.dp)) {
            GhostIconButton(IconKind.BACK, onExit, size = 42.dp, backing = true)
        }
        Column(
            Modifier.align(Alignment.Center).displayCutoutPadding().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(Rw.Signal))
                Spacer(Modifier.width(7.dp))
                Text("DRONE ASSAULT  ·  AR ROOM DEFENSE", style = MicroTech.copy(letterSpacing = 1.6.sp), color = Rw.Signal)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "SCANNING ROOM",
                style = DisplayXL.copy(
                    fontSize = 58.sp,
                    lineHeight = 58.sp,
                    fontStyle = FontStyle.Italic,
                    shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 4f), 12f),
                ),
                color = Rw.Text,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                (ui.trackingHint ?: DroneSoloController.STARTING_HINT).uppercase(),
                style = DisplayL.copy(fontSize = 22.sp, lineHeight = 24.sp, shadow = SoloHudShadow),
                color = if (ui.trackingOk) Rw.Success else Rw.Amber,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Point the phone at a textured surface and move it slowly. Drones appear in the room as soon as tracking locks.",
                style = BodyS.copy(fontSize = 13.sp),
                color = Rw.TextSoft,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FlatTag("HOLD LANDSCAPE", Rw.Muted)
                Box(Modifier.size(3.dp).background(Rw.Muted))
                FlatTag("MOVE SLOWLY", Rw.Muted)
                Box(Modifier.size(3.dp).background(Rw.Muted))
                FlatTag("ADD LIGHT", Rw.Muted)
            }
        }
    }
}

@Composable
private fun TrackingPausedOverlay(ui: DroneSoloUiState) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RwCutSmall).background(Color(0xE6101822)).border(1.dp, Rw.Amber.copy(alpha = 0.75f), RwCutSmall)
                .padding(horizontal = 24.dp, vertical = 13.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FlatTag("TRACKING ${ui.trackingLabel}", Rw.Amber)
            Spacer(Modifier.height(4.dp))
            Text(
                (ui.trackingHint ?: "MOVE PHONE SLOWLY").uppercase(),
                style = DisplayL.copy(fontSize = 24.sp, lineHeight = 26.sp),
                color = Rw.Text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Simulation frozen — add light, avoid glare, and pan slowly.",
                style = BodyS.copy(fontSize = 12.5.sp),
                color = Rw.TextSoft,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DroneSoloPauseSheet(
    state: DroneSoloState,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onBankExit: () -> Unit,
) {
    EmberSheet(Modifier.fillMaxWidth(0.72f), onScrimClick = null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    FlatTag("DRONE SOLO  ·  PAUSED", Rw.Amber)
                    Spacer(Modifier.height(2.dp))
                    Text("PAUSED", style = DisplayL.copy(fontSize = 38.sp, lineHeight = 40.sp), color = Rw.Text)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(soloFormatScore(state.score), style = MonoL.copy(fontSize = 32.sp, lineHeight = 32.sp), color = Rw.Signal)
                    FlatTag("WAVE ${state.wave}  ·  ${soloFormatClock(state.simTimeMs)}", Rw.Muted)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                EmberStat("WAVE", "${state.wave}", valueSize = 22)
                EmberStat("KILLS", "${state.kills}", valueSize = 22)
                EmberStat("HOSTILES", "${state.hostilesLeft}", valueSize = 22)
                EmberStat("ACCURACY", if (state.shotsFired == 0) "—" else "${(state.accuracy * 100f).roundToInt()}%", valueSize = 22)
                EmberStat("HEALTH", "${state.health}", valueSize = 22, tone = if (state.health > 30) Rw.Text else Rw.Danger)
            }
            Spacer(Modifier.height(12.dp))
            Hairline(Modifier.fillMaxWidth(), color = Rw.LineSoft)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MinButton("Resume", onResume, Modifier.weight(1.3f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 46.dp, fontSize = 20)
                MinButton("Restart", onRestart, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 46.dp, fontSize = 18)
                MinButton("Bank & Exit", onBankExit, Modifier.weight(1.25f).fillMaxHeight(), kind = MinButtonKind.DANGER, height = 46.dp, fontSize = 16)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Restart discards this run. Bank & Exit saves kills, accuracy and wave score to local Solo runs.",
                style = BodyS.copy(fontSize = 12.sp, lineHeight = 15.sp),
                color = Rw.Muted,
            )
        }
    }
}

@Composable
private fun DroneSoloConfirmLeaveSheet(state: DroneSoloState, onStay: () -> Unit, onLeave: () -> Unit) {
    EmberSheet(Modifier.fillMaxWidth(0.50f), onScrimClick = null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FlatTag("DRONE SOLO  ·  BANK RUN", Rw.Danger)
            Spacer(Modifier.height(4.dp))
            Text("END THIS RUN?", style = DisplayL.copy(fontSize = 32.sp, lineHeight = 33.sp), color = Rw.Text)
            Spacer(Modifier.height(6.dp))
            Text(
                "Wave ${state.wave}, ${state.kills} kills and ${soloFormatScore(state.score)} score will be saved to local standings.",
                style = BodyS.copy(fontSize = 13.5.sp),
                color = Rw.TextSoft,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MinButton("Stay", onStay, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 46.dp, fontSize = 18)
                MinButton("Leave", onLeave, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.DANGER, height = 46.dp, fontSize = 18)
            }
        }
    }
}

@Composable
private fun DroneSoloEndOverlay(
    state: DroneSoloState,
    weapon: WeaponSpec,
    onRedeploy: () -> Unit,
    onExit: () -> Unit,
) {
    val acc = if (state.shotsFired == 0) "—" else "${(state.accuracy * 100f).roundToInt()}%"
    EmberSheet(Modifier.fillMaxWidth(0.76f), onScrimClick = null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(30.dp).height(3.dp).background(Rw.Danger))
                        Spacer(Modifier.width(8.dp))
                        FlatTag("RUN SAVED LOCALLY  ·  ${weapon.name}", Rw.Muted)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text("SIGNAL LOST", style = DisplayL.copy(fontSize = 42.sp, lineHeight = 43.sp), color = Rw.Danger)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "DRONE ASSAULT OVER  ·  WAVE ${state.wave}  ·  ${soloFormatClock(state.simTimeMs)}",
                        style = MicroTech.copy(letterSpacing = 1.3.sp),
                        color = Rw.TextSoft,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    FlatTag("FINAL SCORE", Rw.Muted)
                    Text(soloFormatScore(state.score), style = MonoL.copy(fontSize = 42.sp, lineHeight = 42.sp), color = Rw.Signal)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                EmberStat("WAVE", "${state.wave}", valueSize = 22)
                EmberStat("KILLS", "${state.kills}", valueSize = 22)
                EmberStat("ACCURACY", acc, valueSize = 22)
                EmberStat("SHOTS", "${state.shotsFired}", valueSize = 22)
                EmberStat("HITS", "${state.shotsHit}", valueSize = 22)
            }
            Spacer(Modifier.height(10.dp))
            Hairline(Modifier.fillMaxWidth(), color = Rw.LineSoft)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MinButton("Redeploy", onRedeploy, Modifier.weight(1.25f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 46.dp, fontSize = 20)
                MinButton("Exit to Base", onExit, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 46.dp, fontSize = 18)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Saved to local Solo runs when the run ended. Redeploy starts a fresh wave 1.",
                style = BodyS.copy(fontSize = 12.sp, lineHeight = 15.sp),
                color = Rw.Muted,
            )
        }
    }
}

@Composable
private fun DroneSoloErrorOverlay(
    error: String,
    onRetry: () -> Unit,
    onSimFallback: () -> Unit,
    onExit: () -> Unit,
) {
    val blockInteraction = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(Color(0xD9060A10))
            .clickable(interactionSource = blockInteraction, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth(0.64f).clip(RwCut).background(RwSheet).border(1.dp, Rw.Line, RwCut)
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            FlatTag("AR SESSION UNAVAILABLE", Rw.Danger)
            Spacer(Modifier.height(3.dp))
            Text("LIVE AR COULD NOT START", style = DisplayL.copy(fontSize = 30.sp, lineHeight = 31.sp), color = Rw.Text)
            Spacer(Modifier.height(6.dp))
            Text(error, style = BodyS, color = Rw.TextSoft)
            Spacer(Modifier.height(8.dp))
            Text(
                "Retry the AR session, or continue in Offline Sim with the classic arena and bots.",
                style = BodyS.copy(fontSize = 12.sp, lineHeight = 15.sp),
                color = Rw.Muted,
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MinButton("Retry AR", onRetry, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 44.dp, fontSize = 18)
                MinButton("Use Offline Sim", onSimFallback, Modifier.weight(1.1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 16)
                MinButton("Exit", onExit, Modifier.weight(0.75f).fillMaxHeight(), kind = MinButtonKind.TEXT, height = 44.dp, fontSize = 16)
            }
        }
    }
}
