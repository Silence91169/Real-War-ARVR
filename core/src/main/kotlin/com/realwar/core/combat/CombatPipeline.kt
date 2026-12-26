package com.realwar.core.combat

/**
 * Turns a resolved shot into feedback channels. Rules:
 * - every accepted shot produces exactly one SHOT_FIRED entry;
 * - a target hit produces a material impact + a subtle HIT_CONFIRM (or ELIMINATION);
 * - a drone hit also produces DRONE_DAMAGE;
 * - a blocked hit produces BLOCKED (and no hit confirmation);
 * - a miss produces MISS and, only when a known virtual surface was struck, an ENVIRONMENT_IMPACT.
 *   It never produces HIT_CONFIRM.
 * - multi-pellet shots aggregate into one impact entry with [ShotFeedback.impactCount].
 */
object CombatFeedbackPlanner {
    fun plan(resolution: ShotResolution, pellets: Int = 1): List<ShotFeedback> {
        val id = resolution.shotId
        val n = pellets.coerceAtLeast(1)
        val out = ArrayList<ShotFeedback>(4)
        out += ShotFeedback(id, FeedbackChannel.SHOT_FIRED)
        when (resolution.kind) {
            ShotResultKind.TARGET_HIT, ShotResultKind.ELIMINATION -> {
                out += ShotFeedback(id, FeedbackChannel.TARGET_IMPACT, ImpactSelector.forTarget(resolution), impactCount = n)
                if (resolution.isDrone) out += ShotFeedback(id, FeedbackChannel.DRONE_DAMAGE, ImpactMaterial.DRONE_BODY)
                out += ShotFeedback(
                    id,
                    if (resolution.kind == ShotResultKind.ELIMINATION) FeedbackChannel.ELIMINATION else FeedbackChannel.HIT_CONFIRM,
                )
            }
            ShotResultKind.SHIELD -> {
                out += ShotFeedback(id, FeedbackChannel.TARGET_IMPACT, ImpactMaterial.ENERGY_SHIELD, impactCount = n)
                out += ShotFeedback(id, FeedbackChannel.SHIELD, ImpactMaterial.ENERGY_SHIELD)
            }
            ShotResultKind.BLOCKED -> {
                out += ShotFeedback(id, FeedbackChannel.TARGET_IMPACT, ImpactSelector.forTarget(resolution), impactCount = n)
                out += ShotFeedback(id, FeedbackChannel.BLOCKED)
            }
            ShotResultKind.MISS -> {
                resolution.missSurface?.let { out += ShotFeedback(id, FeedbackChannel.ENVIRONMENT_IMPACT, it, impactCount = n) }
                out += ShotFeedback(id, FeedbackChannel.MISS)
            }
        }
        return out
    }
}

/** Picks the impact material from known virtual target metadata, never from guessed real-world surfaces. */
object ImpactSelector {
    fun forTarget(resolution: ShotResolution): ImpactMaterial = when {
        resolution.kind == ShotResultKind.SHIELD -> ImpactMaterial.ENERGY_SHIELD
        resolution.isDrone -> ImpactMaterial.DRONE_BODY
        else -> resolution.targetMaterial
    }

    /** ARCore does not identify real-world materials: any real surface uses the neutral fallback. */
    fun forRealWorldSurface(): ImpactMaterial = ImpactMaterial.UNKNOWN
}

/**
 * Accepts each shot's feedback exactly once. Multiple controllers / renderers observing the same
 * shot (e.g. local prediction + host confirmation in multiplayer) cannot duplicate effects.
 */
class CombatEventDeduper(private val capacity: Int = 256) {
    private val seen = LinkedHashSet<Long>()

    /** Returns true the first time [key] is offered. */
    fun firstTime(key: Long): Boolean {
        if (!seen.add(key)) return false
        if (seen.size > capacity) {
            val it = seen.iterator()
            it.next()
            it.remove()
        }
        return true
    }

    fun clear() = seen.clear()

    companion object {
        /** Packs a shot id and a feedback channel into one dedupe key. */
        fun key(shotId: Long, channel: FeedbackChannel): Long = (shotId shl 4) or channel.ordinal.toLong()
    }
}

/**
 * Rate-limits a cue so overlapping sustained fire / pellet impacts do not stack into clipping.
 * [allow] returns false when the same cue fired less than [minGapMs] ago.
 */
class CueLimiter(private val minGapMs: Long) {
    private var last = Long.MIN_VALUE / 2
    fun allow(nowMs: Long): Boolean {
        if (nowMs - last < minGapMs) return false
        last = nowMs
        return true
    }
    fun reset() { last = Long.MIN_VALUE / 2 }
}
