package com.realwar.app.ar

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.media.Image
import android.opengl.GLSurfaceView
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.google.ar.core.ArCoreApk
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.CameraConfig
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Pose as ArPose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState as ArTrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.realwar.app.AppGraph
import com.realwar.app.audio.SoundEngine
import com.realwar.app.data.Weapons
import com.realwar.app.game.FeedTone
import com.realwar.app.game.HitMarkerKind
import com.realwar.app.net.NearbyTransport
import com.realwar.app.vision.LiteRtPersonDetector
import com.realwar.core.depth.DepthVetoResult
import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameEventType
import com.realwar.core.game.GameMode
import com.realwar.core.game.GamePhase
import com.realwar.core.game.GameRules
import com.realwar.core.game.GameSnapshot
import com.realwar.core.game.PickupLayout
import com.realwar.core.game.PickupType
import com.realwar.core.hit.EvidenceFlags
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HostClaimVerifier
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.HitResolution
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Capsule
import com.realwar.core.math.Geometry
import com.realwar.core.math.NormPoint
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Ray
import com.realwar.core.math.RoiCrop
import com.realwar.core.math.Vec3
import com.realwar.core.net.ClockSyncState
import com.realwar.core.net.ControlPacket
import com.realwar.core.net.HitAckPacket
import com.realwar.core.net.HitClaimPacket
import com.realwar.core.net.Packet
import com.realwar.core.net.PosePacket
import com.realwar.core.net.RoomListener
import com.realwar.core.net.RoomNode
import com.realwar.core.net.RoomState
import com.realwar.core.net.ShotEventPacket
import com.realwar.core.net.Transport
import com.realwar.core.net.TransportRole
import com.realwar.core.net.UdpTransport
import com.realwar.core.net.RoomCode
import com.realwar.core.net.LanBeacon
import com.realwar.core.net.LanBeaconBroadcaster
import com.realwar.core.net.LanBeaconListener
import com.realwar.core.net.LanRoom
import com.realwar.core.pose.PoseHistoryBuffer
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import com.realwar.core.shared.SharedFrameEstimator
import com.realwar.core.vision.ColorAssignments
import com.realwar.core.vision.ColorHitRule
import com.realwar.core.vision.ColorPlayer
import com.realwar.core.vision.ShirtColor
import com.realwar.core.vision.ShirtColorClassifier
import com.realwar.core.vision.LetterboxTransform
import com.realwar.core.telemetry.ShotLogRecord
import com.realwar.core.telemetry.TelemetrySecond
import com.realwar.core.thermal.ThermalDecision
import com.realwar.core.thermal.ThermalGovernor
import com.realwar.core.thermal.ThermalLevel
import com.realwar.core.thermal.ThermalSnapshot
import com.realwar.core.thermal.ThermalStatus
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteOrder
import java.util.Locale
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * ARCore session + shared frame + PoseBus + room/match controller for the shooter phone.
 *
 * Identity & hit path: camera pose -> shared frame -> PosePacket (host time) -> peers' pose
 * histories -> HitResolver (geometry creates, detector/depth veto) -> HitClaim to host -> GameEngine.
 * The UI layer only renders state and forwards triggers here.
 */
class ArController(
    context: Context,
    private val graph: AppGraph,
) {
    private val appContext = context.applicationContext
    private val settings = graph.settings
    private val telemetry = graph.telemetry
    private val sound: SoundEngine = graph.sound
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lifecycleLock = Any()
    private val stateLock = Any()

    private val renderer = ArRenderer(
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

    private val _state = MutableStateFlow(ArUiState())
    val state: StateFlow<ArUiState> = _state.asStateFlow()

    // ARCore
    @Volatile private var session: Session? = null
    @Volatile private var sessionResumed = false
    @Volatile private var cameraTextureId = 0
    private var surfaceW = 0
    private var surfaceH = 0
    private var lastDisplayW = -1
    private var lastDisplayH = -1
    private var destroyed = false
    private var wakeLock: PowerManager.WakeLock? = null
    // LAN room discovery: hosts broadcast a beacon, joiners list rooms they hear (tap to join).
    private var beaconBroadcaster: LanBeaconBroadcaster? = null
    private var beaconListener: LanBeaconListener? = null
    private var multicastLock: android.net.wifi.WifiManager.MulticastLock? = null
    @Volatile private var foundRooms: List<LanRoom> = emptyList()
    /** This phone's kills since its last death, for DOUBLE KILL / RAMPAGE callouts. */
    @Volatile private var localStreak = 0
    private var sessionError: String? = null

    private val sharedFrame = SharedFrameEstimator(SharedFrameEstimator.defaultAnchors(8f, a4 = graph.settings.posterA4))
    @Volatile private var resyncRequested = false
    @Volatile private var wallAlignRequested = false
    @Volatile private var posterVisible: String? = null

    // Frame stats / telemetry
    private var frameCount = 0L
    private var fpsWindowStartNs = 0L
    private var fpsWindowFrames = 0
    @Volatile private var fps = 0f
    private var lastTelemetryNs = 0L
    private var lastPublishNs = 0L
    private var lastLogOnceNs = 0L
    private var intrinsicsSource = "—"
    private var cpuImageDesc = "—"
    private var timestampSource = "—"
    private var lastTrackingReason: String? = null
    @Volatile private var trackingStateName = "UNKNOWN"

    // Intrinsics (CPU image coordinates)
    @Volatile private var intrinsics: CameraIntrinsics = CameraIntrinsics.defaultFor(1280, 720)

    // Depth
    private var depthSupported = false
    private var depthEnabled = false
    @Volatile private var depthAvailable = false
    @Volatile private var depthMeters: Float? = null
    @Volatile private var depthConfidence: Float? = null
    @Volatile private var lastDepthSample: com.realwar.core.depth.DepthSample? = null
    private var depthFrameCounter = 0
    private var depthModeName = "DISABLED"

    // Detector
    private val detectorReady = AtomicBoolean(false)
    @Volatile private var detectorError: String? = null
    private val detectorBusy = AtomicBoolean(false)
    private val detectorExec = Executors.newSingleThreadExecutor { r -> Thread(r, "RealWar-Detector").apply { isDaemon = true } }
    private val detectorLatencies = ArrayDeque<Float>()
    private var lastDetectorSubmitNs = 0L
    /** Detector result bundled with the camera pose captured for that frame (published atomically). */
    /** [colors] is aligned with frame.detections: the shirt colour read from each person's torso. */
    private data class DetectorCapture(val frame: DetectorFrame, val capturePose: Pose?, val colors: List<ShirtColor?> = emptyList())
    @Volatile private var lastDetectorCapture: DetectorCapture? = null
    @Volatile private var lastDetectorLatencyMs: Float? = null
    @Volatile private var detectorBackendName = "—"
    private var lastDetectorErrorLogged = 0L

    // Thermal
    private val governor = ThermalGovernor()
    private var lastThermalReadNs = Long.MIN_VALUE
    @Volatile private var thermalDecision: ThermalDecision = ThermalDecision(ThermalLevel.NORMAL, false, "NOMINAL", 10, 960, 1, 30, "COOL")
    @Volatile private var thermalStatus = ThermalStatus.UNKNOWN
    @Volatile private var thermalHeadroom: Float? = null
    @Volatile private var batteryTempC: Float? = null
    @Volatile private var lastCooling = false

    // Pose bus
    private val poseTrackers = ConcurrentHashMap<Int, PoseHistoryBuffer>()
    private val peerLastSeenNs = ConcurrentHashMap<Int, Long>()
    private val selfHistory = PoseHistoryBuffer()
    private var poseSeq = 0
    private var lastPoseSentHostNs = Long.MIN_VALUE
    private var lastShotSeq = 0
    // Client-side trigger prediction between host snapshots (reset whenever a game_state arrives).
    private var predictedAmmoLeft: Int = -1
    private var predictedReloadEndHostNs: Long = 0L
    private var predictedAtHostNs: Long = 0L
    // Press-and-hold FIRE (full-auto weapons only). Main-thread repeat; never across a reload.
    @Volatile private var triggerHeld: Boolean = false
    private val triggerRepeat = object : Runnable {
        override fun run() {
            if (!triggerHeld) return
            fire()
            if (triggerHeld) mainHandler.postDelayed(this, 18L)
        }
    }

    // ---- Combat feedback (audio, tracers, muzzle flash, impacts, staged reload audio). Ammo and
    // reload stay host-authoritative (GameEngine); this layer only presents what was accepted.
    /** Shared effect pool: ArScreen draws it, every weapon's presenter writes into it. */
    val combatFx = com.realwar.core.combat.CombatFxPool().also { it.quality = com.realwar.app.ui.fx.FxQuality.detect(context) }
    @Volatile private var combatPresenter: com.realwar.app.combat.CombatPresenter? = null
    private val combatIds = com.realwar.core.combat.CombatIdSource()
    private var combatSustain = 0
    private val shotIdBySeq = LinkedHashMap<Int, Long>()
    private var arReloadTimeline: com.realwar.core.combat.ReloadTimeline? = null
    private var arReloadEndKey = 0L
    private var combatTickRunning = false
    private var lastPresentedShotMs = 0L

    /** Presenter for the weapon this phone is using right now (match loadout, else settings). */
    fun combat(): com.realwar.app.combat.CombatPresenter {
        val spec = currentCombatSpec()
        val cur = combatPresenter
        if (cur != null && cur.spec.id == spec.id) return cur
        cur?.stopTransient()
        return com.realwar.app.combat.CombatPresenter(spec, sound, combatFx).also { it.preload(); combatPresenter = it }
    }

    private fun currentCombatSpec(): com.realwar.app.data.WeaponSpec {
        val self = gameSnapshot?.players?.firstOrNull { it.id == (room?.localId ?: -1) }
        return if (matchRunning && self != null) Weapons.byIndex(self.weaponId) else settings.weapon
    }

    private val arMuzzle: Pair<Float, Float> get() = if (settings.showGunInAr) com.realwar.app.combat.MuzzleTracker.resolve(0.60f, 0.80f) else 0.62f to 1.02f

    private fun shotVisual(distanceM: Float = 4f) =
        com.realwar.app.combat.ShotVisual(arMuzzle.first, arMuzzle.second, 0.5f, 0.5f, distanceM)

    /** Accepted local trigger pull: ammo was already spent (host) or predicted (client). */
    private fun presentShot(seq: Int, ammoAfter: Int) {
        val c = combat()
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastPresentedShotMs > 250L) combatSustain = 0
        lastPresentedShotMs = nowMs
        val id = combatIds.nextShotId()
        shotIdBySeq[seq] = id
        while (shotIdBySeq.size > 64) shotIdBySeq.remove(shotIdBySeq.keys.first())
        val e = com.realwar.core.combat.CombatEvent.ShotFired(
            eventId = combatIds.nextEventId(), atMs = SystemClock.uptimeMillis(), weaponId = c.spec.id,
            shotId = id, ammoAfter = ammoAfter, pellets = com.realwar.core.combat.CombatFxProfiles.pellets(c.spec.weaponClass),
            burstIndex = 0, sustainIndex = combatSustain++,
        )
        c.onShotFired(e, shotVisual())
        ensureCombatTick()
    }

    private fun presentDryFire() {
        val c = combat()
        c.onEvents(listOf(com.realwar.core.combat.CombatEvent.FireRejected(combatIds.nextEventId(), SystemClock.uptimeMillis(), c.spec.id, com.realwar.core.combat.FireRejectReason.EMPTY)))
        ensureCombatTick()
    }

    /** Resolution of a local shot, once per (shot, channel): local verdict, host ack or claim reply. */
    private fun presentResolution(seq: Int, kind: com.realwar.core.combat.ShotResultKind, distanceM: Float? = null) {
        val id = shotIdBySeq[seq] ?: return
        combat().onShotResolved(
            com.realwar.core.combat.ShotResolution(id, kind, targetMaterial = com.realwar.core.combat.ImpactMaterial.ARMOR),
            shotVisual(distanceM ?: 4f),
        )
    }

    private fun stopCombatTransient() {
        combatPresenter?.stopTransient()
        arReloadTimeline = null
        arReloadEndKey = 0L
        combatSustain = 0
    }

    private fun ensureCombatTick() {
        if (combatTickRunning) return
        combatTickRunning = true
        mainHandler.postDelayed(combatTick, 30L)
    }

    /**
     * Follows this phone's authoritative reload window (host engine or client prediction) and
     * plays its staged audio from one [ReloadTimeline] built on that window, so the sound always
     * matches the HUD reload bar and the moment ammo refills. A window that disappears early
     * (death, match end, room stop) silences the reload immediately.
     */
    private val combatTick = object : Runnable {
        override fun run() {
            combatTickRunning = false
            if (destroyed) return
            val r = room
            val snap = gameSnapshot
            val self = snap?.players?.firstOrNull { it.id == (r?.localId ?: -1) }
            val nowHost = r?.localNowHostSynced() ?: SystemClock.elapsedRealtimeNanos()
            val nowMs = SystemClock.uptimeMillis()
            val active = matchRunning && self != null && self.alive && snap.phase == GamePhase.PLAYING && self.magSize > 0
            val endNs = if (!active) 0L else maxOf(self!!.reloadEndHostNs, if (!roomIsHost) predictedReloadEndHostNs else 0L)
            val c = combat()
            if (active && endNs > nowHost) {
                if (endNs != arReloadEndKey && arReloadTimeline == null) {
                    val durMs = (self!!.reloadMs.takeIf { it > 0 } ?: c.spec.reloadMs).coerceAtLeast(1L)
                    val startMs = nowMs + (endNs - nowHost) / 1_000_000L - durMs
                    val wasEmpty = self.ammoLeft <= 0 || (predictedAmmoLeft == 0)
                    arReloadTimeline = if (c.spec.reloadAction == com.realwar.core.combat.ReloadAction.TUBE_SHELLS) {
                        val shells = (self.magSize - self.ammoLeft.coerceAtLeast(0)).coerceAtLeast(1)
                        val per = (durMs * 2 / (shells * 2 + (if (wasEmpty) 1 else 0))).coerceAtLeast(1L)
                        com.realwar.core.combat.ReloadTimeline.tube(startMs, per, shells, wasEmpty)
                    } else com.realwar.core.combat.ReloadTimeline.magazine(c.spec.reloadAction, startMs, durMs, wasEmpty)
                }
                arReloadEndKey = endNs
            } else if (arReloadTimeline != null && (!active || (arReloadEndKey - nowHost) > 150_000_000L)) {
                // Window vanished before its end: cancelled (death / match end / stop).
                c.onEvents(listOf(com.realwar.core.combat.CombatEvent.ReloadCancelled(combatIds.nextEventId(), nowMs, c.spec.id, self?.ammoLeft ?: 0)))
                arReloadTimeline = null
            }
            arReloadTimeline?.let { tl ->
                tl.drain(nowMs) { stage, at ->
                    c.onEvents(listOf(com.realwar.core.combat.CombatEvent.Reload(combatIds.nextEventId(), at, c.spec.id, stage, self?.magSize ?: 0, self?.reserveAmmo ?: -1, tl.wasEmpty)))
                }
                if (tl.done) arReloadTimeline = null
            }
            if (!active && arReloadTimeline == null && !triggerHeld) return
            ensureCombatTick()
        }
    }

    // Latest shot inputs (set on GL thread). Camera + both timestamps are published as one
    // immutable bundle so the trigger path never mixes pose/frame-time from adjacent frames.
    private data class LatestFrame(val camera: CameraModel, val hostNs: Long, val localNs: Long)
    @Volatile private var latestFrame: LatestFrame? = null
    @Volatile private var latestPoseRecord: PoseRecord? = null
    @Volatile private var selfLastSeenHostNs = 0L

    // Room / match
    @Volatile private var externalSession: ArRoomSession? = null
    @Volatile private var transport: Transport? = null
    @Volatile private var room: RoomNode? = null
    @Volatile private var linkMode: ArLinkMode? = null
    @Volatile private var roomIsHost = false
    @Volatile private var roomSynced = false
    @Volatile private var roomState: RoomState? = null
    @Volatile private var clockState: ClockSyncState? = null
    @Volatile private var ticker: ScheduledExecutorService? = null
    @Volatile private var matchRunning = false
    @Volatile private var hostGameMode: String = "TEAM_DEATHMATCH"
    @Volatile private var gameSnapshot: ArGameSnapshot? = null
    @Volatile private var gameEngine: GameEngine? = null
    private var lastGameBroadcastNs = 0L
    private var lastLocalFireHostNs = Long.MIN_VALUE
    @Volatile private var lastClaimSeq = -1
    @Volatile private var lastClaimHeadshot = false
    @Volatile private var lastClaimTarget = -1
    // Per-client weapon ids announced by clients ("loadout" control) for the next hostStartMatch.
    private val peerWeaponIds = ConcurrentHashMap<Int, String>()
    @Volatile private var announcedLoadout: String? = null
    // Medkit / ammo pickups (host-authoritative; clients receive a "pickups" control packet).
    @Volatile private var pickupsState: List<ArPickupUi> = emptyList()
    @Volatile private var pickupFlashAtMs = 0L
    @Volatile private var pickupFlashText: String? = null

    // Feedback
    @Volatile private var marker: ArMarker? = null
    @Volatile private var firePulseAtMs = 0L
    @Volatile private var damageFlashAtMs = 0L
    @Volatile private var lastVetoSummary: String? = null
    private val feed = CopyOnWriteArrayList<String>()
    private var lastMatchPhaseForSound: GamePhase? = null
    private var lastMatchSequenceForSound = -1

    private val verdictExec = Executors.newSingleThreadExecutor { r -> Thread(r, "RealWar-Verdict").apply { isDaemon = true } }

    private val roomListener = object : RoomListener {
        override fun onRoomState(state: RoomState) {
            roomState = state
            if (roomIsHost && matchRunning) {
                val present = state.players.map { it.id }.toSet()
                val engine = gameEngine
                val missing = engine?.playerIds()?.any { it !in present } == true
                if (missing) {
                    mainHandler.post {
                        if (roomIsHost && matchRunning) {
                            addFeed("PLAYER DISCONNECTED — MATCH CLOSED")
                            hostCloseMatch()
                        }
                    }
                }
            } else if (!roomIsHost) {
                // Announce our equipped weapon so the host can assign per-player weapon stats
                // (damage / cooldown / id) when starting the match. Deduped per (localId, weapon).
                mainHandler.post {
                    val r = room
                    if (r != null && !roomIsHost) {
                        val wid = Weapons.byId(settings.weaponId).id
                        val key = "${r.localId}:$wid"
                        if (announcedLoadout != key) {
                            announcedLoadout = key
                            r.broadcastControl("loadout", mapOf("weaponId" to wid))
                        }
                    }
                }
            }
        }

        override fun onSyncChanged(synced: Boolean, hostId: Int?) {
            roomSynced = synced
            // Re-announce the loadout after any (re)join so a restarted host learns it too.
            announcedLoadout = null
            if (!synced && !roomIsHost && matchRunning) {
                matchRunning = false
                gameSnapshot = null
                triggerHeld = false
                mainHandler.removeCallbacks(triggerRepeat)
                addFeed("HOST CONNECTION LOST — BACK IN LOBBY, RETRYING")
                mainHandler.post { publishState() }
            }
        }

        override fun onClockSync(state: ClockSyncState) {
            clockState = state
        }

        override fun onError(message: String) {
            telemetry.logEvent("ar_room_error", mapOf("message" to message))
            addFeed("LINK: $message")
        }

        override fun onPacket(packet: Packet, senderId: Int) {
            when (packet) {
                is PosePacket -> {
                    if (senderId != (room?.localId ?: 0)) {
                        poseTrackers.computeIfAbsent(senderId) { PoseHistoryBuffer() }.add(packet.toPoseRecord())
                        peerLastSeenNs[senderId] = SystemClock.elapsedRealtimeNanos()
                    }
                }
                else -> mainHandler.post { handleNetPacketOnMain(packet, senderId) }
            }
        }
    }

    init {
        // Warm the detector off the GL/UI threads.
        Thread({
            try {
                val d = graph.detector
                detectorBackendName = d.backendName
                if (d.isReady) detectorReady.set(true) else detectorError = "Detector unavailable"
            } catch (t: Throwable) {
                detectorError = "Detector init: ${t.message}"
            }
        }, "RealWar-DetectorInit").apply { isDaemon = true }.start()
    }

    // ------------------------------------------------------------------ lifecycle

    fun resume() {
        synchronized(lifecycleLock) {
            if (destroyed) return
            if (session == null) createSessionLocked()
            val s = session
            if (s != null && !sessionResumed) {
                try {
                    s.resume()
                    sessionResumed = true
                    sessionError = null
                } catch (t: Throwable) {
                    sessionError = "ARCore resume failed: ${t.javaClass.simpleName}: ${t.message}"
                    telemetry.logEvent("ar_session_error", mapOf("stage" to "resume", "error" to sessionError))
                }
            }
            acquireWakeLock()
            mainHandler.post { sound.combat.resumeAll(); sound.enterCombat() }
            glView.onResume()
            startTickerLocked()
            publishState()
        }
    }

    fun pause() {
        synchronized(lifecycleLock) {
            glView.onPause()
            runCatching { if (sessionResumed) session?.pause() }
            sessionResumed = false
            stopTickerLocked()
            releaseWakeLock()
        }
        mainHandler.post { stopCombatTransient(); sound.combat.pauseAll(); sound.exitCombat() }
    }

    fun destroy() {
        synchronized(lifecycleLock) {
            if (destroyed) return
            destroyed = true
            glView.onPause()
            mainHandler.removeCallbacks(combatTick)
            mainHandler.post { stopCombatTransient() }
            stopTickerLocked()
            if (externalSession != null) {
                detachRoomSessionLocked(keepAlive = true)
            } else {
                stopRoomInternal()
            }
            stopLanScan()
            runCatching { session?.close() }
            session = null
            releaseWakeLock()
        }
        runCatching { detectorExec.shutdownNow() }
        runCatching { verdictExec.shutdownNow() }
        telemetry.logEvent("ar_controller_destroy")
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RealWar:arSession").apply {
                setReferenceCounted(false)
                acquire(30 * 60 * 1000L)
            }
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    private fun createSessionLocked() {
        try {
            val s = Session(appContext)
            depthSupported = s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
            val db = AugmentedImageDatabase(s)
            sharedFrame.anchors.forEach { anchor ->
                appContext.assets.open("posters/${anchor.name}.jpg").use { input ->
                    val bmp = BitmapFactory.decodeStream(input)
                    db.addImage(anchor.name, bmp, anchor.widthMeters)
                }
            }
            val config = Config(s).apply {
                focusMode = Config.FocusMode.AUTO
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                planeFindingMode = Config.PlaneFindingMode.DISABLED
                depthMode = if (depthSupported) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                cloudAnchorMode = Config.CloudAnchorMode.DISABLED
                augmentedFaceMode = Config.AugmentedFaceMode.DISABLED
                instantPlacementMode = Config.InstantPlacementMode.DISABLED
                lightEstimationMode = Config.LightEstimationMode.DISABLED
                augmentedImageDatabase = db
            }
            depthEnabled = depthSupported
            depthModeName = if (depthSupported) "AUTOMATIC" else "DISABLED"
            val best = pickCameraConfig(s.supportedCameraConfigs, preferDepthSensor = depthSupported)
            if (best != null) {
                runCatching { s.cameraConfig = best }
                cpuImageDesc = "${best.imageSize.width}x${best.imageSize.height} CPU · ${best.textureSize.width}x${best.textureSize.height} TEX · ${best.fpsRange.lower}-${best.fpsRange.upper} fps"
            }
            s.configure(config)
            session = s
            sessionError = null
            val tex = cameraTextureId
            if (tex != 0) glView.queueEvent { runCatching { s.setCameraTextureName(tex) } }
            telemetry.logEvent(
                "ar_session_config",
                mapOf(
                    "cpuImage" to cpuImageDesc, "depthSupported" to depthSupported, "depthMode" to depthModeName,
                    "posters" to sharedFrame.anchors.map { it.name }, "arcoreAvailability" to ArCoreApk.getInstance().checkAvailability(appContext).name,
                ),
            )
        } catch (t: Throwable) {
            sessionError = "ARCore session failed: ${t.javaClass.simpleName}: ${t.message}"
            telemetry.logEvent("ar_session_error", mapOf("stage" to "create", "error" to sessionError))
        }
    }

    private fun pickCameraConfig(configs: List<CameraConfig>, preferDepthSensor: Boolean): CameraConfig? {
        if (configs.isEmpty()) return null
        // On T1 phones keep the depth sensor active when Depth API is enabled: a 1080p config
        // without the depth sensor would silently starve the depth veto. Within that constraint
        // (and always for T2), prefer the highest CPU image up to ~1080p, then higher fps, then back.
        val depthFirst = if (preferDepthSensor) {
            configs.filter { it.depthSensorUsage == CameraConfig.DepthSensorUsage.REQUIRE_AND_USE }.ifEmpty { configs }
        } else configs
        val capped = depthFirst.filter { it.imageSize.width.toLong() * it.imageSize.height <= 2_200_000L }.ifEmpty { depthFirst }
        return capped.maxWithOrNull(
            compareBy<CameraConfig> { if (if (preferDepthSensor) it.depthSensorUsage == CameraConfig.DepthSensorUsage.REQUIRE_AND_USE else true) 1 else 0 }
                .thenBy { it.imageSize.width.toLong() * it.imageSize.height }
                .thenBy { it.fpsRange.upper }
                .thenBy { if (it.facingDirection == CameraConfig.FacingDirection.BACK) 1 else 0 },
        )
    }

    private fun onCameraTextureReady(id: Int) {
        cameraTextureId = id
        val s = session ?: return
        glView.queueEvent { runCatching { s.setCameraTextureName(id) } }
    }

    private fun onSurfaceChanged(w: Int, h: Int) {
        surfaceW = w; surfaceH = h
        applyDisplayGeometry(force = true)
    }

    private fun applyDisplayGeometry(force: Boolean = false) {
        val s = session ?: return
        val w = surfaceW; val h = surfaceH
        if (w <= 0 || h <= 0) return
        if (!force && w == lastDisplayW && h == lastDisplayH) return
        lastDisplayW = w; lastDisplayH = h
        runCatching { s.setDisplayGeometry(displayRotation(), w, h) }
    }

    private fun displayRotation(): Int {
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager
        return when (wm?.defaultDisplay?.rotation ?: android.view.Surface.ROTATION_0) {
            android.view.Surface.ROTATION_90 -> 1
            android.view.Surface.ROTATION_180 -> 2
            android.view.Surface.ROTATION_270 -> 3
            else -> 0
        }
    }

    private fun ArPose.toCore(): Pose = Pose(
        Vec3(tx(), ty(), tz()),
        Quat(qx(), qy(), qz(), qw()).normalized(),
    )

    // ------------------------------------------------------------------ ticker / room

    private fun startTickerLocked() {
        if (ticker != null) return
        val ex = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "RealWar-ArTicker").apply { isDaemon = true } }
        ticker = ex
        ex.scheduleAtFixedRate({ tickAll() }, 0L, 50L, TimeUnit.MILLISECONDS)
    }

    private fun stopTickerLocked() {
        runCatching { ticker?.shutdownNow() }
        ticker = null
    }

    private fun tickAll() {
        val now = SystemClock.elapsedRealtimeNanos()
        val r = room
        try { r?.tick(now) } catch (_: Throwable) {}
        if (r != null && roomIsHost) try { hostColorTick(r, now) } catch (_: Throwable) {}
        if (roomIsHost && matchRunning) {
            val e = gameEngine ?: return
            try {
                e.tick(now)
                val collected = collectPickupsOnHost(e, now)
                val snap = e.snapshot(now)
                val ui = snapshotToUi(snap)
                gameSnapshot = ui
                val interval = if (snap.phase == GamePhase.ENDED) 1_000_000_000L else 250_000_000L
                if (collected || now - lastGameBroadcastNs >= interval) {
                    lastGameBroadcastNs = now
                    broadcastGameState(ui)
                }
            } catch (_: Throwable) {}
        }
    }

    @Synchronized
    fun attachRoomSession(session: ArRoomSession) {
        val node = session.room ?: return
        val t = session.transport ?: return
        val mode = session.linkMode ?: return
        if (externalSession === session && room === node) return
        stopRoomInternal()
        externalSession = session
        session.setAttachedToAr(true)
        transport = t
        room = node
        linkMode = mode
        roomIsHost = mode.isHost
        roomSynced = if (mode.isHost) true else node.isSynced
        roomState = node.currentRoomState()
        clockState = node.clockState()
        hostGameMode = session.gameMode
        peerWeaponIds.clear()
        peerWeaponIds.putAll(session.peerWeaponIds)
        announcedLoadout = null
        node.addListener(roomListener)
        publishState()
    }

    private fun detachRoomSessionLocked(keepAlive: Boolean) {
        val ext = externalSession
        val r = room
        externalSession = null
        if (ext == null) {
            if (!keepAlive) stopRoomInternal()
            return
        }
        runCatching { r?.removeListener(roomListener) }
        if (keepAlive) {
            if (roomIsHost && matchRunning) {
                runCatching { r?.hostSetMatchRunning(false); r?.broadcastControl("match_closed", emptyMap()) }
            }
            room = null
            transport = null
            matchRunning = false
            gameEngine = null
            gameSnapshot = null
            ext.setAttachedToAr(false)
        } else {
            room = null
            transport = null
            stopRoomInternal()
            ext.stop()
        }
    }

    @Synchronized
    fun startRoom(mode: ArLinkMode, hostAddress: String = "", port: Int = settings.hostPort) {
        externalSession?.let { detachRoomSessionLocked(keepAlive = false) }
        stopRoomInternal()
        linkMode = mode
        roomIsHost = mode.isHost
        roomSynced = false
        roomState = null
        clockState = null
        peerLastSeenNs.clear()
        poseTrackers.clear()
        selfHistory.clear()
        peerWeaponIds.clear()
        announcedLoadout = null
        latestFrame = null
        lastDetectorCapture = null
        gameSnapshot = null
        matchRunning = false
        gameEngine = null
        lastMatchPhaseForSound = null
        lastMatchSequenceForSound = -1
        lastLocalFireHostNs = Long.MIN_VALUE
        lastPoseSentHostNs = Long.MIN_VALUE
        lastTelemetryNs = 0L
        lastGameBroadcastNs = 0L
        predictedAmmoLeft = -1
        predictedReloadEndHostNs = 0L
        triggerHeld = false
        mainHandler.removeCallbacks(triggerRepeat)
        lastShotSeq = 0
        poseSeq = 0
        if (!mode.isHost && !mode.nearby && hostAddress.isBlank()) {
            addFeed("ENTER THE ROOM CODE FIRST")
            return
        }
        // Clients may type the host's room code (e.g. "K8RT-3QA") or a plain IPv4 address.
        val joinAddress = if (!mode.isHost && !mode.nearby) {
            RoomCode.resolveJoinInput(hostAddress, UdpTransport.preferredLanIpv4()) ?: run {
                addFeed(if (UdpTransport.preferredLanIpv4() == null) "JOIN THE HOST'S WI-FI OR HOTSPOT FIRST" else "ROOM CODE NOT RECOGNISED — 6 DIGITS")
                publishState(); return
            }
        } else hostAddress
        val localId = if (mode.isHost) 1 else 2 + Random().nextInt(200)
        try {
            val t: Transport = if (mode.nearby) {
                NearbyTransport(appContext, if (mode.isHost) TransportRole.HOST else TransportRole.CLIENT, settings.callsign)
            } else {
                if (mode.isHost) UdpTransport(TransportRole.HOST, port)
                else UdpTransport(TransportRole.CLIENT, port, joinAddress)
            }
            transport = t
            val node = RoomNode(
                t, localId, settings.callsign, isHost = mode.isHost,
                clockNs = { SystemClock.elapsedRealtimeNanos() }, maxPlayers = 8,
            )
            node.addListener(roomListener)
            room = node
            node.start()
            if (mode == ArLinkMode.UDP_HOST) startBeacon(port)
            else stopLanScan()
            telemetry.logEvent("ar_room_start", mapOf("mode" to mode.name, "localId" to localId, "host" to hostAddress, "port" to port))
            addFeed(if (mode.isHost) "ROOM OPEN — SHARE YOUR ROOM CODE" else "LINKING TO HOST…")
        } catch (t: Throwable) {
            addFeed("ROOM FAILED: ${t.message}")
            telemetry.logEvent("ar_room_error", mapOf("stage" to "start", "error" to t.message))
        }
        mainHandler.postDelayed({ publishState() }, 150)
    }

    fun stopRoom() {
        synchronized(lifecycleLock) {
            if (externalSession != null) detachRoomSessionLocked(keepAlive = false)
            else stopRoomInternal()
        }
        publishState()
    }

    private fun stopRoomInternal() {
        val r = room
        val t = transport
        room = null; transport = null
        runCatching { beaconBroadcaster?.stop() }
        beaconBroadcaster = null
        runCatching { r?.stop() }
        runCatching { t?.stop() }
        matchRunning = false
        gameEngine = null
        gameSnapshot = null
        roomState = null
        linkMode = null
        roomSynced = false
        poseTrackers.clear()
        peerLastSeenNs.clear()
        peerWeaponIds.clear()
        announcedLoadout = null
        lastLocalFireHostNs = Long.MIN_VALUE
        lastPoseSentHostNs = Long.MIN_VALUE
        lastTelemetryNs = 0L
        lastGameBroadcastNs = 0L
        predictedAmmoLeft = -1
        predictedReloadEndHostNs = 0L
        triggerHeld = false
        mainHandler.removeCallbacks(triggerRepeat)
        if (r != null) telemetry.logEvent("ar_room_stop")
    }

    private fun onLocalKill() {
        localStreak++
        GameEngine.killstreakTitle(localStreak)?.let { title ->
            addFeed(title)
            pickupFlashText = title
            pickupFlashAtMs = SystemClock.uptimeMillis()
        }
    }

    // ------------------------------------------------------------------ colour hits

    /** Host: player id -> shirt colour (broadcast in "colors"). Clients: last map from the host. */
    @Volatile private var colorByPlayer: Map<Int, ShirtColor> = emptyMap()
    @Volatile private var colorRequests: Map<Int, ShirtColor> = emptyMap()
    /** Room hit mode: true = camera colour hits (host's setting, sent to clients). */
    @Volatile private var roomColorMode: Boolean = true
    private var lastColorBroadcastNs = 0L

    private fun colorModeActive(): Boolean = if (room == null) settings.colorHits else if (roomIsHost) settings.colorHits else roomColorMode

    /** Back camera images are upside down when the phone is in reverse landscape. */
    private fun imageHeadAtTop(): Boolean = runCatching {
        @Suppress("DEPRECATION")
        val rot = (appContext.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation
        rot != android.view.Surface.ROTATION_270
    }.getOrDefault(true)

    /** Reads each person's torso colour from the detector's own RGB input (no extra image copy). */
    private fun readShirtColors(input: FloatArray, crop: RoiCrop, frame: DetectorFrame, headAtTop: Boolean): List<ShirtColor?> {
        val size = LiteRtPersonDetector.INPUT_SIZE
        val plane = size * size
        val lb = LetterboxTransform.forSource(crop.width, crop.height, size)
        fun toInput(nx: Float, ny: Float): Pair<Float, Float> {
            val p = crop.sourcePointIntoCrop(nx, ny)
            return (p.x * crop.width * lb.scale + lb.padX) / size to (p.y * crop.height * lb.scale + lb.padY) / size
        }
        return frame.detections.map { d ->
            if (d.classId != 0) return@map null
            val t = ShirtColorClassifier.torsoRegion(d.box, headAtTop)
            val (l, tp) = toInput(t.left, t.top)
            val (rr, bt) = toInput(t.right, t.bottom)
            ShirtColorClassifier.classify(size, size, com.realwar.core.math.NormRect(l, tp, rr, bt), { x, y ->
                val o = y * size + x
                val r = (input[o] * 255f).toInt().coerceIn(0, 255)
                val g = (input[plane + o] * 255f).toInt().coerceIn(0, 255)
                val b = (input[2 * plane + o] * 255f).toInt().coerceIn(0, 255)
                (r shl 16) or (g shl 8) or b
            })
        }
    }

    /** Host: keep every player on a unique colour and tell everyone (once a second, or on change). */
    private fun hostColorTick(r: RoomNode, now: Long) {
        val ids = r.currentRoomState()?.players?.map { it.id } ?: return
        val next = ColorAssignments.assign(ids, colorByPlayer, colorRequests)
        colorRequests = emptyMap()
        val changed = next != colorByPlayer
        colorByPlayer = next
        if (changed || now - lastColorBroadcastNs >= 1_000_000_000L) {
            lastColorBroadcastNs = now
            r.broadcastControl("colors", mapOf("m" to if (settings.colorHits) "C" else "G", "c" to next.entries.associate { it.key.toString() to it.value.ordinal }))
            if (changed) mainHandler.post { publishState() }
        }
    }

    /** "Change my colour": asks for the next colour nobody else wears. */
    fun cycleMyColor() {
        val r = room ?: return
        val mine = colorByPlayer[r.localId]
        val want = ColorAssignments.nextFree(mine, colorByPlayer.filterKeys { it != r.localId }.values.toSet()) ?: return
        if (roomIsHost) colorRequests = colorRequests + (r.localId to want)
        else r.send(ControlPacket(r.localId, "color_pick", mapOf("c" to want.ordinal)))
        colorByPlayer = colorByPlayer + (r.localId to want) // optimistic; the host's map wins
        publishState()
    }

    private fun startBeacon(port: Int) {
        beaconBroadcaster?.stop()
        beaconBroadcaster = LanBeaconBroadcaster {
            val st = room?.currentRoomState()
            val phase = when {
                gameEngine?.phase == GamePhase.PLAYING -> "PLAYING"
                matchRunning -> "ENDED"
                else -> "LOBBY"
            }
            LanBeacon.encode(settings.callsign, port, st?.players?.size ?: 1, 8, phase)
        }.also { it.start() }
    }

    /** Starts listening for hosts on this Wi-Fi / hotspot. Safe to call repeatedly. */
    fun startLanScan() {
        if (beaconListener != null) return
        runCatching {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            multicastLock = wm?.createMulticastLock("RealWar:lanScan")?.apply { setReferenceCounted(false); acquire() }
        }
        val l = LanBeaconListener { rooms ->
            foundRooms = rooms
            mainHandler.post { publishState() }
        }
        if (l.start()) beaconListener = l else { runCatching { multicastLock?.release() }; multicastLock = null }
    }

    fun stopLanScan() {
        beaconListener?.stop()
        beaconListener = null
        runCatching { if (multicastLock?.isHeld == true) multicastLock?.release() }
        multicastLock = null
        if (foundRooms.isNotEmpty()) { foundRooms = emptyList(); mainHandler.post { publishState() } }
    }

    /** No-print alignment on the next tracked frame (see SharedFrameEstimator.alignFromStandingPose). */
    fun requestWallAlign() {
        wallAlignRequested = true
        publishState()
    }

    fun requestResync() {
        resyncRequested = true
        addFeed("Look at Poster A to re-sync")
        publishState()
    }

    /**
     * Quick start calibration (no printed poster needed): sets the current camera pose as the
     * shared arena origin so two players standing together can start playing immediately.
     */
    fun calibrateHere() {
        val pose = latestFrame?.camera?.pose ?: Pose.IDENTITY
        val now = SystemClock.elapsedRealtimeNanos()
        sharedFrame.observe("poster_main", pose, now, resync = true)
        resyncRequested = false
        sound.uiTap()
        telemetry.logEvent("ar_quick_calibrate", mapOf("hadFrame" to (latestFrame != null), "tracking" to trackingStateName))
        addFeed("Start spot set")
        publishState()
    }

    // ------------------------------------------------------------------ match

    @Synchronized
    fun hostStartMatch(gameMode: String = "TEAM_DEATHMATCH"): Boolean {
        val r = room ?: return false
        if (!roomIsHost) return false
        // Guard against double-start while a match is already in progress (rematch from ENDED is fine).
        if (matchRunning && gameEngine?.phase == GamePhase.PLAYING) return false
        val st = r.currentRoomState() ?: return false
        if (st.players.count { !it.isHost } < 1) { addFeed("NEED AT LEAST ONE CONNECTED CLIENT"); publishState(); return false }
        if (st.players.size > 8) { addFeed("ROOM FULL — 8 PLAYERS MAX"); publishState(); return false }
        val weapon = Weapons.byId(settings.weaponId)
        val isFfa = gameMode == "FREE_FOR_ALL"
        hostGameMode = if (isFfa) "FREE_FOR_ALL" else "TEAM_DEATHMATCH"
        val rules = GameRules(
            mode = if (isFfa) GameMode.FREE_FOR_ALL else GameMode.TEAM_DEATHMATCH, maxPlayers = 8, teamCount = 2,
            health = 100, damagePerHit = weapon.damage, fireCooldownMs = weapon.cooldownMs, respawnDelayMs = 3000,
            matchDurationMs = 300_000, killsToWin = if (isFfa) 15 else 25, friendlyFire = false,
            // Finite ammo: spawn with 3 spare magazines; AMMO crates add 2 more. Medkits heal 50.
            reserveMags = 3, pickupsEnabled = true, medkitHeal = 50, ammoPickupMags = 2,
            pickupRespawnMs = 20_000, pickupRadiusMeters = 0.9f,
            // 2 s spawn shield (ends early if you shoot) so nobody is farmed the moment they respawn.
            spawnProtectionMs = 2_000,
        )
        val engine = GameEngine(rules)
        localStreak = 0
        engine.setPickupSpots(PickupLayout.default())
        val loadouts = LinkedHashMap<Int, String>()
        st.players.forEach { p ->
            // Host uses its own equipped weapon; each client's announced loadout (default MK-17)
            // supplies that player's damage/cooldown for the whole match. GameRules keeps the
            // host weapon as the global fallback/default only.
            val spec = if (p.isHost) weapon else Weapons.byId(peerWeaponIds[p.id] ?: Weapons.MK17.id)
            loadouts[p.id] = spec.id
            engine.addPlayer(
                p.id, p.name, team = p.team, isBot = false,
                damagePerHit = spec.damage, fireCooldownMs = spec.cooldownMs, weaponId = Weapons.indexOf(spec.id),
                magSize = spec.magSize, reloadMs = spec.reloadMs, rangeM = spec.rangeM,
            )
        }
        val now = SystemClock.elapsedRealtimeNanos()
        if (!engine.startMatch(now)) return false
        gameEngine = engine
        matchRunning = true
        lastGameBroadcastNs = 0L
        lastMatchPhaseForSound = null
        lastMatchSequenceForSound = -1
        val snap = snapshotToUi(engine.snapshot(now))
        gameSnapshot = snap
        broadcastGameState(snap)
        r.hostSetMatchRunning(true)
        telemetry.logEvent("ar_match_start", mapOf("matchSequence" to snap.matchSequence, "mode" to hostGameMode, "weapon" to weapon.name, "players" to snap.players.map { "${it.id}:${it.name}:${it.team}" }, "loadouts" to loadouts))
        addFeed("MATCH STARTED — FIRST TO ${rules.killsToWin}")
        publishState()
        return true
    }

    @Synchronized
    fun hostCloseMatch() {
        val r = room ?: return
        if (!roomIsHost) return
        matchRunning = false
        gameEngine = null
        gameSnapshot = null
        pickupsState = emptyList()
        r.hostSetMatchRunning(false)
        r.broadcastControl("match_closed", emptyMap())
        addFeed("MATCH CLOSED")
        publishState()
    }

    private fun snapshotToUi(snap: GameSnapshot): ArGameSnapshot {
        val r = snap.rules
        return ArGameSnapshot(
            phase = snap.phase, elapsedMs = snap.elapsedMs, remainingMs = snap.remainingMs,
            winnerTeam = snap.winnerTeam, winnerPlayerId = snap.winnerPlayerId, matchSequence = snap.matchSequence,
            rules = ArGameRulesUi(
                mode = r.mode.name, health = r.health, damagePerHit = r.damagePerHit, fireCooldownMs = r.fireCooldownMs,
                respawnDelayMs = r.respawnDelayMs, matchDurationMs = r.matchDurationMs, killsToWin = r.killsToWin,
                friendlyFire = r.friendlyFire, pickupsEnabled = r.pickupsEnabled,
            ),
            teamScores = snap.teamScores,
            pickups = snap.pickups.map { ArPickupUi(it.id, if (it.type == PickupType.MEDKIT) 0 else 1, it.x, it.z, it.active) },
            players = snap.players.map { p ->
                ArPlayerUi(
                    id = p.id, name = p.name, team = p.team, isHost = p.id == 1, alive = p.alive, health = p.health,
                    kills = p.kills, deaths = p.deaths, linked = true, isSelf = p.id == (room?.localId ?: -1),
                    weaponId = p.weaponId, damagePerHit = p.damagePerHit, fireCooldownMs = p.fireCooldownMs,
                    reloadMs = p.reloadMs, magSize = p.magSize, ammoLeft = p.ammoLeft,
                    reloadStartHostNs = p.reloadStartHostNs, reloadEndHostNs = p.reloadEndHostNs,
                    reserveAmmo = p.reserveAmmo,
                    shotsFired = p.shotsFired, shotsHit = p.shotsHit,
                    damageDealt = p.damageDealt, damageTaken = p.damageTaken,
                    medkitsUsed = p.medkitsUsed, ammoPacksUsed = p.ammoPacksUsed, bestStreak = p.bestStreak,
                    headshots = p.headshots,
                )
            },
        )
    }

    private fun broadcastGameState(snap: ArGameSnapshot) {
        val r = room ?: return
        r.broadcastControl("game_state", mapOf("s" to snap.toCompactMap()))
        pickupsState = snap.pickups
        if (snap.pickups.isNotEmpty() && snap.phase == GamePhase.PLAYING) {
            r.broadcastControl("pickups", snap.pickupsToWire())
        }
    }

    /**
     * Host only: every player whose latest shared-frame pose is fresh walks over pickups. Uses the
     * host's own pose histories (the same data that verifies hits), never a client's claim.
     */
    private fun collectPickupsOnHost(e: GameEngine, nowElapsedNs: Long): Boolean {
        if (e.phase != GamePhase.PLAYING || !e.rules.pickupsEnabled) return false
        val r = room ?: return false
        val hostNow = r.localNowHostSynced()
        var any = false
        for (id in e.playerIds()) {
            val rec = (if (id == r.localId) selfHistory.latest() else poseTrackers[id]?.latest()) ?: continue
            if (rec.tracking != TrackingState.TRACKING) continue
            if (Geometry.absDiffLong(hostNow, rec.timeNs) > 1_000_000_000L) continue
            val body = settings.bodyCalibration.estimateCapsule(rec.pose).base
            val events = e.tryCollectPickups(id, body.x, body.z, nowElapsedNs)
            for (ev in events) {
                any = true
                val medkit = ev.type == PickupType.MEDKIT
                telemetry.logEvent("pickup", mapOf("player" to id, "pickup" to ev.pickupId, "type" to ev.type.name, "amount" to ev.amount))
                if (id == r.localId) onLocalPickup(medkit, ev.amount)
                else r.broadcastControl("pickup_event", mapOf("p" to id, "t" to if (medkit) 0 else 1, "a" to ev.amount))
                addFeed("${nameOf(id)} GRABBED ${if (medkit) "MEDKIT" else "AMMO"}")
            }
        }
        return any
    }

    private fun onLocalPickup(medkit: Boolean, amount: Int) {
        mainHandler.post {
            sound.pickup()
            pickupFlashAtMs = SystemClock.uptimeMillis()
            pickupFlashText = if (medkit) "MEDKIT  +$amount HP" else "AMMO  +$amount ROUNDS"
            addFeed(if (medkit) "MEDKIT +$amount HP" else "AMMO +$amount")
            publishState()
        }
    }

    // ------------------------------------------------------------------ firing path

    fun fire() {
        if (colorModeActive()) { fireColor(); return }
        // One immutable frame bundle: camera pose, host-synced frame time and local frame time
        // always belong to the same ARCore frame (no torn read across adjacent frames).
        val frame = latestFrame
        val cam = frame?.camera
        if (cam == null || trackingStateName != "TRACKING") { addFeed("Move phone gently to detect room"); publishState(); return }
        val frameHost = frame.hostNs
        val localFrameAtTrigger = frame.localNs
        if (frameHost <= 0L) return
        // Reject a stale camera pose (e.g. render thread stalled for more than 350 ms).
        val liveHost = room?.localNowHostSynced() ?: SystemClock.elapsedRealtimeNanos()
        if (abs(liveHost - frameHost) > 350_000_000L) { addFeed("CAMERA FRAME STALE — HOLD STEADY"); publishState(); return }
        val r = room
        if (r != null && !roomIsHost && !roomSynced) { addFeed("CLOCK SYNC PENDING"); publishState(); return }
        val nowHost = r?.localNowHostSynced() ?: SystemClock.elapsedRealtimeNanos()
        val snap = gameSnapshot
        val rules = snap?.rules
        val localId = r?.localId ?: 0
        val self = snap?.players?.firstOrNull { it.id == (r?.localId ?: 1) }
        // Per-player weapon fire cooldown (host's own weapon as fallback when no snapshot exists).
        val cooldownNs = (self?.fireCooldownMs ?: rules?.fireCooldownMs ?: settings.weapon.cooldownMs) * 1_000_000L
        if (lastLocalFireHostNs != Long.MIN_VALUE && nowHost - lastLocalFireHostNs < cooldownNs) return
        if (matchRunning && snap != null) {
            if (snap.phase != GamePhase.PLAYING) { triggerHeld = false; return }
            if (self != null && !self.alive) { triggerHeld = false; return }
        }
        var clientKnownAmmo = -1
        if (matchRunning && roomIsHost) {
            val e = gameEngine ?: return
            val pid = r?.localId ?: 1
            if (!e.canFire(pid, nowHost)) {
                val ps = e.player(pid)
                if (ps != null && ps.magSize > 0) {
                    if (ps.reloadEndHostNs != 0L && nowHost < ps.reloadEndHostNs) { triggerHeld = false; addFeed("RELOADING…") }
                    else if (ps.ammoLeft <= 0) { triggerHeld = false; presentDryFire(); addFeed("MAG EMPTY — RELOADING") }
                    publishState()
                }
                return
            }
        }
        if (matchRunning && !roomIsHost && r != null && self != null && self.magSize > 0) {
            if (predictedReloadEndHostNs > nowHost || self.reloadEndHostNs > nowHost) {
                triggerHeld = false
                addFeed("RELOADING…"); publishState(); return
            }
            val known = if (predictedAmmoLeft in 0..self.magSize) predictedAmmoLeft else self.ammoLeft
            if (known <= 0) {
                triggerHeld = false
                r.broadcastControl("reload")
                presentDryFire()
                addFeed("MAG EMPTY — RELOADING"); publishState(); return
            }
            clientKnownAmmo = known
        }
        val seq = ++lastShotSeq
        lastLocalFireHostNs = nowHost
        firePulseAtMs = SystemClock.uptimeMillis()
        val triggerElapsedNs = SystemClock.elapsedRealtimeNanos()
        val rayOrigin = cam.pose.position
        val rayDir = cam.pose.forward
        val weaponIndex = Weapons.indexOf(settings.weaponId)
        var ammoAfter = 1
        if (matchRunning && roomIsHost) {
            // Successful tryFire also decrements the magazine / starts auto-reload: push the new
            // snapshot immediately so the host HUD and clients see ammo + reload state right away.
            if (gameEngine?.tryFire(localId, seq, nowHost) == true) pushGameSnapshotFromEngine()
            gameEngine?.player(localId)?.let { if (it.magSize > 0) ammoAfter = it.ammoLeft }
        }
        if (matchRunning && !roomIsHost && r != null) {
            if (self != null && self.magSize > 0 && clientKnownAmmo > 0) {
                predictedAmmoLeft = clientKnownAmmo - 1
                ammoAfter = predictedAmmoLeft
                predictedAtHostNs = nowHost
                // Only predict an auto-reload when spare rounds remain (finite reserve can be empty).
                if (predictedAmmoLeft <= 0 && self.reserveAmmo != 0) {
                    predictedReloadEndHostNs = nowHost + Weapons.byIndex(self.weaponId).reloadMs * 1_000_000L
                }
            }
            r.send(ShotEventPacket(localId, seq, frameHost, rayOrigin, rayDir, weaponIndex))
        }
        presentShot(seq, ammoAfter)
        // Alignment guard: if the camera panned/tilted or moved significantly since the detector
        // frame was captured, its boxes are not comparable to the current shot frame. Drop the
        // frame (treated like "no fresh detection": strict under 15 m, lenient beyond).
        val capture = lastDetectorCapture
        val rawDet = capture?.frame
        val capPose = capture?.capturePose
        val detAligned = rawDet != null && capPose != null &&
            cam.pose.rotation.angleTo(capPose.rotation) <= Math.toRadians(6.0).toFloat() &&
            (cam.pose.position - capPose.position).length() <= 0.40f
        val detectorForShot = if (detAligned) rawDet else null
        val shot = ShotRequest(
            shooterId = localId, shooterTeam = selfTeamOf(localId), shotSeq = seq, frameTimeNs = frameHost,
            camera = cam, weaponId = weaponIndex, aimPoint = NormPoint(0.5f, 0.5f),
            detectorFrame = detectorForShot, depthSample = lastDepthSample,
        )
        val ffa = (gameSnapshot?.rules?.mode ?: hostGameMode) == "FREE_FOR_ALL"
        val policy = settings.hitPolicy(friendlyFire = ffa).copy(maxDetectorAgeNs = 300_000_000L)
        val serverNowHost = nowHost
        verdictExec.execute {
            try {
                Thread.sleep(policy.verdictWindowMs.toLong())
                val aliveMap = gameSnapshot?.players?.associate { it.id to it.alive } ?: emptyMap()
                val peers = snapshotPeers(frameHost, aliveMap)
                val resolution = HitResolver.resolve(shot, peers, policy)
                val verdictLatencyMs = (SystemClock.elapsedRealtimeNanos() - triggerElapsedNs) / 1_000_000f
                val feedbackMs = verdictLatencyMs
                mainHandler.post {
                    onShotResolved(shot, peers, policy, resolution, feedbackMs, verdictLatencyMs, triggerElapsedNs, serverNowHost, localFrameAtTrigger)
                }
            } catch (t: Throwable) {
                telemetry.logEvent("shot_resolve_error", mapOf("error" to t.message))
            }
        }
        publishState()
    }

    /**
     * Camera colour hit: no poses, no alignment. The person under the crosshair that is nearest
     * the camera is the one hit, and their shirt colour says which player that is. A dead player,
     * a teammate or an unknown colour absorbs the shot (never passes damage to someone else), and a
     * player behind a wall is not in the picture, so they cannot be hit.
     */
    private fun fireColor() {
        val r = room
        if (r != null && !roomIsHost && !roomSynced) { addFeed("CONNECTING TO HOST…"); publishState(); return }
        val nowHost = r?.localNowHostSynced() ?: SystemClock.elapsedRealtimeNanos()
        val snap = gameSnapshot
        val localId = r?.localId ?: 0
        val self = snap?.players?.firstOrNull { it.id == (r?.localId ?: 1) }
        val cooldownNs = (self?.fireCooldownMs ?: snap?.rules?.fireCooldownMs ?: settings.weapon.cooldownMs) * 1_000_000L
        if (lastLocalFireHostNs != Long.MIN_VALUE && nowHost - lastLocalFireHostNs < cooldownNs) return
        if (matchRunning && snap != null) {
            if (snap.phase != GamePhase.PLAYING) { triggerHeld = false; return }
            if (self != null && !self.alive) { triggerHeld = false; return }
        }
        var clientKnownAmmo = -1
        if (matchRunning && roomIsHost) {
            val e = gameEngine ?: return
            if (!e.canFire(localId, nowHost)) {
                val ps = e.player(localId)
                if (ps != null && ps.magSize > 0) {
                    if (ps.reloadEndHostNs != 0L && nowHost < ps.reloadEndHostNs) { triggerHeld = false; addFeed("RELOADING…") }
                    else if (ps.ammoLeft <= 0) { triggerHeld = false; presentDryFire(); addFeed("MAG EMPTY — RELOADING") }
                    publishState()
                }
                return
            }
        }
        if (matchRunning && !roomIsHost && r != null && self != null && self.magSize > 0) {
            if (predictedReloadEndHostNs > nowHost || self.reloadEndHostNs > nowHost) {
                triggerHeld = false; addFeed("RELOADING…"); publishState(); return
            }
            val known = if (predictedAmmoLeft in 0..self.magSize) predictedAmmoLeft else self.ammoLeft
            if (known <= 0) {
                triggerHeld = false; r.broadcastControl("reload"); presentDryFire(); addFeed("MAG EMPTY — RELOADING"); publishState(); return
            }
            clientKnownAmmo = known
        }
        val seq = ++lastShotSeq
        lastLocalFireHostNs = nowHost
        firePulseAtMs = SystemClock.uptimeMillis()
        val weaponIndex = Weapons.indexOf(settings.weaponId)
        var ammoAfter = 1
        if (matchRunning && roomIsHost) {
            if (gameEngine?.tryFire(localId, seq, nowHost) == true) pushGameSnapshotFromEngine()
            gameEngine?.player(localId)?.let { if (it.magSize > 0) ammoAfter = it.ammoLeft }
        }
        if (matchRunning && !roomIsHost && r != null) {
            if (self != null && self.magSize > 0 && clientKnownAmmo > 0) {
                predictedAmmoLeft = clientKnownAmmo - 1
                ammoAfter = predictedAmmoLeft
                predictedAtHostNs = nowHost
                if (predictedAmmoLeft <= 0 && self.reserveAmmo != 0) {
                    predictedReloadEndHostNs = nowHost + Weapons.byIndex(self.weaponId).reloadMs * 1_000_000L
                }
            }
            r.send(ShotEventPacket(localId, seq, nowHost, Vec3.ZERO, Vec3.FORWARD, weaponIndex))
        }
        presentShot(seq, ammoAfter)

        // What does the camera see under the crosshair right now?
        val nowUptime = SystemClock.uptimeMillis()
        val cap = lastDetectorCapture
        val fresh = cap != null && abs(nowHost - cap.frame.timestampNs) <= 400_000_000L
        val players = (snap?.players ?: roomState?.players?.map { p ->
            ArPlayerUi(p.id, p.name, p.team, p.id == r?.hostPlayerId, true, 100, 0, 0, true, p.id == localId)
        } ?: emptyList()).map { ColorPlayer(it.id, it.team, it.alive, colorByPlayer[it.id]) }
        val ffa = (snap?.rules?.mode ?: hostGameMode) == "FREE_FOR_ALL"
        val result = if (!fresh) com.realwar.core.vision.ColorHitResult(null, "CAMERA_BUSY")
        else {
            val dets = cap!!.frame.detections
            val idx = dets.indices.filter { dets[it].classId == 0 }
            ColorHitRule.resolve(
                persons = idx.map { dets[it] }, colors = idx.map { cap.colors.getOrNull(it) },
                aim = NormPoint(0.5f, 0.5f), shooterId = localId, shooterTeam = selfTeamOf(localId),
                players = players, friendlyFire = ffa || (snap?.rules?.friendlyFire ?: false), headAtTop = imageHeadAtTop(),
            )
        }
        telemetry.logEvent("color_shot", mapOf("seq" to seq, "reason" to result.reason, "target" to result.targetId, "color" to result.color?.label, "head" to result.headshot))
        val target = result.targetId
        if (target == null) {
            val label = when {
                result.reason == "BLOCKED_BY_DEAD_PLAYER" -> "BLOCKED · ELIMINATED PLAYER"
                result.reason == "TEAMMATE" -> "TEAMMATE"
                result.reason == "COLOR_UNCLEAR" -> "COLOUR NOT CLEAR"
                result.reason.startsWith("NO_PLAYER_WEARS_") -> "NOBODY WEARS ${result.color?.label}"
                else -> null
            }
            marker = label?.let { ArMarker(ArMarkerKind.BLOCKED, nowUptime, it) }
            presentResolution(seq, if (result.reason == "BLOCKED_BY_DEAD_PLAYER" || result.reason == "TEAMMATE") com.realwar.core.combat.ShotResultKind.BLOCKED else com.realwar.core.combat.ShotResultKind.MISS)
            publishState()
            return
        }
        var flags = com.realwar.core.hit.EvidenceFlags.COLOR_ID
        if (result.headshot) flags = flags or com.realwar.core.hit.EvidenceFlags.COLOR_HEAD
        val cam = latestFrame?.camera ?: CameraModel(Pose.IDENTITY, intrinsics)
        val shot = ShotRequest(
            shooterId = localId, shooterTeam = selfTeamOf(localId), shotSeq = seq, frameTimeNs = nowHost,
            camera = cam, weaponId = weaponIndex, aimPoint = NormPoint(0.5f, 0.5f), detectorFrame = cap?.frame,
        )
        val resolution = com.realwar.core.hit.HitResolution(
            verdict = Verdict.HIT, targetId = target, targetDistanceMeters = null, candidates = emptyList(),
            detectorVeto = null, depthVeto = null, rayOrigin = Vec3.ZERO, rayDirection = Vec3.FORWARD,
            evidenceFlags = flags, detectorFrameAgeMs = cap?.let { (nowHost - it.frame.timestampNs) / 1_000_000L },
            summary = "COLOR_HIT:${result.color?.label}" + if (result.headshot) ":HEADSHOT" else "", headshot = result.headshot,
        )
        val policy = settings.hitPolicy(friendlyFire = ffa)
        onShotResolved(shot, emptyList(), policy, resolution, 0f, 0f, SystemClock.elapsedRealtimeNanos(), nowHost, SystemClock.elapsedRealtimeNanos())
        publishState()
    }

    /**
     * Press-and-hold FIRE for full-auto weapons (HORNET-9). One immediate trigger pull, then a
     * main-thread loop repeats [fire] at the weapon cooldown. Ignored for semi-auto weapons; any
     * reload start, death, pause or room stop clears the held state (no latched trigger).
     */
    fun setTriggerHeld(held: Boolean) {
        if (!held) {
            if (triggerHeld) combatPresenter?.onTriggerReleased()
            triggerHeld = false
            combatSustain = 0
            mainHandler.removeCallbacks(triggerRepeat)
            return
        }
        if (triggerHeld) return
        val r = room
        val snap = gameSnapshot
        val self = snap?.players?.firstOrNull { it.id == (r?.localId ?: -1) }
        val spec = if (matchRunning && self != null) Weapons.byIndex(self.weaponId) else settings.weapon
        if (!spec.autoFire) return
        if (matchRunning && snap != null && (snap.phase != GamePhase.PLAYING || self?.alive != true)) return
        triggerHeld = true
        mainHandler.removeCallbacks(triggerRepeat)
        mainHandler.post(triggerRepeat)
    }

    /**
     * Manual reload. Host applies it to its authoritative engine; clients request it via the
     * "reload" control packet. Auto-reload on an empty magazine is handled by GameEngine.tryFire.
     */
    fun reload() {
        val r = room ?: return
        val snap = gameSnapshot ?: return
        val pid = r.localId
        val self = snap.players.firstOrNull { it.id == pid } ?: return
        if (!matchRunning || snap.phase != GamePhase.PLAYING || !self.alive) return
        if (self.magSize <= 0 || self.ammoLeft >= self.magSize) return
        val nowHost = r.localNowHostSynced()
        if (self.reloadEndHostNs > nowHost) return
        triggerHeld = false
        mainHandler.removeCallbacks(triggerRepeat)
        ensureCombatTick()
        if (roomIsHost) {
            if (gameEngine?.reload(pid, nowHost) == true) {
                pushGameSnapshotFromEngine()
                publishState()
            }
        } else {
            r.broadcastControl("reload")
            // Start the reload presentation now instead of one snapshot later; the host still
            // decides (a refused request expires after ClientPrediction.GRACE_NS).
            if (self.reserveAmmo != 0 && predictedReloadEndHostNs <= nowHost) {
                predictedReloadEndHostNs = nowHost + Weapons.byIndex(self.weaponId).reloadMs * 1_000_000L
                predictedAtHostNs = nowHost
            }
            publishState()
        }
    }

    private fun selfTeamOf(localId: Int): Int {
        gameSnapshot?.players?.firstOrNull { it.id == localId }?.let { return it.team }
        roomState?.players?.firstOrNull { it.id == localId }?.let { return it.team }
        val g = gameEngine?.player(localId)
        return g?.team ?: 0
    }

    private fun snapshotPeers(frameHostNs: Long, aliveMap: Map<Int, Boolean>): List<PeerHitInput> {
        val st = room?.currentRoomState() ?: return emptyList()
        val local = room?.localId ?: 0
        val from = frameHostNs - 1_000_000_000L
        val to = frameHostNs + 250_000_000L
        return st.players.filter { it.id != local }.map { p ->
            val samples = poseTrackers[p.id]?.snapshot()?.filter { it.timeNs in from..to } ?: emptyList()
            PeerHitInput(p.id, p.team, settings.bodyCalibration, aliveMap[p.id] ?: true, samples)
        }
    }

    /**
     * Host-side peer pose windows for re-verifying a client hit claim at the claimed frame time.
     * The host has pose history for every client (poseTrackers, stamped in host time) plus its own
     * history (selfHistory); teams/alive come from the authoritative GameEngine.
     */
    private fun hostPeersForClaim(shooterId: Int, frameHostNs: Long): List<PeerHitInput> {
        val engine = gameEngine ?: return emptyList()
        val local = room?.localId ?: -1
        val from = frameHostNs - 1_000_000_000L
        val to = frameHostNs + 250_000_000L
        val out = ArrayList<PeerHitInput>()
        for (id in engine.playerIds()) {
            if (id == shooterId) continue
            val p = engine.player(id) ?: continue
            val buffer = if (id == local) selfHistory else poseTrackers[id]
            val samples = buffer?.snapshot()?.filter { it.timeNs in from..to } ?: emptyList()
            out += PeerHitInput(id, p.team, settings.bodyCalibration, p.alive, samples)
        }
        return out
    }

    private fun onShotResolved(
        shot: ShotRequest, peers: List<PeerHitInput>, policy: HitPolicy,
        resolution: com.realwar.core.hit.HitResolution,
        feedbackMs: Float, verdictLatencyMs: Float, triggerElapsedNs: Long, triggerHostNs: Long, localFrameAtTrigger: Long,
    ) {
        lastVetoSummary = resolution.summary
        val nowUptime = SystemClock.uptimeMillis()
        val r = room
        val localId = r?.localId ?: 0
        val detAge = lastDetectorCapture?.frame?.let { (shot.frameTimeNs - it.timestampNs).coerceAtLeast(0L) / 1_000_000L }
        telemetry.logShot(
            ShotLogRecord(
                wallTimeMs = System.currentTimeMillis(), sessionId = telemetry.currentSessionId, phoneModel = telemetry.phoneModel,
                localFrameTimeNs = localFrameAtTrigger, hostFrameTimeNs = shot.frameTimeNs,
                shot = shot, peers = peers, policy = policy, resolution = resolution,
                feedbackMs = feedbackMs, verdictLatencyMs = verdictLatencyMs,
                extra = mapOf(
                    "mode" to "ar", "linkMode" to linkMode?.name, "roomActive" to (r != null), "matchRunning" to matchRunning,
                    "localId" to localId, "timestampSource" to timestampSource, "depthMode" to depthModeName,
                    "detectorBackend" to detectorBackendName, "detectorAgeMs" to detAge,
                    "warm" to thermalDecision.cooling, "governor" to thermalDecision.label,
                ),
            ),
        )
        if (resolution.verdict == Verdict.HIT && resolution.targetId != null) {
            val targetId: Int = resolution.targetId!!
            when {
                matchRunning && roomIsHost -> {
                    val res = gameEngine?.applyHit(
                        localId, targetId, shot.shotSeq, r?.localNowHostSynced() ?: triggerHostNs, requireAuthorizedShot = true,
                        distanceMeters = resolution.targetDistanceMeters ?: 0f, headshot = resolution.headshot,
                    )
                    if (res != null && res.accepted) {
                        marker = ArMarker(
                            if (res.eliminated) ArMarkerKind.KILL else ArMarkerKind.HIT, nowUptime,
                            when { res.eliminated -> if (res.headshot) "HEADSHOT KILL" else "ELIMINATED"; res.headshot -> "HEADSHOT -${res.damage}"; else -> "HIT -${res.damage}" },
                        )
                        if (res.eliminated) { presentResolution(shot.shotSeq, com.realwar.core.combat.ShotResultKind.ELIMINATION, resolution.targetDistanceMeters); addFeed("ELIMINATED ${nameOf(targetId)}"); addFeed("+1 ELIM"); onLocalKill() }
                        else { presentResolution(shot.shotSeq, com.realwar.core.combat.ShotResultKind.TARGET_HIT, resolution.targetDistanceMeters); addFeed("HIT ${nameOf(targetId)} -${res.damage}") }
                        r?.send(HitAckPacket(localId, targetId, shot.shotSeq, true, res.damage, res.targetHealth, shooterId = localId))
                        pushGameSnapshotFromEngine()
                    } else {
                        marker = ArMarker(ArMarkerKind.BLOCKED, nowUptime, if (res?.reason == "SPAWN_PROTECTED") "SPAWN SHIELD" else res?.reason ?: "REJECTED")
                        presentResolution(shot.shotSeq, if (res?.reason == "SPAWN_PROTECTED") com.realwar.core.combat.ShotResultKind.SHIELD else com.realwar.core.combat.ShotResultKind.BLOCKED, resolution.targetDistanceMeters)
                    }
                }
                matchRunning && !roomIsHost && r != null -> {
                    lastClaimSeq = shot.shotSeq; lastClaimTarget = targetId; lastClaimHeadshot = resolution.headshot
                    r.send(
                        HitClaimPacket(
                            senderId = localId, targetId = targetId, shotSeq = shot.shotSeq, frameTimeNs = shot.frameTimeNs,
                            origin = resolution.rayOrigin, direction = resolution.rayDirection, weaponId = shot.weaponId,
                            verdict = Verdict.HIT, evidenceFlags = resolution.evidenceFlags,
                            distanceMeters = resolution.targetDistanceMeters ?: 0f,
                        ),
                    )
                    marker = ArMarker(ArMarkerKind.HIT, nowUptime, "HIT CLAIM SENT")
                    // Confirmation waits for the host's HitAck (no premature hit sound).
                }
                else -> {
                    marker = ArMarker(ArMarkerKind.HIT, nowUptime, "HIT")
                    presentResolution(shot.shotSeq, com.realwar.core.combat.ShotResultKind.TARGET_HIT, resolution.targetDistanceMeters)
                    addFeed("FREE-FIRE HIT ${nameOf(targetId)} @ ${String.format(Locale.US, "%.1f", resolution.targetDistanceMeters ?: 0f)}m")
                }
            }
        } else if (resolution.blocked) {
            val label = when (resolution.verdict) {
                Verdict.BLOCKED_BYSTANDER -> "BYSTANDER"
                Verdict.BLOCKED_NO_PERSON -> "NO PERSON"
                Verdict.BLOCKED_OCCLUDER -> "OCCLUDER"
                else -> resolution.verdict.name
            }
            marker = ArMarker(ArMarkerKind.BLOCKED, nowUptime, "BLOCKED · $label")
            presentResolution(shot.shotSeq, com.realwar.core.combat.ShotResultKind.BLOCKED, resolution.targetDistanceMeters)
            addFeed("VETOED · $label (${nameOf(resolution.targetId ?: -1)})")
        } else {
            // Geometry miss: no hit feedback. Real surfaces have no known material, so no impact either.
            marker = null
            presentResolution(shot.shotSeq, com.realwar.core.combat.ShotResultKind.MISS)
        }
        publishState()
    }

    private fun pushGameSnapshotFromEngine() {
        val e = gameEngine ?: return
        val now = SystemClock.elapsedRealtimeNanos()
        val snap = snapshotToUi(e.snapshot(now))
        gameSnapshot = snap
        recordCareerIfEnded(snap)
        lastGameBroadcastNs = now
        broadcastGameState(snap)
    }

    @Volatile private var careerRecordedSeq = -1

    /** Adds this phone's kills to the profile rank once per finished match. */
    private fun recordCareerIfEnded(snap: ArGameSnapshot) {
        if (snap.phase != GamePhase.ENDED || careerRecordedSeq == snap.matchSequence) return
        careerRecordedSeq = snap.matchSequence
        val me = snap.players.firstOrNull { it.isSelf } ?: return
        val won = snap.winnerPlayerId == me.id || (snap.winnerTeam != null && snap.winnerTeam == me.team)
        runCatching { settings.recordCareerMatch(me.kills, won) }
    }

    private fun nameOf(id: Int): String =
        gameSnapshot?.players?.firstOrNull { it.id == id }?.name
            ?: roomState?.players?.firstOrNull { it.id == id }?.name
            ?: "PLAYER $id"

    // ------------------------------------------------------------------ incoming room packets (main thread)

    private fun handleNetPacketOnMain(packet: Packet, senderId: Int) {
        val r = room ?: return
        val local = r.localId
        when (packet) {
            is ShotEventPacket -> {
                if (roomIsHost && matchRunning && senderId != local && packet.senderId == senderId) {
                    // Authorize the shot using the shooter's host-synced trigger time so network
                    // jitter around the cooldown boundary cannot reject a legitimately spaced shot.
                    val now = SystemClock.elapsedRealtimeNanos()
                    val fireTime = saneFireTime(packet.frameTimeNs, now)
                    // Push immediately on success so ammo decrement / auto-reload reaches everyone.
                    if (gameEngine?.tryFire(senderId, packet.seq, fireTime) == true) pushGameSnapshotFromEngine()
                }
            }
            is HitClaimPacket -> {
                if (packet.verdict != Verdict.HIT) return
                if (packet.senderId != senderId) return
                if (roomIsHost && senderId != local && matchRunning) {
                    handleHostHitClaim(packet, senderId, local, r)
                }
                val colorClaim = (packet.evidenceFlags and com.realwar.core.hit.EvidenceFlags.COLOR_ID) != 0
                if (packet.targetId == local && senderId != local && !colorClaim) performTargetSanity(packet)
            }
            is HitAckPacket -> {
                if (packet.targetId == local && packet.accepted) {
                    damageFlashAtMs = SystemClock.uptimeMillis()
                    sound.damage()
                    addFeed("HIT BY ${nameOf(packet.shooterId)} -${packet.damage}")
                    if (packet.targetHealth <= 0) { sound.elimination(); addFeed("YOU WERE ELIMINATED — REDEPLOYING"); localStreak = 0 }
                    publishState()
                }
                if (!roomIsHost && packet.shotSeq == lastClaimSeq && packet.targetId == lastClaimTarget) {
                    lastClaimSeq = -1; lastClaimTarget = -1
                    if (packet.accepted) {
                        val kill = packet.targetHealth <= 0
                        val head = lastClaimHeadshot
                        marker = ArMarker(
                            if (kill) ArMarkerKind.KILL else ArMarkerKind.HIT, SystemClock.uptimeMillis(),
                            when { kill -> if (head) "HEADSHOT KILL" else "ELIMINATED"; head -> "HEADSHOT -${packet.damage}"; else -> "CONFIRMED -${packet.damage}" },
                        )
                        presentResolution(packet.shotSeq, if (kill) com.realwar.core.combat.ShotResultKind.ELIMINATION else com.realwar.core.combat.ShotResultKind.TARGET_HIT)
                        if (kill) { addFeed("CONFIRMED ELIMINATION"); onLocalKill() } else addFeed("CONFIRMED HIT -${packet.damage}")
                        publishState()
                    } else {
                        marker = ArMarker(ArMarkerKind.BLOCKED, SystemClock.uptimeMillis(), "CLAIM REJECTED")
                        presentResolution(packet.shotSeq, com.realwar.core.combat.ShotResultKind.BLOCKED)
                        addFeed("HOST REJECTED CLAIM")
                        publishState()
                    }
                }
            }
            is ControlPacket -> when (packet.kind) {
                "game_state" -> if (!roomIsHost) {
                    val raw = packet.data["s"] as? Map<*, *> ?: return
                    val m = raw.entries.associate { it.key.toString() to it.value }
                    val snap = ArGameSnapshot.fromCompactMap(m, local, r.hostPlayerId)?.copy(pickups = pickupsState) ?: return
                    val prevRunning = matchRunning
                    val prev = gameSnapshot
                    gameSnapshot = snap
                    recordCareerIfEnded(snap)
                    // Keep a young local prediction when this snapshot predates our last shot or
                    // reload request (see ClientPrediction); the host stays authoritative.
                    val selfSnap = snap.players.firstOrNull { it.id == local }
                    val kept = if (selfSnap == null || !selfSnap.alive || snap.phase != GamePhase.PLAYING || lastMatchSequenceForSound != snap.matchSequence) ClientPrediction.NONE
                        else ClientPrediction(predictedAmmoLeft, predictedReloadEndHostNs, predictedAtHostNs)
                            .reconcile(selfSnap.ammoLeft, selfSnap.reloadEndHostNs, r.localNowHostSynced())
                    predictedAmmoLeft = kept.ammoLeft
                    predictedReloadEndHostNs = kept.reloadEndHostNs
                    matchRunning = true
                    val seqChanged = lastMatchSequenceForSound != snap.matchSequence
                    if ((!prevRunning || seqChanged) && snap.phase == GamePhase.PLAYING) {
                        addFeed("MATCH STARTED — FIRST TO ${snap.rules.killsToWin}")
                        localStreak = 0
                    }
                    if (snap.phase == GamePhase.ENDED && (prev?.phase != GamePhase.ENDED || seqChanged)) {
                        val wt = snap.winnerTeam
                        addFeed(if (wt != null) "MATCH ENDED — TEAM ${if (wt == 0) "ALPHA" else "BRAVO"} WINS" else "MATCH ENDED")
                    }
                    lastMatchSequenceForSound = snap.matchSequence
                    lastMatchPhaseForSound = snap.phase
                    publishState()
                }
                "colors" -> if (!roomIsHost && packet.senderId == r.hostPlayerId) {
                    roomColorMode = packet.data["m"] != "G"
                    val m = packet.data["c"] as? Map<*, *>
                    if (m != null) {
                        colorByPlayer = m.entries.mapNotNull { (k, v) ->
                            val id = k.toString().toIntOrNull() ?: return@mapNotNull null
                            val c = ShirtColor.byOrdinal((v as? Number)?.toInt() ?: -1) ?: return@mapNotNull null
                            id to c
                        }.toMap()
                    }
                    publishState()
                }
                "color_pick" -> if (roomIsHost) {
                    val c = ShirtColor.byOrdinal((packet.data["c"] as? Number)?.toInt() ?: -1)
                    if (c != null) colorRequests = colorRequests + (packet.senderId to c)
                }
                "pickups" -> if (!roomIsHost && packet.senderId == r.hostPlayerId) {
                    val list = ArGameSnapshot.pickupsFromWire(packet.data)
                    pickupsState = list
                    gameSnapshot = gameSnapshot?.copy(pickups = list)
                }
                "pickup_event" -> if (!roomIsHost && packet.senderId == r.hostPlayerId) {
                    val who = (packet.data["p"] as? Number)?.toInt() ?: return
                    val medkit = ((packet.data["t"] as? Number)?.toInt() ?: 0) == 0
                    val amount = (packet.data["a"] as? Number)?.toInt() ?: 0
                    if (who == local) onLocalPickup(medkit, amount)
                    else { addFeed("${nameOf(who)} GRABBED ${if (medkit) "MEDKIT" else "AMMO"}"); publishState() }
                }
                "match_closed" -> if (!roomIsHost) {
                    matchRunning = false
                    gameSnapshot = null
                    pickupsState = emptyList()
                    addFeed("HOST CLOSED THE MATCH")
                    publishState()
                }
                "hit_objection" -> if (roomIsHost) {
                    telemetry.logEvent("hit_objection", mapOf("from" to senderId, "data" to packet.data))
                    addFeed("TARGET SANITY LOGGED (TRUST MODEL: TELEMETRY ONLY)")
                }
                "loadout" -> if (roomIsHost) {
                    val wid = packet.data["weaponId"] as? String ?: return
                    if (Weapons.all.none { it.id == wid }) return
                    peerWeaponIds[senderId] = wid
                    telemetry.logEvent("peer_loadout", mapOf("player" to senderId, "weaponId" to wid))
                }
                "reload" -> if (roomIsHost && matchRunning && senderId != local && packet.senderId == senderId) {
                    if (gameEngine?.reload(senderId, SystemClock.elapsedRealtimeNanos()) == true) {
                        pushGameSnapshotFromEngine()
                        telemetry.logEvent("peer_reload", mapOf("player" to senderId))
                    }
                }
                else -> {}
            }
            else -> {}
        }
    }

    private fun saneFireTime(frameTimeNs: Long, nowNs: Long): Long =
        if (frameTimeNs in (nowNs - 5_000_000_000L)..(nowNs + 1_000_000_000L)) frameTimeNs else nowNs

    /**
     * Host-authoritative hit claim handling. The client is trusted for its detector/depth veto
     * evidence, but the host requires:
     *  1. the shot sequence was authorized by tryFire (falling back to tryFire on the claim's
     *     synced trigger time if the ShotEvent datagram was lost, which still enforces cooldown),
     *  2. a fresh claimed frame time (not a stale replay or far-future timestamp), and
     *  3. a geometry-only re-resolution on the host's own pose histories in which the claimed
     *     target is the nearest geometric candidate along the claim ray at the claimed frame time.
     * Only then does the engine apply damage.
     */
    private fun handleHostHitClaim(packet: HitClaimPacket, senderId: Int, local: Int, r: RoomNode) {
        val engine = gameEngine ?: return
        val now = SystemClock.elapsedRealtimeNanos()
        val shooter = engine.player(senderId)
        if (shooter == null) {
            r.send(HitAckPacket(local, packet.targetId, packet.shotSeq, false, 0, 0, shooterId = senderId))
            return
        }
        var rejectReason: String? = null
        var verified: HitResolution? = null
        var authorized = engine.isAuthorizedShot(senderId, packet.shotSeq)
        if (!authorized) {
            // ShotEvent may have been lost (or arrived late); authorize on the claim's trigger time.
            authorized = engine.tryFire(senderId, packet.shotSeq, saneFireTime(packet.frameTimeNs, now))
            if (!authorized) rejectReason = "SHOT_NOT_AUTHORIZED"
        }
        val colorClaim = (packet.evidenceFlags and com.realwar.core.hit.EvidenceFlags.COLOR_ID) != 0
        if (authorized && colorClaim && !settings.colorHits) rejectReason = "COLOR_HITS_OFF"
        if (authorized && !colorClaim) {
            val peers = hostPeersForClaim(senderId, packet.frameTimeNs)
            val policy = settings.hitPolicy(friendlyFire = gameSnapshot?.rules?.friendlyFire ?: false)
            val check = HostClaimVerifier.verify(
                claimOrigin = packet.origin,
                claimDirection = packet.direction,
                frameTimeNs = packet.frameTimeNs,
                nowHostNs = now,
                shooterId = senderId,
                shooterTeam = shooter.team,
                targetId = packet.targetId,
                shotSeq = packet.shotSeq,
                weaponId = packet.weaponId,
                peers = peers,
                policy = policy,
            )
            if (!check.accepted) rejectReason = "${check.reason}:${check.resolution?.summary ?: ""}"
            verified = check.resolution
        }
        if (rejectReason != null) {
            val target = engine.player(packet.targetId)
            r.send(HitAckPacket(local, packet.targetId, packet.shotSeq, false, 0, target?.health ?: 0, shooterId = senderId))
            telemetry.logEvent(
                "host_hit_claim",
                mapOf(
                    "shooter" to senderId, "target" to packet.targetId, "seq" to packet.shotSeq,
                    "accepted" to false, "reason" to rejectReason, "distance" to packet.distanceMeters,
                ),
            )
            addFeed("CLAIM REJECTED: $rejectReason")
            pushGameSnapshotFromEngine()
            return
        }
        // Distance and head zone come from the HOST's own geometric re-resolution, never the claim.
        val res = engine.applyHit(
            senderId, packet.targetId, packet.shotSeq, now, requireAuthorizedShot = true,
            distanceMeters = verified?.targetDistanceMeters ?: 0f,
            headshot = if (colorClaim) (packet.evidenceFlags and com.realwar.core.hit.EvidenceFlags.COLOR_HEAD) != 0 else verified?.headshot == true,
        )
        val accepted = res.accepted
        val damage = res.damage
        val hp = res.targetHealth
        r.send(HitAckPacket(local, packet.targetId, packet.shotSeq, accepted, damage, hp, shooterId = senderId))
        telemetry.logEvent(
            "host_hit_claim",
            mapOf(
                "shooter" to senderId, "target" to packet.targetId, "seq" to packet.shotSeq,
                "accepted" to accepted, "reason" to res.reason, "damage" to damage, "hp" to hp,
                "eliminated" to res.eliminated, "distance" to packet.distanceMeters, "geometryVerified" to true,
            ),
        )
        if (accepted) {
            if (res.eliminated) addFeed("${nameOf(senderId)} ELIMINATED ${nameOf(packet.targetId)}")
            else addFeed("${nameOf(senderId)} HIT ${nameOf(packet.targetId)} -$damage")
            // Host is a player too: when it is the target, mirror the client HitAck feedback locally
            // (the host never receives its own broadcast HitAck).
            if (packet.targetId == local) {
                damageFlashAtMs = SystemClock.uptimeMillis()
                sound.damage()
                addFeed("HIT BY ${nameOf(senderId)} -$damage")
                if (res.eliminated) { sound.elimination(); addFeed("YOU WERE ELIMINATED — REDEPLOYING"); localStreak = 0 }
            }
        } else {
            addFeed("CLAIM REJECTED: ${res.reason.ifEmpty { "UNKNOWN" }}")
        }
        pushGameSnapshotFromEngine()
    }

    private fun performTargetSanity(claim: HitClaimPacket) {
        val o = claim.origin
        val d = claim.direction
        val rayOk = o.x.isFinite() && o.y.isFinite() && o.z.isFinite() &&
            d.x.isFinite() && d.y.isFinite() && d.z.isFinite() && d.lengthSquared() > 1e-8f
        if (!rayOk) {
            telemetry.logEvent("target_sanity_check", mapOf("shooter" to claim.senderId, "seq" to claim.shotSeq, "result" to "skipped_invalid_ray"))
            return
        }
        val samples = selfHistory.snapshot()
        if (samples.isEmpty()) {
            telemetry.logEvent("target_sanity_check", mapOf("shooter" to claim.senderId, "seq" to claim.shotSeq, "result" to "skipped_no_self_history"))
            return
        }
        val buf = PoseHistoryBuffer.fromSamples(samples)
        val sampled = buf.sampleAt(claim.frameTimeNs)
        if (sampled == null) {
            telemetry.logEvent("target_sanity_check", mapOf("shooter" to claim.senderId, "seq" to claim.shotSeq, "result" to "skipped_no_pose_at_frame_time"))
            return
        }
        val cap = settings.bodyCalibration.estimateCapsule(sampled.pose)
        val generous = cap.copy(radius = cap.radius + 0.4f)
        val ray = Ray(claim.origin, claim.direction)
        val ok = Geometry.rayCapsuleIntersection(ray, generous) != null
        telemetry.logEvent(
            "target_sanity_check",
            mapOf(
                "shooter" to claim.senderId, "seq" to claim.shotSeq, "result" to if (ok) "consistent" else "objection",
                "distanceMeters" to claim.distanceMeters, "evidenceFlags" to claim.evidenceFlags,
            ),
        )
        if (!ok) {
            room?.let { r -> r.send(ControlPacket(r.localId, "hit_objection", mapOf("shooter" to claim.senderId, "seq" to claim.shotSeq, "reason" to "own_capsule_miss_generous"))) }
        }
    }

    // ------------------------------------------------------------------ GL frame loop

    private fun renderFrame(r: ArRenderer) {
        val s = session ?: return
        val frame: Frame
        try {
            frame = s.update()
        } catch (e: CameraNotAvailableException) {
            return
        } catch (t: Throwable) {
            logOnce("update", "ARCore update failed: ${t.message}")
            return
        }
        val nowElapsed = SystemClock.elapsedRealtimeNanos()
        applyDisplayGeometry()
        frameCount++
        fpsWindowFrames++
        if (fpsWindowStartNs == 0L) fpsWindowStartNs = nowElapsed
        if (nowElapsed - fpsWindowStartNs >= 500_000_000L) {
            fps = fpsWindowFrames * 1_000_000_000f / (nowElapsed - fpsWindowStartNs)
            fpsWindowFrames = 0; fpsWindowStartNs = nowElapsed
        }
        val camera = frame.camera
        trackingStateName = camera.trackingState.name
        lastTrackingReason = if (camera.trackingState == ArTrackingState.TRACKING) null else runCatching { camera.trackingFailureReason.name }.getOrNull()
        val frameLocalElapsed = mapFrameTimestamp(frame.timestamp, nowElapsed)
        val roomNode = room
        val hostFrameNs = roomNode?.hostTime(frameLocalElapsed) ?: frameLocalElapsed

        // Shared frame: update from tracked posters.
        val allTracked = runCatching { s.getAllTrackables(AugmentedImage::class.java).filter { it.trackingState == ArTrackingState.TRACKING } }.getOrDefault(emptyList())
        for (img in allTracked) {
            val doResync = resyncRequested
            // Convert ARCore's image axes (+Y = normal) to the poster frame (+Y up, +Z out).
            val posterPose = img.centerPose.toCore() * Pose(Vec3.ZERO, SharedFrameEstimator.ARCORE_IMAGE_TO_POSTER)
            val ev = sharedFrame.observe(img.name, posterPose, frameLocalElapsed, resync = doResync)
            if (doResync) resyncRequested = false
            if (ev != null && (ev.kind == com.realwar.core.shared.SharedFrameEvent.Kind.INITIAL_SNAP || ev.kind == com.realwar.core.shared.SharedFrameEvent.Kind.RESYNC_SNAP)) {
                telemetry.logEvent("shared_frame_" + ev.kind.name.lowercase(), mapOf("anchor" to ev.anchorName, "correctionM" to ev.correctionMeters, "correctionDeg" to ev.correctionDegrees))
            }
        }
        posterVisible = allTracked.maxByOrNull { it.centerPose.translation[2] }?.name

        // No-print alignment: the player stands on the shared spot, aims at the wall mark, taps ALIGN.
        if (wallAlignRequested && camera.trackingState == ArTrackingState.TRACKING) {
            wallAlignRequested = false
            val ev = sharedFrame.alignFromStandingPose(camera.pose.toCore(), frameLocalElapsed)
            if (ev == null) addFeed("HOLD THE PHONE UPRIGHT AND AIM AT THE WALL MARK")
            else {
                resyncRequested = false
                addFeed(if (ev.kind == com.realwar.core.shared.SharedFrameEvent.Kind.INITIAL_SNAP) "ALIGNED — YOU'RE READY" else "RE-ALIGNED")
                telemetry.logEvent("shared_frame_wall_align", mapOf("kind" to ev.kind.name, "correctionM" to ev.correctionMeters))
            }
        }

        // Intrinsics (CPU image coordinates).
        try {
            val ii = camera.imageIntrinsics
            val dims = ii.imageDimensions
            if (dims.size >= 2 && dims[0] > 0 && dims[1] > 0) {
                val f = ii.focalLength; val pp = ii.principalPoint
                if (f.size >= 2 && pp.size >= 2 && f[0] > 0 && f[1] > 0) {
                    if (intrinsics.width != dims[0] || intrinsics.height != dims[1] || intrinsicsSource == "—") {
                        intrinsics = CameraIntrinsics(f[0], f[1], pp[0], pp[1], dims[0], dims[1])
                        intrinsicsSource = "arcore_cpu_image_${dims[0]}x${dims[1]}"
                        telemetry.logEvent("ar_intrinsics", mapOf("source" to intrinsicsSource, "fx" to f[0], "fy" to f[1], "cx" to pp[0], "cy" to pp[1], "width" to dims[0], "height" to dims[1]))
                    }
                }
            }
        } catch (t: Throwable) {
            if (intrinsicsSource == "—") { intrinsics = CameraIntrinsics.defaultFor(1280, 720); intrinsicsSource = "fallback_60deg_720p" }
        }

        // Shared camera model (valid only while tracking and calibrated).
        val cameraShared: Pose? = if (camera.trackingState == ArTrackingState.TRACKING && sharedFrame.isCalibrated) sharedFrame.arToShared(camera.pose.toCore()) else null
        val camModel: CameraModel? = cameraShared?.let { CameraModel(it, intrinsics) }
        if (camModel != null) {
            latestFrame = LatestFrame(camModel, hostFrameNs, frameLocalElapsed)
        }

        // Thermal decision (10 s cadence).
        sampleThermalIfDue(nowElapsed)
        val decision = thermalDecision

        // PoseBus broadcast at governor pose rate.
        val poseIntervalNs = 1_000_000_000L / decision.poseRateHz.coerceAtLeast(1)
        val clockOk = roomNode == null || roomIsHost || roomNode.clockSync.synced
        if (cameraShared != null && roomNode != null && clockOk && (lastPoseSentHostNs == Long.MIN_VALUE || hostFrameNs - lastPoseSentHostNs >= poseIntervalNs)) {
            lastPoseSentHostNs = hostFrameNs
            val seq = ++poseSeq
            val localId = roomNode.localId
            val tracking = mapTracking(camera.trackingState)
            val rec = PoseRecord(seq, hostFrameNs, cameraShared.position, cameraShared.rotation, tracking, 0.9f, false)
            selfHistory.add(rec)
            selfLastSeenHostNs = hostFrameNs
            latestPoseRecord = rec
            roomNode.send(PosePacket(localId, seq, hostFrameNs, cameraShared.position, cameraShared.rotation, tracking, 0.9f, false))
        }
        if (cameraShared != null && roomNode == null) {
            val seq = ++poseSeq
            selfHistory.add(PoseRecord(seq, hostFrameNs, cameraShared.position, cameraShared.rotation, TrackingState.TRACKING, 0.95f, false))
            selfLastSeenHostNs = hostFrameNs
        }

        // Detector (high-res crosshair crop, throttled). The camera pose is recorded with the frame
        // so a fast pan between detection and trigger can discard misaligned boxes safely.
        submitDetectorFrame(frame, hostFrameNs, nowElapsed, decision, cameraShared)

        // Depth (throttled by governor).
        if (depthEnabled) {
            depthFrameCounter++
            if (depthFrameCounter % decision.depthSampleEveryN.coerceAtLeast(1) == 0) sampleDepth(frame, hostFrameNs)
        }

        // Ghost capsules of tracked friends.
        val capsules = buildRenderCapsules(roomNode, nowElapsed)

        // Draw: camera background + friend capsules.
        r.drawBackground(frame)
        r.drawCapsules(frame, capsules)

        // Per-second telemetry.
        if (hostFrameNs - lastTelemetryNs >= 1_000_000_000L || lastTelemetryNs == 0L) {
            lastTelemetryNs = hostFrameNs
            logTelemetrySecond(nowElapsed, hostFrameNs, cameraShared, decision)
        }

        // Publish UI state at ~5 Hz.
        if (nowElapsed - lastPublishNs >= 200_000_000L) {
            lastPublishNs = nowElapsed
            publishState()
        }
    }

    /** Maps ARCore/System.nanoTime-based frame timestamps onto the elapsedRealtimeNanos base used by RoomNode. */
    private fun mapFrameTimestamp(frameTimestampNs: Long, nowElapsedNs: Long): Long {
        val nanoNow = System.nanoTime()
        val dNano = abs(frameTimestampNs - nanoNow)
        val dElapsed = abs(frameTimestampNs - nowElapsedNs)
        return if (dNano < dElapsed) {
            timestampSource = "nanoTime+offset"
            frameTimestampNs + (nowElapsedNs - nanoNow)
        } else {
            timestampSource = "elapsedRealtime"
            frameTimestampNs
        }
    }

    private fun mapTracking(state: ArTrackingState): TrackingState = when (state) {
        ArTrackingState.TRACKING -> TrackingState.TRACKING
        ArTrackingState.PAUSED -> TrackingState.PAUSED
        ArTrackingState.STOPPED -> TrackingState.STOPPED
    }

    private fun submitDetectorFrame(frame: Frame, frameHostNs: Long, nowElapsed: Long, decision: ThermalDecision, capturePose: Pose?) {
        if (!settings.detectorEnabled && !colorModeActive()) return
        if (!detectorReady.get() || detectorBusy.get()) return
        val hz = decision.detectorHz.coerceAtLeast(1)
        if (lastDetectorSubmitNs != 0L && nowElapsed - lastDetectorSubmitNs < 1_000_000_000L / hz) return
        val image: Image = try {
            frame.acquireCameraImage()
        } catch (e: NotYetAvailableException) {
            return
        } catch (t: Throwable) {
            detectorError = "acquireCameraImage: ${t.message}"
            return
        }
        val det = graph.detector
        // Copy/sample the crosshair crop on this thread and close the frame-scoped Image right away;
        // inference runs on the worker with plain float data (never a held ARCore Image).
        val w = image.width; val h = image.height
        val crop = RoiCrop.centered(w, h, decision.detectorCropSide)
        val input: FloatArray? = try {
            det.prepareInput(image, crop)
        } catch (t: Throwable) {
            detectorError = "preprocess: ${t.message}"
            null
        } finally {
            runCatching { image.close() }
        }
        if (input == null) { detectorError = "preprocess failed"; return }
        val headAtTop = imageHeadAtTop()
        detectorBusy.set(true)
        lastDetectorSubmitNs = nowElapsed
        try {
            detectorExec.execute {
                try {
                    val res = det.detectPrepared(input, crop)
                    if (res.error == null) {
                        val frame = DetectorFrame(
                            timestampNs = frameHostNs, imageWidth = w, imageHeight = h,
                            detections = res.detections, latencyMs = res.latencyMs, crop = crop,
                            detector = res.backend, visionFps = hz.toFloat(),
                        )
                        // Publish detections and the capture pose together so the shot alignment
                        // guard never pairs a detection frame with another frame's pose.
                        val colors = runCatching { readShirtColors(input, crop, frame, headAtTop) }.getOrDefault(emptyList())
                        lastDetectorCapture = DetectorCapture(frame, capturePose, colors)
                        lastDetectorLatencyMs = res.latencyMs
                        synchronized(detectorLatencies) {
                            detectorLatencies.addLast(res.latencyMs)
                            while (detectorLatencies.size > 60) detectorLatencies.removeFirst()
                        }
                    } else {
                        detectorError = res.error
                    }
                } catch (t: Throwable) {
                    detectorError = t.message
                } finally {
                    detectorBusy.set(false)
                }
            }
        } catch (t: Throwable) {
            // Executor rejected after shutdown; image is already closed and input is GC'd.
            detectorBusy.set(false)
            detectorError = "detector submit: ${t.message}"
        }
    }

    private fun sampleDepth(frame: Frame, hostFrameNs: Long) {
        var depthImg: Image? = null
        var confImg: Image? = null
        try {
            depthImg = frame.acquireDepthImage16Bits()
            confImg = try { frame.acquireRawDepthConfidenceImage() } catch (_: Throwable) { null }
            val dw = depthImg.width; val dh = depthImg.height
            val plane = depthImg.planes[0]
            val buf = plane.buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val cx = dw / 2; val cy = dh / 2
            var sum = 0.0; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val x = (cx + dx).coerceIn(0, dw - 1); val y = (cy + dy).coerceIn(0, dh - 1)
                val idx = y * plane.rowStride + x * 2
                if (idx >= 0 && idx + 1 < buf.limit()) {
                    val mm = buf.getShort(idx).toInt() and 0xFFFF
                    if (mm > 0) { sum += mm / 1000.0; n++ }
                }
            }
            var conf = 0f
            val ci = confImg
            if (ci == null) {
                // Without the confidence image the depth veto cannot produce a confident opinion;
                // mark the sample invalid and surface WAIT instead of silently confident metres.
                logOnce("depth_conf", "Depth confidence image unavailable; depth veto has no opinion")
                depthAvailable = false; depthMeters = null; depthConfidence = null
                lastDepthSample = com.realwar.core.depth.DepthSample(0f, 0f, false, hostFrameNs, "arcore_depth16_no_conf", dw, dh)
                return
            }
            val cp = ci.planes[0]
            val cb = cp.buffer
            val px = ci.width / 2; val py = ci.height / 2
            val idx = py * cp.rowStride + px * cp.pixelStride
            if (idx >= 0 && idx < cb.limit()) conf = (cb.get(idx).toInt() and 0xFF) / 255f
            if (n > 0) {
                val meters = (sum / n).toFloat()
                depthAvailable = true; depthMeters = meters; depthConfidence = conf
                lastDepthSample = com.realwar.core.depth.DepthSample(meters, conf, true, hostFrameNs, "arcore_depth16", dw, dh)
            } else {
                depthAvailable = false; depthMeters = null; depthConfidence = conf
                lastDepthSample = com.realwar.core.depth.DepthSample(0f, 0f, false, hostFrameNs, "arcore_depth16", dw, dh)
            }
        } catch (_: NotYetAvailableException) {
            depthAvailable = false
            // Keep the previous sample only within freshness window; policy ages it out.
        } catch (t: Throwable) {
            logOnce("depth", "Depth sampling failed: ${t.message}")
        } finally {
            runCatching { depthImg?.close() }
            runCatching { confImg?.close() }
        }
    }

    private fun sampleThermalIfDue(nowElapsedNs: Long) {
        if (lastThermalReadNs != Long.MIN_VALUE && nowElapsedNs - lastThermalReadNs < 10_000_000_000L) return
        lastThermalReadNs = nowElapsedNs
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val rawStatus = runCatching { pm?.currentThermalStatus ?: -1 }.getOrDefault(-1)
        val status = when (rawStatus) {
            0 -> ThermalStatus.NONE; 1 -> ThermalStatus.LIGHT; 2 -> ThermalStatus.MODERATE; 3 -> ThermalStatus.SEVERE
            4 -> ThermalStatus.CRITICAL; 5 -> ThermalStatus.EMERGENCY; 6 -> ThermalStatus.SHUTDOWN; else -> ThermalStatus.UNKNOWN
        }
        val headroom: Float? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { pm?.getThermalHeadroom(10)?.takeIf { it.isFinite() } }.getOrNull()
        } else null
        if (batteryTempC == null) batteryTempC = readBatteryTempC()
        thermalStatus = status; thermalHeadroom = headroom
        val decision = if (settings.thermalGovernorEnabled) {
            governor.update(ThermalSnapshot(status, headroom, batteryTempC, nowElapsedNs / 1_000_000L))
        } else {
            governor.reset()
            ThermalDecision(ThermalLevel.NORMAL, false, if (status.ordinal >= ThermalStatus.MODERATE.ordinal) "WARM · GOV OFF" else "NOMINAL · GOV OFF", 10, 960, 1, 30, "governor_disabled")
        }
        thermalDecision = decision
        if (decision.cooling && !lastCooling) {
            sound.coolingAlert()
            telemetry.logEvent("thermal_cooling_engaged", mapOf("label" to decision.label, "status" to status.name, "headroom" to headroom, "detectorHz" to decision.detectorHz, "crop" to decision.detectorCropSide, "depthEveryN" to decision.depthSampleEveryN, "poseHz" to decision.poseRateHz))
        }
        lastCooling = decision.cooling
    }

    private fun readBatteryTempC(): Float? {
        return try {
            val intent: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }
            val t = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            if (t != Int.MIN_VALUE) t / 10f else null
        } catch (_: Throwable) { null }
    }

    private fun buildRenderCapsules(r: RoomNode?, nowElapsedNs: Long): List<RenderCapsule> {
        if (r == null || !sharedFrame.isCalibrated) return emptyList()
        val st = roomState ?: r.currentRoomState() ?: return emptyList()
        val local = r.localId
        val hostNow = r.localNowHostSynced()
        val out = ArrayList<RenderCapsule>()
        for (p in st.players) {
            if (p.id == local) continue
            val sampled = poseTrackers[p.id]?.sampleAt(hostNow) ?: continue
            if (sampled.tracking != TrackingState.TRACKING) continue
            val alive = gameSnapshot?.players?.firstOrNull { it.id == p.id }?.alive ?: true
            if (!alive) continue
            val cap = settings.bodyCalibration.estimateCapsule(sampled.pose)
            val baseAr = sharedFrame.sharedToAr(Pose(cap.base, Quat.IDENTITY))?.position ?: continue
            val col = if (p.team == 0) floatArrayOf(0.24f, 0.84f, 1.0f, 0.72f) else floatArrayOf(1.0f, 0.42f, 0.17f, 0.72f)
            out += RenderCapsule(baseAr, cap.radius, cap.height, col)
        }
        // Pickups: glowing floating canisters at waist height (poster is mounted at eye level,
        // so waist is ~0.6 m below the shared origin). Medkit = green/white, ammo = brass/amber.
        val snap = gameSnapshot
        if (snap != null && snap.phase == GamePhase.PLAYING) {
            val bob = (kotlin.math.sin(nowElapsedNs / 1_000_000_000.0 * 2.4) * 0.05).toFloat()
            for (pk in snap.pickups) {
                if (!pk.active) continue
                val baseShared = Vec3(pk.x, PICKUP_BASE_Y + bob, pk.z)
                val baseAr = sharedFrame.sharedToAr(Pose(baseShared, Quat.IDENTITY))?.position ?: continue
                val col = if (pk.isMedkit) floatArrayOf(0.25f, 1.0f, 0.45f, 0.95f) else floatArrayOf(1.0f, 0.72f, 0.18f, 0.95f)
                out += RenderCapsule(baseAr, 0.16f, 0.42f, col)
                // Soft floor ring marker so players can find it from across the room.
                val ringAr = sharedFrame.sharedToAr(Pose(Vec3(pk.x, PICKUP_FLOOR_Y, pk.z), Quat.IDENTITY))?.position
                if (ringAr != null) out += RenderCapsule(ringAr, 0.45f, 0.9f, floatArrayOf(col[0], col[1], col[2], 0.18f))
            }
        }
        return out
    }

    /** Nearest active pickup the local player can use, as label + horizontal bearing (deg, - = left). */
    private fun pickupHint(snap: ArGameSnapshot?, localId: Int, cam: CameraModel?): Pair<String, Float>? {
        if (snap == null || cam == null || snap.phase != GamePhase.PLAYING) return null
        val self = snap.players.firstOrNull { it.id == localId } ?: return null
        if (!self.alive) return null
        val needHealth = self.health < 100
        val needAmmo = self.magSize > 0 && self.reserveAmmo in 0..self.magSize
        val pos = cam.pose.position
        val fwd = cam.pose.forward
        val fx = fwd.x; val fz = fwd.z
        val fl = kotlin.math.sqrt(fx * fx + fz * fz)
        if (fl < 1e-3f) return null
        var best: Pair<String, Float>? = null
        var bestD = Float.MAX_VALUE
        for (pk in snap.pickups) {
            if (!pk.active) continue
            if (pk.isMedkit && !needHealth) continue
            if (!pk.isMedkit && !needAmmo) continue
            val dx = pk.x - pos.x; val dz = pk.z - pos.z
            val d = kotlin.math.sqrt(dx * dx + dz * dz)
            if (d < bestD) {
                bestD = d
                // Signed angle from camera forward to pickup direction, around +Y (left negative).
                val cross = (fx * dz - fz * dx) / fl
                val dot = (fx * dx + fz * dz) / fl
                val deg = Math.toDegrees(kotlin.math.atan2(cross.toDouble(), dot.toDouble())).toFloat()
                best = "${if (pk.isMedkit) "MEDKIT" else "AMMO"} ${String.format(java.util.Locale.US, "%.1f", d)} m" to deg
            }
        }
        return best
    }

    private fun logTelemetrySecond(nowElapsed: Long, hostFrameNs: Long, cameraShared: Pose?, decision: ThermalDecision) {
        try {
            val r = room
            val clock = r?.clockState()
            val peerAges = HashMap<Int, Long>()
            var tracked = 0; var total = 0
            val st = r?.currentRoomState()
            if (st != null) {
                for (p in st.players) {
                    if (p.id == (r.localId)) continue
                    total++
                    val seen = peerLastSeenNs[p.id]
                    if (seen != null) {
                        val buffer = poseTrackers[p.id]
                        if (buffer?.sampleAt(r.localNowHostSynced()) != null) tracked++
                        peerAges[p.id] = (nowElapsed - seen) / 1_000_000L
                    }
                }
            }
            val lat = synchronized(detectorLatencies) { detectorLatencies.toList() }
            val detP50 = if (lat.isEmpty()) null else com.realwar.core.net.Stats.percentileMs(lat.map { (it * 1_000_000f).toLong() }, 50.0)
            val detP95 = if (lat.isEmpty()) null else com.realwar.core.net.Stats.percentileMs(lat.map { (it * 1_000_000f).toLong() }, 95.0)
            telemetry.logTelemetry(
                TelemetrySecond(
                    wallTimeMs = System.currentTimeMillis(), sessionId = telemetry.currentSessionId, phoneModel = telemetry.phoneModel,
                    hostTimeNs = hostFrameNs, localElapsedNs = nowElapsed, tracking = trackingStateName,
                    trackingReason = lastTrackingReason, fps = fps, frameCount = frameCount,
                    cameraSharedPose = cameraShared, depthEnabled = depthEnabled, depthAvailable = depthAvailable,
                    depthSampleMeters = depthMeters, depthConfidence = depthConfidence,
                    thermalStatus = thermalStatus.name, thermalHeadroom = thermalHeadroom,
                    thermalLabel = decision.label, governorLevel = decision.level.name,
                    detectorHz = decision.detectorHz.toFloat(), detectorLatencyMsP50 = detP50, detectorLatencyMsP95 = detP95,
                    clockSynced = r?.isSynced ?: false, clockOffsetMs = if (clock != null && !clock.synced) null else (clock?.offsetNs ?: 0L) / 1_000_000f,
                    clockRttMs = clock?.lastRttMs, peersTracked = tracked, peersTotal = total, peerPoseAgesMs = peerAges,
                    sharedFrameCalibrated = sharedFrame.isCalibrated, sharedFrameAnchor = sharedFrame.activeAnchorName,
                    sharedFrameCorrectionM = sharedFrame.lastCorrectionMeters, batteryTempC = batteryTempC,
                    extra = mapOf(
                        "mode" to "ar", "roomActive" to (r != null), "linkMode" to linkMode?.name,
                        "detectorBackend" to detectorBackendName, "detectorLastLatencyMs" to lastDetectorLatencyMs,
                        "governorReason" to decision.reason, "timestampSource" to timestampSource,
                        "cpuImage" to cpuImageDesc, "intrinsicsSource" to intrinsicsSource,
                        "posterVisible" to posterVisible, "sharedFrameActive" to sharedFrame.isCalibrated,
                    ),
                ),
            )
        } catch (t: Throwable) {
            logOnce("telemetry", "telemetry log failed: ${t.message}")
        }
    }

    private fun logOnce(tag: String, message: String) {
        val now = SystemClock.elapsedRealtimeNanos()
        if (now - lastLogOnceNs > 3_000_000_000L) {
            lastLogOnceNs = now
            Log.w("RealWarAR", "[$tag] $message")
            telemetry.logEvent("ar_warning", mapOf("tag" to tag, "message" to message))
        }
    }

    // ------------------------------------------------------------------ state publishing / UI actions

    fun addFeed(text: String) {
        feed.add(text)
        while (feed.size > 5) feed.removeAt(0)
    }

    fun clearMarker() { marker = null }

    @Synchronized
    fun publishState() {
        synchronized(stateLock) {
            val r = room
            val st = roomState ?: r?.currentRoomState()
            val nowElapsed = SystemClock.elapsedRealtimeNanos()
            val nowHost = r?.localNowHostSynced() ?: nowElapsed
            val localId = r?.localId ?: 0
            val snap = gameSnapshot
            val rules = snap?.rules
            val linked = LinkedHashSet<Int>()
            val playerList: List<RoomPlayerLite> = st?.players?.map { RoomPlayerLite(it.id, it.name, it.team, it.isHost) }
                ?: snap?.players?.map { RoomPlayerLite(it.id, it.name, it.team, it.isHost) }
                ?: emptyList()
            val rows = playerList.map { p ->
                val isSelf = p.id == localId && r != null
                val g = snap?.players?.firstOrNull { it.id == p.id }
                val peerSeen = peerLastSeenNs[p.id]?.let { nowElapsed - it < 1_500_000_000L } ?: false
                val isLinked = isSelf || (p.id == (r?.hostPlayerId ?: 1) && roomSynced) || peerSeen
                if (isLinked && r != null) linked += p.id
                ArPlayerUi(
                    id = p.id, name = p.name, team = p.team, isHost = p.id == (r?.hostPlayerId ?: 1),
                    alive = g?.alive ?: true, health = g?.health ?: 100, kills = g?.kills ?: 0, deaths = g?.deaths ?: 0,
                    linked = isLinked, isSelf = isSelf,
                )
            }
            val linkedPeers = linked.count { it != localId }
            val selfSnap = snap?.players?.firstOrNull { it.id == localId }
            val cdMs = selfSnap?.fireCooldownMs ?: rules?.fireCooldownMs ?: settings.weapon.cooldownMs
            val cdNs = (cdMs.coerceAtLeast(1L) * 1_000_000L).toFloat()
            val cooldown = if (lastLocalFireHostNs == Long.MIN_VALUE) 0f else ((cdNs - (nowHost - lastLocalFireHostNs)) / cdNs).coerceIn(0f, 1f)
            val frame = latestFrame
            val cam = frame?.camera
            val det = lastDetectorCapture?.frame
            val markerNow = marker?.takeIf { SystemClock.uptimeMillis() - it.atMs < 1200 }
            val hint = pickupHint(snap, localId, cam)
            val code = if (roomIsHost && linkMode == ArLinkMode.UDP_HOST) {
                UdpTransport.preferredLanIpv4()?.let { RoomCode.encodeNumeric(it) }
            } else null
            _state.value = ArUiState(
                phase = when {
                    sessionError != null -> "ERROR"
                    session == null -> "INITIALIZING"
                    !sessionResumed -> "PAUSED"
                    else -> "ACTIVE"
                },
                error = sessionError,
                fps = fps, tracking = trackingStateName, trackingReason = lastTrackingReason, frameCount = frameCount,
                cpuImage = cpuImageDesc, intrinsicsSource = intrinsicsSource, timestampSource = timestampSource,
                depthSupported = depthSupported, depthMode = depthModeName, depthAvailable = depthAvailable,
                depthMeters = depthMeters, depthConfidence = depthConfidence,
                thermalLabel = thermalDecision.label, cooling = thermalDecision.cooling, thermalStatus = thermalStatus.name,
                thermalHeadroom = thermalHeadroom, governorReason = thermalDecision.reason,
                detectorBackend = detectorBackendName, detectorHz = thermalDecision.detectorHz,
                detectorLatencyMs = lastDetectorLatencyMs, detectorPersons = det?.detections?.size ?: 0,
                detectorAgeMs = det?.let { d -> frame?.let { f -> ((f.hostNs - d.timestampNs) / 1_000_000L).coerceAtLeast(0L) } },
                detectorError = detectorError,
                calibrated = sharedFrame.isCalibrated, calibrationAnchor = sharedFrame.activeAnchorName,
                posterVisible = posterVisible, correctionMeters = sharedFrame.lastCorrectionMeters,
                resyncRequested = resyncRequested,
                sharedPose = cam?.let { listOf(it.pose.position.x, it.pose.position.y, it.pose.position.z, it.pose.rotation.x, it.pose.rotation.y, it.pose.rotation.z, it.pose.rotation.w) },
                roomActive = r != null, linkMode = linkMode, transportLabel = (transport?.label ?: ""),
                isHost = roomIsHost, localId = localId, hostId = r?.hostPlayerId, roomName = st?.roomName ?: "REAL WAR",
                roomSynced = if (r == null) false else if (roomIsHost) true else r.isSynced, clock = r?.clockState(),
                roomPlayers = rows, linkedPeers = linkedPeers,
                matchRunning = matchRunning, game = snap, selfTeam = rows.firstOrNull { it.isSelf }?.team ?: 0,
                marker = markerNow, firePulseAtMs = firePulseAtMs, damageFlashAtMs = damageFlashAtMs,
                cooldownFraction = cooldown, feed = feed.toList(), lastVetoSummary = lastVetoSummary,
                roomCode = code, pickupHint = hint?.first, pickupBearingDeg = hint?.second,
                pickupFlashAtMs = pickupFlashAtMs, pickupFlashText = pickupFlashText,
                colorMode = colorModeActive(), playerColors = colorByPlayer,
                foundRooms = foundRooms.map { ArFoundRoom(it.hostName, it.joinAddress, it.roomCode ?: it.address, it.players, it.maxPlayers, it.phase) },
            )
        }
    }

    private data class RoomPlayerLite(val id: Int, val name: String, val team: Int, val isHost: Boolean)

    companion object {
        private const val TAG = "ArController"
        /** Shared-frame heights relative to the eye-level poster centre. */
        private const val PICKUP_BASE_Y = -0.75f
        private const val PICKUP_FLOOR_Y = -1.45f
    }
}
