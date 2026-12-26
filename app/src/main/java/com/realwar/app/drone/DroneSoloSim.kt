package com.realwar.app.drone

import com.realwar.core.combat.CombatEvent
import com.realwar.core.combat.ReloadStage
import com.realwar.core.combat.WeaponStateMachine
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/**
 * Pure, JVM-testable simulation for Drone Assault (AR solo wave defense).
 *
 * Drones are anchored in the AR world using the tracked camera pose at wave start / reinforcement.
 * Every shot is a hitscan ray through the exact screen centre of the supplied display-space
 * [CameraModel]; hits are decided only by ray/sphere intersection and nearest depth.
 *
 * Time is fed in by [tick] (`dtMs`) so pausing / AR tracking loss simply stops advancing the sim.
 */
class DroneSoloSim(val config: DroneSoloConfig) {
    private data class Actor(
        val id: Int,
        val anchor: Vec3,
        val orbitRight: Vec3,
        val orbitForward: Vec3,
        val orbitRadius: Float,
        val orbitAngle0: Float,
        val orbitSpeed: Float,
        val bobAmp: Float,
        val bobFreqHz: Float,
        val bobPhase0: Float,
        val slot: Int,
        val maxHp: Int,
        var hp: Int,
        var attacking: Boolean = false,
        var windupStartMs: Long = Long.MIN_VALUE,
        var windupEndMs: Long = Long.MIN_VALUE,
        var nextAttackMs: Long = 0L,
        var lastHitAtMs: Long = Long.MIN_VALUE,
    ) {
        fun positionAt(timeMs: Long): Vec3 {
            val t = timeMs / 1000f
            val angle = orbitAngle0 + orbitSpeed * t
            val bob = sin(bobPhase0 + (2f * PI.toFloat()) * bobFreqHz * t) * bobAmp
            return anchor +
                orbitRight * (cos(angle) * orbitRadius) +
                orbitForward * (sin(angle) * orbitRadius) +
                Vec3(0f, bob, 0f)
        }
    }

    private val weapon = config.weapon

    private var phase = DroneSoloPhase.READY
    private var simTimeMs = 0L
    private var timeAccumMs = 0f
    private var wave = 1
    private var waveTotal = 0
    private var waveSpawned = 0
    private var waveRemainingToSpawn = 0
    private var waveKills = 0
    private var score = 0
    private var health = START_HEALTH
    private var lastWaveBonus = 0
    private val actors = ArrayList<Actor>(MAX_ALIVE + 1)
    private var nextActorId = 1
    private var nextReinforceAtMs = 0L

    /** Shared weapon state machine: magazine, staged reload, shot ids (sim time domain). */
    private var gun = WeaponStateMachine(weapon.combatConfig())
    private val pendingEvents = ArrayList<CombatEvent>()
    private val ammoLeft: Int get() = gun.mag
    private val reloading: Boolean get() = gun.reloading
    private val reloadStartMs: Long get() = gun.reloadStartMs
    private val reloadEndMs: Long get() = gun.reloadStartMs + gun.reloadDurationMs
    private var cooldownEndMs = 0L
    private var aiming = false
    private var shotsFired = 0
    private var shotsHit = 0
    private var kills = 0
    private var intermissionEndMs = 0L

    private var bannerKind: DroneBannerKind? = null
    private var bannerAtMs = Long.MIN_VALUE
    private var lastShotAtMs = Long.MIN_VALUE
    private var lastHit: DroneHitEvent? = null
    private val recentHits = ArrayList<DroneHitEvent>(8)
    private var lastDamageAtMs = Long.MIN_VALUE
    private var lastDamageAmount = 0
    private var dryFireAtMs = Long.MIN_VALUE
    private var endedAtMs = Long.MIN_VALUE
    private var camera: CameraModel? = null

    private var snapshot: DroneSoloState = DroneSoloState()

    /** Latest immutable snapshot, rebuilt after every mutation. */
    val state: DroneSoloState get() = snapshot

    init {
        resetInternal()
    }

    /** Clears the run back to READY (no wave yet). */
    fun reset() = resetInternal()

    /** Starts wave 1 immediately around the supplied camera. Only valid from READY. */
    fun startRun(camera: CameraModel) {
        if (phase != DroneSoloPhase.READY) return
        resetInternal()
        this.camera = camera
        phase = DroneSoloPhase.PLAYING
        wave = 1
        simTimeMs = 0L
        timeAccumMs = 0f
        score = 0
        health = START_HEALTH
        gun.refill(0L)
        cooldownEndMs = 0L
        beginWaveLocked(1, camera)
        rebuild()
    }

    /**
     * Advances the active simulation by [dtMs] using the latest display-space camera.
     * Non-positive / non-finite dt only refreshes the camera used for projections.
     */
    fun tick(camera: CameraModel, dtMs: Float) {
        if (phase != DroneSoloPhase.PLAYING && phase != DroneSoloPhase.INTERMISSION) {
            this.camera = camera
            rebuild()
            return
        }
        this.camera = camera
        val dt = if (dtMs.isFinite() && dtMs > 0f) dtMs else 0f
        timeAccumMs += dt
        val whole = timeAccumMs.toLong()
        if (whole <= 0L) {
            rebuild()
            return
        }
        timeAccumMs -= whole
        simTimeMs += whole

        // Staged reload (START / MAG_OUT / MAG_IN / CHAMBER / COMPLETE) on the sim clock.
        pendingEvents += gun.tick(simTimeMs)

        if (phase == DroneSoloPhase.INTERMISSION) {
            if (simTimeMs >= intermissionEndMs) {
                wave += 1
                phase = DroneSoloPhase.PLAYING
                beginWaveLocked(wave, camera)
            }
            rebuild()
            return
        }

        // Ongoing wave: keep the alive count topped up to MAX_ALIVE until the wave's total is spawned.
        if (waveRemainingToSpawn > 0 && actors.size < MAX_ALIVE &&
            (simTimeMs >= nextReinforceAtMs || actors.isEmpty())
        ) {
            spawnActorLocked(camera)
            nextReinforceAtMs = simTimeMs + REINFORCE_DELAY_MS
        }

        // Telegraphed drone attacks: windup -> deterministic damage unless the drone is destroyed.
        var playerDied = false
        for (actor in actors) {
            if (actor.attacking) {
                if (simTimeMs >= actor.windupEndMs) {
                    val dmg = attackDamage(wave)
                    health = (health - dmg).coerceAtLeast(0)
                    lastDamageAtMs = simTimeMs
                    lastDamageAmount = dmg
                    actor.attacking = false
                    actor.nextAttackMs = simTimeMs + attackIntervalMs(wave) + (actor.slot % 3) * 250L
                    if (health <= 0) {
                        playerDied = true
                        break
                    }
                }
            } else if (simTimeMs >= actor.nextAttackMs) {
                actor.attacking = true
                actor.windupStartMs = simTimeMs
                actor.windupEndMs = simTimeMs + attackWindupMs(wave)
            }
        }

        if (playerDied) {
            pendingEvents += gun.disable(simTimeMs)
            phase = DroneSoloPhase.ENDED
            endedAtMs = simTimeMs
            lastWaveBonus = 0
            aiming = false
            for (actor in actors) actor.attacking = false
        }
        rebuild()
    }

    /**
     * Fires one hitscan shot through normalized (0.5, 0.5) in display space.
     * Cooldown, magazine, reload, damage, kill scoring and wave transitions are all handled here.
     */
    fun fire(camera: CameraModel): FireOutcome {
        if (phase != DroneSoloPhase.PLAYING) return FireOutcome(fired = false)
        this.camera = camera
        if (reloading && !(gun.config.incrementalReload && ammoLeft > 0)) {
            dryFireAtMs = simTimeMs
            pendingEvents += gun.triggerDown(simTimeMs); gun.triggerUp(simTimeMs)
            rebuild()
            return FireOutcome(fired = false, dryFire = true)
        }
        if (simTimeMs < cooldownEndMs) {
            rebuild()
            return FireOutcome(fired = false)
        }
        val events = gun.triggerDown(simTimeMs)
        gun.triggerUp(simTimeMs)
        pendingEvents += events
        val shot = events.firstOrNull { it is CombatEvent.ShotFired } as CombatEvent.ShotFired?
        val autoReload = events.any { it is CombatEvent.Reload && it.stage == ReloadStage.START }
        if (shot == null) {
            dryFireAtMs = simTimeMs
            rebuild()
            return FireOutcome(fired = false, dryFire = true, reloadStarted = autoReload)
        }

        shotsFired += 1
        val shotIndex = shotsFired
        lastShotAtMs = simTimeMs
        cooldownEndMs = simTimeMs + weapon.cooldownMs

        val ray = camera.rayThroughNormalized(0.5f, 0.5f)
        var hit: DroneRayHit? = null
        if (ray != null) {
            val targets = actors.map { DroneTarget(it.id, it.positionAt(simTimeMs), HIT_RADIUS_M) }
            hit = DroneHitMath.nearestTarget(ray, targets, MAX_HIT_RANGE_M)
        }

        var didHit = false
        var didKill = false
        var cleared = false
        var totalGain = 0

        val hitActor = if (hit != null) actors.firstOrNull { it.id == hit.id } else null
        if (hit != null && hitActor != null) {
            didHit = true
            shotsHit += 1
            val projection = camera.projectNormalized(hit.point)
                ?: camera.projectNormalized(hitActor.positionAt(simTimeMs))
            val nx = projection?.x ?: 0.5f
            val ny = projection?.y ?: 0.5f
            hitActor.hp -= weapon.damage
            hitActor.lastHitAtMs = simTimeMs
            if (hitActor.hp <= 0) {
                hitActor.hp = 0
                actors.remove(hitActor)
                didKill = true
                kills += 1
                waveKills += 1
                val killGain = killScore(wave)
                score += killGain
                totalGain += killGain
                val event = DroneHitEvent(
                    atSimMs = simTimeMs,
                    droneId = hitActor.id,
                    nx = nx,
                    ny = ny,
                    killed = true,
                    scoreGain = killGain,
                )
                lastHit = event
                recentHits.add(event)
                if (actors.isEmpty() && waveRemainingToSpawn == 0) {
                    val bonus = waveClearBonus(wave)
                    score += bonus
                    totalGain += bonus
                    lastWaveBonus = bonus
                    health = (health + WAVE_CLEAR_HEAL).coerceAtMost(START_HEALTH)
                    phase = DroneSoloPhase.INTERMISSION
                    intermissionEndMs = simTimeMs + INTERMISSION_MS
                    aiming = false
                    bannerKind = DroneBannerKind.WAVE_CLEAR
                    bannerAtMs = simTimeMs
                    cleared = true
                }
            } else {
                val event = DroneHitEvent(
                    atSimMs = simTimeMs,
                    droneId = hitActor.id,
                    nx = nx,
                    ny = ny,
                    killed = false,
                    scoreGain = 0,
                )
                lastHit = event
                recentHits.add(event)
            }
        } else {
            lastHit = null
        }

        // The machine auto-starts the reload on the last round (PLAYING / INTERMISSION only).
        val reloadStarted = autoReload
        val impact = lastHit?.takeIf { it.atSimMs == simTimeMs && didHit }

        rebuild()
        return FireOutcome(
            fired = true,
            shotIndex = shotIndex,
            hit = didHit,
            killed = didKill,
            waveCleared = cleared,
            scoreGain = totalGain,
            reloadStarted = reloadStarted,
            dryFire = false,
            shotId = shot.shotId,
            impactNx = impact?.nx ?: 0.5f,
            impactNy = impact?.ny ?: 0.5f,
            hitDistanceM = hit?.let { (it.point - camera.pose.position).length() } ?: Float.NaN,
        )
    }

    /** Manual reload. Returns true when a reload actually started. */
    fun reload(): Boolean {
        if (phase != DroneSoloPhase.PLAYING && phase != DroneSoloPhase.INTERMISSION) return false
        val ev = gun.requestReload(simTimeMs)
        if (ev.isEmpty()) return false
        pendingEvents += ev
        rebuild()
        return true
    }

    /** ADS visual state only; it never changes hit geometry. */
    fun setAiming(value: Boolean) {
        val next = value && phase == DroneSoloPhase.PLAYING
        if (aiming == next) return
        aiming = next
        rebuild()
    }

    // ------------------------------------------------------------------ internals

    private fun resetInternal() {
        phase = DroneSoloPhase.READY
        simTimeMs = 0L
        timeAccumMs = 0f
        wave = 1
        waveTotal = 0
        waveSpawned = 0
        waveRemainingToSpawn = 0
        waveKills = 0
        score = 0
        health = START_HEALTH
        lastWaveBonus = 0
        actors.clear()
        nextActorId = 1
        nextReinforceAtMs = 0L
        gun = WeaponStateMachine(weapon.combatConfig())
        pendingEvents.clear()
        cooldownEndMs = 0L
        aiming = false
        shotsFired = 0
        shotsHit = 0
        kills = 0
        intermissionEndMs = 0L
        bannerKind = null
        bannerAtMs = Long.MIN_VALUE
        lastShotAtMs = Long.MIN_VALUE
        lastHit = null
        recentHits.clear()
        lastDamageAtMs = Long.MIN_VALUE
        lastDamageAmount = 0
        dryFireAtMs = Long.MIN_VALUE
        endedAtMs = Long.MIN_VALUE
        camera = null
        rebuild()
    }

    private fun beginWaveLocked(newWave: Int, camera: CameraModel) {
        waveTotal = waveTotal(newWave)
        waveSpawned = 0
        waveRemainingToSpawn = waveTotal
        waveKills = 0
        lastWaveBonus = 0
        lastHit = null
        recentHits.clear()
        aiming = false
        bannerKind = DroneBannerKind.WAVE_START
        bannerAtMs = simTimeMs
        nextReinforceAtMs = simTimeMs + REINFORCE_DELAY_MS
        val initial = minOf(waveTotal, MAX_ALIVE)
        repeat(initial) { spawnActorLocked(camera) }
    }

    /** Spawns one drone into the current wave around [camera]'s current horizontal view. */
    private fun spawnActorLocked(camera: CameraModel) {
        val slot = waveSpawned
        val id = nextActorId++
        val rng = Random(config.seed * 31L + wave * 104_729L + slot * 7_919L + 17L)

        val w = wave
        val total = waveTotal.coerceAtLeast(1)
        val baseYaw = -SPAWN_YAW_DEG + 2f * SPAWN_YAW_DEG * ((slot + 0.5f) / total)
        val yawDeg = (baseYaw + (rng.nextFloat() * 2f - 1f) * 3.0f).coerceIn(-SPAWN_YAW_DEG, SPAWN_YAW_DEG)
        // Central drones spawn above eye line so the first-person viewmodel never hides the prime target;
        // outer even slots alternate below eye line for vertical variety.
        val centralSlot = kotlin.math.abs(slot - (total - 1) * 0.5f) <= 0.75f
        val elevSign = if (centralSlot || slot % 2 == 1) 1f else -1f
        val elevDeg = elevSign * (3.0f + rng.nextFloat() * 8.0f) // 3..11 degrees above/below eye line
        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val elevRad = Math.toRadians(elevDeg.toDouble()).toFloat()

        val fwdH = camera.pose.forward.horizontalForward()
        val rightH = fwdH.cross(Vec3.UP).normalized()
        val dirH = (fwdH * cos(yawRad) + rightH * sin(yawRad)).normalized()

        val wantedHoriz = SPAWN_MIN_DIST_M + rng.nextFloat() * (SPAWN_MAX_DIST_M - SPAWN_MIN_DIST_M)
        val yOffset = (tan(elevRad) * wantedHoriz).coerceIn(-SPAWN_MAX_Y_OFFSET_M, SPAWN_MAX_Y_OFFSET_M)
        val maxHoriz = sqrt((SPAWN_MAX_DIST_M * SPAWN_MAX_DIST_M - yOffset * yOffset).coerceAtLeast(0.01f))
        val horiz = wantedHoriz.coerceAtMost(maxHoriz)
        val anchor = camera.pose.position + dirH * horiz + Vec3(0f, yOffset, 0f)

        val hp = droneHp(w)
        val waveSpeed = orbitSpeedRadPerSec(w)
        val dirSign = if (rng.nextBoolean()) 1f else -1f
        val actor = Actor(
            id = id,
            anchor = anchor,
            orbitRight = rightH,
            orbitForward = fwdH,
            orbitRadius = 0.16f + rng.nextFloat() * 0.18f,
            orbitAngle0 = rng.nextFloat() * 2f * PI.toFloat(),
            orbitSpeed = waveSpeed * (0.75f + rng.nextFloat() * 0.5f) * dirSign,
            bobAmp = 0.05f + rng.nextFloat() * 0.07f,
            bobFreqHz = 0.55f + rng.nextFloat() * 0.45f,
            bobPhase0 = rng.nextFloat() * 2f * PI.toFloat(),
            slot = slot,
            maxHp = hp,
            hp = hp,
            nextAttackMs = simTimeMs + initialAttackDelayMs(w, slot),
        )
        actors.add(actor)
        waveSpawned += 1
        waveRemainingToSpawn = (waveRemainingToSpawn - 1).coerceAtLeast(0)
    }

    /** Weapon events produced since the last call (reload stages, clicks, shots) for the AV pipeline. */
    fun drainCombatEvents(): List<CombatEvent> {
        if (pendingEvents.isEmpty()) return emptyList()
        val out = ArrayList(pendingEvents)
        pendingEvents.clear()
        return out
    }

    private fun rebuild() {
        val now = simTimeMs
        val cooldownRemaining = (cooldownEndMs - now).coerceAtLeast(0L)
        val cooldownFraction = if (weapon.cooldownMs <= 0L) 0f else (cooldownRemaining.toFloat() / weapon.cooldownMs).coerceIn(0f, 1f)
        val reloadTotal = (reloadEndMs - reloadStartMs).coerceAtLeast(1L)
        val reloadProgress = if (reloading) ((now - reloadStartMs).toFloat() / reloadTotal).coerceIn(0f, 1f) else 0f
        val reloadRemaining = if (reloading) (reloadEndMs - now).coerceAtLeast(0L) else 0L
        val intermissionRemaining = if (phase == DroneSoloPhase.INTERMISSION) (intermissionEndMs - now).coerceAtLeast(0L) else 0L
        if (recentHits.isNotEmpty()) {
            recentHits.removeAll { now - it.atSimMs > HIT_FX_WINDOW_MS }
        }

        val droneViews = ArrayList<DroneState>(actors.size)
        for (a in actors) {
            val pos = a.positionAt(now)
            val windupTotal = (a.windupEndMs - a.windupStartMs).coerceAtLeast(1L)
            val progress = if (a.attacking) ((now - a.windupStartMs).toFloat() / windupTotal).coerceIn(0f, 1f) else 0f
            droneViews.add(
                DroneState(
                    id = a.id,
                    anchor = a.anchor,
                    position = pos,
                    hp = a.hp,
                    maxHp = a.maxHp,
                    attacking = a.attacking,
                    windupStartMs = a.windupStartMs,
                    windupEndMs = a.windupEndMs,
                    attackProgress = progress,
                    lastHitAtMs = a.lastHitAtMs,
                ),
            )
        }

        snapshot = DroneSoloState(
            phase = phase,
            simTimeMs = now,
            wave = wave,
            waveTotal = waveTotal,
            waveSpawned = waveSpawned,
            waveRemainingToSpawn = waveRemainingToSpawn,
            waveKills = waveKills,
            score = score,
            health = health,
            maxHealth = START_HEALTH,
            drones = droneViews,
            ammoLeft = ammoLeft,
            magSize = weapon.magSize,
            reloading = reloading,
            reloadStartMs = reloadStartMs,
            reloadEndMs = reloadEndMs,
            reloadProgress = reloadProgress,
            reloadRemainingMs = reloadRemaining,
            cooldownRemainingMs = cooldownRemaining,
            cooldownFraction = cooldownFraction,
            aiming = aiming,
            shotsFired = shotsFired,
            shotsHit = shotsHit,
            kills = kills,
            intermissionRemainingMs = intermissionRemaining,
            intermissionTotalMs = INTERMISSION_MS,
            bannerKind = bannerKind,
            bannerAtMs = bannerAtMs,
            lastWaveBonus = lastWaveBonus,
            lastShotAtMs = lastShotAtMs,
            lastHit = lastHit,
            recentHits = if (recentHits.isEmpty()) emptyList() else java.util.ArrayList(recentHits),
            lastDamageAtMs = lastDamageAtMs,
            lastDamageAmount = lastDamageAmount,
            dryFireAtMs = dryFireAtMs,
            endedAtMs = endedAtMs,
            camera = camera,
        )
    }

    companion object {
        // Tuning constants (meters / milliseconds).
        const val START_HEALTH = 100
        const val MAX_ALIVE = 7
        const val HIT_RADIUS_M = 0.42f
        const val MAX_HIT_RANGE_M = 8.0f
        const val INTERMISSION_MS = 2200L
        const val WAVE_BANNER_MS = 1700L
        const val WAVE_CLEAR_BANNER_MS = 1700L
        const val HIT_FX_WINDOW_MS = 1100L
        const val REINFORCE_DELAY_MS = 550L
        const val WAVE_CLEAR_HEAL = 10
        const val KILL_SCORE_BASE = 100
        const val WAVE_CLEAR_SCORE_BASE = 250

        // Spawn envelope: 2.45..4.95 m from camera, yaw within ±26°, vertical within ±1.05 m of eye line.
        const val SPAWN_MIN_DIST_M = 2.45f
        const val SPAWN_MAX_DIST_M = 4.95f
        const val SPAWN_YAW_DEG = 26f
        const val SPAWN_MAX_Y_OFFSET_M = 1.05f

        fun waveTotal(wave: Int): Int = 2 + wave.coerceAtLeast(1) // wave 1 = 3, wave 2 = 4, ...
        fun droneHp(wave: Int): Int = 60 + 12 * wave.coerceAtLeast(1) // wave 1 = 72
        fun killScore(wave: Int): Int = KILL_SCORE_BASE * wave.coerceAtLeast(1)
        fun waveClearBonus(wave: Int): Int = WAVE_CLEAR_SCORE_BASE * wave.coerceAtLeast(1)
        fun attackDamage(wave: Int): Int = (7 + wave.coerceAtLeast(1)).coerceIn(8, 12) // 8 at wave 1 → 12 from wave 5
        fun attackWindupMs(wave: Int): Long =
            (950L - 35L * (wave - 1).coerceAtLeast(0)).coerceIn(800L, 950L)
        fun attackIntervalMs(wave: Int): Long =
            (4800L - 350L * (wave - 1).coerceAtLeast(0)).coerceIn(2400L, 4800L)
        fun initialAttackDelayMs(wave: Int, slot: Int): Long =
            (5600L - 400L * (wave - 1).coerceAtLeast(0)).coerceAtLeast(2600L) + (slot.coerceAtLeast(0) % 3) * 650L
        fun orbitSpeedRadPerSec(wave: Int): Float =
            (0.42f + 0.07f * (wave - 1).coerceAtLeast(0)).coerceAtMost(0.95f)
    }
}
