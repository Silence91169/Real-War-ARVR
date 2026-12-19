package com.realwar.core.game

enum class GameMode { TEAM_DEATHMATCH, FREE_FOR_ALL }

enum class GamePhase { LOBBY, PLAYING, ENDED }

data class GameRules(
    val mode: GameMode = GameMode.TEAM_DEATHMATCH,
    val maxPlayers: Int = 8,
    val teamCount: Int = 2,
    val health: Int = 100,
    val damagePerHit: Int = 34,
    val fireCooldownMs: Long = 450,
    val respawnDelayMs: Long = 3000,
    val matchDurationMs: Long = 300_000,
    val killsToWin: Int = 25,
    val friendlyFire: Boolean = false,
    /**
     * Spare magazines carried at spawn. 0 = unlimited reserve (legacy: every reload refills).
     * When > 0, reloads draw from a finite reserve and AMMO pickups top it up.
     */
    val reserveMags: Int = 0,
    /** Medkit / ammo pickups placed in the shared arena (host-authoritative). */
    val pickupsEnabled: Boolean = false,
    val medkitHeal: Int = 50,
    /** Magazines granted by one AMMO pickup. */
    val ammoPickupMags: Int = 2,
    val pickupRespawnMs: Long = 20_000,
    /** Horizontal distance (m) from a player's body to a pickup centre that collects it. */
    val pickupRadiusMeters: Float = 0.9f,
    /**
     * After a respawn the player cannot be damaged for this long, so nobody is killed again the
     * instant they come back. Firing ends the shield early. 0 = off.
     */
    val spawnProtectionMs: Long = 0L,
)

enum class PickupType { MEDKIT, AMMO }

/** A pickup spot in the shared (poster) frame: metres, +X right of poster, +Z out into the room. */
data class PickupSpot(val id: Int, val type: PickupType, val x: Float, val z: Float)

data class PickupState(
    val id: Int,
    val type: PickupType,
    val x: Float,
    val z: Float,
    val active: Boolean,
    val respawnAtHostNs: Long,
)

data class PickupEvent(val playerId: Int, val pickupId: Int, val type: PickupType, val amount: Int)

/**
 * Default arena layout, sized for a normal room (about 3 m x 4 m in front of Poster A): two
 * medkits and two ammo crates. +X is right of the poster, +Z is out from the wall into the room.
 */
object PickupLayout {
    fun default(): List<PickupSpot> = listOf(
        PickupSpot(1, PickupType.MEDKIT, -1.3f, 1.4f),
        PickupSpot(2, PickupType.AMMO, 1.3f, 1.4f),
        PickupSpot(3, PickupType.AMMO, -1.0f, 3.4f),
        PickupSpot(4, PickupType.MEDKIT, 1.0f, 3.4f),
    )
}

enum class GameEventType {
    MATCH_STARTED,
    SHOT_FIRED,
    HIT_REGISTERED,
    DAMAGE,
    ELIMINATED,
    RESPAWNED,
    MATCH_ENDED,
    MATCH_RESET,
    RELOAD_STARTED,
    RELOADED,
    PICKUP_MEDKIT,
    PICKUP_AMMO,
}

data class GameEvent(
    val seq: Long,
    val hostTimeNs: Long,
    val type: GameEventType,
    val actorId: Int,
    val targetId: Int? = null,
    val value: Int = 0,
    val text: String = "",
)

data class PlayerState(
    val id: Int,
    val name: String,
    val team: Int,
    val isBot: Boolean,
    val connected: Boolean,
    val health: Int,
    val maxHealth: Int,
    val alive: Boolean,
    val kills: Int,
    val deaths: Int,
    val shotsFired: Int,
    val shotsHit: Int,
    val lastShotHostNs: Long,
    val respawnAtHostNs: Long,
    /** Per-player loadout applied by this engine (additive defaults keep older call sites valid). */
    val weaponId: Int = 0,
    val damagePerHit: Int = 0,
    val fireCooldownMs: Long = 0L,
    /** Per-player magazine/reload state (additive defaults: magSize 0 = unlimited / legacy). */
    val reloadMs: Long = 0L,
    val magSize: Int = 0,
    val ammoLeft: Int = 0,
    val reloadStartHostNs: Long = 0L,
    val reloadEndHostNs: Long = 0L,
    /** Spare rounds outside the magazine; -1 = unlimited reserve. */
    val reserveAmmo: Int = -1,
    /** Match stats for the end-of-match report. */
    val damageDealt: Int = 0,
    val damageTaken: Int = 0,
    val medkitsUsed: Int = 0,
    val ammoPacksUsed: Int = 0,
    val bestStreak: Int = 0,
    val headshots: Int = 0,
) {
    val score: Int get() = kills * 100 + shotsHit * 10
    val accuracy: Float get() = if (shotsFired <= 0) 0f else shotsHit.toFloat() / shotsFired
}

data class GameSnapshot(
    val phase: GamePhase,
    val hostTimeNs: Long,
    val elapsedMs: Long,
    val remainingMs: Long,
    val players: List<PlayerState>,
    val teamScores: Map<Int, Int>,
    val winnerTeam: Int?,
    val winnerPlayerId: Int?,
    val rules: GameRules,
    val matchSequence: Int,
    val pickups: List<PickupState> = emptyList(),
)

data class HitApplyResult(
    val accepted: Boolean,
    val duplicate: Boolean = false,
    val reason: String = "",
    val damage: Int = 0,
    val targetHealth: Int = 0,
    val eliminated: Boolean = false,
    val matchEnded: Boolean = false,
    val eventSeq: Long = 0,
    val headshot: Boolean = false,
    /** Shooter's kill streak after this hit (only meaningful when [eliminated]). */
    val streak: Int = 0,
)

/**
 * Host-authoritative (and offline solo) match state: lobby, teams, health, hitscan cooldowns,
 * scoring, respawns, win conditions, events. Pure Kotlin, deterministic with an injected host
 * clock so it can be unit tested and replayed.
 */
class GameEngine(val rules: GameRules) {
    companion object {
        /** Announcer callout for a kill streak, or null when this streak length has none. */
        fun killstreakTitle(streak: Int): String? = when (streak) {
            2 -> "DOUBLE KILL"
            3 -> "TRIPLE KILL"
            5 -> "RAMPAGE"
            7 -> "UNSTOPPABLE"
            10 -> "LEGENDARY"
            else -> if (streak > 10 && streak % 5 == 0) "LEGENDARY x$streak" else null
        }

        const val HEADSHOT_MULTIPLIER = 1.5f
        /** Damage at or beyond twice the effective range. */
        const val MIN_FALLOFF = 0.5f

        /**
         * Realistic damage model: full damage out to the weapon's effective range, then linear
         * falloff to 50 % at twice the range (shotguns hit hard up close, rifles keep their punch).
         * Headshots multiply by 1.5. Always at least 1 for a positive base.
         */
        fun damageFor(base: Int, rangeM: Float, distanceMeters: Float, headshot: Boolean): Int {
            if (base <= 0) return 0
            var f = 1f
            if (rangeM > 0f && distanceMeters.isFinite() && distanceMeters > rangeM) {
                val t = ((distanceMeters - rangeM) / rangeM).coerceIn(0f, 1f)
                f = 1f - (1f - MIN_FALLOFF) * t
            }
            if (headshot) f *= HEADSHOT_MULTIPLIER
            return Math.round(base * f).coerceAtLeast(1)
        }
    }

    private class MutablePlayer(
        val id: Int,
        var name: String,
        var team: Int,
        val isBot: Boolean,
        var weaponId: Int = 0,
        var damagePerHit: Int = 0,
        var fireCooldownMs: Long = 0L,
        var magSize: Int = 0,
        var reloadMs: Long = 0L,
        var connected: Boolean = true,
        /** Effective range (m) for damage falloff; 0 = no falloff. */
        var rangeM: Float = 0f,
    ) {
        var health: Int = 100
        var alive: Boolean = true
        var kills: Int = 0
        var deaths: Int = 0
        var shotsFired: Int = 0
        var shotsHit: Int = 0
        var lastShotNs: Long = Long.MIN_VALUE
        var respawnAtNs: Long = 0L
        var ammoLeft: Int = 0
        var reloadStartNs: Long = 0L
        var reloadEndNs: Long = 0L
        /** -1 = unlimited. */
        var reserve: Int = -1
        var damageDealt: Int = 0
        var damageTaken: Int = 0
        var medkitsUsed: Int = 0
        var ammoPacksUsed: Int = 0
        var streak: Int = 0
        var bestStreak: Int = 0
        var headshots: Int = 0
        /** Spawn shield end time (host ns); 0 = not shielded. */
        var protectedUntilNs: Long = 0L
    }

    private class MutablePickup(val spot: PickupSpot) {
        var active: Boolean = true
        var respawnAtNs: Long = 0L
    }
    private val pickups = LinkedHashMap<Int, MutablePickup>()

    private fun spawnReserve(p: MutablePlayer): Int =
        if (rules.reserveMags > 0 && p.magSize > 0) p.magSize * rules.reserveMags else -1

    private fun resetStats(p: MutablePlayer) {
        p.damageDealt = 0; p.damageTaken = 0; p.medkitsUsed = 0; p.ammoPacksUsed = 0
        p.streak = 0; p.bestStreak = 0; p.headshots = 0
    }

    private val players = LinkedHashMap<Int, MutablePlayer>()
    private val eventLog = ArrayDeque<GameEvent>()
    private val processedHits = HashMap<Long, Boolean>()
    /** Shot sequences authorized by tryFire() during the current match. */
    private val authorizedShots = HashSet<Long>()
    private var nextEventSeq = 1L
    private var matchSequence = 0

    var phase: GamePhase = GamePhase.LOBBY
        private set
    private var startNs = 0L
    private var endNs = 0L
    private var winnerTeam: Int? = null
    private var winnerPlayerId: Int? = null

    @Synchronized
    fun addPlayer(
        id: Int,
        name: String,
        team: Int = -1,
        isBot: Boolean = false,
        teamCount: Int = rules.teamCount,
        damagePerHit: Int = rules.damagePerHit,
        fireCooldownMs: Long = rules.fireCooldownMs,
        weaponId: Int = 0,
        magSize: Int = 0,
        reloadMs: Long = 0L,
        rangeM: Float = 0f,
    ): Boolean {
        if (phase != GamePhase.LOBBY) return false
        if (id !in 1..254 || players.size >= rules.maxPlayers) return false
        if (players.containsKey(id)) return false
        var assigned = team
        if (assigned < 0 && rules.mode != GameMode.FREE_FOR_ALL) {
            var best = 0
            var bestCount = Int.MAX_VALUE
            for (t in 0 until rules.teamCount.coerceAtLeast(1)) {
                val c = players.values.count { it.team == t }
                if (c < bestCount) { best = t; bestCount = c }
            }
            assigned = best
        }
        // TDM teams are limited to 0 until teamCount-1 (scoring/win logic only knows those teams).
        // FFA always uses the player's id as a unique team identity, ignoring any team passed in
        // (roster auto-balance teams must never make two FFA players look like teammates).
        val normalized = if (rules.mode == GameMode.FREE_FOR_ALL) id
        else assigned.coerceIn(0, rules.teamCount.coerceAtLeast(1) - 1)
        players[id] = MutablePlayer(
            id = id,
            name = name.trim().ifEmpty { "PLAYER $id" }.take(16),
            team = normalized,
            isBot = isBot,
            weaponId = weaponId,
            damagePerHit = damagePerHit.coerceAtLeast(0),
            fireCooldownMs = fireCooldownMs.coerceAtLeast(0L),
            magSize = magSize.coerceAtLeast(0),
            reloadMs = reloadMs.coerceAtLeast(0L),
            rangeM = if (rangeM.isFinite()) rangeM.coerceAtLeast(0f) else 0f,
        ).also {
            it.health = rules.health
            it.ammoLeft = if (it.magSize > 0) it.magSize else 0
            it.reserve = spawnReserve(it)
        }
        return true
    }

    @Synchronized
    fun removePlayer(id: Int): Boolean {
        if (phase != GamePhase.LOBBY) return false
        return players.remove(id) != null
    }

    @Synchronized
    fun setTeam(id: Int, team: Int): Boolean {
        if (phase != GamePhase.LOBBY || rules.mode != GameMode.TEAM_DEATHMATCH) return false
        val p = players[id] ?: return false
        if (team !in 0 until rules.teamCount.coerceAtLeast(1)) return false
        p.team = team
        return true
    }

    @Synchronized
    fun player(id: Int): PlayerState? = players[id]?.let { toState(it) }

    @Synchronized
    fun playerIds(): List<Int> = players.keys.toList()

    @Synchronized
    fun startMatch(nowNs: Long): Boolean {
        if (phase == GamePhase.PLAYING) return false
        if (players.isEmpty()) return false
        // Allow rematch from ENDED; reset everything.
        for (p in players.values) {
            p.health = rules.health
            p.alive = true
            p.kills = 0; p.deaths = 0; p.shotsFired = 0; p.shotsHit = 0
            p.lastShotNs = Long.MIN_VALUE
            p.respawnAtNs = 0L
            p.protectedUntilNs = 0L
            p.ammoLeft = if (p.magSize > 0) p.magSize else 0
            p.reloadStartNs = 0L
            p.reloadEndNs = 0L
            p.reserve = spawnReserve(p)
            resetStats(p)
            p.connected = true
        }
        for (pk in pickups.values) { pk.active = rules.pickupsEnabled; pk.respawnAtNs = 0L }
        processedHits.clear()
        authorizedShots.clear()
        eventLog.clear()
        nextEventSeq = 1L
        phase = GamePhase.PLAYING
        startNs = nowNs
        endNs = 0L
        winnerTeam = null
        winnerPlayerId = null
        matchSequence++
        emit(nowNs, GameEventType.MATCH_STARTED, 0, text = rules.mode.name)
        return true
    }

    @Synchronized
    fun resetToLobby(nowNs: Long) {
        phase = GamePhase.LOBBY
        startNs = 0L; endNs = 0L; winnerTeam = null; winnerPlayerId = null
        processedHits.clear()
        authorizedShots.clear()
        for (p in players.values) {
            p.health = rules.health; p.alive = true; p.kills = 0; p.deaths = 0
            p.shotsFired = 0; p.shotsHit = 0; p.lastShotNs = Long.MIN_VALUE; p.respawnAtNs = 0L
            p.protectedUntilNs = 0L
            p.ammoLeft = if (p.magSize > 0) p.magSize else 0
            p.reloadStartNs = 0L; p.reloadEndNs = 0L
            p.reserve = spawnReserve(p)
            resetStats(p)
        }
        for (pk in pickups.values) { pk.active = rules.pickupsEnabled; pk.respawnAtNs = 0L }
        emit(nowNs, GameEventType.MATCH_RESET, 0)
    }

    @Synchronized
    fun canFire(shooterId: Int, nowNs: Long): Boolean {
        if (phase != GamePhase.PLAYING) return false
        val p = players[shooterId] ?: return false
        if (!p.alive) return false
        completeReloadIfDue(p, nowNs)
        if (p.magSize > 0) {
            // Reloading (or an empty magazine) blocks the trigger; legacy magSize == 0 is unlimited.
            if (p.reloadEndNs != 0L) return false
            if (p.ammoLeft <= 0) return false
        }
        if (p.lastShotNs != Long.MIN_VALUE && nowNs - p.lastShotNs < p.fireCooldownMs * 1_000_000L) return false
        return true
    }

    /**
     * Records a trigger pull if the shooter is allowed to fire. Returns true when this shot may
     * proceed to hit resolution. Enforces phase, alive state, per-player fire cooldown and
     * shot-seq uniqueness (a duplicate/retried trigger packet is ignored).
     */
    @Synchronized
    fun tryFire(shooterId: Int, shotSeq: Int, nowNs: Long): Boolean {
        if (!canFire(shooterId, nowNs)) return false
        val key = shotKey(shooterId, shotSeq)
        if (!authorizedShots.add(key)) return false
        val p = players.getValue(shooterId)
        p.lastShotNs = nowNs
        p.shotsFired++
        p.protectedUntilNs = 0L // firing drops the spawn shield
        if (p.magSize > 0) {
            if (p.ammoLeft > 0) p.ammoLeft--
            // Auto-reload when the magazine runs dry (same rule as Solo Training).
            if (p.ammoLeft <= 0) startReload(p, nowNs)
        }
        emit(nowNs, GameEventType.SHOT_FIRED, shooterId, value = shotSeq)
        return true
    }

    /**
     * Starts a manual reload for [shooterId] at [nowNs]. Host-authoritative and idempotent:
     * allowed only while playing, alive, not already reloading and not full. The magazine refills
     * in [tick]/[canFire] once [PlayerState.reloadEndHostNs] is reached.
     */
    @Synchronized
    fun reload(shooterId: Int, nowNs: Long): Boolean {
        if (phase != GamePhase.PLAYING) return false
        val p = players[shooterId] ?: return false
        if (!p.alive) return false
        completeReloadIfDue(p, nowNs)
        return startReload(p, nowNs)
    }

    private fun startReload(p: MutablePlayer, nowNs: Long): Boolean {
        if (p.magSize <= 0 || p.reloadEndNs != 0L || p.ammoLeft >= p.magSize) return false
        // Finite reserve: nothing left to load until an AMMO pickup is collected.
        if (p.reserve == 0) return false
        val durationNs = p.reloadMs.coerceIn(0L, 60_000L) * 1_000_000L
        val end = nowNs + durationNs
        p.reloadStartNs = nowNs
        // Sentinel 0 means "not reloading"; guarantee a positive, non-overflowing deadline.
        p.reloadEndNs = when {
            end < nowNs -> Long.MAX_VALUE
            end <= 0L -> 1L
            else -> end
        }
        emit(nowNs, GameEventType.RELOAD_STARTED, p.id, value = p.ammoLeft)
        return true
    }

    private fun completeReloadIfDue(p: MutablePlayer, nowNs: Long) {
        if (p.reloadEndNs != 0L && nowNs >= p.reloadEndNs) {
            if (p.reserve < 0) {
                p.ammoLeft = p.magSize
            } else {
                val take = minOf(p.magSize - p.ammoLeft, p.reserve).coerceAtLeast(0)
                p.ammoLeft += take
                p.reserve -= take
            }
            p.reloadStartNs = 0L
            p.reloadEndNs = 0L
            emit(nowNs, GameEventType.RELOADED, p.id, value = p.ammoLeft)
        }
    }

    private fun processReloads(nowNs: Long) {
        for (p in players.values) completeReloadIfDue(p, nowNs)
    }

    /** True when [shotSeq] was accepted by tryFire for [shooterId] in the current match. */
    @Synchronized
    fun isAuthorizedShot(shooterId: Int, shotSeq: Int): Boolean =
        authorizedShots.contains(shotKey(shooterId, shotSeq))

    private fun shotKey(shooterId: Int, shotSeq: Int): Long =
        (shooterId.toLong() shl 32) or (shotSeq.toLong() and 0xFFFF_FFFFL)

    /**
     * Applies a resolved hit claim. Enforces alive state, friendly fire rule, duplicate shot-seq
     * idempotency, per-shooter weapon damage, eliminations, respawn scheduling and win conditions.
     * When [requireAuthorizedShot] is true (network play) the shot sequence must first have been
     * accepted by [tryFire], so a claim cannot invent hits the shooter never fired.
     */
    @Synchronized
    fun applyHit(
        shooterId: Int,
        targetId: Int,
        shotSeq: Int,
        nowNs: Long,
        requireAuthorizedShot: Boolean = false,
        /** Host-verified shooter-to-target distance (m) for damage falloff; <= 0 = unknown (full damage). */
        distanceMeters: Float = 0f,
        /** Host-verified head hit: x[HEADSHOT_MULTIPLIER] damage. */
        headshot: Boolean = false,
    ): HitApplyResult {
        if (phase != GamePhase.PLAYING) return HitApplyResult(false, reason = "NOT_PLAYING")
        processReloads(nowNs)
        processRespawns(nowNs)
        val shooter = players[shooterId] ?: return HitApplyResult(false, reason = "UNKNOWN_SHOOTER")
        val target = players[targetId] ?: return HitApplyResult(false, reason = "UNKNOWN_TARGET")
        if (shooterId == targetId) return HitApplyResult(false, reason = "SELF_HIT")
        if (!shooter.alive) return HitApplyResult(false, reason = "SHOOTER_DEAD")
        if (!target.alive) return HitApplyResult(false, reason = "TARGET_DEAD")
        if (rules.mode == GameMode.TEAM_DEATHMATCH && !rules.friendlyFire && shooter.team == target.team) {
            return HitApplyResult(false, reason = "FRIENDLY_FIRE")
        }
        if (target.protectedUntilNs > nowNs) {
            return HitApplyResult(false, reason = "SPAWN_PROTECTED", targetHealth = target.health)
        }
        val key = shotKey(shooterId, shotSeq)
        if (requireAuthorizedShot && !authorizedShots.contains(key)) {
            return HitApplyResult(false, reason = "SHOT_NOT_AUTHORIZED", targetHealth = target.health)
        }
        if (processedHits.containsKey(key)) {
            return HitApplyResult(false, duplicate = true, reason = "DUPLICATE_SHOT_SEQ", targetHealth = target.health)
        }
        processedHits[key] = true

        val damage = damageFor(shooter.damagePerHit, shooter.rangeM, distanceMeters, headshot)
        shooter.shotsHit++
        if (headshot) shooter.headshots++
        val dealt = minOf(damage, target.health)
        target.health = (target.health - damage).coerceAtLeast(0)
        shooter.damageDealt += dealt
        target.damageTaken += dealt
        var lastSeq = emit(nowNs, GameEventType.HIT_REGISTERED, shooterId, targetId, damage)

        var eliminated = false
        if (target.health <= 0) {
            eliminated = true
            target.alive = false
            target.deaths++
            shooter.kills++
            shooter.streak++
            if (shooter.streak > shooter.bestStreak) shooter.bestStreak = shooter.streak
            target.streak = 0
            target.respawnAtNs = nowNs + rules.respawnDelayMs * 1_000_000L
            lastSeq = emit(nowNs, GameEventType.ELIMINATED, shooterId, targetId, shooter.kills)
        }

        var matchEnded = false
        if (eliminated) {
            // TDM victory is by TEAM kills (the scoreboard/rule "first to N"), not one player's kills.
            val reached = if (rules.mode == GameMode.FREE_FOR_ALL) {
                shooter.kills >= rules.killsToWin
            } else {
                players.values.filter { it.team == shooter.team }.sumOf { it.kills } >= rules.killsToWin
            }
            if (reached) {
                endMatch(nowNs, forcedWinnerId = shooterId)
                matchEnded = true
            }
        }
        return HitApplyResult(
            accepted = true, damage = damage, targetHealth = target.health,
            eliminated = eliminated, matchEnded = matchEnded, eventSeq = lastSeq, headshot = headshot,
            streak = if (eliminated) shooter.streak else 0,
        )
    }

    private fun processRespawns(nowNs: Long) {
        for (p in players.values) {
            if (!p.alive && p.respawnAtNs > 0L && nowNs >= p.respawnAtNs) {
                p.alive = true
                p.health = rules.health
                p.respawnAtNs = 0L
                // Respawn: fresh magazine and cancel any reload that was running when eliminated.
                p.ammoLeft = if (p.magSize > 0) p.magSize else 0
                p.reloadStartNs = 0L
                p.reloadEndNs = 0L
                p.reserve = spawnReserve(p)
                p.protectedUntilNs = if (rules.spawnProtectionMs > 0L) nowNs + rules.spawnProtectionMs * 1_000_000L else 0L
                emit(nowNs, GameEventType.RESPAWNED, p.id)
            }
        }
    }

    /** True while [playerId] is inside their post-respawn shield. */
    @Synchronized
    fun isSpawnProtected(playerId: Int, nowNs: Long): Boolean {
        processRespawns(nowNs)
        val p = players[playerId] ?: return false
        return p.alive && p.protectedUntilNs > nowNs
    }

    @Synchronized
    fun tick(nowNs: Long) {
        if (phase != GamePhase.PLAYING) return
        processReloads(nowNs)
        processRespawns(nowNs)
        processPickupRespawns(nowNs)
        if (nowNs - startNs >= rules.matchDurationMs * 1_000_000L) {
            endMatch(nowNs, forcedWinnerId = null)
        }
    }

    @Synchronized
    fun forceEnd(nowNs: Long) {
        if (phase == GamePhase.PLAYING) endMatch(nowNs, null)
    }

    /**
     * Shifts all running match timers forward by [pausedDurationNs] so pausing a local/solo match
     * does not consume match time, cooldowns or respawn timers. Call once when resuming.
     */
    @Synchronized
    fun shiftClockAfterPause(pausedDurationNs: Long, nowNs: Long) {
        if (phase != GamePhase.PLAYING || pausedDurationNs <= 0L) return
        startNs += pausedDurationNs
        for (p in players.values) {
            if (p.lastShotNs != Long.MIN_VALUE) p.lastShotNs += pausedDurationNs
            if (p.respawnAtNs > 0L) p.respawnAtNs += pausedDurationNs
            if (p.protectedUntilNs > 0L) p.protectedUntilNs += pausedDurationNs
            if (p.reloadStartNs > 0L) p.reloadStartNs += pausedDurationNs
            if (p.reloadEndNs > 0L) p.reloadEndNs += pausedDurationNs
        }
        for (pk in pickups.values) if (pk.respawnAtNs > 0L) pk.respawnAtNs += pausedDurationNs
        // Keep clock arithmetic consistent even if pausedDurationNs overshoots match end.
        if (nowNs - startNs >= rules.matchDurationMs * 1_000_000L) endMatch(nowNs, null)
    }

    private fun endMatch(nowNs: Long, forcedWinnerId: Int?) {
        if (phase != GamePhase.PLAYING) return
        phase = GamePhase.ENDED
        endNs = nowNs
        if (rules.mode == GameMode.FREE_FOR_ALL) {
            val sorted = players.values.sortedWith(
                compareByDescending<MutablePlayer> { it.kills }.thenBy { it.deaths }.thenBy { it.id },
            )
            val best = sorted.getOrNull(0)
            val second = sorted.getOrNull(1)
            winnerPlayerId = when {
                forcedWinnerId != null -> forcedWinnerId
                best != null && second != null && best.kills == second.kills && best.deaths == second.deaths -> null // timeout tie = draw
                else -> best?.id
            }
            winnerTeam = null
        } else {
            val teams = (0 until rules.teamCount.coerceAtLeast(2)).map { t ->
                val members = players.values.filter { it.team == t }
                val kills = members.sumOf { it.kills }
                val deaths = members.sumOf { it.deaths }
                Triple(t, kills, deaths)
            }.sortedWith(compareByDescending<Triple<Int, Int, Int>> { it.second }.thenBy { it.third }.thenBy { it.first })
            winnerTeam = if (forcedWinnerId != null) {
                players[forcedWinnerId]?.team ?: teams.first().first
            } else {
                val first = teams[0]
                val second = teams.getOrNull(1)
                if (second != null && first.second == second.second && first.third == second.third) null else first.first
            }
            winnerPlayerId = null
        }
        val text = if (winnerTeam != null) "TEAM_${winnerTeam}" else winnerPlayerId?.let { "PLAYER_$it" } ?: "DRAW"
        emit(nowNs, GameEventType.MATCH_ENDED, 0, winnerPlayerId, winnerTeam ?: 0, text)
    }

    private fun emit(nowNs: Long, type: GameEventType, actorId: Int, targetId: Int? = null, value: Int = 0, text: String = ""): Long {
        val e = GameEvent(nextEventSeq++, nowNs, type, actorId, targetId, value, text)
        eventLog.addLast(e)
        while (eventLog.size > 1000) eventLog.removeFirst()
        return e.seq
    }

    /** Events with sequence strictly greater than [afterSeq]. */
    @Synchronized
    fun eventsSince(afterSeq: Long): List<GameEvent> = eventLog.filter { it.seq > afterSeq }

    @Synchronized
    fun snapshot(nowNs: Long): GameSnapshot {
        val elapsedMs = when (phase) {
            GamePhase.LOBBY -> 0L
            GamePhase.PLAYING -> ((nowNs - startNs) / 1_000_000L).coerceAtLeast(0L)
            GamePhase.ENDED -> ((endNs - startNs) / 1_000_000L).coerceAtLeast(0L)
        }
        val remaining = (rules.matchDurationMs - elapsedMs).coerceAtLeast(0L)
        val states = players.values.map { toState(it) }.sortedWith(compareBy<PlayerState> { it.team }.thenByDescending { it.kills }.thenBy { it.id })
        val teamScores: Map<Int, Int> = if (rules.mode == GameMode.TEAM_DEATHMATCH) {
            (0 until rules.teamCount.coerceAtLeast(2)).associateWith { t -> players.values.filter { it.team == t }.sumOf { it.kills } }
        } else emptyMap()
        val pk = pickups.values.map { PickupState(it.spot.id, it.spot.type, it.spot.x, it.spot.z, it.active, it.respawnAtNs) }
        return GameSnapshot(phase, nowNs, elapsedMs, remaining, states, teamScores, winnerTeam, winnerPlayerId, rules, matchSequence, pk)
    }

    private fun toState(p: MutablePlayer): PlayerState = PlayerState(
        id = p.id, name = p.name, team = p.team, isBot = p.isBot, connected = p.connected,
        health = p.health, maxHealth = rules.health, alive = p.alive,
        kills = p.kills, deaths = p.deaths, shotsFired = p.shotsFired, shotsHit = p.shotsHit,
        lastShotHostNs = p.lastShotNs, respawnAtHostNs = p.respawnAtNs,
        weaponId = p.weaponId, damagePerHit = p.damagePerHit, fireCooldownMs = p.fireCooldownMs,
        reloadMs = p.reloadMs, magSize = p.magSize, ammoLeft = p.ammoLeft,
        reloadStartHostNs = p.reloadStartNs, reloadEndHostNs = p.reloadEndNs,
        reserveAmmo = p.reserve,
        damageDealt = p.damageDealt, damageTaken = p.damageTaken,
        medkitsUsed = p.medkitsUsed, ammoPacksUsed = p.ammoPacksUsed, bestStreak = p.bestStreak,
        headshots = p.headshots,
    )

    // ------------------------------------------------------------------ pickups

    /** Replaces the arena's pickup spots (ids must be unique, 1..254). Active only if rules enable pickups. */
    @Synchronized
    fun setPickupSpots(spots: List<PickupSpot>) {
        pickups.clear()
        for (s in spots) {
            if (s.id !in 1..254 || !s.x.isFinite() || !s.z.isFinite()) continue
            pickups[s.id] = MutablePickup(s).also { it.active = rules.pickupsEnabled }
        }
    }

    @Synchronized
    fun pickupStates(): List<PickupState> =
        pickups.values.map { PickupState(it.spot.id, it.spot.type, it.spot.x, it.spot.z, it.active, it.respawnAtNs) }

    private fun processPickupRespawns(nowNs: Long) {
        for (pk in pickups.values) {
            if (!pk.active && pk.respawnAtNs > 0L && nowNs >= pk.respawnAtNs) {
                pk.active = true
                pk.respawnAtNs = 0L
            }
        }
    }

    /**
     * Host-authoritative pickup collection. [x]/[z] are the player's body position in the shared
     * frame (from the host's own pose history). A player collects an active pickup within
     * [GameRules.pickupRadiusMeters] only if it helps them: a medkit needs missing health, an
     * ammo crate needs room in the magazine or reserve. Dead players never collect.
     */
    @Synchronized
    fun tryCollectPickups(playerId: Int, x: Float, z: Float, nowNs: Long): List<PickupEvent> {
        if (phase != GamePhase.PLAYING || !rules.pickupsEnabled) return emptyList()
        if (!x.isFinite() || !z.isFinite()) return emptyList()
        processReloads(nowNs)
        processRespawns(nowNs)
        processPickupRespawns(nowNs)
        val p = players[playerId] ?: return emptyList()
        if (!p.alive) return emptyList()
        val r2 = rules.pickupRadiusMeters * rules.pickupRadiusMeters
        val out = ArrayList<PickupEvent>()
        for (pk in pickups.values) {
            if (!pk.active) continue
            val dx = pk.spot.x - x; val dz = pk.spot.z - z
            if (dx * dx + dz * dz > r2) continue
            val amount = when (pk.spot.type) {
                PickupType.MEDKIT -> {
                    if (p.health >= rules.health) continue
                    val before = p.health
                    p.health = (p.health + rules.medkitHeal.coerceAtLeast(1)).coerceAtMost(rules.health)
                    p.medkitsUsed++
                    p.health - before
                }
                PickupType.AMMO -> {
                    if (p.magSize <= 0) continue
                    val granted = p.magSize * rules.ammoPickupMags.coerceAtLeast(1)
                    if (p.reserve < 0) {
                        // Unlimited reserve: an ammo crate is an instant full magazine.
                        if (p.ammoLeft >= p.magSize && p.reloadEndNs == 0L) continue
                        p.ammoLeft = p.magSize
                        p.reloadStartNs = 0L; p.reloadEndNs = 0L
                    } else {
                        val cap = p.magSize * (rules.reserveMags + rules.ammoPickupMags).coerceAtLeast(1)
                        if (p.reserve >= cap && p.ammoLeft >= p.magSize) continue
                        p.reserve = (p.reserve + granted).coerceAtMost(cap)
                        // Empty and stalled (no reserve was left): start the reload right away.
                        if (p.ammoLeft <= 0 && p.reloadEndNs == 0L) startReload(p, nowNs)
                    }
                    p.ammoPacksUsed++
                    granted
                }
            }
            pk.active = false
            pk.respawnAtNs = nowNs + rules.pickupRespawnMs.coerceAtLeast(0L) * 1_000_000L
            if (pk.respawnAtNs <= 0L) pk.respawnAtNs = 1L
            emit(
                nowNs,
                if (pk.spot.type == PickupType.MEDKIT) GameEventType.PICKUP_MEDKIT else GameEventType.PICKUP_AMMO,
                playerId, value = amount, text = "pickup:${pk.spot.id}",
            )
            out += PickupEvent(playerId, pk.spot.id, pk.spot.type, amount)
        }
        return out
    }
}
