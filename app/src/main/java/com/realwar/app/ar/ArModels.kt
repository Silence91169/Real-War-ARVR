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
)

data class ArGameRulesUi(
    val mode: String = "TEAM_DEATHMATCH",
    val health: Int = 100,
    val damagePerHit: Int = 34,
    val fireCooldownMs: Long = 450,
    val respawnDelayMs: Long = 3000,
    val matchDurationMs: Long = 300_000,
    val killsToWin: Int = 25,
    val friendlyFire: Boolean = false,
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
            "win" to rules.killsToWin, "ff" to rules.friendlyFire,
        ),
        "ts" to teamScores.mapKeys { it.key.toString() },
        "p" to players.map {
            linkedMapOf<String, Any?>(
                "i" to it.id, "n" to it.name, "t" to it.team, "h" to it.health, "a" to it.alive,
                "k" to it.kills, "d" to it.deaths,
                "w" to it.weaponId, "dmg" to it.damagePerHit, "cd" to it.fireCooldownMs,
            ).also { pm ->
                // Omit legacy/default ammo keys so 8-player game_state stays inside one UDP packet.
                if (it.magSize > 0) {
                    pm["mg"] = it.magSize
                    pm["am"] = it.ammoLeft
                    if (it.reloadEndHostNs > 0L) pm["re"] = it.reloadEndHostNs
                }
            }
        },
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
    }
}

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
)
