package com.realwar.app.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.realwar.app.AppGraph
import com.realwar.app.data.Weapons
import com.realwar.app.game.FeedTone
import com.realwar.app.game.HitMarkerKind
import com.realwar.app.game.SoloMatchController
import com.realwar.app.game.SoloUiState
import com.realwar.app.ui.components.EmberSheet
import com.realwar.app.ui.components.EmberStat
import com.realwar.app.ui.components.FlatTag
import com.realwar.app.ui.components.GhostIconButton
import com.realwar.app.ui.components.Hairline
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.components.MinSwitch
import com.realwar.app.ui.components.RwSheet
import com.realwar.app.ui.gl.WeaponViewmodel3D
import com.realwar.app.ui.gl.WeaponViewmodelHandle
import com.realwar.app.ui.gl.weaponAdsAnchor
import com.realwar.app.ui.gl.weaponEquipMs
import com.realwar.app.ui.gl.weaponModelAsset
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.DisplayXL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.MonoL
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM
import com.realwar.core.game.GamePhase
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val simIntrinsics = CameraIntrinsics(1505f, 1505f, 540f, 960f, 1080, 1920)

/** Pooled brass casing particle (normalised to viewport height so it scales across devices). */
private data class Casing(
    val t0: Long,
    val vx: Float,      // viewport-heights per second, +right
    val vy: Float,      // viewport-heights per second, +down (negative = up)
    val spin: Float,    // deg/s
    val size: Float,    // fraction of viewport height
    val x0: Float,      // rest spawn in viewport fractions
    val y0: Float,
)

/**
 * UI v3 Solo Training: carbon studio arena (ember horizon + hairline grid), neutral bone hologram
 * bots, live 3D first-person weapon viewmodel, and only the essential HUD numbers — timer, health,
 * ammo, reticle, AIM / FIRE. Everything else (pods, brackets, banners, skyline, aurora) is gone.
 * Mechanics remain the real core GameEngine + HitResolver.
 */
@Composable
fun SoloGameScreen(graph: AppGraph, onExit: () -> Unit) {
    val context = LocalContext.current
    val controller = remember { SoloMatchController(context, graph.settings, graph.telemetry, graph.sound) }
    val state by controller.state.collectAsState()
    var nowMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var confirmExit by remember { mutableStateOf(false) }
    val weapon = Weapons.all.firstOrNull { it.name == state.weaponName } ?: graph.settings.weapon
    var soundOn by remember { mutableStateOf(graph.settings.audioEnabled) }
    var hapticsOn by remember { mutableStateOf(graph.settings.hapticsEnabled) }
    val vmHandle = remember { WeaponViewmodelHandle() }
    val casings = remember { mutableStateListOf<Casing>() }
    var lastCasingShot by remember { mutableLongStateOf(-1L) }

    LaunchedEffect(Unit) {
        controller.start()
        while (true) {
            nowMs = SystemClock.uptimeMillis()
            delay(33)
        }
    }
    DisposableEffect(Unit) { onDispose { controller.dispose() } }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                val s = controller.state.value
                if (s.phase == GamePhase.PLAYING && !s.paused) controller.togglePause()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // Spawn pooled brass casings on every shot (max 8 live; deterministic per shot).
    LaunchedEffect(state.shotsFired, state.phase) {
        // Restart / rematch resets shotsFired to 0 — reset the high-water mark so casings keep spawning.
        if (state.shotsFired.toLong() < lastCasingShot) lastCasingShot = -1L
        if (state.phase == GamePhase.PLAYING && state.shotsFired > lastCasingShot) {
            val prev = lastCasingShot
            lastCasingShot = state.shotsFired.toLong()
            val nowT = SystemClock.uptimeMillis()
            val from = if (prev < 0L) state.shotsFired else (prev.toInt() + 1)
            for (n in from..state.shotsFired) {
                val r = Random(n * 7919 + 17)
                casings += Casing(
                    t0 = nowT + (n - from).coerceAtMost(2) * 14L,
                    vx = 0.42f + r.nextFloat() * 0.24f,
                    vy = -(0.62f + r.nextFloat() * 0.26f),
                    spin = (520f + r.nextFloat() * 520f) * (if (n % 2 == 0) 1f else -1f),
                    size = 0.0105f + r.nextFloat() * 0.0025f,
                    x0 = 0.615f + (r.nextFloat() - 0.5f) * 0.02f,
                    y0 = 0.54f + (r.nextFloat() - 0.5f) * 0.02f,
                )
            }
            while (casings.size > 8) casings.removeAt(0)
        }
    }
    BackHandler {
        when {
            confirmExit -> onExit()
            state.paused -> onExit()
            state.phase == GamePhase.PLAYING -> controller.togglePause()
            else -> onExit()
        }
    }

    Box(Modifier.fillMaxSize().background(Rw.Ink)) {
        // Arena + bots + reticle. Drag anywhere that is not a HUD control to look.
        Canvas(
            Modifier.fillMaxSize().pointerInput(controller) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    controller.onLookDrag(dragAmount.x, dragAmount.y)
                    vmHandle.onLookDelta(dragAmount.x, dragAmount.y)
                }
            },
        ) {
            val kickY = sceneKickY(nowMs, state)
            withTransform({ translate(0f, kickY) }) {
                drawArena(state, nowMs)
                drawBots(state, nowMs)
            }
        }

        // Live 3D first-person weapon viewmodel — full-screen transparent layer between arena and HUD.
        if (state.phase != GamePhase.ENDED && state.playerAlive && !state.paused) {
            val ads = remember(weapon.id) { weaponAdsAnchor(weapon.id) }
            WeaponViewmodel3D(
                assetPath = weaponModelAsset(weapon.id),
                recoilSignal = state.shotsFired,
                aiming = state.aiming && state.reloadStartedAtMs == 0L,
                modifier = Modifier.fillMaxSize(),
                fov = 40.0,
                reloadSignal = state.reloadCount,
                reloadStartedAtMs = state.reloadStartedAtMs,
                reloadDurationMs = state.reloadDurationMs,
                reloadEmpty = state.reloadWasEmpty,
                aimMs = weapon.aimMs,
                cooldownMs = weapon.cooldownMs,
                autoFire = weapon.autoFire,
                recoilScale = weapon.recoilScale,
                adsX = ads.x,
                adsY = ads.y,
                adsScale = ads.scale,
                equipMs = weaponEquipMs(weapon.id),
                handle = vmHandle,
            )
        }

        // Overlay above the weapon: casings, muzzle flash, reticle/hit feedback.
        Canvas(Modifier.fillMaxSize()) {
            drawCasings(casings, nowMs)
            drawMuzzleFlash(state, nowMs)
            drawCrosshair(state, nowMs)
        }

        // ---------- Minimal HUD ----------
        if (state.phase != GamePhase.ENDED) {
            // Pause (top-left)
            Box(Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(start = 18.dp, top = 12.dp)) {
                GhostIconButton(IconKind.PAUSE, { if (state.phase == GamePhase.PLAYING) controller.togglePause() else onExit() }, size = 40.dp, backing = true)
            }
            // Kill feed: crisp bare lines, max 2
            Column(
                Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(start = 22.dp, top = 62.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                state.killFeed.takeLast(2).forEach { entry ->
                    val color = when {
                        entry.text.contains("HIT YOU", ignoreCase = true) -> Rw.Danger
                        entry.tone == FeedTone.KILL -> Rw.Signal
                        entry.tone == FeedTone.DEATH -> Rw.Danger
                        entry.tone == FeedTone.HIT -> Rw.Success
                        else -> Rw.TextSoft
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(2.5.dp).height(11.dp).background(color))
                        Spacer(Modifier.width(6.dp))
                        Text(entry.text, style = BodyS.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, lineHeight = 14.sp), color = color, maxLines = 1)
                    }
                }
            }
            // Timer top-centre (clean floating readout, no box clutter)
            Column(
                Modifier.align(Alignment.TopCenter).displayCutoutPadding().padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    formatClock(state.remainingMs),
                    style = MonoL.copy(fontSize = 30.sp, lineHeight = 30.sp),
                    color = if (state.remainingMs < 30_000 && state.phase == GamePhase.PLAYING) Rw.Danger else Rw.Text,
                )
                Spacer(Modifier.height(3.dp))
                val frac = (state.remainingMs.toFloat() / state.matchDurationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.width(96.dp).height(2.5.dp).background(Color.White.copy(alpha = 0.16f))) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (state.remainingMs < 30_000) Rw.Danger else Rw.Signal))
                }
                Spacer(Modifier.height(3.dp))
                FlatTag("FIRST TO 15", Rw.TextSoft)
            }
            // Ammo top-right + Light-Wars-style vertical segmented ammo tick bar
            val reloading = state.reloadingFraction > 0f
            val lowThreshold = max(1, (state.magSize * 0.3f).roundToInt())
            val lowAmmo = !reloading && state.ammoLeft <= lowThreshold
            val emptyAmmo = !reloading && state.ammoLeft <= 0
            Column(
                Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(end = 24.dp, top = 10.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${state.ammoLeft}",
                        style = MonoL.copy(fontSize = 32.sp, lineHeight = 31.sp),
                        color = when {
                            reloading -> Rw.Amber
                            emptyAmmo -> Rw.Danger
                            lowAmmo -> Rw.Amber
                            else -> Rw.Text
                        },
                    )
                    Text(" / ${state.magSize}", style = MonoM.copy(fontSize = 14.sp), color = Rw.Muted, modifier = Modifier.padding(bottom = 4.dp))
                }
                Spacer(Modifier.height(6.dp))
                // Vertical segmented ammo column (top = full, bottom 25% turns red)
                val segs = state.magSize.coerceIn(1, 24)
                val lowCut = max(1, (segs * 0.3f).roundToInt())
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    for (idx in segs downTo 1) {
                        val filled = idx <= state.ammoLeft
                        val segColor = when {
                            reloading -> if (idx <= lowCut) Rw.Amber.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f)
                            filled && lowAmmo -> if (idx <= lowCut) Rw.Danger else Rw.Amber
                            filled -> Rw.Text
                            lowAmmo -> Rw.Amber.copy(alpha = 0.22f)
                            else -> Color.White.copy(alpha = 0.14f)
                        }
                        Box(Modifier.width(if (idx == lowCut) 16.dp else 12.dp).height(3.dp).background(segColor))
                    }
                }
                if (reloading || lowAmmo) {
                    Spacer(Modifier.height(4.dp))
                    FlatTag(if (reloading) "RELOADING" else "LOW AMMO", if (reloading || lowAmmo) Rw.Amber else Rw.Danger)
                }
            }
            // Health rail left-middle (aligned cleanly with horizon)
            val hp = state.playerHealth
            val hpColor = when { hp > 55 -> Rw.Success; hp > 30 -> Rw.Amber; else -> Rw.Danger }
            Column(
                Modifier.align(Alignment.CenterStart).displayCutoutPadding().padding(start = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("$hp", style = MonoL.copy(fontSize = 24.sp, lineHeight = 24.sp), color = hpColor)
                Spacer(Modifier.height(5.dp))
                Box(Modifier.width(6.dp).height(90.dp).background(Color.White.copy(alpha = 0.14f))) {
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight((hp / 100f).coerceIn(0f, 1f))
                            .background(hpColor),
                    )
                }
            }
            // AIM (hold) bottom-left — dimmed & inert while reloading
            Box(
                Modifier.align(Alignment.BottomStart).displayCutoutPadding().padding(start = 28.dp, bottom = 20.dp)
                    .pointerInput(controller, reloading) {
                        detectTapGestures(onPress = {
                            if (!reloading) {
                                controller.setAiming(true)
                                tryAwaitRelease()
                                controller.setAiming(false)
                            }
                        })
                    },
            ) { AimButton(active = state.aiming && !reloading) }
            // ReloadChip above-right of FIRE (appears after any shot while mag is not full)
            val canReload = state.phase == GamePhase.PLAYING && state.playerAlive && !state.paused &&
                !reloading && state.ammoLeft < state.magSize
            if (canReload) {
                Box(Modifier.align(Alignment.BottomEnd).displayCutoutPadding().padding(end = 40.dp, bottom = 108.dp)) {
                    ReloadChip(urgent = state.ammoLeft <= 0, onClick = { controller.reload() })
                }
            }
            // Red "RELOAD" prompt near centre when low / empty
            if ((lowAmmo || emptyAmmo) && state.playerAlive && !reloading && state.phase == GamePhase.PLAYING) {
                val pulse = if (emptyAmmo) 0.66f + 0.34f * (0.5f + 0.5f * sin((nowMs % 1200L) / 1200f * 2f * PI.toFloat())) else 0.9f
                Text(
                    "RELOAD",
                    style = DisplayL.copy(fontSize = 22.sp, lineHeight = 22.sp),
                    color = Rw.Danger.copy(alpha = pulse),
                    modifier = Modifier.align(Alignment.Center).offset(x = (-30).dp, y = 64.dp),
                )
            }
            // FIRE bottom-right — press = immediate shot (or hold-to-fire for HORNET-9); disabled mid-reload
            Box(Modifier.align(Alignment.BottomEnd).displayCutoutPadding().padding(end = 28.dp, bottom = 16.dp)) {
                val canPull = state.phase == GamePhase.PLAYING && state.playerAlive && !state.paused && !reloading
                val readyNow = canPull && state.cooldownFraction <= 0f && !reloading
                FireButton(
                    label = if (reloading) "RELOAD" else "FIRE",
                    enabled = canPull,
                    ready = readyNow,
                    progress = if (reloading) (1f - state.reloadingFraction).coerceIn(0f, 1f) else state.cooldownFraction,
                    onPress = {
                        if (weapon.autoFire) controller.setTriggerHeld(true) else controller.fire()
                    },
                    onRelease = { if (weapon.autoFire) controller.setTriggerHeld(false) },
                )
            }
        }

        // Respawn banner (flat sheet chip)
        if (state.phase == GamePhase.PLAYING && !state.playerAlive && !state.paused) {
            Box(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(10.dp)).background(RwSheet).padding(horizontal = 26.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SIGNAL LOST", style = DisplayL.copy(fontSize = 28.sp, lineHeight = 29.sp), color = Rw.Danger)
                    Spacer(Modifier.height(2.dp))
                    FlatTag("REDEPLOYING IN ${String.format(Locale.US, "%.1f", state.respawnRemainingMs / 1000.0)}s", Rw.Muted)
                }
            }
        }

        // Countdown (LOBBY)
        if (state.phase == GamePhase.LOBBY) {
            Box(Modifier.fillMaxSize().background(Color(0xC2050608)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FlatTag("DEPLOYMENT IN", Rw.Muted)
                    Text(
                        "${ceil(state.countdownMs / 1000.0).toInt().coerceAtLeast(1)}",
                        style = DisplayXL.copy(fontSize = 92.sp, lineHeight = 92.sp),
                        color = Rw.Text,
                    )
                    Spacer(Modifier.height(4.dp))
                    FlatTag(if (weapon.autoFire) "DRAG TO AIM  ·  HOLD AIM TO FOCUS  ·  HOLD FIRE = AUTO" else "DRAG TO AIM  ·  HOLD AIM TO FOCUS  ·  TAP FIRE", Rw.Muted)
                }
            }
        }

        // Pause sheet
        if (state.paused) {
            EmberSheet(Modifier.fillMaxWidth(0.78f).height(264.dp), onScrimClick = null) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp)) {
                    Column(Modifier.weight(1.05f)) {
                        Text("PAUSED", style = DisplayL.copy(fontSize = 34.sp, lineHeight = 35.sp), color = Rw.Text)
                        Spacer(Modifier.height(2.dp))
                        FlatTag("${state.playerKills} ELIMS  ·  ${formatClock(state.elapsedMs)}  ·  ${weapon.name}", Rw.Muted)
                        Spacer(Modifier.weight(1f))
                        MinButton("RESUME", { controller.togglePause() }, Modifier.fillMaxWidth(), kind = MinButtonKind.PRIMARY, height = 46.dp, fontSize = 20)
                        Spacer(Modifier.height(8.dp))
                        MinButton("RESTART", { confirmExit = false; controller.start() }, Modifier.fillMaxWidth(), kind = MinButtonKind.GHOST, height = 40.dp, fontSize = 16)
                        Spacer(Modifier.height(8.dp))
                        MinButton("EXIT", { confirmExit = true }, Modifier.fillMaxWidth(), kind = MinButtonKind.DANGER, height = 38.dp, fontSize = 15)
                    }
                    Spacer(Modifier.width(20.dp))
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Rw.Line))
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.width(214.dp).fillMaxHeight()) {
                        FlatTag("MATCH CONTROLS", Rw.Muted)
                        Spacer(Modifier.height(8.dp))
                        PauseOptionRow("RESET CALIBRATION") { graph.settings.resetCalibration(); graph.sound.uiTap() }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("SOUND", style = LabelCaps, color = Rw.Muted, modifier = Modifier.weight(1f))
                            MinSwitch(soundOn) { soundOn = it; graph.settings.audioEnabled = it; graph.syncSound() }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("HAPTICS", style = LabelCaps, color = Rw.Muted, modifier = Modifier.weight(1f))
                            MinSwitch(hapticsOn) { hapticsOn = it; graph.settings.hapticsEnabled = it; graph.syncSound() }
                        }
                        Spacer(Modifier.height(10.dp))
                        FlatTag("DRAG = LOOK  ·  HOLD AIM = ZOOM", Rw.Dim)
                    }
                }
            }
        }

        // Confirm leave modal
        if (confirmExit) {
            EmberSheet(Modifier.width(430.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("END THIS RUN?", style = DisplayL.copy(fontSize = 26.sp, lineHeight = 27.sp), color = Rw.Text)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Your run ends here. Kills are saved to local standings if the match had started.",
                        style = BodyS.copy(fontSize = 13.5.sp), color = Rw.Muted, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MinButton("Stay", { confirmExit = false }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 17)
                        MinButton("Leave", { onExit() }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.DANGER, height = 44.dp, fontSize = 17)
                    }
                }
            }
        }

        // End-of-run sheet
        if (state.phase == GamePhase.ENDED) {
            EmberSheet(Modifier.fillMaxWidth(0.80f).height(242.dp)) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.width(32.dp).height(3.dp).background(if (state.playerWon) Rw.Success else Rw.Danger))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (state.playerWon) "VICTORY" else "DEFEATED",
                            style = DisplayL.copy(fontSize = 36.sp, lineHeight = 37.sp),
                            color = if (state.playerWon) Rw.Success else Rw.Danger,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            EmberStat("ELIMS", "${state.playerKills}", valueSize = 22)
                            EmberStat("SHOTS", "${state.shotsFired}", valueSize = 22)
                            EmberStat("ACC", if (state.shotsFired == 0) "—" else "${state.shotsHit * 100 / state.shotsFired}%", valueSize = 22)
                        }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MinButton("Rematch", { controller.start() }, Modifier.weight(1.05f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 44.dp, fontSize = 20)
                            MinButton("Return to Base", { onExit() }, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 14)
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Rw.LineSoft))
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.width(206.dp).fillMaxHeight()) {
                        FlatTag("STANDINGS", Rw.Muted)
                        Spacer(Modifier.height(6.dp))
                        val rows = buildList {
                            add(Triple(1, graph.settings.callsign, state.playerKills))
                            state.bots.forEach { b -> add(Triple(b.id, b.name, b.kills)) }
                        }.sortedByDescending { it.third }
                        rows.forEachIndexed { i, (id, name, kills) ->
                            if (i > 0) Hairline(Modifier.fillMaxWidth())
                            Row(
                                Modifier.fillMaxWidth().height(28.dp)
                                    .then(if (id == 1) Modifier.background(Rw.PanelHigh, RoundedCornerShape(4.dp)) else Modifier)
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("#${i + 1}", style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = if (id == 1) Rw.Signal else Rw.Muted, modifier = Modifier.width(22.dp))
                                Text(name, style = BodyS.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 15.sp), color = Rw.Text, modifier = Modifier.weight(1f), maxLines = 1)
                                Text("$kills ELIMS", style = MonoM.copy(fontSize = 11.sp), color = if (id == 1) Rw.Text else Rw.Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PauseOptionRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(34.dp).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = TitleM.copy(fontSize = 15.sp, lineHeight = 17.sp), color = Rw.Text)
    }
    Hairline(Modifier.fillMaxWidth())
}

/** Tactical hold-to-aim ring. */
@Composable
private fun AimButton(active: Boolean) {
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(50))
            .background(if (active) Color(0x3DFF6B19) else Color(0x880B0D0F)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(if (active) Rw.Signal else Rw.Line, radius = size.minDimension / 2f - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()))
            drawCircle(if (active) Rw.Signal else Rw.TextSoft.copy(alpha = 0.25f), radius = size.minDimension / 2f - 6.dp.toPx(), style = Stroke(1.dp.toPx()))
        }
        Text("AIM", style = TitleM.copy(fontSize = 15.sp, lineHeight = 16.sp), color = if (active) Rw.Signal else Rw.Text)
    }
}

/** Tactical FIRE trigger disc with outer steel bezel, progress arc and press/release hooks. */
@Composable
private fun FireButton(label: String, enabled: Boolean, progress: Float, ready: Boolean, onPress: () -> Unit, onRelease: () -> Unit) {
    Box(
        Modifier.size(78.dp).clip(RoundedCornerShape(50))
            .background(if (ready) Rw.Signal else Rw.PanelHigh)
            .border(2.dp, if (ready) Color(0xFFFF9B63) else Rw.Line, RoundedCornerShape(50))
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
                val col = if (label == "RELOAD") Rw.Amber else Rw.Text.copy(alpha = 0.8f)
                drawArc(col, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = Offset(5.dp.toPx(), 5.dp.toPx()), size = Size(size.width - 10.dp.toPx(), size.height - 10.dp.toPx()), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Text(
            label,
            style = DisplayL.copy(fontSize = if (label.length > 4) 13.sp else 19.sp, lineHeight = 20.sp),
            color = if (ready) Rw.OnAccent else if (enabled) Rw.Text else Rw.Muted,
        )
    }
}

/** Circular reload chip above-right of FIRE; turns danger red when the magazine is empty. */
@Composable
private fun ReloadChip(urgent: Boolean, onClick: () -> Unit) {
    val ring = if (urgent) Rw.Danger else Rw.Text
    Box(
        Modifier.size(46.dp).clip(RoundedCornerShape(50))
            .background(Color(0xAA0B0D0F))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 1.8.dp.toPx()
            drawCircle(ring, radius = size.minDimension / 2f - sw, style = Stroke(sw))
            // Original rotate-arrow glyph: 280° arc + small arrowhead.
            val r = size.minDimension * 0.22f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawArc(ring, -60f, 280f, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(2.1.dp.toPx(), cap = StrokeCap.Round))
            val a = Math.toRadians(-60.0)
            val tip = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
            val tx = -sin(a).toFloat(); val ty = cos(a).toFloat()
            val nx = cos(a).toFloat(); val ny = sin(a).toFloat()
            drawLine(ring, tip, Offset(tip.x + tx * (-7.dp.toPx()) + nx * 5.dp.toPx(), tip.y + ty * (-7.dp.toPx()) + ny * 5.dp.toPx()), 2.1.dp.toPx(), StrokeCap.Round)
            drawLine(ring, tip, Offset(tip.x + tx * (-7.dp.toPx()) - nx * 5.dp.toPx(), tip.y + ty * (-7.dp.toPx()) - ny * 5.dp.toPx()), 2.1.dp.toPx(), StrokeCap.Round)
        }
    }
}

private fun formatClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

// ------------------------------------------------------------------ Canvas rendering (environment, targets, reticle)

private fun DrawScope.drawArena(state: SoloUiState, nowMs: Long) {
    val w = size.width; val h = size.height
    // Bright cobalt-blue studio training range (matches lobby sky-studio palette)
    drawRect(Brush.verticalGradient(listOf(Color(0xFF1958AD), Color(0xFF144285), Color(0xFF0E2B57)), startY = 0f, endY = h))
    val horizonY = h * 0.47f + state.pitch * h * 0.54f
    val horizonX = w * 0.5f + sin(state.yaw) * w * 0.70f
    // bright luminous horizon glow
    drawCircle(
        Brush.radialGradient(listOf(Color(0x885CC6FF), Color(0x38FF7A26), Color.Transparent), center = Offset(horizonX, horizonY), radius = w * 0.52f),
        radius = w * 0.52f, center = Offset(horizonX, horizonY),
    )
    // crisp glowing horizon line
    drawRect(
        Brush.verticalGradient(listOf(Rw.Cyan.copy(alpha = 0.28f), Color.Transparent), startY = horizonY, endY = horizonY + 26.dp.toPx()),
        topLeft = Offset(0f, horizonY), size = Size(w, 26.dp.toPx()),
    )
    drawLine(Rw.Cyan.copy(alpha = 0.78f), Offset(0f, horizonY), Offset(w, horizonY), 1.6f)
    // floor: bright cobalt deck + crisp perspective grid
    drawRect(
        Brush.verticalGradient(listOf(Color(0xFF174A8F), Color(0xFF0D2850)), startY = horizonY, endY = h),
        topLeft = Offset(0f, horizonY), size = Size(w, h - horizonY),
    )
    val grid = Color(0xFF8ED8FF).copy(alpha = 0.16f)
    for (i in -10..10) {
        val xTop = horizonX + (i * w * 0.05f)
        val xBot = w * 0.5f + (i * w * 0.34f) - sin(state.yaw) * w * 0.5f
        drawLine(grid, Offset(xTop, horizonY), Offset(xBot, h), 1f)
    }
    for (k in 1..9) {
        val t = k / 9f
        val y = horizonY + (h - horizonY) * (t * t * 0.94f + t * 0.06f)
        drawLine(Color(0xFF8ED8FF).copy(alpha = 0.12f), Offset(0f, y), Offset(w, y), 1f)
    }
    // side vignette
    drawRect(Brush.horizontalGradient(listOf(Color(0x66000000), Color.Transparent, Color(0x66000000))))
    // damage vignette
    val sinceDmg = nowMs - state.damageFlashAtMs
    if (sinceDmg in 0..520 && state.damageFlashAtMs > 0) {
        val a = (1f - sinceDmg / 520f).coerceIn(0f, 1f) * 0.45f
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Rw.Danger.copy(alpha = a)), center = Offset(w / 2, h / 2), radius = size.maxDimension * 0.6f))
    }
}

private fun DrawScope.drawBots(state: SoloUiState, nowMs: Long) {
    val zoom = if (state.aiming) 1.55f else 1f
    val cam = CameraModel(
        Pose(Vec3(0f, 1.5f, 0f), Quat.fromYawPitch(state.yaw, state.pitch)),
        simIntrinsics.copy(fx = simIntrinsics.fx * zoom, fy = simIntrinsics.fy * zoom),
    )
    val w = size.width; val h = size.height
    val sorted = state.bots.sortedByDescending { b -> -b.pose.position.z }
    for (bot in sorted) {
        if (!bot.alive) continue
        val locked = state.targetId == bot.id && state.phase == GamePhase.PLAYING
        val col = if (locked) Rw.Signal else Rw.Text
        val capsule = com.realwar.core.hit.BodyCalibration.DEFAULT.estimateCapsule(bot.pose)
        val box = cam.projectCapsuleBox(capsule) ?: continue
        val cx = w / 2f; val cy = h * 0.47f
        val scaleH = h * 1.02f
        val scaleW = w * 0.34f
        val left = cx + (box.left - 0.5f) * scaleW * 2f
        val right = cx + (box.right - 0.5f) * scaleW * 2f
        val top = cy + (box.top - 0.5f) * scaleH * 2f * 0.62f
        val bottom = cy + (box.bottom - 0.5f) * scaleH * 2f * 0.62f
        val bw = max(10f, (right - left) * 0.72f); val bh = max(24f, (bottom - top) * 0.86f)
        val l = (left + right) / 2f - bw / 2f; val t = top + (bottom - top) * 0.04f
        val r = l + bw; val b = t + bh
        if (r < -20f || l > w + 20f) continue
        val core = Offset((l + r) / 2f, t + bh * 0.15f)
        val blink = 0.65f + 0.35f * sin((nowMs % 1200) / 1200f * 2f * kotlin.math.PI.toFloat())
        // base ring
        drawOval(col.copy(alpha = 0.16f), topLeft = Offset(l - bw * 0.24f, b - bh * 0.03f), size = Size(bw * 1.48f, bh * 0.09f))
        drawOval(col.copy(alpha = 0.38f), topLeft = Offset(l - bw * 0.24f, b - bh * 0.03f), size = Size(bw * 1.48f, bh * 0.09f), style = Stroke(1.2f))
        // body capsule: neutral translucent fill + bone outline
        drawRoundRect(
            Brush.verticalGradient(listOf(col.copy(alpha = 0.20f), col.copy(alpha = 0.05f), Color.Transparent), startY = t, endY = b),
            topLeft = Offset(l, t + bh * 0.08f), size = Size(bw, bh * 0.9f), cornerRadius = CornerRadius(bw * 0.42f, bw * 0.42f),
        )
        drawRoundRect(col.copy(alpha = 0.85f), topLeft = Offset(l, t + bh * 0.08f), size = Size(bw, bh * 0.9f), cornerRadius = CornerRadius(bw * 0.42f, bw * 0.42f), style = Stroke(max(1.6f, bw * 0.03f)))
        // thin inner scanlines
        val clipPath = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(l + 1f, t + bh * 0.09f, r - 1f, b - bh * 0.03f, CornerRadius(bw * 0.4f, bw * 0.4f))) }
        clipPath(clipPath) {
            var sy = t + ((nowMs / 10f) % max(1f, bh))
            while (sy < b) {
                drawLine(Color.White.copy(alpha = 0.06f), Offset(l, sy), Offset(r, sy), 1.2f)
                sy += 8f
            }
        }
        // head ring + visor
        drawCircle(col.copy(alpha = 0.8f), bw * 0.24f, core, style = Stroke(max(1.6f, bw * 0.035f)))
        drawLine(col, Offset(core.x - bw * 0.13f, core.y), Offset(core.x + bw * 0.13f, core.y), max(1.8f, bw * 0.05f), StrokeCap.Round)
        // energy core dot
        val coreY = t + bh * 0.44f
        drawCircle(col.copy(alpha = 0.22f * blink), bw * 0.14f, Offset(core.x, coreY))
        drawCircle(col.copy(alpha = 0.9f), bw * 0.045f, Offset(core.x, coreY))
        // lock brackets (only on the current target)
        if (locked) {
            val pad = max(8f, bw * 0.16f)
            val ll = l - pad; val tt = t - pad; val rr = r + pad; val bb = b + pad
            val arm = max(12f, (rr - ll) * 0.22f)
            val corners = listOf(floatArrayOf(ll, tt, 1f, 0f), floatArrayOf(ll, tt, 0f, 1f), floatArrayOf(rr, tt, -1f, 0f), floatArrayOf(rr, tt, 0f, 1f), floatArrayOf(ll, bb, 1f, 0f), floatArrayOf(ll, bb, 0f, -1f), floatArrayOf(rr, bb, -1f, 0f), floatArrayOf(rr, bb, 0f, -1f))
            for (c4 in corners) {
                val st = Offset(c4[0], c4[1])
                drawLine(Rw.Signal, st, Offset(st.x + c4[2] * arm, st.y + c4[3] * arm), max(2.2f, w * 0.0035f), StrokeCap.Square)
            }
        }
        // nameplate — clamped below the top HUD (timer ends ~ 86 dp from top)
        val labelY = (t - 22.dp.toPx()).coerceAtLeast(96.dp.toPx())
        val dist = Vec3(bot.pose.position.x, bot.pose.position.y, bot.pose.position.z).length()
        drawIntoCanvas { canvas ->
            val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (if (locked) Rw.Signal else Rw.Text).copy(alpha = 0.95f).toArgb()
                textSize = 12.dp.toPx(); typeface = Typeface.create("monospace", Typeface.BOLD); textAlign = Paint.Align.CENTER
                setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(220, 155, 158, 164)
                textSize = 9.5.dp.toPx(); typeface = Typeface.create("monospace", Typeface.NORMAL); textAlign = Paint.Align.CENTER
                setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
            }
            canvas.nativeCanvas.drawText(bot.name, core.x, labelY, namePaint)
            canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1fm · %d", dist, bot.health), core.x, labelY + 11.dp.toPx(), subPaint)
        }
        // 3 dp bone HP bar
        val barW = max(40.dp.toPx(), bw * 0.9f).coerceAtMost(88.dp.toPx())
        val bx = core.x - barW / 2; val by = (t - 4.dp.toPx()).coerceAtLeast(104.dp.toPx())
        val hpFrac = (bot.health / bot.maxHealth.toFloat()).coerceIn(0f, 1f)
        drawRect(Rw.Line.copy(alpha = 0.8f), Offset(bx, by), Size(barW, 3.dp.toPx()))
        drawRect(col, Offset(bx, by), Size(barW * hpFrac, 3.dp.toPx()))
    }
}

private fun DrawScope.sceneKickY(nowMs: Long, state: SoloUiState): Float {
    val t = nowMs - state.shotPulseAtMs
    if (state.shotPulseAtMs <= 0L || t < 0 || t > 320) return 0f
    val ts = t / 1000f
    val ampDeg = when {
        state.aiming -> 0.7f
        state.weaponName.contains("HORNET") -> 0.75f
        else -> 1.1f
    }
    val deg = ampDeg * exp(-ts / 0.085f) * (1f - cos(ts / 0.035f))
    return (deg / 40f) * size.height * 0.9f
}

private fun DrawScope.drawCasings(casings: List<Casing>, nowMs: Long) {
    val h = size.height
    val w = size.width
    val gravity = 1.95f * h
    for (c in casings) {
        val t = (nowMs - c.t0) / 1000f
        if (t < 0f || t > 0.42f) continue
        val x = c.x0 * w + c.vx * h * t
        val y = c.y0 * h + c.vy * h * t + 0.5f * gravity * t * t
        val alpha = ((1f - t / 0.42f) / 0.25f).coerceIn(0f, 1f) * 0.95f
        val len = c.size * h * 1.9f
        val wid = c.size * h * 0.72f
        val rad = Math.toRadians((c.spin * t).toDouble()).toFloat()
        val cs = cos(rad); val sn = sin(rad)
        val hx = len / 2f; val hy = wid / 2f
        fun pt(px: Float, py: Float) = Offset(x + px * cs - py * sn, y + px * sn + py * cs)
        val path = Path().apply {
            val a = pt(-hx, -hy); moveTo(a.x, a.y)
            val b = pt(hx, -hy); lineTo(b.x, b.y)
            val c2 = pt(hx, hy); lineTo(c2.x, c2.y)
            val d = pt(-hx, hy); lineTo(d.x, d.y)
            close()
        }
        drawPath(path, Color(0xFFD79A4A).copy(alpha = alpha))
        drawPath(path, Color(0xFF7A4E1E).copy(alpha = alpha * 0.8f), style = Stroke(0.8f))
    }
}

private fun DrawScope.drawMuzzleFlash(state: SoloUiState, nowMs: Long) {
    val since = nowMs - state.shotPulseAtMs
    if (state.shotPulseAtMs <= 0L || since < 0 || since > 45) return
    val a = (1f - since / 45f).coerceIn(0f, 1f)
    val mx = size.width * (if (state.aiming) 0.462f else 0.545f)
    val my = size.height * (if (state.aiming) 0.648f else 0.655f)
    val r = size.height * (0.055f + 0.03f * (1f - a))
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFFFF2C8).copy(alpha = 0.85f * a), Color(0xFFFFB347).copy(alpha = 0.5f * a), Color.Transparent),
            center = Offset(mx, my), radius = r,
        ),
        radius = r, center = Offset(mx, my),
    )
    drawLine(Color(0xFFFFE3A8).copy(alpha = 0.8f * a), Offset(mx - r * 1.5f, my), Offset(mx + r * 1.5f, my), 2.2f, StrokeCap.Round)
    drawLine(Color(0xFFFFE3A8).copy(alpha = 0.8f * a), Offset(mx, my - r * 1.0f), Offset(mx, my + r * 1.0f), 2.0f, StrokeCap.Round)
}

private fun DrawScope.drawCrosshair(state: SoloUiState, nowMs: Long) {
    val reloading = state.reloadingFraction > 0f
    val c = Offset(size.width / 2f, size.height * 0.47f)
    if (!reloading) {
        val sinceShot = (nowMs - state.shotPulseAtMs).coerceAtLeast(0L)
        val shotKick = if (state.shotPulseAtMs > 0L) 6.dp.toPx() * exp(-sinceShot / 70f) else 0f
        val locked = state.targetId != null && state.phase == GamePhase.PLAYING
        if (state.aiming) {
            // ADS: compact 4-tick reticle, gap expands on each shot and springs back.
            val base = 6.dp.toPx() + shotKick
            val len = 7.dp.toPx(); val sw = 1.9.dp.toPx()
            val col = if (locked) Rw.Signal else Rw.Text.copy(alpha = 0.95f)
            for (pass in 0..1) {
                val cc = if (pass == 0) Color.Black.copy(alpha = 0.5f) else col
                val w = if (pass == 0) sw + 2.dp.toPx() else sw
                drawLine(cc, Offset(c.x - base - len, c.y), Offset(c.x - base, c.y), w, StrokeCap.Round)
                drawLine(cc, Offset(c.x + base, c.y), Offset(c.x + base + len, c.y), w, StrokeCap.Round)
                drawLine(cc, Offset(c.x, c.y - base - len), Offset(c.x, c.y - base), w, StrokeCap.Round)
                drawLine(cc, Offset(c.x, c.y + base), Offset(c.x, c.y + base + len), w, StrokeCap.Round)
            }
            drawCircle(col, 1.8.dp.toPx(), c)
            if (locked) drawCircle(Rw.Signal.copy(alpha = 0.8f), 22.dp.toPx(), c, style = Stroke(1.3.dp.toPx()))
        } else {
            // Hip: no crosshair clutter, just a dim 2 dp accessibility dot.
            drawCircle(Color.White.copy(alpha = 0.24f), 2.0.dp.toPx(), c)
            if (locked) drawCircle(Rw.Signal.copy(alpha = 0.55f), 20.dp.toPx(), c, style = Stroke(1.2.dp.toPx()))
        }
    }
    // muzzle-to-crosshair shot tracer
    val sinceShot = nowMs - state.shotPulseAtMs
    if (sinceShot in 0..120) {
        val a = 1f - sinceShot / 120f
        val start = Offset(size.width * 0.60f, size.height * 0.72f)
        drawLine(
            Brush.linearGradient(
                listOf(Rw.Signal.copy(alpha = 0f), Rw.Signal.copy(alpha = 0.65f * a), Color(0xFFF3E3C3).copy(alpha = 0.9f * a)),
                start = start, end = c,
            ),
            start, c, 3.2f * a + 1f, StrokeCap.Round,
        )
    }
    // hit marker — 4 diagonal strokes: scale in over 50 ms, hold to 140 ms, fade by 200 ms
    val sinceHit = nowMs - state.hitMarkerAtMs
    if (state.hitMarker != null && sinceHit in 0..200) {
        val inT = (sinceHit / 50f).coerceIn(0f, 1f)
        val scale = 0.65f + 0.35f * inT
        val a = (if (sinceHit <= 140) 1f else 1f - (sinceHit - 140) / 60f).coerceIn(0f, 1f)
        val inner = 10.dp.toPx() * scale
        val outer = 21.dp.toPx() * scale
        val kill = state.hitMarker == HitMarkerKind.KILL
        val mc = if (kill) Rw.Signal else Color(0xFFF2EFE9)
        for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
            drawLine(mc.copy(alpha = a), Offset(c.x + sx * inner * 0.72f, c.y + sy * inner * 0.72f), Offset(c.x + sx * outer, c.y + sy * outer), if (kill) 3.8.dp.toPx() else 2.8.dp.toPx(), StrokeCap.Round)
        }
    }
}
