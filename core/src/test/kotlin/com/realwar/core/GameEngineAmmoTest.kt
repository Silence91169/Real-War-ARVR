package com.realwar.core

import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameEventType
import com.realwar.core.game.GameMode
import com.realwar.core.game.GameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Host-authoritative per-player magazine / reload rules (GL-19). */
class GameEngineAmmoTest {
    private val ms = 1_000_000L

    private fun rules(mode: GameMode = GameMode.FREE_FOR_ALL, cooldownMs: Long = 100L, respawnMs: Long = 3000L) =
        GameRules(mode = mode, fireCooldownMs = cooldownMs, respawnDelayMs = respawnMs, matchDurationMs = 600_000, killsToWin = 99)

    @Test fun autoReloadBlocksTriggerUntilMagazineRefills() {
        val e = GameEngine(rules())
        e.addPlayer(1, "A", damagePerHit = 34, fireCooldownMs = 100, weaponId = 1, magSize = 3, reloadMs = 1000)
        e.addPlayer(2, "B", damagePerHit = 34, fireCooldownMs = 100, weaponId = 0, magSize = 5, reloadMs = 500)
        val t0 = 1_000 * ms
        assertTrue(e.startMatch(t0))

        assertTrue(e.tryFire(1, 1, t0))
        assertEquals(2, e.player(1)!!.ammoLeft)
        assertTrue(e.tryFire(1, 2, t0 + 100 * ms))
        assertEquals(1, e.player(1)!!.ammoLeft)
        assertTrue(e.tryFire(1, 3, t0 + 200 * ms))

        val reloading = e.player(1)!!
        assertEquals(0, reloading.ammoLeft)
        assertEquals(3, reloading.magSize)
        assertEquals(1000L, reloading.reloadMs)
        assertEquals(t0 + 200 * ms, reloading.reloadStartHostNs)
        assertEquals(t0 + 1_200 * ms, reloading.reloadEndHostNs)
        // Independently tracked per-player magazine.
        assertEquals(5, e.player(2)!!.ammoLeft)
        assertEquals(0L, e.player(2)!!.reloadEndHostNs)

        assertFalse(e.canFire(1, t0 + 1_199 * ms))
        assertFalse(e.tryFire(1, 4, t0 + 1_199 * ms))
        assertEquals(3, e.player(1)!!.shotsFired)

        assertTrue(e.canFire(1, t0 + 1_200 * ms))
        assertTrue(e.tryFire(1, 4, t0 + 1_200 * ms))
        val after = e.player(1)!!
        assertEquals(2, after.ammoLeft)
        assertEquals(0L, after.reloadStartHostNs)
        assertEquals(0L, after.reloadEndHostNs)
        assertEquals(4, after.shotsFired)

        val events = e.eventsSince(0)
        assertEquals(1, events.count { it.type == GameEventType.RELOAD_STARTED && it.actorId == 1 })
        assertEquals(1, events.count { it.type == GameEventType.RELOADED && it.actorId == 1 })
    }

    @Test fun manualReloadRulesAndTickCompletion() {
        val e = GameEngine(rules())
        e.addPlayer(1, "A", fireCooldownMs = 100, magSize = 4, reloadMs = 800)
        val t0 = 1_000 * ms
        assertTrue(e.startMatch(t0))
        assertFalse("full magazine cannot reload", e.reload(1, t0))

        assertTrue(e.tryFire(1, 1, t0))
        assertTrue(e.reload(1, t0 + 150 * ms))
        val p = e.player(1)!!
        assertEquals(3, p.ammoLeft)
        assertEquals(t0 + 950 * ms, p.reloadEndHostNs)
        assertFalse("already reloading", e.reload(1, t0 + 200 * ms))
        assertFalse("cannot fire mid-reload", e.tryFire(1, 2, t0 + 500 * ms))

        e.tick(t0 + 949 * ms)
        assertEquals(3, e.player(1)!!.ammoLeft)
        e.tick(t0 + 950 * ms)
        val full = e.player(1)!!
        assertEquals(4, full.ammoLeft)
        assertEquals(0L, full.reloadEndHostNs)
        assertEquals(0L, full.reloadStartHostNs)
        assertFalse("full magazine cannot reload", e.reload(1, t0 + 960 * ms))
        assertTrue(e.tryFire(1, 2, t0 + 950 * ms))
    }

    @Test fun respawningRefillsMagazineAndCancelsReload() {
        val e = GameEngine(rules(cooldownMs = 0, respawnMs = 3000))
        e.addPlayer(1, "VICTIM", fireCooldownMs = 0, magSize = 2, reloadMs = 10_000)
        e.addPlayer(2, "SHOOTER", damagePerHit = 100, fireCooldownMs = 0, magSize = 5, reloadMs = 500)
        val t0 = 1_000 * ms
        assertTrue(e.startMatch(t0))

        assertTrue(e.tryFire(1, 1, t0))
        assertTrue(e.tryFire(1, 2, t0 + 100 * ms))
        assertEquals(0, e.player(1)!!.ammoLeft)
        assertEquals(t0 + 100 * ms + 10_000 * ms, e.player(1)!!.reloadEndHostNs)

        assertTrue(e.tryFire(2, 1, t0 + 200 * ms))
        val hit = e.applyHit(2, 1, 1, t0 + 200 * ms, requireAuthorizedShot = true)
        assertTrue(hit.accepted)
        assertTrue(hit.eliminated)
        assertEquals(4, e.player(2)!!.ammoLeft)
        assertFalse("dead players cannot reload", e.reload(1, t0 + 300 * ms))

        e.tick(t0 + 200 * ms + 3000 * ms)
        val respawned = e.player(1)!!
        assertTrue(respawned.alive)
        assertEquals(2, respawned.ammoLeft)
        assertEquals(0L, respawned.reloadEndHostNs)
        assertEquals(0L, respawned.reloadStartHostNs)
        assertTrue(e.tryFire(1, 3, t0 + 3_200 * ms))
        assertEquals(1, e.player(1)!!.ammoLeft)
    }

    @Test fun legacyPlayersWithoutMagazineStayUnlimited() {
        val e = GameEngine(rules(cooldownMs = 10))
        e.addPlayer(1, "LEGACY", fireCooldownMs = 10)
        e.addPlayer(2, "OTHER", fireCooldownMs = 10, magSize = 2, reloadMs = 100)
        val t0 = 1_000 * ms
        assertTrue(e.startMatch(t0))
        for (i in 1..40) assertTrue("legacy shot $i", e.tryFire(1, i, t0 + i * 20 * ms))
        val p = e.player(1)!!
        assertEquals(0, p.magSize)
        assertEquals(0, p.ammoLeft)
        assertEquals(0L, p.reloadEndHostNs)
        assertEquals(40, p.shotsFired)
        assertTrue(e.canFire(1, t0 + 1_000 * ms))
        assertEquals(2, e.player(2)!!.ammoLeft)
    }

    @Test fun rematchAndLobbyResetRefillMagazines() {
        val e = GameEngine(rules(cooldownMs = 100))
        e.addPlayer(1, "A", fireCooldownMs = 100, magSize = 3, reloadMs = 100)
        assertTrue(e.startMatch(1_000 * ms))
        assertTrue(e.tryFire(1, 1, 1_000 * ms))
        assertTrue(e.tryFire(1, 2, 1_100 * ms))
        assertEquals(1, e.player(1)!!.ammoLeft)
        e.forceEnd(1_200 * ms)
        assertTrue(e.startMatch(2_000 * ms))
        assertEquals(3, e.player(1)!!.ammoLeft)
        assertEquals(0L, e.player(1)!!.reloadEndHostNs)
        assertTrue(e.tryFire(1, 1, 2_000 * ms))
        assertEquals(2, e.player(1)!!.ammoLeft)
        e.resetToLobby(3_000 * ms)
        assertEquals(3, e.player(1)!!.ammoLeft)
        assertEquals(0L, e.player(1)!!.reloadEndHostNs)
    }

    @Test fun zeroReloadCompletesOnNextCheckAndPauseShiftsReloadDeadline() {
        val e = GameEngine(rules(cooldownMs = 0))
        e.addPlayer(1, "Z", fireCooldownMs = 0, magSize = 2, reloadMs = 0)
        assertTrue(e.startMatch(1_000 * ms))
        assertTrue(e.tryFire(1, 1, 1_000 * ms))
        assertTrue(e.tryFire(1, 2, 1_100 * ms))
        assertTrue(e.canFire(1, 1_100 * ms))
        assertEquals(2, e.player(1)!!.ammoLeft)
        assertEquals(0L, e.player(1)!!.reloadEndHostNs)
        assertTrue(e.tryFire(1, 3, 1_150 * ms))
        assertEquals(1, e.player(1)!!.ammoLeft)

        val p = GameEngine(rules(cooldownMs = 0))
        p.addPlayer(1, "P", fireCooldownMs = 0, magSize = 3, reloadMs = 1000)
        assertTrue(p.startMatch(1_000 * ms))
        assertTrue(p.tryFire(1, 1, 1_000 * ms))
        assertTrue(p.reload(1, 1_200 * ms))
        assertEquals(1_200 * ms, p.player(1)!!.reloadStartHostNs)
        assertEquals(2_200 * ms, p.player(1)!!.reloadEndHostNs)
        // A 5 s pause shifts both reload endpoints forward; the magazine stays partial until then.
        p.shiftClockAfterPause(5_000 * ms, 6_200 * ms)
        assertEquals(6_200 * ms, p.player(1)!!.reloadStartHostNs)
        assertEquals(7_200 * ms, p.player(1)!!.reloadEndHostNs)
        p.tick(7_199 * ms)
        assertEquals(2, p.player(1)!!.ammoLeft)
        p.tick(7_200 * ms)
        assertEquals(3, p.player(1)!!.ammoLeft)
        assertEquals(0L, p.player(1)!!.reloadEndHostNs)
    }
}
