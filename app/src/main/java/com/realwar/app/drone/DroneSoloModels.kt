package com.realwar.app.drone

import com.realwar.core.combat.FireMode
import com.realwar.core.combat.ReloadAction
import com.realwar.core.combat.WeaponClass
import com.realwar.core.combat.WeaponConfig
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Vec3

/** Weapon numbers used by the AR drone solo simulation (pure, no Android dependencies). */
data class DroneWeapon(
    val damage: Int,
    val cooldownMs: Long,
    val magSize: Int,
    val reloadMs: Long,
    val autoFire: Boolean = false,
    val id: String = "drone_weapon",
    val weaponClass: WeaponClass = WeaponClass.ASSAULT_RIFLE,
    val reloadAction: ReloadAction = ReloadAction.MAGAZINE,
    val pellets: Int = 1,
) {
    /**
     * State-machine config. Hold-to-fire is driven by the controller (one sim.fire() per accepted
     * cycle), so the machine itself is single-press; the sim keeps its own cooldown check.
     */
    fun combatConfig(): WeaponConfig = WeaponConfig(
        id = id, weaponClass = weaponClass, fireMode = FireMode.SEMI, cycleMs = cooldownMs.coerceAtLeast(1L),
        magSize = magSize, reloadMs = reloadMs, equipMs = 0L, holdToRepeat = false, pellets = pellets,
        reloadAction = reloadAction,
    )

    init {
        require(damage > 0) { "damage must be positive" }
        require(cooldownMs >= 0L) { "cooldownMs must be >= 0" }
        require(magSize > 0) { "magSize must be positive" }
        require(reloadMs > 0L) { "reloadMs must be positive" }
    }
}

data class DroneSoloConfig(
    val weapon: DroneWeapon,
    /** Deterministic seed for spawn placement / animation constants. */
    val seed: Long = 7331L,
)

enum class DroneSoloPhase { READY, PLAYING, INTERMISSION, ENDED }

enum class DroneBannerKind { WAVE_START, WAVE_CLEAR }

data class DroneState(
    val id: Int,
    val anchor: Vec3,
    val position: Vec3,
    val hp: Int,
    val maxHp: Int,
    val attacking: Boolean,
    val windupStartMs: Long,
    val windupEndMs: Long,
    /** 0 at windup start → 1 at impact. */
    val attackProgress: Float,
    val lastHitAtMs: Long = Long.MIN_VALUE,
) {
    val alive: Boolean get() = hp > 0
    val shieldFraction: Float get() = if (maxHp <= 0) 0f else (hp.toFloat() / maxHp).coerceIn(0f, 1f)
    val attackRemainingMs: Long get() = if (!attacking) 0L else (windupEndMs - windupStartMs).coerceAtLeast(0L)
}

/** Result of one hitscan shot fired through the current AR camera centre. */
data class DroneHitEvent(
    val atSimMs: Long,
    val droneId: Int,
    /** Hit point projected into normalized display coordinates at shot time. */
    val nx: Float,
    val ny: Float,
    val killed: Boolean,
    /** Kill score (100 × wave); 0 for a non-lethal hit. Wave-clear bonus is applied to state.score, not this event. */
    val scoreGain: Int,
)

data class DroneSoloState(
    val phase: DroneSoloPhase = DroneSoloPhase.READY,
    /** Active simulation time (excludes READY / paused / tracking-loss gaps); also the run's elapsed time. */
    val simTimeMs: Long = 0L,
    val wave: Int = 1,
    val waveTotal: Int = 0,
    val waveSpawned: Int = 0,
    val waveRemainingToSpawn: Int = 0,
    val waveKills: Int = 0,
    val score: Int = 0,
    val health: Int = DroneSoloSim.START_HEALTH,
    val maxHealth: Int = DroneSoloSim.START_HEALTH,
    val drones: List<DroneState> = emptyList(),
    val ammoLeft: Int = 0,
    val magSize: Int = 0,
    val reloading: Boolean = false,
    val reloadStartMs: Long = 0L,
    val reloadEndMs: Long = 0L,
    val reloadProgress: Float = 0f,
    val reloadRemainingMs: Long = 0L,
    val cooldownRemainingMs: Long = 0L,
    /** 1 just after a shot → 0 when the next shot is ready. */
    val cooldownFraction: Float = 0f,
    val aiming: Boolean = false,
    val shotsFired: Int = 0,
    val shotsHit: Int = 0,
    val kills: Int = 0,
    val intermissionRemainingMs: Long = 0L,
    val intermissionTotalMs: Long = DroneSoloSim.INTERMISSION_MS,
    val bannerKind: DroneBannerKind? = null,
    val bannerAtMs: Long = Long.MIN_VALUE,
    val lastWaveBonus: Int = 0,
    val lastShotAtMs: Long = Long.MIN_VALUE,
    /** Latest shot's hit (null on the latest miss / before the first hit). */
    val lastHit: DroneHitEvent? = null,
    /** Recent hits for overlapping hit markers, kill bursts and floating score popups (newest last). */
    val recentHits: List<DroneHitEvent> = emptyList(),
    val lastDamageAtMs: Long = Long.MIN_VALUE,
    val lastDamageAmount: Int = 0,
    val dryFireAtMs: Long = Long.MIN_VALUE,
    val endedAtMs: Long = Long.MIN_VALUE,
    /** AR camera used for the current frame (display-oriented pose + display pixel intrinsics). */
    val camera: CameraModel? = null,
) {
    val accuracy: Float get() = if (shotsFired <= 0) 0f else shotsHit.toFloat() / shotsFired
    val healthFraction: Float get() = (health.toFloat() / maxHealth.coerceAtLeast(1)).coerceIn(0f, 1f)
    val canFire: Boolean get() = phase == DroneSoloPhase.PLAYING && !reloading && ammoLeft > 0 && cooldownRemainingMs <= 0L
    val canReload: Boolean get() =
        (phase == DroneSoloPhase.PLAYING || phase == DroneSoloPhase.INTERMISSION) && !reloading && ammoLeft < magSize
    val active: Boolean get() = phase == DroneSoloPhase.PLAYING || phase == DroneSoloPhase.INTERMISSION
    val hostilesLeft: Int get() = drones.size + waveRemainingToSpawn
}

/** Outcome of a trigger pull. */
data class FireOutcome(
    val fired: Boolean,
    val shotIndex: Int = 0,
    val hit: Boolean = false,
    val killed: Boolean = false,
    val waveCleared: Boolean = false,
    /** Total score awarded by this shot (kill score + wave-clear bonus). */
    val scoreGain: Int = 0,
    val reloadStarted: Boolean = false,
    /** Empty/reloading click. */
    val dryFire: Boolean = false,
    /** Shot id from the weapon state machine (0 when nothing fired). */
    val shotId: Long = 0L,
    /** Normalized screen position of the resolved impact (centre on a miss). */
    val impactNx: Float = 0.5f,
    val impactNy: Float = 0.5f,
    /** Distance to the hit drone (m); NaN on a miss. */
    val hitDistanceM: Float = Float.NaN,
)
