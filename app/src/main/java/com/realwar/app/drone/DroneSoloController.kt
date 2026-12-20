package com.realwar.app.drone

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.PowerManager
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState as ArTrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.realwar.app.AppGraph
import com.realwar.app.data.SoloRunRecord
import com.realwar.app.data.WeaponSpec
import com.realwar.app.data.Weapons
import com.realwar.core.math.CameraModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UI-facing snapshot of the live AR drone solo session. */
data class DroneSoloUiState(
    val sim: DroneSoloState = DroneSoloState(),
    val paused: Boolean = false,
    val trackingOk: Boolean = false,
    val trackingLabel: String = "STARTING",
    val trackingHint: String? = "Move phone slowly to scan the room",
    val cameraReady: Boolean = false,
    val error: String? = null,
)

/**
 * Owns the ARCore session, camera-only GL preview and the pure [DroneSoloSim] for Drone Assault.
 *
 * Threading: ARCore update + camera pose extraction run on the GL thread; simulation ticks, input,
 * sound, banking and telemetry run on the main thread via [step] and the input methods. The GL
 * thread publishes an immutable [CameraModel] snapshot that the main thread consumes.
 */
class DroneSoloController(
    context: Context,
    private val graph: AppGraph,
) {
    private val appContext = context.applicationContext
    val weaponSpec: WeaponSpec = Weapons.byId(graph.settings.weaponId)

    private val sim = DroneSoloSim(
        DroneSoloConfig(
            weapon = DroneWeapon(
                damage = weaponSpec.damage,
                cooldownMs = weaponSpec.cooldownMs,
                magSize = weaponSpec.magSize,
                reloadMs = weaponSpec.reloadMs,
                autoFire = weaponSpec.autoFire,
                id = weaponSpec.id,
                weaponClass = weaponSpec.weaponClass,
                reloadAction = weaponSpec.reloadAction,
                pellets = com.realwar.core.combat.CombatFxProfiles.pellets(weaponSpec.weaponClass),
            ),
            seed = 7331L,
        ),
    )

    /** Shared combat audiovisual pipeline (same presenter as every other mode). */
    val combat = com.realwar.app.combat.CombatPresenter(weaponSpec, graph.sound).also {
        it.preload()
        it.fx.quality = com.realwar.app.ui.fx.FxQuality.detect(context)
    }

    private val renderer = DroneSoloRenderer(
        renderCallback = { r -> renderFrame(r) },
        surfaceChangedCallback = { w, h -> onSurfaceChanged(w, h) },
        cameraTextureReady = { id -> onCameraTextureReady(id) },
    )

    val glView: GLSurfaceView = GLSurfaceView(context).apply {
        preserveEGLContextOnPause = true
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        keepScreenOn = true
    }

    private val _state = MutableStateFlow(
        DroneSoloUiState(
            sim = sim.state,
            paused = false,
            trackingOk = false,
            trackingLabel = "STARTING",
            trackingHint = STARTING_HINT,
            cameraReady = false,
            error = null,
        ),
    )
    val state: StateFlow<DroneSoloUiState> = _state.asStateFlow()

    // ------------------------------------------------------------------ ARCore / GL state

    private val lifecycleLock = Any()
    @Volatile private var session: Session? = null
    @Volatile private var sessionResumed = false
    @Volatile private var destroyed = false
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var cameraTextureId = 0
    private var surfaceW = 0
    private var surfaceH = 0
    private var lastDisplayW = -1
    private var lastDisplayH = -1
    private var lastDisplayRotation = -1
    private var consecutiveUpdateErrors = 0
    private var updateErrorLogged = false

    // Written by the GL thread, read by the main thread.
    @Volatile private var latestCamera: CameraModel? = null
    @Volatile private var trackingOkFlag = false
    @Volatile private var trackingLabel = "STARTING"
    @Volatile private var trackingHint: String? = STARTING_HINT
    @Volatile private var fatalError: String? = null

    // Main-thread run state.
    private var paused = false
    private var triggerHeld = false
    private var banked = false
    private var endedSoundPlayed = false
    private var lastSoundedDamageAtMs = Long.MIN_VALUE
    private var lastStepNs = 0L

    // ------------------------------------------------------------------ lifecycle

    /** Resumes the ARCore session and GL preview. Safe to call repeatedly. */
    fun resume() {
        synchronized(lifecycleLock) {
            if (destroyed) return
            if (session == null) createSessionLocked()
            val s = session
            if (s != null && !sessionResumed) {
                try {
                    s.resume()
                    sessionResumed = true
                    fatalError = null
                    consecutiveUpdateErrors = 0
                    updateErrorLogged = false
                } catch (t: Throwable) {
                    val msg = "Camera unavailable — ${t.javaClass.simpleName}${t.message?.let { ": $it" } ?: ""}"
                    fatalError = msg
                    graph.telemetry.logEvent("drone_solo_ar_error", mapOf("stage" to "resume", "error" to msg))
                }
            }
            if (sessionResumed) {
                glView.onResume()
                acquireWakeLock()
            }
        }
        graph.sound.combat.resumeAll()
        graph.sound.enterCombat()
        publish()
    }

    /** Pauses the ARCore session and GL preview (host lifecycle only; HUD pause only freezes the sim). */
    fun pause() {
        synchronized(lifecycleLock) {
            runCatching { glView.onPause() }
            runCatching { if (sessionResumed) session?.pause() }
            sessionResumed = false
            // Never let a stale pre-background camera snapshot drive a tick on foreground.
            latestCamera = null
            trackingOkFlag = false
            trackingLabel = "PAUSED"
            trackingHint = "MOVE PHONE SLOWLY TO SCAN THE ROOM"
            releaseWakeLock()
        }
        combat.stopTransient()
        graph.sound.combat.pauseAll()
        graph.sound.exitCombat()
    }

    /** Called on host ON_PAUSE: auto-pauses an active run so the player never returns mid-wave. */
    fun onHostPause() {
        if (!paused && sim.state.active) setPaused(true)
    }

    fun destroy() {
        synchronized(lifecycleLock) {
            if (destroyed) return
            destroyed = true
            combat.stopTransient()
            graph.sound.exitCombat()
            runCatching { glView.onPause() }
            runCatching { if (sessionResumed) session?.pause() }
            sessionResumed = false
            runCatching { session?.close() }
            session = null
            releaseWakeLock()
        }
        runCatching { graph.telemetry.logEvent("drone_solo_controller_destroy") }
    }

    /** Tears down a failed session and tries a clean one (used by the in-app error overlay). */
    fun retry() {
        synchronized(lifecycleLock) {
            if (destroyed) return
            runCatching { glView.onPause() }
            runCatching { if (sessionResumed) session?.pause() }
            sessionResumed = false
            runCatching { session?.close() }
            session = null
            lastDisplayW = -1
            lastDisplayH = -1
            lastDisplayRotation = -1
            fatalError = null
            latestCamera = null
            trackingOkFlag = false
            trackingLabel = "STARTING"
            trackingHint = STARTING_HINT
            consecutiveUpdateErrors = 0
            updateErrorLogged = false
            createSessionLocked()
            val s = session
            if (s != null) {
                try {
                    s.resume()
                    sessionResumed = true
                } catch (t: Throwable) {
                    val msg = "Camera unavailable — ${t.javaClass.simpleName}${t.message?.let { ": $it" } ?: ""}"
                    fatalError = msg
                    graph.telemetry.logEvent("drone_solo_ar_error", mapOf("stage" to "retry_resume", "error" to msg))
                }
            }
            if (sessionResumed) {
                glView.onResume()
                acquireWakeLock()
            }
        }
        publish()
    }

    private fun createSessionLocked() {
        try {
            val s = Session(appContext)
            val config = Config(s).apply {
                focusMode = Config.FocusMode.AUTO
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                planeFindingMode = Config.PlaneFindingMode.DISABLED
                depthMode = Config.DepthMode.DISABLED
                lightEstimationMode = Config.LightEstimationMode.DISABLED
                cloudAnchorMode = Config.CloudAnchorMode.DISABLED
                augmentedFaceMode = Config.AugmentedFaceMode.DISABLED
                instantPlacementMode = Config.InstantPlacementMode.DISABLED
            }
            s.configure(config)
            val tex = cameraTextureId
            if (tex != 0) glView.queueEvent { runCatching { s.setCameraTextureName(tex) } }
            session = s
            fatalError = null
            consecutiveUpdateErrors = 0
            updateErrorLogged = false
            graph.telemetry.logEvent(
                "drone_solo_ar_config",
                mapOf("mode" to "camera_only", "depth" to "DISABLED", "planes" to "DISABLED", "weapon" to weaponSpec.name),
            )
        } catch (t: Throwable) {
            session = null
            val msg = "ARCore session unavailable: ${t.javaClass.simpleName}${t.message?.let { ": $it" } ?: ""}"
            fatalError = msg
            graph.telemetry.logEvent("drone_solo_ar_error", mapOf("stage" to "create", "error" to msg))
        }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RealWar:droneSolo").apply {
                setReferenceCounted(false)
                acquire(30 * 60 * 1000L)
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    // ------------------------------------------------------------------ GL thread

    private fun onCameraTextureReady(id: Int) {
        cameraTextureId = id
        if (id != 0) {
            glView.queueEvent { runCatching { session?.setCameraTextureName(id) } }
        }
    }

    private fun onSurfaceChanged(w: Int, h: Int) {
        surfaceW = w
        surfaceH = h
        applyDisplayGeometry(force = true)
    }

    @Suppress("DEPRECATION")
    private fun displayRotation(): Int {
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return when (wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0) {
            Surface.ROTATION_90 -> 1
            Surface.ROTATION_180 -> 2
            Surface.ROTATION_270 -> 3
            else -> 0
        }
    }

    private fun applyDisplayGeometry(force: Boolean = false) {
        val s = session ?: return
        val w = surfaceW
        val h = surfaceH
        if (w <= 0 || h <= 0) return
        val rotation = displayRotation()
        if (!force && w == lastDisplayW && h == lastDisplayH && rotation == lastDisplayRotation) return
        lastDisplayW = w
        lastDisplayH = h
        lastDisplayRotation = rotation
        runCatching { s.setDisplayGeometry(rotation, w, h) }
            .onFailure { Log.w(TAG, "setDisplayGeometry failed: ${it.message}") }
    }

    private fun renderFrame(r: DroneSoloRenderer) {
        if (destroyed) return
        val s = session ?: return
        if (!sessionResumed) return
        applyDisplayGeometry(force = false)
        val frame: Frame = try {
            s.update()
        } catch (e: CameraNotAvailableException) {
            handleUpdateError("CameraNotAvailableException${e.message?.let { ": $it" } ?: ""}")
            return
        } catch (t: Throwable) {
            handleUpdateError("${t.javaClass.simpleName}${t.message?.let { ": $it" } ?: ""}")
            return
        }
        consecutiveUpdateErrors = 0
        if (updateErrorLogged) {
            updateErrorLogged = false
            // Tracking flags recover on this frame below.
        }

        val camera = frame.camera
        val tracking = camera.trackingState
        val reason = runCatching { camera.trackingFailureReason }.getOrNull() ?: TrackingFailureReason.NONE
        if (tracking == ArTrackingState.TRACKING) {
            val model = buildCameraModel(frame, surfaceW, surfaceH)
            if (model != null) {
                latestCamera = model
                trackingOkFlag = true
                trackingLabel = "TRACKING"
                trackingHint = null
            } else {
                latestCamera = null
                trackingOkFlag = false
                trackingLabel = "PAUSED"
                trackingHint = "INITIALIZING CAMERA — MOVE PHONE SLOWLY"
            }
        } else {
            latestCamera = null
            trackingOkFlag = false
            trackingLabel = if (tracking == ArTrackingState.PAUSED) "PAUSED" else "STOPPED"
            trackingHint = hintFor(reason, tracking)
        }

        try {
            r.drawBackground(frame)
        } catch (t: Throwable) {
            if (!updateErrorLogged) {
                updateErrorLogged = true
                Log.w(TAG, "Camera background draw failed: ${t.message}")
            }
        }
    }

    private fun handleUpdateError(message: String) {
        consecutiveUpdateErrors++
        if (!updateErrorLogged) {
            updateErrorLogged = true
            Log.w(TAG, "ARCore update failed: $message")
            graph.telemetry.logEvent("drone_solo_ar_error", mapOf("stage" to "update", "error" to message))
        }
        if (consecutiveUpdateErrors >= 30) {
            latestCamera = null
            trackingOkFlag = false
            trackingLabel = "STOPPED"
            trackingHint = "CAMERA INTERRUPTED — CLOSE OTHER CAMERA APPS"
        }
    }

    /**
     * Builds a core camera model in display space: display-oriented camera pose + pinhole intrinsics
     * extracted from ARCore's own display projection matrix for this surface.
     */
    private fun buildCameraModel(frame: Frame, w: Int, h: Int): CameraModel? {
        if (w <= 0 || h <= 0) return null
        return try {
            val cam = frame.camera
            val p = cam.displayOrientedPose
            val pose = DroneSoloCameraMath.corePose(p.tx(), p.ty(), p.tz(), p.qx(), p.qy(), p.qz(), p.qw()) ?: return null
            val proj = FloatArray(16)
            cam.getProjectionMatrix(proj, 0, 0.05f, 100f)
            val intrinsics = DroneSoloCameraMath.intrinsicsFromProjection(proj, w, h)
            CameraModel(pose, intrinsics)
        } catch (t: Throwable) {
            null
        }
    }

    private fun hintFor(reason: TrackingFailureReason, state: ArTrackingState): String = when (reason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> "MORE LIGHT NEEDED · TURN ON A LIGHT"
        TrackingFailureReason.EXCESSIVE_MOTION -> "MOVE PHONE SLOWLY"
        TrackingFailureReason.INSUFFICIENT_FEATURES -> "MOVE PHONE SLOWLY · AIM AT TEXTURED SURFACES"
        TrackingFailureReason.CAMERA_UNAVAILABLE -> "CAMERA UNAVAILABLE · CLOSE OTHER CAMERA APPS"
        TrackingFailureReason.BAD_STATE ->
            if (state == ArTrackingState.PAUSED) "MOVE PHONE SLOWLY TO SCAN THE ROOM" else "TRACKING LOST · MOVE PHONE SLOWLY"
        else ->
            if (state == ArTrackingState.PAUSED) "MOVE PHONE SLOWLY TO SCAN THE ROOM" else "MOVE PHONE SLOWLY · MORE LIGHT"
    }

    // ------------------------------------------------------------------ main-thread loop

    /**
     * Called once per Compose frame. Advances the simulation by the frame delta when a tracked camera
     * is available and the run is not paused; starts a run as soon as tracking is ready.
     */
    fun step(frameTimeNanos: Long) {
        val previous = lastStepNs
        lastStepNs = frameTimeNanos
        val dtMs = if (previous == 0L) 0f else ((frameTimeNanos - previous) / 1_000_000f).coerceIn(0f, 50f)

        if (fatalError != null) {
            publish()
            return
        }
        if (paused) {
            publish()
            return
        }
        val cam = if (trackingOkFlag) latestCamera else null
        if (cam == null) {
            // Tracking lost/paused: freeze simulation time and drop held inputs.
            triggerHeld = false
            if (sim.state.aiming) sim.setAiming(false)
            publish()
            return
        }

        when (sim.state.phase) {
            DroneSoloPhase.READY -> startRunInternal(cam)
            DroneSoloPhase.PLAYING, DroneSoloPhase.INTERMISSION -> {
                if (dtMs > 0f) sim.tick(cam, dtMs)
                pumpCombat(null)
                if (triggerHeld && weaponSpec.autoFire && sim.state.canFire) {
                    handleFireOutcome(sim.fire(cam))
                }
                afterSimAdvance()
            }
            DroneSoloPhase.ENDED -> Unit
        }
        publish()
    }

    private fun startRunInternal(cam: CameraModel) {
        sim.startRun(cam)
        paused = false
        triggerHeld = false
        banked = false
        endedSoundPlayed = false
        lastSoundedDamageAtMs = Long.MIN_VALUE
        graph.sound.matchStart()
        graph.telemetry.logEvent(
            "drone_solo_start",
            mapOf(
                "weapon" to weaponSpec.name, "weaponId" to weaponSpec.id,
                "damage" to weaponSpec.damage, "cooldownMs" to weaponSpec.cooldownMs,
                "magSize" to weaponSpec.magSize, "reloadMs" to weaponSpec.reloadMs,
                "autoFire" to weaponSpec.autoFire, "wave" to 1,
            ),
        )
    }

    private fun afterSimAdvance() {
        val s = sim.state
        if (s.lastDamageAtMs != Long.MIN_VALUE && s.lastDamageAtMs != lastSoundedDamageAtMs) {
            lastSoundedDamageAtMs = s.lastDamageAtMs
            graph.sound.damage()
        }
        if (s.phase == DroneSoloPhase.ENDED) {
            if (!endedSoundPlayed) {
                endedSoundPlayed = true
                combat.stopTransient()
                graph.sound.matchEnd()
            }
            bankRun("eliminated")
        }
    }

    /**
     * Drains the sim's weapon events into the shared pipeline: reload stages / clicks / equip, and
     * for an accepted shot muzzle + tracer + recoil, then drone impact (metal + electrical) + confirm.
     */
    private fun pumpCombat(out: FireOutcome?) {
        val events = sim.drainCombatEvents()
        if (events.isEmpty()) return
        combat.onEvents(events)
        val aiming = sim.state.aiming
        for (e in events) {
            if (e !is com.realwar.core.combat.CombatEvent.ShotFired) continue
            val o = out?.takeIf { it.shotId == e.shotId }
            val muzzle = if (!graph.settings.showGunInAr) 0.62f to 1.02f
                else com.realwar.app.combat.MuzzleTracker.resolve(if (aiming) 0.50f else 0.555f, if (aiming) 0.72f else 0.80f)
            val visual = com.realwar.app.combat.ShotVisual(
                muzzleX = muzzle.first,
                muzzleY = muzzle.second,
                endX = o?.impactNx ?: 0.5f, endY = o?.impactNy ?: 0.5f,
                distanceM = o?.hitDistanceM?.takeIf { it.isFinite() } ?: 6f,
            )
            combat.onShotFired(e, visual)
            val kind = when {
                o == null -> com.realwar.core.combat.ShotResultKind.MISS
                o.killed -> com.realwar.core.combat.ShotResultKind.ELIMINATION
                o.hit -> com.realwar.core.combat.ShotResultKind.TARGET_HIT
                else -> com.realwar.core.combat.ShotResultKind.MISS
            }
            // Misses hit the real room: ARCore gives no reliable material, so no surface impact is faked.
            combat.onShotResolved(
                com.realwar.core.combat.ShotResolution(e.shotId, kind, isDrone = kind != com.realwar.core.combat.ShotResultKind.MISS),
                visual,
            )
        }
    }

    private fun handleFireOutcome(out: FireOutcome) {
        pumpCombat(out)
        if (out.fired) {
            if (out.waveCleared) graph.sound.respawn()
            if (out.reloadStarted || out.waveCleared) { triggerHeld = false; combat.onTriggerReleased() }
        } else if (out.dryFire) {
            if (out.reloadStarted) triggerHeld = false
        }
    }

    /** Pointer down on FIRE. HORNET-9 continues firing while held; other weapons fire once per press. */
    fun onTriggerDown() {
        if (destroyed || paused || fatalError != null) return
        val cam = (if (trackingOkFlag) latestCamera else null) ?: return
        val s = sim.state
        if (s.phase != DroneSoloPhase.PLAYING) return

        if (weaponSpec.autoFire && !s.reloading && s.ammoLeft > 0) {
            triggerHeld = true
        }
        if (!s.canFire) {
            // Only empty / reloading clicks produce dry-fire feedback; cooldown waits for the held trigger.
            if (s.reloading || s.ammoLeft <= 0) {
                val out = sim.fire(cam)
                handleFireOutcome(out)
                afterSimAdvance()
                publish()
            }
            return
        }
        val out = sim.fire(cam)
        handleFireOutcome(out)
        afterSimAdvance()
        publish()
    }

    fun onTriggerUp() {
        triggerHeld = false
        combat.onTriggerReleased()
    }

    /** Hold-to-aim visual state (no hit-geometry change). */
    fun setAiming(aiming: Boolean) {
        if (destroyed || fatalError != null) return
        if (aiming) {
            if (paused || !trackingOkFlag || sim.state.phase != DroneSoloPhase.PLAYING) return
            sim.setAiming(true)
        } else {
            sim.setAiming(false)
        }
        publish()
    }

    /** Manual reload chip. Allowed during intermission too so the next wave starts with a full mag. */
    fun reload() {
        if (destroyed || paused || fatalError != null) return
        if (sim.reload()) {
            pumpCombat(null)
            publish()
        }
    }

    fun setPaused(value: Boolean) {
        if (destroyed) return
        if (value) {
            if (paused) return
            val phase = sim.state.phase
            if (phase != DroneSoloPhase.PLAYING && phase != DroneSoloPhase.INTERMISSION) return
            triggerHeld = false
            sim.setAiming(false)
            combat.stopTransient()
            paused = true
        } else {
            if (!paused) return
            paused = false
            triggerHeld = false
            lastStepNs = 0L
        }
        publish()
    }

    fun togglePause() = setPaused(!paused)

    /** Resets to READY; the next tracked frame starts a fresh run. */
    fun restart() {
        if (destroyed) return
        paused = false
        triggerHeld = false
        banked = false
        endedSoundPlayed = false
        lastSoundedDamageAtMs = Long.MIN_VALUE
        lastStepNs = 0L
        sim.reset()
        publish()
    }

    /**
     * Saves the current run to local Solo standings and telemetry exactly once per run.
     * Called automatically on elimination and from pause → BANK & EXIT.
     */
    fun bankRun(reason: String) {
        if (banked) return
        val s = sim.state
        if (s.phase == DroneSoloPhase.READY) return
        banked = true
        runCatching {
            graph.settings.recordSoloRun(
                SoloRunRecord(
                    callsign = graph.settings.callsign,
                    kills = s.kills,
                    deaths = 0,
                    shotsFired = s.shotsFired,
                    shotsHit = s.shotsHit,
                    weapon = weaponSpec.name,
                    wallMs = System.currentTimeMillis(),
                    durationMs = s.simTimeMs,
                ),
            )
        }
        runCatching {
            graph.telemetry.logEvent(
                "drone_solo_end",
                mapOf(
                    "reason" to reason,
                    "wave" to s.wave,
                    "score" to s.score,
                    "kills" to s.kills,
                    "deaths" to 0,
                    "shotsFired" to s.shotsFired,
                    "shotsHit" to s.shotsHit,
                    "accuracy" to s.accuracy,
                    "durationMs" to s.simTimeMs,
                    "health" to s.health,
                    "weapon" to weaponSpec.name,
                    "weaponId" to weaponSpec.id,
                    "autoFire" to weaponSpec.autoFire,
                ),
            )
        }
    }

    private fun publish() {
        val next = DroneSoloUiState(
            sim = sim.state,
            paused = paused,
            trackingOk = trackingOkFlag,
            trackingLabel = trackingLabel,
            trackingHint = trackingHint,
            cameraReady = latestCamera != null,
            error = fatalError,
        )
        if (_state.value != next) _state.value = next
    }

    companion object {
        private const val TAG = "RealWarDroneSolo"
        const val STARTING_HINT = "MOVE PHONE SLOWLY TO SCAN THE ROOM"
    }
}
