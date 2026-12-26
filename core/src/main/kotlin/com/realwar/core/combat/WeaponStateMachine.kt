package com.realwar.core.combat

/** Optional external authority (e.g. GameEngine cooldown) consulted before a shot is accepted. */
fun interface ShotGate {
    fun allow(nowMs: Long): Boolean
}

/**
 * Deterministic virtual weapon state machine: the single authority for magazine / reserve ammo,
 * fire eligibility, fire mode, cooldown, reload progress and equip state of one weapon.
 *
 * All methods take the caller's monotonic clock in ms and are expected to be called from one thread
 * (the game loop / main thread). Every call returns the [CombatEvent]s it produced, in order; an
 * accepted shot ([CombatEvent.ShotFired]) has consumed exactly one round.
 *
 * Invariants (covered by tests): ammo never negative, never above the magazine, reserve never
 * negative (except [INFINITE]), rounds are conserved across reloads and cancellations, nothing fires
 * while paused / disabled / reloading (except the shotgun interrupt) / equipping.
 */
class WeaponStateMachine(
    val config: WeaponConfig,
    private val ids: CombatIdSource = CombatIdSource(),
    initialMag: Int = config.magSize,
    initialReserve: Int = INFINITE,
    /** Start an automatic reload when the magazine runs dry (existing game behaviour). */
    private val autoReloadOnEmpty: Boolean = true,
) {
    var mag: Int = initialMag.coerceIn(0, config.magSize)
        private set
    var reserve: Int = if (initialReserve < 0) INFINITE else initialReserve
        private set
    var state: WeaponState = WeaponState.IDLE
        private set
    var triggerHeld: Boolean = false
        private set
    var paused: Boolean = false
        private set
    var reload: ReloadTimeline? = null
        private set

    private var nextShotAtMs = 0L
    private var equipEndMs = 0L
    private var burstRemaining = 0
    private var burstIndex = 0
    private var nextBurstAtMs = 0L
    private var sustain = 0
    private var pausedAtMs = 0L
    private var disabled = false

    val reloading: Boolean get() = reload != null
    val reloadStartMs: Long get() = reload?.startMs ?: 0L
    val reloadDurationMs: Long get() = reload?.durationMs ?: 0L
    val reloadWasEmpty: Boolean get() = reload?.wasEmpty ?: false
    val canReload: Boolean get() = !disabled && !reloading && mag < config.magSize && hasReserve
    private val hasReserve: Boolean get() = reserve == INFINITE || reserve > 0

    fun reloadProgress(nowMs: Long): Float = reload?.progress(nowMs) ?: 0f
    fun cooldownFraction(nowMs: Long): Float =
        if (nowMs >= nextShotAtMs) 0f else ((nextShotAtMs - nowMs).toFloat() / config.cycleMs).coerceIn(0f, 1f)

    // ------------------------------------------------------------------ lifecycle

    /** Draws the weapon. Equip takes [WeaponConfig.equipMs]; ammo is untouched. */
    fun equip(nowMs: Long): List<CombatEvent> {
        val out = ArrayList<CombatEvent>(1)
        disabled = false
        triggerHeld = false
        burstRemaining = 0
        equipEndMs = nowMs + config.equipMs
        state = if (config.equipMs > 0) WeaponState.EQUIPPING else stateAtRest()
        out += CombatEvent.Equipped(ids.nextEventId(), nowMs, config.id)
        return out
    }

    /** Holsters the weapon (weapon switch). A running reload is cancelled without changing ammo. */
    fun holster(nowMs: Long): List<CombatEvent> {
        val out = ArrayList<CombatEvent>(1)
        cancelReloadInto(nowMs, out)
        triggerHeld = false
        burstRemaining = 0
        state = WeaponState.IDLE
        return out
    }

    /** Match end / death / tracking loss: stop firing and cancel reload. */
    fun disable(nowMs: Long): List<CombatEvent> {
        val out = ArrayList<CombatEvent>(1)
        cancelReloadInto(nowMs, out)
        triggerHeld = false
        burstRemaining = 0
        disabled = true
        state = WeaponState.DISABLED
        return out
    }

    fun enable(nowMs: Long) {
        if (!disabled) return
        disabled = false
        state = stateAtRest()
        if (nextShotAtMs < nowMs) nextShotAtMs = nowMs
    }

    /** Respawn / new run: full magazine (and optional reserve), no reload, ready to fire. */
    fun refill(nowMs: Long, reserveRounds: Int = reserve) {
        reload = null
        mag = config.magSize
        reserve = if (reserveRounds < 0) INFINITE else reserveRounds
        triggerHeld = false
        burstRemaining = 0
        sustain = 0
        nextShotAtMs = nowMs
        disabled = false
        paused = false
        state = WeaponState.READY
    }

    /** Adds spare rounds (ammo pickup). */
    fun addReserve(rounds: Int) {
        if (rounds <= 0 || reserve == INFINITE) return
        reserve += rounds
    }

    fun pause(nowMs: Long) {
        if (paused) return
        paused = true
        pausedAtMs = nowMs
        triggerHeld = false
        burstRemaining = 0
    }

    /** Resumes and shifts every timer by the paused span so nothing completes "during" the pause. */
    fun resume(nowMs: Long) {
        if (!paused) return
        paused = false
        val delta = (nowMs - pausedAtMs).coerceAtLeast(0L)
        nextShotAtMs += delta
        equipEndMs += delta
        nextBurstAtMs += delta
        reload = reload?.shifted(delta)
    }

    // ------------------------------------------------------------------ input

    fun triggerDown(nowMs: Long, gate: ShotGate? = null): List<CombatEvent> {
        val out = ArrayList<CombatEvent>(4)
        if (paused) { out += reject(nowMs, FireRejectReason.PAUSED); return out }
        if (disabled) { out += reject(nowMs, FireRejectReason.DISABLED); return out }
        tickInto(nowMs, gate, out)
        if (triggerHeld) return out
        triggerHeld = true
        sustain = 0
        val r = reload
        if (r != null) {
            if (config.incrementalReload && mag > 0) {
                cancelReloadInto(nowMs, out)
            } else {
                out += reject(nowMs, FireRejectReason.RELOADING)
                return out
            }
        }
        if (state == WeaponState.EQUIPPING) { out += reject(nowMs, FireRejectReason.EQUIPPING); return out }
        if (mag <= 0) {
            out += reject(nowMs, FireRejectReason.EMPTY)
            triggerHeld = false
            if (autoReloadOnEmpty && hasReserve) startReloadInto(nowMs, out)
            else state = WeaponState.EMPTY
            return out
        }
        if (nowMs < nextShotAtMs) {
            // Held repeat-fire picks the shot up in tick(); a single press during cooldown is dropped.
            if (!config.repeatsWhileHeld && config.fireMode != FireMode.BURST) {
                out += reject(nowMs, FireRejectReason.COOLDOWN)
            }
            return out
        }
        if (gate != null && !gate.allow(nowMs)) { out += reject(nowMs, FireRejectReason.GATE); return out }
        if (config.fireMode == FireMode.BURST) {
            burstRemaining = config.burstCount
            burstIndex = 0
            fireBurstRoundInto(nowMs, out)
        } else {
            fireInto(nowMs, 0, out)
        }
        return out
    }

    fun triggerUp(nowMs: Long): List<CombatEvent> {
        triggerHeld = false
        sustain = 0
        return emptyList()
    }

    /** Manual reload. Returns the START event when a reload actually began. */
    fun requestReload(nowMs: Long): List<CombatEvent> {
        val out = ArrayList<CombatEvent>(1)
        if (paused || disabled || state == WeaponState.EQUIPPING) return out
        tickInto(nowMs, null, out)
        if (!canReload) return out
        startReloadInto(nowMs, out)
        return out
    }

    fun cancelReload(nowMs: Long): List<CombatEvent> {
        val out = ArrayList<CombatEvent>(1)
        cancelReloadInto(nowMs, out)
        return out
    }

    /** Advances timers: equip, reload stages, burst continuation and held repeat-fire. */
    fun tick(nowMs: Long, gate: ShotGate? = null): List<CombatEvent> {
        if (paused) return emptyList()
        val out = ArrayList<CombatEvent>(0)
        tickInto(nowMs, gate, out)
        return out
    }

    // ------------------------------------------------------------------ internals

    private fun tickInto(nowMs: Long, gate: ShotGate?, out: MutableList<CombatEvent>) {
        if (paused) return
        if (state == WeaponState.EQUIPPING && nowMs >= equipEndMs) state = stateAtRest()
        reload?.let { advanceReloadInto(it, nowMs, out) }
        if (disabled || reload != null || state == WeaponState.EQUIPPING) return
        if (burstRemaining > 0) {
            if (nowMs >= nextBurstAtMs && mag > 0 && (gate == null || gate.allow(nowMs))) fireBurstRoundInto(nowMs, out)
            if (mag <= 0) burstRemaining = 0
            return
        }
        if (triggerHeld && config.repeatsWhileHeld && mag > 0 && nowMs >= nextShotAtMs) {
            if (gate == null || gate.allow(nowMs)) fireInto(nowMs, 0, out)
        } else if (state == WeaponState.FIRING || state == WeaponState.COOLDOWN) {
            state = if (nowMs >= nextShotAtMs) stateAtRest() else WeaponState.COOLDOWN
        }
    }

    private fun fireBurstRoundInto(nowMs: Long, out: MutableList<CombatEvent>) {
        val idx = burstIndex++
        burstRemaining--
        fireInto(nowMs, idx, out)
        if (burstRemaining > 0) {
            nextBurstAtMs = nowMs + config.burstIntervalMs
        } else {
            // After the burst the trigger must be released and the full cycle must elapse.
            triggerHeld = false
        }
    }

    private fun fireInto(nowMs: Long, burstIdx: Int, out: MutableList<CombatEvent>) {
        check(mag > 0) { "fire with empty magazine" }
        mag -= 1
        sustain += 1
        // Keep cadence steady at frame granularity but never "catch up" with multiple shots.
        nextShotAtMs = if (nowMs - nextShotAtMs in 0 until config.cycleMs) nextShotAtMs + config.cycleMs else nowMs + config.cycleMs
        if (nextShotAtMs <= nowMs) nextShotAtMs = nowMs + config.cycleMs
        state = WeaponState.FIRING
        out += CombatEvent.ShotFired(
            eventId = ids.nextEventId(), atMs = nowMs, weaponId = config.id, shotId = ids.nextShotId(),
            ammoAfter = mag, pellets = config.pellets, burstIndex = burstIdx, sustainIndex = sustain,
        )
        if (mag == 0) {
            burstRemaining = 0
            if (autoReloadOnEmpty && hasReserve) {
                triggerHeld = false
                startReloadInto(nowMs, out)
            } else {
                state = WeaponState.EMPTY
            }
        }
    }

    private fun startReloadInto(nowMs: Long, out: MutableList<CombatEvent>) {
        if (reload != null || mag >= config.magSize || !hasReserve) return
        val wasEmpty = mag == 0
        triggerHeld = false
        burstRemaining = 0
        val timeline = if (config.incrementalReload) {
            val need = config.magSize - mag
            val shells = if (reserve == INFINITE) need else minOf(need, reserve)
            ReloadTimeline.tube(nowMs, config.shellInsertMs, shells, wasEmpty)
        } else {
            ReloadTimeline.magazine(config.reloadAction, nowMs, config.reloadMs, wasEmpty)
        }
        reload = timeline
        state = WeaponState.RELOADING
        advanceReloadInto(timeline, nowMs, out)
    }

    private fun advanceReloadInto(timeline: ReloadTimeline, nowMs: Long, out: MutableList<CombatEvent>) {
        timeline.drain(nowMs) { stage, at ->
            when (stage) {
                ReloadStage.SHELL_INSERT -> if (mag < config.magSize && hasReserve) {
                    mag += 1
                    if (reserve != INFINITE) reserve -= 1
                }
                ReloadStage.COMPLETE -> if (!config.incrementalReload) {
                    val need = config.magSize - mag
                    val take = if (reserve == INFINITE) need else minOf(need, reserve)
                    mag += take
                    if (reserve != INFINITE) reserve -= take
                }
                else -> Unit
            }
            out += CombatEvent.Reload(ids.nextEventId(), at, config.id, stage, mag, reserve, timeline.wasEmpty)
            if (stage == ReloadStage.COMPLETE) {
                reload = null
                state = stateAtRest()
                if (nextShotAtMs < at) nextShotAtMs = at
            }
        }
    }

    private fun cancelReloadInto(nowMs: Long, out: MutableList<CombatEvent>) {
        if (reload == null) return
        reload = null
        state = if (disabled) WeaponState.DISABLED else stateAtRest()
        out += CombatEvent.ReloadCancelled(ids.nextEventId(), nowMs, config.id, mag)
    }

    private fun stateAtRest(): WeaponState = when {
        disabled -> WeaponState.DISABLED
        mag <= 0 -> WeaponState.EMPTY
        else -> WeaponState.READY
    }

    private fun reject(nowMs: Long, reason: FireRejectReason) =
        CombatEvent.FireRejected(ids.nextEventId(), nowMs, config.id, reason)

    companion object {
        const val INFINITE = -1
    }
}

/**
 * Holds one [WeaponStateMachine] per weapon so switching never resets or duplicates ammunition.
 * Switching holsters the current weapon (cancelling its reload without changing ammo) and equips
 * the next one.
 */
class WeaponLoadout(
    configs: List<WeaponConfig>,
    private val ids: CombatIdSource = CombatIdSource(),
    reserveRounds: Int = WeaponStateMachine.INFINITE,
) {
    private val machines = LinkedHashMap<String, WeaponStateMachine>().apply {
        for (c in configs) put(c.id, WeaponStateMachine(c, ids, initialReserve = reserveRounds))
    }
    var currentId: String = configs.first().id
        private set
    val current: WeaponStateMachine get() = machines.getValue(currentId)
    fun machine(id: String): WeaponStateMachine? = machines[id]

    fun switchTo(id: String, nowMs: Long): List<CombatEvent> {
        val next = machines[id] ?: return emptyList()
        if (id == currentId && current.state != WeaponState.IDLE) return emptyList()
        val out = ArrayList<CombatEvent>(2)
        out += current.holster(nowMs)
        currentId = id
        out += next.equip(nowMs)
        return out
    }
}
