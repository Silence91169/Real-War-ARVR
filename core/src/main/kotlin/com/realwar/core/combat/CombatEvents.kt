package com.realwar.core.combat

/** Monotonic id source shared by everything in one match so event / shot ids never collide. */
class CombatIdSource {
    private var nextEvent = 1L
    private var nextShot = 1L
    fun nextEventId(): Long = nextEvent++
    fun nextShotId(): Long = nextShot++
}

/** Why a trigger press did not produce a shot. Only [EMPTY] is audible (mechanical click). */
enum class FireRejectReason { EMPTY, RELOADING, EQUIPPING, COOLDOWN, DISABLED, PAUSED, GATE }

/** Events emitted by [WeaponStateMachine]. Every event has a unique [eventId]. */
sealed class CombatEvent {
    abstract val eventId: Long
    abstract val atMs: Long
    abstract val weaponId: String

    data class Equipped(override val eventId: Long, override val atMs: Long, override val weaponId: String) : CombatEvent()

    /** An accepted shot. Exactly one round was consumed for it. */
    data class ShotFired(
        override val eventId: Long,
        override val atMs: Long,
        override val weaponId: String,
        val shotId: Long,
        val ammoAfter: Int,
        val pellets: Int,
        /** 0 for single shots; 0..n-1 within a burst. */
        val burstIndex: Int,
        /** Consecutive shots while the trigger stayed held (1 = first shot of the press). */
        val sustainIndex: Int,
    ) : CombatEvent()

    data class FireRejected(
        override val eventId: Long,
        override val atMs: Long,
        override val weaponId: String,
        val reason: FireRejectReason,
    ) : CombatEvent()

    data class Reload(
        override val eventId: Long,
        override val atMs: Long,
        override val weaponId: String,
        val stage: ReloadStage,
        val magAfter: Int,
        val reserveAfter: Int,
        val wasEmpty: Boolean,
    ) : CombatEvent()

    data class ReloadCancelled(
        override val eventId: Long,
        override val atMs: Long,
        override val weaponId: String,
        val magAfter: Int,
    ) : CombatEvent()
}

/**
 * Cosmetic + feedback channels produced after a shot is resolved. Kept separate so a physical-style
 * impact sound and the game's hit-confirmation cue are independent events.
 */
enum class FeedbackChannel { SHOT_FIRED, ENVIRONMENT_IMPACT, TARGET_IMPACT, HIT_CONFIRM, BLOCKED, SHIELD, DRONE_DAMAGE, ELIMINATION, MISS }

data class ShotFeedback(
    val shotId: Long,
    val channel: FeedbackChannel,
    val material: ImpactMaterial? = null,
    /** Number of aggregated impacts this entry stands for (multi-pellet shots). */
    val impactCount: Int = 1,
)

/** Resolved outcome of one accepted shot, supplied by the game mode's existing hit logic. */
data class ShotResolution(
    val shotId: Long,
    val kind: ShotResultKind,
    /** What the target is made of (from virtual target metadata). */
    val targetMaterial: ImpactMaterial = ImpactMaterial.GENERIC_TARGET,
    /** Known virtual surface behind a miss, or null when the real-world surface is unknown. */
    val missSurface: ImpactMaterial? = null,
    val isDrone: Boolean = false,
)
