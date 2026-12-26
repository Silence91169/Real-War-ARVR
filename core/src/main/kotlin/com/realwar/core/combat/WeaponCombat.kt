package com.realwar.core.combat

/**
 * Artistic combat class of a virtual weapon. Drives audio identity, tracer / muzzle / recoil /
 * haptic profiles and reload choreography. These are fictional sound-design categories for a game,
 * not real-world ballistic specifications.
 */
enum class WeaponClass {
    SIDEARM, REVOLVER, SMG, PDW, CARBINE, ASSAULT_RIFLE, BATTLE_RIFLE, LMG, DMR, SNIPER, PUMP_SHOTGUN, AUTO_SHOTGUN;

    val isShotgun: Boolean get() = this == PUMP_SHOTGUN || this == AUTO_SHOTGUN
}

/**
 * How a trigger press is turned into shots.
 * - [SEMI]: one shot per press. When [WeaponConfig.holdToRepeat] is set (the game's "hold FIRE"
 *   convenience that every armory weapon uses), holding re-fires at the weapon's own cycle time.
 * - [AUTO]: continuous fire while held, at the weapon's cycle time.
 * - [BURST]: [WeaponConfig.burstCount] shots per press at [WeaponConfig.burstIntervalMs].
 */
enum class FireMode { SEMI, AUTO, BURST }

/** Physical-style reload choreography used for audio staging and viewmodel sync. */
enum class ReloadAction { MAGAZINE, BOX_MAGAZINE, REVOLVER_CYLINDER, TUBE_SHELLS }

/**
 * Immutable combat configuration of one virtual weapon. Built from the app's WeaponSpec (the source
 * of truth for balance numbers) so damage / cycle / magazine / reload values are never duplicated.
 */
data class WeaponConfig(
    val id: String,
    val weaponClass: WeaponClass,
    val fireMode: FireMode,
    val cycleMs: Long,
    val magSize: Int,
    val reloadMs: Long,
    val equipMs: Long = 400L,
    val holdToRepeat: Boolean = true,
    val burstCount: Int = 3,
    val burstIntervalMs: Long = 70L,
    /** Cosmetic pellet trails per shot (hit authority stays a single hitscan ray). */
    val pellets: Int = 1,
    val reloadAction: ReloadAction = ReloadAction.MAGAZINE,
) {
    init {
        require(id.isNotBlank()) { "weapon id must not be blank" }
        require(cycleMs > 0L) { "cycleMs must be > 0 for $id" }
        require(magSize > 0) { "magSize must be > 0 for $id" }
        require(reloadMs > 0L) { "reloadMs must be > 0 for $id" }
        require(equipMs >= 0L) { "equipMs must be >= 0 for $id" }
        require(pellets in 1..16) { "pellets must be 1..16 for $id" }
        require(fireMode != FireMode.BURST || burstCount in 2..6) { "burstCount must be 2..6 for $id" }
    }

    /** Incremental (shell-by-shell) reload: one round per [shellInsertMs]; firing interrupts it. */
    val incrementalReload: Boolean get() = reloadAction == ReloadAction.TUBE_SHELLS

    /** One shell's insert time, chosen so a reload from empty takes exactly [reloadMs]. */
    val shellInsertMs: Long get() = (reloadMs / magSize).coerceAtLeast(120L)

    /** True when holding the trigger keeps firing. */
    val repeatsWhileHeld: Boolean get() = fireMode == FireMode.AUTO || (fireMode == FireMode.SEMI && holdToRepeat)
}

/** Weapon lifecycle states of [WeaponStateMachine]. */
enum class WeaponState { IDLE, EQUIPPING, READY, FIRING, RELOADING, EMPTY, COOLDOWN, DISABLED }

/** Staged reload events, each synchronised with the viewmodel reload choreography. */
enum class ReloadStage { START, MAG_OUT, MAG_IN, SHELL_INSERT, CHAMBER, COMPLETE }

/** Virtual surface / target materials for impact audio + particles. */
enum class ImpactMaterial {
    METAL, CONCRETE, WOOD, GLASS, DIRT, ARMOR, DRONE_BODY, ENERGY_SHIELD, GENERIC_TARGET, UNKNOWN,
}

/** What an accepted shot resolved to. Hit authority comes from the game's existing hit logic. */
enum class ShotResultKind {
    /** Valid hit on a live virtual target (bot, player capsule, drone). */
    TARGET_HIT,
    /** Valid hit that eliminated the target. */
    ELIMINATION,
    /** Hit rejected by game rules (spawn shield, teammate, dead body in front, veto). */
    BLOCKED,
    /** Hit absorbed by an energy shield. */
    SHIELD,
    /** Nothing was hit. */
    MISS,
}
