package com.realwar.app.game

import android.content.Context
import android.os.SystemClock
import com.realwar.app.R
import com.realwar.app.audio.SoundEngine
import com.realwar.app.combat.CombatPresenter
import com.realwar.app.combat.ShotVisual
import com.realwar.app.ui.gl.weaponEquipMs
import com.realwar.core.combat.CombatEvent
import com.realwar.core.combat.CombatIdSource
import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.ReloadStage
import com.realwar.core.combat.ShotGate
import com.realwar.core.combat.ShotResolution
import com.realwar.core.combat.ShotResultKind
import com.realwar.core.combat.WeaponStateMachine
import com.realwar.app.data.AppSettings
import com.realwar.app.data.SoloRunRecord
import com.realwar.app.data.TelemetryStore
import com.realwar.app.data.WeaponSpec
import com.realwar.app.data.Weapons
import com.realwar.core.game.BotShotSolver
import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameEventType
import com.realwar.core.game.GameMode
import com.realwar.core.game.GamePhase
import com.realwar.core.game.GameRules
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Geometry
import com.realwar.core.math.NormPoint
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Ray
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseHistoryBuffer
import com.realwar.core.pose.PoseRecord
import com.realwar.core.telemetry.ShotLogRecord
import com.realwar.core.telemetry.TelemetrySecond
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

enum class FeedTone { KILL, DEATH, INFO, HIT }
data class FeedEntry(val id: Long, val text: String, val tone: FeedTone, val expiresAtMs: Long)
enum class HitMarkerKind { HIT, KILL }

data class SimBotView(
    val id: Int,
    val name: String,
    val alive: Boolean,
    val health: Int,
    val maxHealth: Int,
    val kills: Int,
    val deaths: Int,
    val pose: Pose,
    val respawnAtMs: Long,
)

data class SoloUiState(
    val phase: GamePhase = GamePhase.LOBBY,
    val countdownMs: Long = 0L,
    val paused: Boolean = false,
    val playerHealth: Int = 100,
    val playerAlive: Boolean = true,
    val playerKills: Int = 0,
    val playerDeaths: Int = 0,
    val playerRank: Int = 1,
    val bots: List<SimBotView> = emptyList(),
    val remainingMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val matchDurationMs: Long = 180_000L,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val targetId: Int? = null,
    val hitMarker: HitMarkerKind? = null,
    val hitMarkerAtMs: Long = 0L,
    val hitMarkerTargetId: Int? = null,
    val damageFlashAtMs: Long = 0L,
    val shotPulseAtMs: Long = 0L,
    val killFeed: List<FeedEntry> = emptyList(),
    val cooldownFraction: Float = 0f,
    val respawnRemainingMs: Long = 0L,
    val winnerPlayerId: Int? = null,
    val playerWon: Boolean = false,
    val finalStandings: List<SimBotView> = emptyList(),
    val shotsFired: Int = 0,
    val shotsHit: Int = 0,
    val ammoLeft: Int = 17,
    val magSize: Int = 17,
    val reloadingFraction: Float = 0f,
    /** Uptime ms when the current reload began (0 when not reloading) — drives centre reload motion. */
    val reloadStartedAtMs: Long = 0L,
    /** Equipped weapon's full reload duration in ms (phase timing for the reload animation). */
    val reloadDurationMs: Long = 0L,
    /** Increments on every reload start (one-shot animation/audio trigger). */
    val reloadCount: Int = 0,
    /** True when the current reload started from an empty magazine (vs manual/tactical reload). */
    val reloadWasEmpty: Boolean = false,
    val aiming: Boolean = false,
    val weaponName: String = "MK-17 PULSE",
)

/**
 * Offline solo training simulation. Uses the REAL core GameEngine + HitResolver (geometry-only, no
 * camera/depth vetoes, explicitly labelled "SIM" in the UI and logs). Good for testing feel, game
 * rules, feedback, telemetry and replay without ARCore hardware.
 */
class SoloMatchController(
    private val context: Context,
    private val settings: AppSettings,
    private val telemetry: TelemetryStore,
    private val sound: SoundEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopJob: Job? = null

    private val weapon: WeaponSpec = Weapons.byId(settings.weaponId)
    private val weaponIndex: Int = Weapons.indexOf(settings.weaponId)
    private val rules = GameRules(
        mode = GameMode.FREE_FOR_ALL,
        maxPlayers = 4,
        health = 100,
        damagePerHit = weapon.damage,
        fireCooldownMs = weapon.cooldownMs,
        respawnDelayMs = 2500,
        matchDurationMs = settings.trainingSeconds * 1000L,
        killsToWin = 15,
    )
    private val engine = GameEngine(rules)
    private val rng = Random(System.currentTimeMillis())

    private class BotSim(
        val id: Int,
        val name: String,
        val laneDeg: Float,
        val baseDistance: Float,
        var phase: Float,
        var speed: Float,
        /** Aim-error gaussian sigma as a multiple of the target's angular capsule half-width. */
        val aimSpreadFactor: Float,
        var history: PoseHistoryBuffer = PoseHistoryBuffer(),
        var lastAgeNs: Long = 0L,
        var nextFireNs: Long = 0L,
        var seq: Int = 0,
        var shotSeq: Int = 0,
        var lastPose: Pose? = null,
    )

    private val botSims = listOf(
        BotSim(2, "VIPER", -15f, 6.5f, 0.4f, 0.55f, 2.30f),
        BotSim(3, "GHOST", 1.5f, 10.5f, 2.1f, 0.42f, 2.50f),
        BotSim(4, "ROOK", 15f, 14.5f, 4.0f, 0.34f, 2.60f),
    )
    private val playerHistory = PoseHistoryBuffer()
    private var playerPoseSeq = 0
    private var lastPlayerAlive = true
    private var runRecorded = false
    private var feedSeq = 1L
    private var feed = ArrayList<FeedEntry>()
    private val ids = listOf(1, 2, 3, 4)
    private val names = mapOf(1 to settings.callsign, 2 to "VIPER", 3 to "GHOST", 4 to "ROOK")

    private var hostClockOffsetNs = 0L
    private var countdownEndNs = 0L
    private var pausedAtNs = 0L
    private var lastTickNs = 0L
    private var lastPoseNs = 0L
    private var lastTelemetryNs = 0L
    private var lastTelemetryFrameCount = 0L
    private var frameCount = 0L
    private var yaw = 0f
    private var pitch = 0f
    private var matchEndedHandled = false
    private var targetId: Int? = null
    /** Authoritative weapon state (ammo, fire mode, cycle, staged reload) — shared core machine. */
    private val combatIds = CombatIdSource()
    private val gun = WeaponStateMachine(weapon.combatConfig(weaponEquipMs(weapon.id)), combatIds)
    /** Single audiovisual pipeline for every accepted shot / reload / impact. */
    val combat = CombatPresenter(weapon, sound).also { it.preload(); it.fx.quality = com.realwar.app.ui.fx.FxQuality.detect(context) }
    private val ammoLeft: Int get() = gun.mag
    private var reloadCount: Int = 0
    /** Engine shot sequence authorised by the gate for the shot the machine is about to accept. */
    private var authorizedSeq = 0
    private val engineGate = ShotGate {
        val seq = (engine.player(1)?.shotsFired ?: 0) + 1
        if (engine.tryFire(1, seq, now())) { authorizedSeq = seq; true } else false
    }
    private var aiming: Boolean = false

    private val _state = MutableStateFlow(SoloUiState())
    val state: StateFlow<SoloUiState> = _state.asStateFlow()

    private val cameraIntrinsics = CameraIntrinsics(
        fx = 1505f, fy = 1505f, cx = 540f, cy = 960f, width = 1080, height = 1920,
    )

    private val trainingPolicy = HitPolicy(
        detector = DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT),
        friendlyFire = false,
    )

    fun start() {
        // Cancel any previous loop first: Rematch calls start() while the ENDED loop is still active.
        loopJob?.cancel()
        loopJob = null
        engine.resetToLobby(now())
        // Per-player loadout: the player uses the equipped weapon; bots use their own fixed
        // training weapon so difficulty does not swing with the player's armory choice.
        engine.addPlayer(
            1, settings.callsign, team = 1,
            damagePerHit = weapon.damage, fireCooldownMs = weapon.cooldownMs, weaponId = weaponIndex, rangeM = weapon.rangeM,
        )
        botSims.forEach {
            engine.addPlayer(
                it.id, it.name, team = it.id, isBot = true,
                damagePerHit = BOT_DAMAGE, fireCooldownMs = BOT_COOLDOWN_MS, weaponId = BOT_WEAPON_ID,
            )
        }
        hostClockOffsetNs = 0L
        countdownEndNs = now() + 3_200_000_000L
        pausedAtNs = 0L
        lastTickNs = now()
        lastPoseNs = 0L
        lastTelemetryNs = now()
        lastTelemetryFrameCount = 0
        frameCount = 0
        matchEndedHandled = false
        runRecorded = false
        lastPlayerAlive = true
        combat.stopTransient()
        gun.refill(ms())
        combat.onEvents(gun.equip(ms()))
        reloadCount = 0
        aiming = false
        aiming = false
        feed.clear()
        yaw = 0f; pitch = 0f
        playerHistory.clear()
        playerPoseSeq = 0
        botSims.forEach { bot ->
            bot.phase = rng.nextFloat() * 6.28f
            bot.nextFireNs = now() + 5_000_000_000L
            bot.seq = 0
            bot.shotSeq = 0
            bot.history = PoseHistoryBuffer()
            bot.lastPose = null
        }
        updateBotPoses(now(), force = true)
        telemetry.logEvent("solo_sim_start", mapOf("mode" to "geometry_only_training", "rules" to mapOf("killsToWin" to rules.killsToWin, "durationMs" to rules.matchDurationMs, "damage" to rules.damagePerHit)))
        _state.value = SoloUiState(
            phase = GamePhase.LOBBY, countdownMs = 3_200L, matchDurationMs = rules.matchDurationMs,
            bots = botViews(), remainingMs = rules.matchDurationMs, playerHealth = rules.health,
            yaw = yaw, pitch = pitch,
        )
        loopJob = scope.launch {
            while (isActive) {
                delay(16)
                tick()
            }
        }
    }

    private fun now(): Long = SystemClock.elapsedRealtimeNanos()
    private fun ms(): Long = SystemClock.uptimeMillis()

    fun onLookDrag(dx: Float, dy: Float) {
        val s = _state.value
        if (s.paused || s.phase == GamePhase.ENDED) return
        // Aiming down sights tightens look sensitivity (0.7x) so the zoomed view stays controllable.
        val sens = if (s.aiming) 0.7f else 1f
        yaw = (yaw - dx * 0.0021f * sens).coerceIn(-1.25f, 1.25f)
        pitch = (pitch - dy * 0.0017f * sens).coerceIn(-0.42f, 0.42f)
    }

    /** Aim/ADS hold. Ignored while reloading, dead, paused or outside a live match. */
    fun setAiming(value: Boolean) {
        val s = _state.value
        aiming = value && !gun.reloading && s.playerAlive && s.phase == GamePhase.PLAYING && !s.paused
    }

    /**
     * Press-and-hold FIRE for full-auto weapons (HORNET-9). One immediate shot, then the tick loop
     * repeats at the weapon's cooldown. Ignored for semi-auto weapons. Any reload start, pause,
     * death or end clears the held state so a finger held across a reload never auto-fires.
     */
    fun setTriggerHeld(held: Boolean) {
        if (!held) {
            gun.triggerUp(ms())
            combat.onTriggerReleased()
            return
        }
        val s = _state.value
        if (s.paused || s.phase != GamePhase.PLAYING || !s.playerAlive) return
        handleGunEvents(gun.triggerDown(ms(), engineGate))
    }

    fun togglePause() {
        val s = _state.value
        if (s.phase == GamePhase.ENDED || s.phase == GamePhase.LOBBY) return
        val t = now()
        if (!s.paused) {
            pausedAtNs = t
            gun.pause(ms())
            combat.stopTransient()
            _state.value = s.copy(paused = true)
        } else {
            val delta = (t - pausedAtNs).coerceAtLeast(0L)
            engine.shiftClockAfterPause(delta, t)
            // Freeze every local timer across the pause: bot fire schedule, pose sampling, the
            // reload completion deadline and telemetry cadence. lastTickNs resets so tick() does
            // not advance bot strafe phases by up to its dt clamp after resume.
            botSims.forEach { if (it.nextFireNs > 0) it.nextFireNs += delta }
            lastPoseNs += delta
            gun.resume(ms())
            if (lastTelemetryNs > 0L) lastTelemetryNs += delta
            lastTickNs = t
            pausedAtNs = 0L
            _state.value = _state.value.copy(paused = false)
        }
    }

    private fun cameraPose(yawRad: Float = yaw, pitchRad: Float = pitch): Pose =
        Pose(Vec3(0f, 1.5f, 0f), Quat.fromYawPitch(yawRad, pitchRad))

    private fun botLanePosition(bot: BotSim): Vec3 {
        val laneRad = bot.laneDeg * PI.toFloat() / 180f
        val swayRad = sin(bot.phase) * 0.075f
        val angle = laneRad + swayRad
        val dist = bot.baseDistance + cos(bot.phase * 0.63f + bot.id) * 0.65f
        return Vec3(-sin(angle) * dist, 1.1f, -cos(angle) * dist)
    }

    private fun botPhonePose(bot: BotSim): Pose {
        val bodyCenter = botLanePosition(bot)
        val toPlayer = Vec3(-bodyCenter.x, 0f, -bodyCenter.z).normalized()
        val cal = BodyCalibration.DEFAULT
        val phonePos = bodyCenter + toPlayer * cal.backOffsetMeters + Vec3.UP * cal.downOffsetMeters
        return Pose(phonePos, Quat.lookRotation(toPlayer))
    }

    private fun updateBotPoses(t: Long, force: Boolean = false) {
        if (!force && t - lastPoseNs < 30_000_000L) return
        lastPoseNs = t
        for (bot in botSims) {
            val pose = botPhonePose(bot)
            bot.history.add(PoseRecord(bot.seq++, t, pose.position, pose.rotation))
            bot.lastPose = pose
            if (bot.lastAgeNs == 0L) bot.lastAgeNs = t
        }
        // The player's body capsule is derived from the same camera pose the HUD renders, sampled
        // at 30 Hz so bot shots interpolate the player's pose at their frame timestamp.
        val playerPose = cameraPose()
        playerHistory.add(PoseRecord(playerPoseSeq++, t, playerPose.position, playerPose.rotation))
    }

    private fun botViews(): List<SimBotView> = botSims.map { bot ->
        val p = engine.player(bot.id)
        SimBotView(
            id = bot.id, name = bot.name, alive = p?.alive ?: true, health = p?.health ?: 100,
            maxHealth = rules.health, kills = p?.kills ?: 0, deaths = p?.deaths ?: 0,
            pose = bot.lastPose ?: botPhonePose(bot),
            respawnAtMs = if (p != null && !p.alive && p.respawnAtHostNs > 0L) ((p.respawnAtHostNs - now()) / 1_000_000L).coerceAtLeast(0L) else 0L,
        )
    }

    private fun tick() {
        val s = _state.value
        if (s.paused) return
        val t = now()
        val dtNs = (t - lastTickNs).coerceIn(0L, 200_000_000L)
        lastTickNs = t
        frameCount++

        // Advance bot strafe phases.
        val dtSec = dtNs / 1_000_000_000f
        for (bot in botSims) {
            val p = engine.player(bot.id)
            if (p?.alive != false) bot.phase += bot.speed * dtSec * 1.7f
        }

        when (engine.phase) {
            GamePhase.LOBBY -> {
                updateBotPoses(t)
                val remaining = (countdownEndNs - t) / 1_000_000L
                if (remaining <= 0L) {
                    engine.startMatch(t)
                    lastTelemetryNs = t
                    lastTelemetryFrameCount = frameCount
                    lastPlayerAlive = true
                    // Fair opening grace: bots only start taking geometry-checked shots 4.0-5.5 s
                    // after ENGAGE so a fresh player can orient and acquire targets first.
                    botSims.forEach { it.nextFireNs = t + START_GRACE_NS + (rng.nextFloat() * START_GRACE_JITTER_NS).toLong() }
                    sound.matchStart()
                    addFeed("ENGAGE — FIRST TO ${rules.killsToWin} ELIMS", FeedTone.INFO)
                }
                publish(t, countdownMs = remaining.coerceAtLeast(0L))
                if (remaining <= 0L) publish(t)
            }
            GamePhase.PLAYING -> {
                updateBotPoses(t)
                engine.tick(t)
                val aliveNow = engine.player(1)?.alive ?: false
                if (aliveNow && !lastPlayerAlive) {
                    // Respawn: fresh magazine, cancel any reload that was running when eliminated,
                    // and give bots a new grace window so respawns are not instant volleys.
                    aiming = false
                    gun.refill(ms())
                    botSims.forEach { it.nextFireNs = t + RESPAWN_GRACE_NS + (rng.nextFloat() * RESPAWN_GRACE_JITTER_NS).toLong() }
                    sound.respawn()
                }
                if (!aliveNow && lastPlayerAlive) {
                    // Eliminated: stop firing, cancel any reload (ammo unchanged until respawn refill).
                    combat.onEvents(gun.disable(ms()))
                    combat.stopTransient()
                }
                lastPlayerAlive = aliveNow
                // Weapon timers: held repeat-fire at the weapon cycle, burst rounds, staged reload.
                if (aliveNow) handleGunEvents(gun.tick(ms(), engineGate))
                botFireTick(t)
                collectEngineEvents(t)
                if (engine.phase == GamePhase.ENDED) handleMatchEnd(t)
                // Find target under crosshair for HUD lock indicator.
                targetId = computeLockedTarget(t)
                // Per-second telemetry.
                if (t - lastTelemetryNs >= 1_000_000_000L) {
                    val spanNs = t - lastTelemetryNs
                    val fps = if (spanNs > 0L) (frameCount - lastTelemetryFrameCount) * 1_000_000_000f / spanNs else 0f
                    lastTelemetryNs = t
                    lastTelemetryFrameCount = frameCount
                    logSecond(t, "PLAYING", fps)
                }
                publish(t)
            }
            GamePhase.ENDED -> {
                publish(t)
            }
        }
    }

    private fun collectEngineEvents(t: Long) {
        // Events are mostly handled directly; this hook exists for respawn/elimination audio.
    }

    /**
     * Bot trigger pull. Every bot shot is real shared-pose geometry resolved by HitResolver:
     * the bot camera aims at the player's estimated body capsule centre, perturbed by a gaussian
     * yaw/pitch aim error scaled to the target's angular capsule half-width (marksmanship), and
     * only a geometric hit is applied through the engine. No RNG decides hit/miss directly.
     */
    private fun botFireTick(t: Long) {
        val player = engine.player(1) ?: return
        if (engine.phase != GamePhase.PLAYING) return
        if (!player.alive) {
            // Hold fire while the player is down and don't stockpile overdue shots for the respawn.
            val holdUntil = t + DEAD_HOLD_NS
            for (bot in botSims) if (bot.nextFireNs < holdUntil) bot.nextFireNs = holdUntil
            return
        }
        val sample = playerHistory.sampleAt(t) ?: return
        // Player body is modelled with the same calibration the player configured (settings);
        // the bots' synthetic phone poses/capsules use DEFAULT to match the HUD's capsule drawing.
        val playerCapsule = settings.bodyCalibration.estimateCapsule(sample.pose)
        val policy = BotShotSolver.shotPolicy()
        for (bot in botSims) {
            val bp = engine.player(bot.id) ?: continue
            if (!bp.alive) continue
            if (t < bot.nextFireNs) continue
            bot.nextFireNs = t + BOT_FIRE_MIN_NS + (rng.nextFloat() * (BOT_FIRE_MAX_NS - BOT_FIRE_MIN_NS)).toLong()
            val seq = ++bot.shotSeq
            if (!engine.tryFire(bot.id, seq, t)) continue
            val botPose = botPhonePose(bot)
            val dist = botLanePosition(bot).let { Vec3(it.x, 0f, it.z).length() }.coerceAtLeast(1f)
            val angularHalfWidth = BotShotSolver.angularHalfWidth(dist, policy)
            val sigma = (angularHalfWidth * bot.aimSpreadFactor).coerceAtLeast(0.015f)
            val yawError = (rng.nextGaussian() * sigma).toFloat()
            val pitchError = (rng.nextGaussian() * sigma).toFloat()
            val peers = listOf(PeerHitInput(1, 1, settings.bodyCalibration, true, playerHistory.snapshot()))
            val result = BotShotSolver.fire(
                botPose = botPose, botId = bot.id, botTeam = bp.team,
                aimPointWorld = playerCapsule.center,
                yawErrorRad = yawError, pitchErrorRad = pitchError,
                frameTimeNs = t, shotSeq = seq, weaponId = BOT_WEAPON_ID,
                peers = peers, policy = policy, intrinsics = cameraIntrinsics,
            )
            if (result.hit && result.targetId == 1) {
                val res = engine.applyHit(bot.id, 1, seq, t, requireAuthorizedShot = true)
                if (res.accepted) {
                    sound.damage()
                    _state.value = _state.value.copy(damageFlashAtMs = SystemClock.uptimeMillis())
                    addFeed("${bot.name} HIT YOU  -${res.damage}", FeedTone.HIT)
                    if (res.eliminated) {
                        addFeed("${bot.name} ELIMINATED YOU", FeedTone.DEATH)
                        sound.elimination()
                    }
                }
            }
        }
    }

    /**
     * HUD lock indicator using the exact geometry the resolver uses for a player shot: same ray,
     * effective radius/slack and nearest-candidate ordering, with the bots' DEFAULT calibration
     * (matching how SoloGameScreen renders their capsules).
     */
    private fun computeLockedTarget(t: Long): Int? {
        val camPose = cameraPose()
        val ray = Ray(camPose.position, camPose.forward)
        var best: Int? = null
        var bestT = Float.MAX_VALUE
        for (bot in botSims) {
            val bp = engine.player(bot.id) ?: continue
            if (!bp.alive) continue
            val sampled = bot.history.sampleAt(t) ?: continue
            val baseCapsule = BodyCalibration.DEFAULT.estimateCapsule(sampled.pose)
            val coarse = Geometry.rayParameterToPoint(ray, baseCapsule.center)
            if (coarse > trainingPolicy.maxTargetDistanceMeters) continue
            val angularSlack = min(coarse * trainingPolicy.angularSlackRadians, trainingPolicy.maxAngularSlackMeters)
            val effective = baseCapsule.copy(radius = baseCapsule.radius + trainingPolicy.baseRadiusSlackMeters + angularSlack)
            val hitT = Geometry.rayCapsuleIntersection(ray, effective) ?: continue
            if (hitT < trainingPolicy.minTargetDistanceMeters || hitT > trainingPolicy.maxTargetDistanceMeters) continue
            if (hitT < bestT) { bestT = hitT; best = bot.id }
        }
        return best
    }

    /** Manual reload: ignored while paused, dead, already reloading or with a full magazine. */
    fun reload() {
        val s = _state.value
        if (s.paused || s.phase != GamePhase.PLAYING || !s.playerAlive) return
        handleGunEvents(gun.requestReload(ms()))
        publish(now())
    }

    /** Routes weapon-state events: audio/visual pipeline, HUD reload state, hit resolution per shot. */
    private fun handleGunEvents(events: List<CombatEvent>) {
        if (events.isEmpty()) return
        combat.onEvents(events)
        for (e in events) {
            when (e) {
                is CombatEvent.ShotFired -> resolvePlayerShot(e)
                is CombatEvent.Reload -> if (e.stage == ReloadStage.START) {
                    reloadCount++
                    // Reload start always drops ADS.
                    aiming = false
                }
                else -> Unit
            }
        }
    }

    /** Distance along the aim ray to the sim arena floor (eye height 1.5 m), or +inf when aiming level/up. */
    private fun missFloorDistance(): Float {
        val dy = cameraPose().forward.y
        return if (dy < -0.02f) (1.5f / -dy) else Float.POSITIVE_INFINITY
    }

    /** Single trigger press (non-hold callers). */
    fun fire() {
        val s = _state.value
        if (s.paused || s.phase != GamePhase.PLAYING || !s.playerAlive) return
        handleGunEvents(gun.triggerDown(ms(), engineGate))
        gun.triggerUp(ms())
    }

    /** Geometry-only training resolution of one accepted shot (no detector/depth veto); logged. */
    private fun resolvePlayerShot(fired: CombatEvent.ShotFired) {
        val s = _state.value
        val t = now()
        val seq = authorizedSeq
        val startNs = now()
        val cam = CameraModel(cameraPose(), cameraIntrinsics)
        val nowRecords = botSims.associate { it.id to it.history.snapshot() }
        // Bots are synthetic bodies generated/drawn with DEFAULT calibration; use it here too so
        // custom real-world body calibration never shifts the hit volume away from the HUD capsule.
        val peers = botSims.mapNotNull { bot ->
            val bp = engine.player(bot.id) ?: return@mapNotNull null
            val samples = nowRecords[bot.id] ?: emptyList()
            if (samples.isEmpty()) return@mapNotNull null
            PeerHitInput(bot.id, bp.team, BodyCalibration.DEFAULT, bp.alive, samples)
        }
        val shot = ShotRequest(
            shooterId = 1, shooterTeam = 1, shotSeq = seq, frameTimeNs = t, camera = cam,
            weaponId = weaponIndex, detectorFrame = null, depthSample = null,
        )
        val resolution = HitResolver.resolve(shot, peers, trainingPolicy)
        val feedbackMs = (now() - startNs) / 1_000_000f
        val soloResolution = resolution

        var marker: HitMarkerKind? = null
        var markerTarget: Int? = null
        var feedText: String? = null
        var feedTone = FeedTone.INFO
        var engineAccepted = false
        var lastStreakTitle: String? = null
        if (resolution.verdict == Verdict.HIT && resolution.targetId != null) {
            val target = resolution.targetId!!
            val apply = engine.applyHit(
                1, target, seq, now(), requireAuthorizedShot = true,
                distanceMeters = resolution.targetDistanceMeters ?: 0f, headshot = resolution.headshot,
            )
            engineAccepted = apply.accepted
            if (apply.accepted) {
                marker = if (apply.eliminated) HitMarkerKind.KILL else HitMarkerKind.HIT
                markerTarget = target
                val name = names[target] ?: "TARGET"
                feedText = when {
                    apply.eliminated -> if (apply.headshot) "HEADSHOT! YOU ELIMINATED $name" else "YOU ELIMINATED $name"
                    apply.headshot -> "HEADSHOT $name  -${apply.damage}"
                    else -> "HIT $name  -${apply.damage}"
                }
                feedTone = if (apply.eliminated) FeedTone.KILL else FeedTone.HIT
                lastStreakTitle = if (apply.eliminated) GameEngine.killstreakTitle(apply.streak) else null
            }
        }
        // Audiovisual pipeline: muzzle/tracer/recoil for the accepted shot, then impact + confirm.
        // Rendered barrel position when the 3D gun reported one this frame; fixed anchors otherwise.
        val muzzle = com.realwar.app.combat.MuzzleTracker.resolve(if (aiming) 0.462f else 0.545f, if (aiming) 0.648f else 0.655f)
        val visual = ShotVisual(
            muzzleX = muzzle.first, muzzleY = muzzle.second,
            endX = 0.5f, endY = 0.47f,
            distanceM = resolution.targetDistanceMeters ?: missFloorDistance(),
        )
        combat.onShotFired(fired, visual)
        val kind = when {
            marker == HitMarkerKind.KILL -> ShotResultKind.ELIMINATION
            marker == HitMarkerKind.HIT -> ShotResultKind.TARGET_HIT
            resolution.verdict == Verdict.HIT -> ShotResultKind.BLOCKED // geometric hit refused by rules (spawn shield)
            else -> ShotResultKind.MISS
        }
        combat.onShotResolved(
            ShotResolution(
                shotId = fired.shotId, kind = kind, targetMaterial = ImpactMaterial.ARMOR,
                // The sim arena floor is a known virtual surface; shots into open space hit nothing.
                missSurface = if (missFloorDistance() < 40f) ImpactMaterial.CONCRETE else null,
            ),
            visual,
        )
        feedText?.let { addFeed(it, feedTone) }
        if (engineAccepted) lastStreakTitle?.let { addFeed(it, FeedTone.KILL) }
        telemetry.logShot(
            ShotLogRecord(
                wallTimeMs = System.currentTimeMillis(), sessionId = telemetry.currentSessionId,
                phoneModel = telemetry.phoneModel, localFrameTimeNs = t, hostFrameTimeNs = t,
                shot = shot, peers = peers, policy = trainingPolicy, resolution = soloResolution,
                feedbackMs = feedbackMs,
                extra = mapOf(
                    "mode" to "solo_sim_geometry_only",
                    "engineAccepted" to engineAccepted,
                    "eliminated" to (marker == HitMarkerKind.KILL),
                    "lockedTarget" to targetId,
                    "weapon" to weapon.name,
                    "weaponId" to weaponIndex,
                ),
            ),
        )
        if (engine.phase == GamePhase.ENDED) handleMatchEnd(now())
        val cur = _state.value
        _state.value = cur.copy(
            hitMarker = marker, hitMarkerAtMs = SystemClock.uptimeMillis(), hitMarkerTargetId = markerTarget,
            shotPulseAtMs = SystemClock.uptimeMillis(), shotsFired = seq,
            playerKills = engine.player(1)?.kills ?: cur.playerKills,
        )
    }

    private fun addFeed(text: String, tone: FeedTone) {
        val nowMs = SystemClock.uptimeMillis()
        feed.add(FeedEntry(feedSeq++, text, tone, nowMs + 4_200))
        while (feed.size > 5) feed.removeAt(0)
    }

    private fun publish(t: Long, countdownMs: Long = 0L) {
        val snap = engine.snapshot(t)
        val player = snap.players.firstOrNull { it.id == 1 }
        val sorted = snap.players.sortedWith(compareByDescending<com.realwar.core.game.PlayerState> { it.kills }.thenBy { it.deaths }.thenBy { it.id })
        val rank = (sorted.indexOfFirst { it.id == 1 } + 1).coerceAtLeast(1)
        val nowMs = SystemClock.uptimeMillis()
        feed.removeAll { it.expiresAtMs < nowMs }
        val lastShot = player?.lastShotHostNs ?: Long.MIN_VALUE
        val cooldown = if (lastShot == Long.MIN_VALUE) 0f else ((rules.fireCooldownMs * 1_000_000L - (t - lastShot)).toFloat() / (rules.fireCooldownMs * 1_000_000f)).coerceIn(0f, 1f)
        val respawnMs = if (player != null && !player.alive && player.respawnAtHostNs > 0) ((player.respawnAtHostNs - t) / 1_000_000L).coerceAtLeast(0L) else 0L
        val prev = _state.value
        val hitMarker = if (nowMs - prev.hitMarkerAtMs > 850) null else prev.hitMarker
        _state.value = SoloUiState(
            phase = engine.phase,
            countdownMs = countdownMs,
            paused = false,
            playerHealth = player?.health ?: 0,
            playerAlive = player?.alive ?: false,
            playerKills = player?.kills ?: 0,
            playerDeaths = player?.deaths ?: 0,
            playerRank = rank,
            bots = botViews(),
            remainingMs = snap.remainingMs,
            elapsedMs = snap.elapsedMs,
            matchDurationMs = rules.matchDurationMs,
            yaw = yaw, pitch = pitch,
            targetId = if (engine.phase == GamePhase.PLAYING && player?.alive == true) targetId else null,
            hitMarker = hitMarker,
            hitMarkerAtMs = prev.hitMarkerAtMs,
            hitMarkerTargetId = prev.hitMarkerTargetId,
            damageFlashAtMs = prev.damageFlashAtMs,
            shotPulseAtMs = prev.shotPulseAtMs,
            killFeed = feed.toList(),
            cooldownFraction = cooldown,
            respawnRemainingMs = respawnMs,
            winnerPlayerId = snap.winnerPlayerId,
            playerWon = snap.winnerPlayerId == 1,
            finalStandings = if (engine.phase == GamePhase.ENDED) botViews().sortedWith(compareByDescending<SimBotView> { it.kills }.thenBy { it.deaths }) else emptyList(),
            shotsFired = player?.shotsFired ?: 0,
            shotsHit = player?.shotsHit ?: 0,
            ammoLeft = ammoLeft,
            magSize = weapon.magSize,
            reloadingFraction = if (gun.reloading) (1f - gun.reloadProgress(ms())).coerceIn(0f, 1f) else 0f,
            reloadStartedAtMs = if (gun.reloading) gun.reloadStartMs else 0L,
            reloadDurationMs = if (gun.reloading) gun.reloadDurationMs else weapon.reloadMs,
            reloadCount = reloadCount,
            reloadWasEmpty = gun.reloading && gun.reloadWasEmpty,
            aiming = aiming,
            weaponName = weapon.name,
        )
    }

    private fun handleMatchEnd(t: Long) {
        if (matchEndedHandled) return
        matchEndedHandled = true
        combat.onEvents(gun.disable(ms()))
        combat.stopTransient()
        val snap = engine.snapshot(t)
        sound.matchEnd()
        val won = snap.winnerPlayerId == 1
        addFeed(if (won) "MATCH WON — TOP OPERATOR" else "MATCH OVER", if (won) FeedTone.KILL else FeedTone.INFO)
        recordRun(snap, partial = false)
        telemetry.logEvent(
            "solo_match_end",
            mapOf(
                "winnerPlayerId" to snap.winnerPlayerId,
                "playerKills" to (snap.players.firstOrNull { it.id == 1 }?.kills ?: 0),
                "playerDeaths" to (snap.players.firstOrNull { it.id == 1 }?.deaths ?: 0),
                "shotsFired" to (snap.players.firstOrNull { it.id == 1 }?.shotsFired ?: 0),
                "shotsHit" to (snap.players.firstOrNull { it.id == 1 }?.shotsHit ?: 0),
                "elapsedMs" to snap.elapsedMs,
                "weapon" to weapon.name,
                "partial" to false,
            ),
        )
    }

    /** Records the local standings entry exactly once per run (full match or banked exit). */
    private fun recordRun(snap: com.realwar.core.game.GameSnapshot, partial: Boolean) {
        if (runRecorded) return
        val me = snap.players.firstOrNull { it.id == 1 } ?: return
        runRecorded = true
        runCatching {
            settings.recordSoloRun(
                SoloRunRecord(
                    callsign = settings.callsign, kills = me.kills, deaths = me.deaths,
                    shotsFired = me.shotsFired, shotsHit = me.shotsHit, weapon = weapon.name,
                    wallMs = System.currentTimeMillis(), durationMs = snap.elapsedMs,
                ),
            )
        }
    }

    private fun logSecond(t: Long, tracking: String, fps: Float) {
        telemetry.logTelemetry(
            TelemetrySecond(
                wallTimeMs = System.currentTimeMillis(), sessionId = telemetry.currentSessionId,
                phoneModel = telemetry.phoneModel, hostTimeNs = t, localElapsedNs = t,
                tracking = "SIMULATED", trackingReason = tracking, fps = fps, frameCount = frameCount,
                thermalLabel = "NOMINAL", governorLevel = "NORMAL", detectorHz = null,
                peersTracked = botSims.count { (engine.player(it.id)?.alive ?: false) }, peersTotal = 3,
                extra = mapOf(
                    "mode" to "solo_sim_geometry_only",
                    "yawDeg" to Math.toDegrees(yaw.toDouble()),
                    "pitchDeg" to Math.toDegrees(pitch.toDouble()),
                    "playerHealth" to (engine.player(1)?.health ?: 0),
                    "fpsTarget" to 60,
                ),
            ),
        )
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
    }

    fun dispose() {
        combat.stopTransient()
        gun.disable(ms())
        // "BANK & EXIT" from the pause sheet promises the current run is saved to local standings;
        // persist a partial run if the player leaves mid-match (before the natural match end).
        if (!runRecorded && !matchEndedHandled && engine.phase == GamePhase.PLAYING) {
            val t = now()
            val snap = engine.snapshot(t)
            recordRun(snap, partial = true)
            telemetry.logEvent(
                "solo_match_banked",
                mapOf(
                    "playerKills" to (snap.players.firstOrNull { it.id == 1 }?.kills ?: 0),
                    "playerDeaths" to (snap.players.firstOrNull { it.id == 1 }?.deaths ?: 0),
                    "shotsFired" to (snap.players.firstOrNull { it.id == 1 }?.shotsFired ?: 0),
                    "shotsHit" to (snap.players.firstOrNull { it.id == 1 }?.shotsHit ?: 0),
                    "elapsedMs" to snap.elapsedMs,
                    "weapon" to weapon.name,
                ),
            )
        }
        stop()
        scope.cancel()
    }

    private companion object {
        // Bots use their own fixed loadout (not the player's armory choice).
        const val BOT_DAMAGE = 34
        const val BOT_COOLDOWN_MS = 450L
        const val BOT_WEAPON_ID = 0

        // Fairness pacing: geometry-checked bot shots start 4.0-5.5 s after ENGAGE, every
        // 1.4-2.4 s per bot, and hold fire while the player is down / for 2.7-3.6 s after respawn.
        const val START_GRACE_NS = 4_000_000_000L
        const val START_GRACE_JITTER_NS = 1_500_000_000L
        const val BOT_FIRE_MIN_NS = 1_400_000_000L
        const val BOT_FIRE_MAX_NS = 2_400_000_000L
        const val DEAD_HOLD_NS = 1_500_000_000L
        const val RESPAWN_GRACE_NS = 2_700_000_000L
        const val RESPAWN_GRACE_JITTER_NS = 900_000_000L
    }
}
