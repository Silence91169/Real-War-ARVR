package com.realwar.core

import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameEventType
import com.realwar.core.game.GameMode
import com.realwar.core.game.GamePhase
import com.realwar.core.game.GameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
    private val ms = 1_000_000L
    private fun tdmEngine(): GameEngine {
        val e = GameEngine(GameRules(mode = GameMode.TEAM_DEATHMATCH, killsToWin = 3, matchDurationMs = 60_000))
        e.addPlayer(1, "ARYAN", team = 0)
        e.addPlayer(2, "DEV", team = 0)
        e.addPlayer(3, "KAI", team = 1)
        e.addPlayer(4, "RO", team = 1)
        return e
    }

    @Test fun lobbyTeamBalanceAndStart() {
        val e = GameEngine(GameRules(mode = GameMode.TEAM_DEATHMATCH))
        assertTrue(e.addPlayer(1, "A"))
        assertTrue(e.addPlayer(2, "B"))
        assertTrue(e.addPlayer(3, "C"))
        assertTrue(e.addPlayer(4, "D"))
        assertEquals(0, e.player(1)!!.team)
        assertEquals(1, e.player(2)!!.team)
        assertEquals(0, e.player(3)!!.team)
        assertEquals(1, e.player(4)!!.team)
        assertFalse(e.addPlayer(1, "dup"))
        assertTrue(e.startMatch(100 * ms))
        assertEquals(GamePhase.PLAYING, e.phase)
        assertTrue(e.eventsSince(0).any { it.type == GameEventType.MATCH_STARTED })
        // No roster changes while playing.
        assertFalse(e.addPlayer(5, "E"))
    }

    @Test fun fireCooldownAndShotEvents() {
        val e = tdmEngine()
        e.startMatch(0)
        assertTrue(e.tryFire(1, 1, 100 * ms))
        assertFalse(e.tryFire(1, 2, 300 * ms)) // within 450ms
        assertTrue(e.tryFire(1, 2, 551 * ms))
        assertEquals(2, e.player(1)!!.shotsFired)
        assertEquals(2, e.eventsSince(0).count { it.type == GameEventType.SHOT_FIRED })
        // Dead players cannot fire.
        e.applyHit(3, 1, 1, 600 * ms); e.applyHit(3, 1, 2, 700 * ms); e.applyHit(3, 1, 3, 800 * ms)
        assertFalse(e.player(1)!!.alive)
        assertFalse(e.tryFire(1, 3, 2000 * ms))
    }

    @Test fun damageEliminationRespawnAndDuplicateIdempotency() {
        val e = tdmEngine()
        e.startMatch(0)
        val r1 = e.applyHit(1, 3, 10, 1_000 * ms)
        assertTrue(r1.accepted); assertEquals(66, r1.targetHealth); assertFalse(r1.eliminated)
        // Duplicate shot seq ignored.
        val dup = e.applyHit(1, 3, 10, 1_001 * ms)
        assertFalse(dup.accepted); assertTrue(dup.duplicate); assertEquals(66, e.player(3)!!.health)
        val r2 = e.applyHit(1, 3, 11, 1_500 * ms)
        assertEquals(32, r2.targetHealth)
        val r3 = e.applyHit(1, 3, 12, 2_000 * ms)
        assertEquals(0, r3.targetHealth); assertTrue(r3.eliminated)
        assertEquals(1, e.player(1)!!.kills); assertEquals(1, e.player(3)!!.deaths)
        assertFalse(e.player(3)!!.alive)
        // Cannot hit dead target.
        assertFalse(e.applyHit(1, 3, 13, 2_100 * ms).accepted)
        // Respawn 3s after elimination.
        e.tick(4_500 * ms)
        assertFalse(e.player(3)!!.alive)
        e.tick(5_000 * ms)
        assertTrue(e.player(3)!!.alive)
        assertEquals(100, e.player(3)!!.health)
        assertTrue(e.eventsSince(0).any { it.type == GameEventType.RESPAWNED && it.actorId == 3 })
    }

    @Test fun friendlyFireAndSelfHitRejectedByDefault() {
        val e = tdmEngine()
        e.startMatch(0)
        // 1 and 2 are teammates.
        assertFalse(e.applyHit(1, 2, 1, 100 * ms).accepted)
        assertEquals("FRIENDLY_FIRE", e.applyHit(1, 2, 1, 100 * ms).reason)
        assertEquals("SELF_HIT", e.applyHit(1, 1, 2, 100 * ms).reason)
    }

    @Test fun winByKillsAndTeamScores() {
        val e = tdmEngine()
        e.startMatch(0)
        // Team 0 gets 3 kills on team 1.
        for (k in 0 until 3) {
            val now = (k * 4_000 + 1000) * ms
            val target = if (k % 2 == 0) 3 else 4
            e.applyHit(1, target, k * 3 + 1, now)
            e.applyHit(1, target, k * 3 + 2, now + 100 * ms)
            e.applyHit(1, target, k * 3 + 3, now + 200 * ms)
        }
        assertEquals(GamePhase.ENDED, e.phase)
        val snap = e.snapshot(20_000 * ms)
        assertEquals(0, snap.winnerTeam)
        assertEquals(3, snap.teamScores[0])
        assertEquals(0, snap.teamScores[1])
        assertEquals(3, snap.players.first { it.id == 1 }.kills)
        assertTrue(e.eventsSince(0).any { it.type == GameEventType.MATCH_ENDED && it.text == "TEAM_0" })
    }

    @Test fun timeLimitEndsMatchWithLeaderOrDraw() {
        val e = GameEngine(GameRules(matchDurationMs = 10_000, killsToWin = 99))
        e.addPlayer(1, "A", 0); e.addPlayer(2, "B", 1)
        e.startMatch(0)
        e.tick(9_999 * ms)
        assertEquals(GamePhase.PLAYING, e.phase)
        e.tick(10_000 * ms)
        assertEquals(GamePhase.ENDED, e.phase)
        assertNull(e.snapshot(10_000 * ms).winnerTeam) // 0-0, 0-0 deaths -> draw

        // Rematch resets stats.
        assertTrue(e.startMatch(20_000 * ms))
        assertEquals(GamePhase.PLAYING, e.phase)
        assertEquals(0, e.player(1)!!.kills)
        assertEquals(0L, e.snapshot(20_000 * ms).elapsedMs)
    }

    @Test fun freeForAllSoloWithBotsEndsWithTopKiller() {
        val e = GameEngine(GameRules(mode = GameMode.FREE_FOR_ALL, killsToWin = 2, matchDurationMs = 60_000, respawnDelayMs = 2000))
        e.addPlayer(1, "YOU", team = 1)
        e.addPlayer(2, "VIPER", team = 2, isBot = true)
        e.addPlayer(3, "GHOST", team = 3, isBot = true)
        e.startMatch(0)
        // Bots can hit each other / player regardless of team.
        e.applyHit(2, 1, 1, 100 * ms); e.applyHit(2, 1, 2, 200 * ms); e.applyHit(2, 1, 3, 300 * ms)
        assertEquals(1, e.player(2)!!.kills)
        e.tick(2_300 * ms)
        assertTrue(e.player(1)!!.alive)
        // Player gets 2 kills.
        e.applyHit(1, 3, 1, 3_000 * ms); e.applyHit(1, 3, 2, 3_100 * ms); e.applyHit(1, 3, 3, 3_200 * ms)
        e.tick(5_200 * ms)
        assertTrue(e.player(3)!!.alive)
        e.applyHit(1, 3, 4, 6_000 * ms); e.applyHit(1, 3, 5, 6_100 * ms); e.applyHit(1, 3, 6, 6_200 * ms)
        assertEquals(GamePhase.ENDED, e.phase)
        val snap = e.snapshot(7_000 * ms)
        assertEquals(1, snap.winnerPlayerId)
        assertEquals(2, snap.players.first { it.id == 1 }.kills)
        assertTrue(snap.teamScores.isEmpty())
    }

    @Test fun pauseShiftFreezesMatchClockCooldownsAndRespawnTimers() {
        val e = GameEngine(GameRules(matchDurationMs = 10_000, fireCooldownMs = 450, respawnDelayMs = 3000))
        e.addPlayer(1, "A", 0); e.addPlayer(2, "B", 1)
        e.startMatch(0)
        e.tryFire(2, 1, 100 * ms)
        for (i in 0 until 3) e.applyHit(2, 1, 10 + i, (200 + i * 100) * ms)
        assertFalse(e.player(1)!!.alive)
        // Pause at 500 ms for 5 s; resume at 5.5 s. All timers shift by +5 s.
        e.shiftClockAfterPause(5_000 * ms, 5_500 * ms)
        assertEquals(9_500L, e.snapshot(5_500 * ms).remainingMs)
        assertFalse(e.canFire(2, 5_549 * ms)) // last shot 100 ms -> shifted to 5100 ms, cooldown ends 5550 ms
        assertTrue(e.canFire(2, 5_551 * ms))
        e.tick(8_399 * ms)
        assertFalse(e.player(1)!!.alive) // respawn shifted from 3.4 s to 8.4 s
        e.tick(8_400 * ms)
        assertTrue(e.player(1)!!.alive)
        assertEquals(3_400L, e.snapshot(8_400 * ms).elapsedMs) // 8.4 s wall - 5 s pause = 3.4 s match time
    }

    @Test fun tdmWinUsesTeamKillsNotOnePlayersKills() {
        val e = GameEngine(GameRules(mode = GameMode.TEAM_DEATHMATCH, killsToWin = 3, matchDurationMs = 60_000, respawnDelayMs = 3000))
        e.addPlayer(1, "A1", 0); e.addPlayer(2, "A2", 0); e.addPlayer(3, "B1", 1); e.addPlayer(4, "B2", 1)
        e.startMatch(0)
        for (i in 1..3) e.applyHit(1, 3, i, (1000 + i * 100) * ms) // A1 kills B1 once; A1.kills=1
        assertEquals(GamePhase.PLAYING, e.phase)
        e.tick(5000 * ms) // respawns
        assertTrue(e.player(3)!!.alive)
        // A2 gets one kill: team total = 2, A2.kills = 1, still playing.
        for (i in 4..6) e.applyHit(2, 3, i, (6000 + i * 100) * ms)
        assertEquals(GamePhase.PLAYING, e.phase)
        assertEquals(1, e.player(2)!!.kills)
        e.tick(10000 * ms)
        // A2 gets a second kill: team total = 3 -> ENDED even though no single player has 3 kills.
        for (i in 7..9) e.applyHit(2, 4, i, (11000 + i * 100) * ms)
        assertEquals(GamePhase.ENDED, e.phase)
        val snap = e.snapshot(12000 * ms)
        assertEquals(0, snap.winnerTeam)
        assertEquals(3, snap.teamScores[0])
        assertEquals(2, snap.players.first { it.id == 2 }.kills)
        assertTrue(snap.players.all { it.kills < 3 })
    }

    @Test fun ffaTimeoutTieIsDrawNotLowestId() {
        val e = GameEngine(GameRules(mode = GameMode.FREE_FOR_ALL, killsToWin = 99, matchDurationMs = 10_000, respawnDelayMs = 2000))
        e.addPlayer(1, "A", -1); e.addPlayer(2, "B", -1)
        assertTrue(e.player(1)!!.team != e.player(2)!!.team) // FFA auto teams are unique
        e.startMatch(0)
        for (i in 1..3) e.applyHit(1, 2, i, (100 + i * 100) * ms)
        e.tick(2500 * ms)
        for (i in 1..3) e.applyHit(2, 1, i, (3000 + i * 100) * ms)
        e.tick(10_000 * ms)
        assertEquals(GamePhase.ENDED, e.phase)
        val snap = e.snapshot(10_000 * ms)
        assertEquals(1, snap.players.first { it.id == 1 }.kills); assertEquals(1, snap.players.first { it.id == 2 }.kills)
        assertEquals(1, snap.players.first { it.id == 1 }.deaths); assertEquals(1, snap.players.first { it.id == 2 }.deaths)
        assertNull(snap.winnerPlayerId)
    }

    @Test fun resetToLobbyAllowsReconfigure() {
        val e = tdmEngine()
        e.startMatch(0)
        e.resetToLobby(1000)
        assertEquals(GamePhase.LOBBY, e.phase)
        assertTrue(e.addPlayer(5, "NEW", team = 1))
    }
}
