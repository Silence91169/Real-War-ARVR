package com.realwar.core

import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameMode
import com.realwar.core.game.GameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineWeaponsTest {
    private val ms = 1_000_000L

    @Test fun perPlayerWeaponStatsDriveCooldownAndDamage() {
        val engine = GameEngine(GameRules(mode = GameMode.TEAM_DEATHMATCH, maxPlayers = 4))
        engine.addPlayer(1, "RAPTOR", team = 0, damagePerHit = 50, fireCooldownMs = 900, weaponId = 1)
        engine.addPlayer(2, "HORNET", team = 1, damagePerHit = 22, fireCooldownMs = 280, weaponId = 2)
        engine.startMatch(0)
        assertTrue(engine.tryFire(1, 1, 100 * ms))
        assertFalse(engine.tryFire(1, 2, 500 * ms)) // RAPTOR 900 ms cooldown still running
        assertTrue(engine.tryFire(2, 1, 100 * ms))
        assertTrue(engine.tryFire(2, 2, 380 * ms)) // HORNET 280 ms cooldown elapsed
        assertFalse(engine.tryFire(2, 3, 600 * ms)) // only 220 ms since HORNET shot
        val hit1 = engine.applyHit(1, 2, 1, 200 * ms, requireAuthorizedShot = true)
        assertTrue(hit1.accepted)
        assertEquals(50, hit1.damage)
        assertEquals(50, hit1.targetHealth)
        val hit2 = engine.applyHit(2, 1, 1, 390 * ms, requireAuthorizedShot = true)
        assertTrue(hit2.accepted)
        assertEquals(22, hit2.damage)
        assertEquals(78, hit2.targetHealth)
        val p1 = engine.player(1)!!
        assertEquals(1, p1.weaponId)
        assertEquals(50, p1.damagePerHit)
        assertEquals(900L, p1.fireCooldownMs)
        assertEquals(2, engine.player(2)!!.weaponId)
        assertEquals(22, engine.player(2)!!.damagePerHit)
        assertEquals(280L, engine.player(2)!!.fireCooldownMs)
    }

    @Test fun ffaForcesUniqueIdentityTeamsEvenWhenExplicitTeamPassed() {
        val engine = GameEngine(GameRules(mode = GameMode.FREE_FOR_ALL, maxPlayers = 4))
        assertTrue(engine.addPlayer(1, "A", team = 0))
        assertTrue(engine.addPlayer(2, "B", team = 0))
        assertTrue(engine.addPlayer(3, "C", team = 1))
        assertEquals(1, engine.player(1)!!.team)
        assertEquals(2, engine.player(2)!!.team)
        assertEquals(3, engine.player(3)!!.team)
        assertFalse(engine.setTeam(1, 0))
    }

    @Test fun applyHitRequiresAuthorizedShotWhenRequestedAndDuplicateTryFireIsIgnored() {
        val engine = GameEngine(GameRules(mode = GameMode.TEAM_DEATHMATCH, maxPlayers = 4))
        engine.addPlayer(1, "A", team = 0)
        engine.addPlayer(2, "B", team = 1)
        engine.startMatch(0)
        // Claim without a prior tryFire is rejected and does not consume the seq or damage.
        val unauth = engine.applyHit(1, 2, 1, 100 * ms, requireAuthorizedShot = true)
        assertFalse(unauth.accepted)
        assertEquals("SHOT_NOT_AUTHORIZED", unauth.reason)
        assertEquals(100, engine.player(2)!!.health)
        // Authorize, then duplicate tryFire of the same seq is ignored (no extra shotsFired, no cooldown reset).
        assertTrue(engine.tryFire(1, 1, 100 * ms))
        assertTrue(engine.isAuthorizedShot(1, 1))
        assertFalse(engine.tryFire(1, 1, 2_000 * ms))
        assertEquals(1, engine.player(1)!!.shotsFired)
        assertTrue(engine.applyHit(1, 2, 1, 150 * ms, requireAuthorizedShot = true).accepted)
        // Rematch clears authorization state.
        engine.forceEnd(5_000 * ms)
        assertTrue(engine.startMatch(10_000 * ms))
        assertFalse(engine.isAuthorizedShot(1, 1))
        assertEquals("SHOT_NOT_AUTHORIZED", engine.applyHit(1, 2, 1, 10_100 * ms, requireAuthorizedShot = true).reason)
    }
}
