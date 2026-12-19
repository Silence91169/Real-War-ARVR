package com.realwar.core

import com.realwar.core.game.GameEngine
import com.realwar.core.game.GameMode
import com.realwar.core.game.GameRules
import com.realwar.core.game.PickupLayout
import com.realwar.core.game.PickupSpot
import com.realwar.core.game.PickupType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Medkit / ammo pickups, finite reserve ammo and match stats. */
class GameEnginePickupTest {
    private val ms = 1_000_000L
    private val t0 = 1_000 * ms

    private fun engine(reserveMags: Int = 1, pickups: Boolean = true): GameEngine {
        val e = GameEngine(
            GameRules(
                mode = GameMode.FREE_FOR_ALL, fireCooldownMs = 10, respawnDelayMs = 3000,
                matchDurationMs = 600_000, killsToWin = 99, reserveMags = reserveMags,
                pickupsEnabled = pickups, medkitHeal = 50, ammoPickupMags = 2, pickupRespawnMs = 20_000,
            ),
        )
        e.addPlayer(1, "A", damagePerHit = 34, fireCooldownMs = 10, magSize = 2, reloadMs = 100)
        e.addPlayer(2, "B", damagePerHit = 34, fireCooldownMs = 10, magSize = 2, reloadMs = 100)
        e.addPlayer(3, "C", damagePerHit = 34, fireCooldownMs = 10, magSize = 2, reloadMs = 100)
        e.setPickupSpots(
            listOf(PickupSpot(1, PickupType.MEDKIT, 0f, 3f), PickupSpot(2, PickupType.AMMO, 3f, 3f)),
        )
        assertTrue(e.startMatch(t0))
        return e
    }

    @Test fun medkitHealsOnlyWhenHurtAndRespawnsLater() {
        val e = engine()
        // Full health: walking over the medkit does nothing and leaves it active.
        assertTrue(e.tryCollectPickups(1, 0f, 3f, t0 + 10 * ms).isEmpty())
        assertTrue(e.pickupStates().first { it.id == 1 }.active)

        assertTrue(e.tryFire(2, 1, t0 + 20 * ms))
        assertTrue(e.applyHit(2, 1, 1, t0 + 20 * ms, requireAuthorizedShot = true).accepted)
        assertEquals(66, e.player(1)!!.health)
        // Too far away (1.5 m) -> nothing.
        assertTrue(e.tryCollectPickups(1, 1.5f, 3f, t0 + 30 * ms).isEmpty())
        val ev = e.tryCollectPickups(1, 0.3f, 3.2f, t0 + 40 * ms)
        assertEquals(1, ev.size)
        assertEquals(PickupType.MEDKIT, ev[0].type)
        assertEquals(34, ev[0].amount) // capped at max health
        assertEquals(100, e.player(1)!!.health)
        assertEquals(1, e.player(1)!!.medkitsUsed)
        assertFalse(e.pickupStates().first { it.id == 1 }.active)
        // Respawns after pickupRespawnMs.
        e.tick(t0 + 40 * ms + 20_000 * ms)
        assertTrue(e.pickupStates().first { it.id == 1 }.active)
    }

    @Test fun finiteReserveRunsDryAndAmmoCrateRefills() {
        val e = engine(reserveMags = 1)
        assertEquals(2, e.player(1)!!.reserveAmmo)
        var now = t0
        var seq = 1
        fun fireOk(): Boolean { now += 20 * ms; return e.tryFire(1, seq++, now) }
        assertTrue(fireOk()); assertTrue(fireOk()) // mag empty -> auto reload from reserve
        now += 200 * ms; e.tick(now)
        assertEquals(2, e.player(1)!!.ammoLeft)
        assertEquals(0, e.player(1)!!.reserveAmmo)
        assertTrue(fireOk()); assertTrue(fireOk())
        now += 200 * ms; e.tick(now)
        // No reserve: magazine stays empty and the trigger is locked.
        assertEquals(0, e.player(1)!!.ammoLeft)
        assertFalse(fireOk())
        assertFalse(e.reload(1, now))
        // Ammo crate: +2 mags reserve and the reload starts immediately.
        val ev = e.tryCollectPickups(1, 3f, 3f, now)
        assertEquals(1, ev.size)
        assertEquals(PickupType.AMMO, ev[0].type)
        now += 200 * ms; e.tick(now)
        assertEquals(2, e.player(1)!!.ammoLeft)
        assertEquals(2, e.player(1)!!.reserveAmmo)
        assertEquals(1, e.player(1)!!.ammoPacksUsed)
        assertTrue(fireOk())
    }

    @Test fun deadPlayersCannotCollectAndDisabledPickupsDoNothing() {
        val e = engine()
        var now = t0
        for (s in 1..3) {
            now += 20 * ms
            assertTrue(e.tryFire(2, s, now))
            e.applyHit(2, 1, s, now, requireAuthorizedShot = true)
            if (s == 2) { now += 200 * ms; e.tick(now) }
        }
        assertFalse(e.player(1)!!.alive)
        assertTrue(e.tryCollectPickups(1, 0f, 3f, now).isEmpty())

        val off = engine(pickups = false)
        off.tryFire(2, 1, t0 + 20 * ms); off.applyHit(2, 1, 1, t0 + 20 * ms, requireAuthorizedShot = true)
        assertTrue(off.tryCollectPickups(1, 0f, 3f, t0 + 30 * ms).isEmpty())
    }

    /** Owner rule: B shooting dead A must never change C's health; stats track damage/streaks. */
    @Test fun deadTargetShotsNeverTouchOthersAndStatsAreTracked() {
        val e = engine()
        var now = t0
        var seq = 1
        repeat(3) {
            now += 20 * ms
            assertTrue(e.tryFire(2, seq, now))
            e.applyHit(2, 1, seq++, now, requireAuthorizedShot = true)
            now += 200 * ms; e.tick(now)
        }
        assertFalse(e.player(1)!!.alive)
        now += 20 * ms
        assertTrue(e.tryFire(2, seq, now))
        val again = e.applyHit(2, 1, seq, now, requireAuthorizedShot = true)
        assertFalse(again.accepted)
        assertEquals("TARGET_DEAD", again.reason)
        assertEquals(100, e.player(3)!!.health)
        val b = e.player(2)!!
        assertEquals(100, b.damageDealt) // 34 + 34 + 32 (capped by remaining health)
        assertEquals(1, b.bestStreak)
        assertEquals(100, e.player(1)!!.damageTaken)
    }

    @Test fun defaultLayoutHasUniqueIdsAndBothTypes() {
        val spots = PickupLayout.default()
        assertEquals(spots.size, spots.map { it.id }.toSet().size)
        assertTrue(spots.any { it.type == PickupType.MEDKIT })
        assertTrue(spots.any { it.type == PickupType.AMMO })
        // Fits a home room: everything within 1.5 m sideways and 3.5 m from the poster wall,
        // and no two spots so close that one step grabs both.
        assertTrue(spots.all { kotlin.math.abs(it.x) <= 1.5f && it.z in 0.8f..3.5f })
        for (a in spots) for (b in spots) if (a.id < b.id) {
            assertTrue(kotlin.math.hypot((a.x - b.x).toDouble(), (a.z - b.z).toDouble()) > 2 * 0.9)
        }
    }
}

class DamageModelTest {
    private val ms = 1_000_000L

    @Test fun falloffAndHeadshotMultipliers() {
        assertEquals(70, GameEngine.damageFor(70, 7f, 3f, false))      // shotgun up close
        assertEquals(53, GameEngine.damageFor(70, 7f, 10.5f, false))   // halfway into falloff: 75 %
        assertEquals(35, GameEngine.damageFor(70, 7f, 30f, false))     // floor at 50 %
        assertEquals(33, GameEngine.damageFor(22, 22f, 10f, true))     // rifle headshot x1.5
        assertEquals(22, GameEngine.damageFor(22, 0f, 99f, false))     // no range = no falloff
        assertEquals(1, GameEngine.damageFor(1, 5f, 100f, false))
        assertEquals(22, GameEngine.damageFor(22, 22f, Float.NaN, false))
    }

    @Test fun engineAppliesFalloffHeadshotAndCountsHeadshots() {
        val e = GameEngine(GameRules(mode = GameMode.FREE_FOR_ALL, fireCooldownMs = 10, killsToWin = 99, matchDurationMs = 600_000))
        e.addPlayer(1, "A", damagePerHit = 40, fireCooldownMs = 10, rangeM = 10f)
        e.addPlayer(2, "B")
        val t0 = 1_000 * ms
        assertTrue(e.startMatch(t0))
        assertTrue(e.tryFire(1, 1, t0))
        val far = e.applyHit(1, 2, 1, t0, requireAuthorizedShot = true, distanceMeters = 20f)
        assertEquals(20, far.damage)
        assertTrue(e.tryFire(1, 2, t0 + 20 * ms))
        val head = e.applyHit(1, 2, 2, t0 + 20 * ms, requireAuthorizedShot = true, distanceMeters = 5f, headshot = true)
        assertEquals(60, head.damage)
        assertTrue(head.headshot)
        assertEquals(1, e.player(1)!!.headshots)
        assertEquals(20, e.player(2)!!.health)
    }
}
