package com.realwar.core

import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameMode
import com.realwar.core.game.GameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kill streak callouts and the post-respawn spawn shield. */
class GameEngineStreakShieldTest {
    private val ms = 1_000_000L
    private val t0 = 1_000 * ms

    private fun engine(shieldMs: Long = 2000): GameEngine {
        val e = GameEngine(
            GameRules(
                mode = GameMode.FREE_FOR_ALL, fireCooldownMs = 10, respawnDelayMs = 3000,
                matchDurationMs = 600_000, killsToWin = 99, spawnProtectionMs = shieldMs,
            ),
        )
        for (id in 1..4) e.addPlayer(id, "P$id", damagePerHit = 100, fireCooldownMs = 10)
        assertTrue(e.startMatch(t0))
        return e
    }

    private var seq = 0
    private fun shoot(e: GameEngine, shooter: Int, target: Int, at: Long) =
        (++seq).let { s ->
            assertTrue("shot $s not allowed", e.tryFire(shooter, s, at))
            e.applyHit(shooter, target, s, at, requireAuthorizedShot = true)
        }

    @Test fun streakCountsEachKillAndResetsOnDeath() {
        val e = engine()
        assertEquals(1, shoot(e, 1, 2, t0 + 100 * ms).streak)
        assertEquals(2, shoot(e, 1, 3, t0 + 200 * ms).streak)
        assertEquals(3, shoot(e, 1, 4, t0 + 300 * ms).streak)
        // Player 1 dies: their streak resets; the killer's starts at 1.
        e.tick(t0 + 3_400 * ms) // P2 respawns at +3.1 s
        val r = shoot(e, 2, 1, t0 + 3_500 * ms)
        assertTrue(r.accepted)
        assertEquals(1, r.streak)
        assertEquals(3, e.player(1)!!.bestStreak)
    }

    @Test fun calloutsForStreakMilestones() {
        assertNull(GameEngine.killstreakTitle(1))
        assertEquals("DOUBLE KILL", GameEngine.killstreakTitle(2))
        assertEquals("TRIPLE KILL", GameEngine.killstreakTitle(3))
        assertNull(GameEngine.killstreakTitle(4))
        assertEquals("RAMPAGE", GameEngine.killstreakTitle(5))
        assertEquals("UNSTOPPABLE", GameEngine.killstreakTitle(7))
        assertEquals("LEGENDARY", GameEngine.killstreakTitle(10))
        assertEquals("LEGENDARY x15", GameEngine.killstreakTitle(15))
        assertNull(GameEngine.killstreakTitle(11))
    }

    @Test fun respawnedPlayerIsShieldedThenVulnerable() {
        val e = engine()
        assertTrue(shoot(e, 1, 2, t0 + 100 * ms).eliminated)
        val back = t0 + 100 * ms + 3_000 * ms
        e.tick(back)
        assertTrue(e.player(2)!!.alive)
        assertTrue(e.isSpawnProtected(2, back + 10 * ms))
        val blocked = shoot(e, 1, 2, back + 500 * ms)
        assertFalse(blocked.accepted)
        assertEquals("SPAWN_PROTECTED", blocked.reason)
        assertEquals(100, e.player(2)!!.health)
        // Shield expires after 2 s.
        assertFalse(e.isSpawnProtected(2, back + 2_001 * ms))
        assertTrue(shoot(e, 1, 2, back + 2_100 * ms).eliminated)
    }

    @Test fun firingDropsTheShieldEarly() {
        val e = engine()
        shoot(e, 1, 2, t0 + 100 * ms)
        val back = t0 + 3_100 * ms
        e.tick(back)
        assertTrue(e.isSpawnProtected(2, back + 100 * ms))
        assertTrue(e.tryFire(2, 999, back + 200 * ms))
        assertFalse(e.isSpawnProtected(2, back + 300 * ms))
        assertTrue(shoot(e, 1, 2, back + 400 * ms).accepted)
    }

    @Test fun shieldOffByDefaultAndNotAtMatchStart() {
        val e = engine(shieldMs = 0)
        shoot(e, 1, 2, t0 + 100 * ms)
        val back = t0 + 3_100 * ms
        e.tick(back)
        assertFalse(e.isSpawnProtected(2, back + 10 * ms))
        assertTrue(shoot(e, 1, 2, back + 20 * ms).accepted)
        // With a shield configured, nobody is shielded at the very start of a match.
        val e2 = engine()
        assertFalse(e2.isSpawnProtected(3, t0 + 1 * ms))
    }
}
