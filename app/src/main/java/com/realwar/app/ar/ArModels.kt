package com.realwar.app.ar

import com.realwar.app.data.Weapons
import com.realwar.core.game.GameMode
import com.realwar.core.game.GamePhase
import com.realwar.core.net.ClockSyncState
import com.realwar.core.net.RoomState
import com.realwar.core.thermal.ThermalDecision

enum class ArLinkMode(val title: String, val isHost: Boolean, val nearby: Boolean) {
    UDP_HOST("UDP HOST", true, false),
    UDP_CLIENT("UDP JOIN", false, false),
    NEARBY_HOST("NEARBY HOST", true, true),
    NEARBY_CLIENT("NEARBY JOIN", false, true),
}

enum class ArMarkerKind { HIT, KILL, BLOCKED }

data class ArMarker(val kind: ArMarkerKind, val atMs: Long, val text: String)

data class ArPlayerUi(
    val id: Int, val name: String, val team: Int, val isHost: Boolean,
    val alive: Boolean, val health: Int, val kills: Int, val deaths: Int,
    val linked: Boolean, val isSelf: Boolean,
    /** Per-player loadout resolved by the host at match start (additive defaults for old maps). */
    val weaponId: Int = 0,
    val damagePerHit: Int = 34,
    val fireCooldownMs: Long = 450,
    /** Host-authoritative magazine/reload state (additive; magSize == 0 = unlimited/legacy). */
    val reloadMs: Long = 0L,
    val magSize: Int = 0,
    val ammoLeft: Int = 0,
    val reloadStartHostNs: Long = 0L,
    val reloadEndHostNs: Long = 0L,
    /** Spare rounds outside the magazine; -1 = unlimited. */
    val reserveAmmo: Int = -1,
    /** End-of-match stats (sent only once the match has ENDED to keep live packets small). */
    val shotsFired: Int = 0,
    val shotsHit: Int = 0,
    val damageDealt: Int = 0,
    val damageTaken: Int = 0,
    val medkitsUsed: Int = 0,
    val ammoPacksUsed: Int = 0,
    val bestStreak: Int = 0,
    val headshots: Int = 0,
) {
    val accuracyPct: Int get() = if (shotsFired <= 0) 0 else (shotsHit * 100 + shotsFired / 2) / shotsFired
}

/** A pickup in the shared (poster) frame. type: 0 = MEDKIT, 1 = AMMO. */
data class ArPickupUi(val id: Int, val type: Int, val x: Float, val z: Float, val active: Boolean) {
    val isMedkit: Boolean get() = type == 0
}

data class ArGameRulesUi(
    val mode: String = "TEAM_DEATHMATCH",
    val health: Int = 100,
    val damagePerHit: Int = 34,
    val fireCooldownMs: Long = 450,
    val respawnDelayMs: Long = 3000,
    val matchDurationMs: Long = 300_000,
    val killsToWin: Int = 25,
    val friendlyFire: Boolean = false,
    val pickupsEnabled: Boolean = false,
)

data class ArGameSnapshot(
    val phase: GamePhase,
    val elapsedMs: Long,
    val remainingMs: Long,
    val winnerTeam: Int?,
    val winnerPlayerId: Int?,
    val matchSequence: Int,
    val rules: ArGameRulesUi,
    val teamScores: Map<Int, Int>,
    val players: List<ArPlayerUi>,
    val pickups: List<ArPickupUi> = emptyList(),
) {
    fun toCompactMap(): Map<String, Any?> = linkedMapOf(
        "phase" to phase.name,
        "el" to elapsedMs,
        "rem" to remainingMs,
        "wt" to winnerTeam,
        "wp" to winnerPlayerId,
        "ms" to matchSequence,
        "r" to mapOf(
            "mode" to rules.mode, "hp" to rules.health, "dmg" to rules.damagePerHit,
            "cd" to rules.fireCooldownMs, "resp" to rules.respawnDelayMs, "dur" to rules.matchDurationMs,
            "win" to rules.killsToWin, "ff" to rules.friendlyFire, "pk" to rules.pickupsEnabled,
        ),
        "ts" to teamScores.mapKeys { it.key.toString() },
        "p" to players.map {
            linkedMapOf<String, Any?>(
                "i" to it.id, "n" to it.name, "t" to it.team, "h" to it.health, "a" to it.alive,
                "k" to it.kills, "d" to it.deaths,
            ).also { pm ->
                if (phase != GamePhase.ENDED) {
                    pm["w"] = it.weaponId; pm["dmg"] = it.damagePerHit; pm["cd"] = it.fireCooldownMs
                }
                if (phase == GamePhase.ENDED) {
                    // Match report: stats replace live ammo state (keeps one UDP packet for 8 players).
                    pm["sf"] = it.shotsFired; pm["sh"] = it.shotsHit
                    pm["dd"] = it.damageDealt; pm["dt"] = it.damageTaken
                    pm["mk"] = it.medkitsUsed; pm["ap"] = it.ammoPacksUsed; pm["bs"] = it.bestStreak; pm["hs"] = it.headshots
                } else if (it.magSize > 0) {
                    // Omit legacy/default ammo keys so 8-player game_state stays inside one UDP packet.
                    pm["mg"] = it.magSize
                    pm["am"] = it.ammoLeft
                    if (it.reloadEndHostNs > 0L) pm["re"] = it.reloadEndHostNs
                    if (it.reserveAmmo >= 0) pm["rs"] = it.reserveAmmo
                }
            }
        },
    )

    /** Pickups travel in their own small "pickups" control packet (game_state is near the UDP limit). */
    fun pickupsToWire(): Map<String, Any?> = mapOf(
        "pu" to pickups.map { listOf(it.id, it.type, (it.x * 100f).toInt(), (it.z * 100f).toInt(), if (it.active) 1 else 0) },
    )

    companion object {
        fun fromCompactMap(m: Map<String, Any?>, selfId: Int, hostId: Int?): ArGameSnapshot? {
            val phase = runCatching { GamePhase.valueOf((m["phase"] as? String) ?: "") }.getOrNull() ?: return null
            val r: Map<String, Any?> = ((m["r"] as? Map<*, *>) ?: emptyMap<Any?, Any?>()).entries.associate { it.key.toString() to it.value }
            fun rInt(k: String, d: Int) = (r[k] as? Number)?.toInt() ?: d
            fun rLong(k: String, d: Long) = (r[k] as? Number)?.toLong() ?: d
            val rules = ArGameRulesUi(
                mode = (r["mode"] as? String) ?: "TEAM_DEATHMATCH",
                health = rInt("hp", 100), damagePerHit = rInt("dmg", 34),
                fireCooldownMs = rLong("cd", 450), respawnDelayMs = rLong("resp", 3000),
                matchDurationMs = rLong("dur", 300_000), killsToWin = rInt("win", 25),
                friendlyFire = (r["ff"] as? Boolean) ?: false,
                pickupsEnabled = (r["pk"] as? Boolean) ?: false,
            )
            val scores = LinkedHashMap<Int, Int>()
            (m["ts"] as? Map<*, *>)?.forEach { (k, v) -> k?.toString()?.toIntOrNull()?.let { scores[it] = (v as? Number)?.toInt() ?: 0 } }
            val players = ArrayList<ArPlayerUi>()
            (m["p"] as? List<*>)?.forEach { raw ->
                val pm = raw as? Map<*, *> ?: return@forEach
                val id = (pm["i"] as? Number)?.toInt() ?: return@forEach
                val weaponId = (pm["w"] as? Number)?.toInt() ?: 0
                val magSize = ((pm["mg"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
                val reloadEnd = (pm["re"] as? Number)?.toLong() ?: 0L
                val reloadMs = if (magSize > 0) Weapons.byIndex(weaponId).reloadMs else 0L
                players += ArPlayerUi(
                    id = id, name = (pm["n"] as? String) ?: "PLAYER $id", team = (pm["t"] as? Number)?.toInt() ?: 0,
                    isHost = id == hostId, alive = (pm["a"] as? Boolean) ?: true,
                    health = (pm["h"] as? Number)?.toInt() ?: 0, kills = (pm["k"] as? Number)?.toInt() ?: 0,
                    deaths = (pm["d"] as? Number)?.toInt() ?: 0, linked = true, isSelf = id == selfId,
                    weaponId = weaponId,
                    damagePerHit = (pm["dmg"] as? Number)?.toInt() ?: rules.damagePerHit,
                    fireCooldownMs = (pm["cd"] as? Number)?.toLong() ?: rules.fireCooldownMs,
                    reloadMs = reloadMs,
                    magSize = magSize,
                    ammoLeft = if (magSize > 0) ((pm["am"] as? Number)?.toInt() ?: magSize).coerceIn(0, magSize) else 0,
                    reloadEndHostNs = if (magSize > 0 && reloadEnd > 0L) reloadEnd else 0L,
                    reloadStartHostNs = if (magSize > 0 && reloadEnd > 0L) (reloadEnd - reloadMs * 1_000_000L).coerceAtLeast(0L) else 0L,
                    reserveAmmo = if (magSize > 0) ((pm["rs"] as? Number)?.toInt() ?: -1).coerceAtLeast(-1) else -1,
                    shotsFired = (pm["sf"] as? Number)?.toInt() ?: 0,
                    shotsHit = (pm["sh"] as? Number)?.toInt() ?: 0,
                    damageDealt = (pm["dd"] as? Number)?.toInt() ?: 0,
                    damageTaken = (pm["dt"] as? Number)?.toInt() ?: 0,
                    medkitsUsed = (pm["mk"] as? Number)?.toInt() ?: 0,
                    ammoPacksUsed = (pm["ap"] as? Number)?.toInt() ?: 0,
                    bestStreak = (pm["bs"] as? Number)?.toInt() ?: 0,
                    headshots = (pm["hs"] as? Number)?.toInt() ?: 0,
                )
            }
            return ArGameSnapshot(
                phase = phase,
                elapsedMs = (m["el"] as? Number)?.toLong() ?: 0L,
                remainingMs = (m["rem"] as? Number)?.toLong() ?: rules.matchDurationMs,
                winnerTeam = (m["wt"] as? Number)?.toInt(), winnerPlayerId = (m["wp"] as? Number)?.toInt(),
                matchSequence = (m["ms"] as? Number)?.toInt() ?: 0, rules = rules, teamScores = scores, players = players,
            )
        }

        fun pickupsFromWire(m: Map<String, Any?>): List<ArPickupUi> {
            val pickups = ArrayList<ArPickupUi>()
            (m["pu"] as? List<*>)?.forEach { raw ->
                val l = raw as? List<*> ?: return@forEach
                if (l.size < 5) return@forEach
                val id = (l[0] as? Number)?.toInt() ?: return@forEach
                val type = ((l[1] as? Number)?.toInt() ?: return@forEach).coerceIn(0, 1)
                val x = ((l[2] as? Number)?.toFloat() ?: return@forEach) / 100f
                val z = ((l[3] as? Number)?.toFloat() ?: return@forEach) / 100f
                if (!x.isFinite() || !z.isFinite()) return@forEach
                pickups += ArPickupUi(id, type, x, z, ((l[4] as? Number)?.toInt() ?: 0) != 0)
                if (pickups.size >= 32) return pickups
            }
            return pickups
        }
    }
}

/** A room heard on the local network; [joinAddress] goes straight into startRoom. */
data class ArFoundRoom(
    val hostName: String,
    val joinAddress: String,
    val roomCode: String,
    val players: Int,
    val maxPlayers: Int,
    val phase: String,
)

data class ArUiState(
    val phase: String = "INIT",
    val error: String? = null,
    val fps: Float = 0f,
    val tracking: String = "UNKNOWN",
    val trackingReason: String? = null,
    val frameCount: Long = 0L,
    val cpuImage: String = "—",
    val intrinsicsSource: String = "—",
    val timestampSource: String = "—",
    val depthSupported: Boolean = false,
    val depthMode: String = "DISABLED",
    val depthAvailable: Boolean = false,
    val depthMeters: Float? = null,
    val depthConfidence: Float? = null,
    val thermalLabel: String = "NOMINAL",
    val cooling: Boolean = false,
    val thermalStatus: String = "UNKNOWN",
    val thermalHeadroom: Float? = null,
    val governorReason: String = "",
    val detectorBackend: String = "—",
    val detectorHz: Int = 10,
    val detectorLatencyMs: Float? = null,
    val detectorPersons: Int = 0,
    val detectorAgeMs: Long? = null,
    val detectorError: String? = null,
    val calibrated: Boolean = false,
    val calibrationAnchor: String? = null,
    val posterVisible: String? = null,
    val correctionMeters: Float = 0f,
    val resyncRequested: Boolean = false,
    val sharedPose: List<Float>? = null,
    // room
    val roomActive: Boolean = false,
    val linkMode: ArLinkMode? = null,
    val transportLabel: String = "",
    val isHost: Boolean = false,
    val localId: Int = 0,
    val hostId: Int? = null,
    val roomName: String = "REAL WAR",
    val roomSynced: Boolean = false,
    val clock: ClockSyncState? = null,
    val roomPlayers: List<ArPlayerUi> = emptyList(),
    val linkedPeers: Int = 0,
    val matchRunning: Boolean = false,
    val game: ArGameSnapshot? = null,
    val selfTeam: Int = 0,
    // feedback
    val marker: ArMarker? = null,
    val firePulseAtMs: Long = 0L,
    val damageFlashAtMs: Long = 0L,
    val cooldownFraction: Float = 0f,
    val feed: List<String> = emptyList(),
    val lastVetoSummary: String? = null,
    /** Room code clients type to join this host (UDP host only). */
    val roomCode: String? = null,
    /** Nearest useful pickup, e.g. "MEDKIT 2.4 m" with a bearing in degrees (negative = left). */
    val pickupHint: String? = null,
    val pickupBearingDeg: Float? = null,
    val pickupFlashAtMs: Long = 0L,
    val pickupFlashText: String? = null,
    val foundRooms: List<ArFoundRoom> = emptyList(),
    /** Camera colour hits are on (no line-up needed). */
    val colorMode: Boolean = false,
    /** Player id -> the colour that player wears. */
    val playerColors: Map<Int, com.realwar.core.vision.ShirtColor> = emptyMap(),
)
