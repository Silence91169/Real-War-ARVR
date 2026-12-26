package com.realwar.core

import com.realwar.core.combat.CombatEvent
import com.realwar.core.combat.CombatEventDeduper
import com.realwar.core.combat.CombatFeedbackPlanner
import com.realwar.core.combat.CueLimiter
import com.realwar.core.combat.FeedbackChannel
import com.realwar.core.combat.FireMode
import com.realwar.core.combat.FireRejectReason
import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.ReloadAction
import com.realwar.core.combat.ReloadStage
import com.realwar.core.combat.ShotGate
import com.realwar.core.combat.ShotResolution
import com.realwar.core.combat.ShotResultKind
import com.realwar.core.combat.WeaponClass
import com.realwar.core.combat.WeaponConfig
import com.realwar.core.combat.WeaponLoadout
import com.realwar.core.combat.WeaponState
import com.realwar.core.combat.WeaponStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeaponStateMachineTest {
    private fun rifle(mode: FireMode = FireMode.AUTO, hold: Boolean = true) = WeaponConfig(
        id = "rifle", weaponClass = WeaponClass.ASSAULT_RIFLE, fireMode = mode, cycleMs = 100, magSize = 10,
        reloadMs = 1000, equipMs = 300, holdToRepeat = hold,
    )
    private val pump = WeaponConfig(
        id = "pump", weaponClass = WeaponClass.PUMP_SHOTGUN, fireMode = FireMode.SEMI, cycleMs = 900, magSize = 6,
        reloadMs = 2400, equipMs = 0, pellets = 8, reloadAction = ReloadAction.TUBE_SHELLS,
    )

    private fun ready(cfg: WeaponConfig, reserve: Int = WeaponStateMachine.INFINITE): WeaponStateMachine =
        WeaponStateMachine(cfg, initialReserve = reserve).also { it.equip(0); it.tick(cfg.equipMs) }

    private fun List<CombatEvent>.shots() = filterIsInstance<CombatEvent.ShotFired>()
    private fun List<CombatEvent>.stages() = filterIsInstance<CombatEvent.Reload>().map { it.stage }

    @Test fun equipBlocksFireUntilDone() {
        val m = WeaponStateMachine(rifle())
        m.equip(0)
        assertEquals(WeaponState.EQUIPPING, m.state)
        val ev = m.triggerDown(100)
        assertTrue(ev.shots().isEmpty())
        assertEquals(FireRejectReason.EQUIPPING, (ev.last() as CombatEvent.FireRejected).reason)
        m.triggerUp(150)
        assertEquals(1, m.triggerDown(300).shots().size)
        assertEquals(9, m.mag)
    }

    @Test fun singleShotConsumesExactlyOneRound() {
        val m = ready(rifle(FireMode.SEMI, hold = false))
        val ev = m.triggerDown(1000)
        assertEquals(1, ev.shots().size)
        assertEquals(9, ev.shots().single().ammoAfter)
        m.triggerUp(1010)
        // A second press inside the cycle is dropped (no shot, no ammo).
        val early = m.triggerDown(1050)
        assertTrue(early.shots().isEmpty())
        assertEquals(9, m.mag)
    }

    @Test fun holdAndReleaseAutomaticFire() {
        val m = ready(rifle())
        var shots = m.triggerDown(1000).shots().size
        var t = 1000L
        while (t < 1500) { t += 16; shots += m.tick(t).shots().size }
        // 1000..1500 at 100 ms cycle => shots at 1000,1100,1200,1300,1400,(1500 frame) = 5-6
        assertTrue("shots=$shots", shots in 5..6)
        m.triggerUp(t)
        val before = m.mag
        repeat(30) { t += 16; assertTrue(m.tick(t).shots().isEmpty()) }
        assertEquals(before, m.mag)
    }

    @Test fun cadenceNeverCatchesUpAfterAHitch() {
        val m = ready(rifle())
        m.triggerDown(1000)
        // 400 ms frame hitch: only ONE shot may come out of the late tick.
        assertEquals(1, m.tick(1400).shots().size)
    }

    @Test fun semiAutoHoldToRepeatRespectsCycle() {
        val m = ready(rifle(FireMode.SEMI, hold = true))
        m.triggerDown(0 + 300)
        assertEquals(0, m.tick(350).shots().size)
        assertEquals(1, m.tick(400).shots().size)
    }

    @Test fun burstFiresConfiguredCountPerPress() {
        val cfg = rifle(FireMode.BURST).copy(burstCount = 3, burstIntervalMs = 60, cycleMs = 400)
        val m = ready(cfg)
        var shots = m.triggerDown(1000).shots().size
        var t = 1000L
        while (t < 1390) { t += 10; shots += m.tick(t).shots().size }
        assertEquals(3, shots)
        // Still holding: burst does not repeat until released and pressed again.
        while (t < 2000) { t += 10; shots += m.tick(t).shots().size }
        assertEquals(3, shots)
        m.triggerUp(t)
        shots += m.triggerDown(t + 10).shots().size
        assertEquals(4, shots)
    }

    @Test fun emptyMagazineClicksAndAutoReloads() {
        val cfg = rifle().copy(magSize = 2)
        val m = ready(cfg)
        m.triggerDown(1000); m.tick(1100)
        assertEquals(0, m.mag)
        assertTrue(m.reloading) // auto reload on the last round
        m.triggerUp(1110)
        val press = m.triggerDown(1200)
        assertTrue(press.shots().isEmpty())
        assertEquals(FireRejectReason.RELOADING, (press.single() as CombatEvent.FireRejected).reason)
    }

    @Test fun dryFireWithoutReserveStaysEmpty() {
        val cfg = rifle().copy(magSize = 1)
        val m = ready(cfg, reserve = 0)
        m.triggerDown(1000); m.triggerUp(1001)
        assertEquals(WeaponState.EMPTY, m.state)
        val press = m.triggerDown(1200)
        assertTrue(press.shots().isEmpty())
        assertEquals(FireRejectReason.EMPTY, (press.single() as CombatEvent.FireRejected).reason)
        assertFalse(m.reloading)
        assertEquals(0, m.mag)
    }

    @Test fun magazineReloadStagesAndAmmoCommitAtComplete() {
        val m = ready(rifle(), reserve = 25)
        repeat(4) { m.triggerDown(1000L + it * 200); m.triggerUp(1001L + it * 200) }
        assertEquals(6, m.mag)
        val start = m.requestReload(2000)
        assertEquals(listOf(ReloadStage.START), start.stages())
        assertEquals(6, m.mag)
        val mid = m.tick(2600)
        assertEquals(listOf(ReloadStage.MAG_OUT, ReloadStage.MAG_IN), mid.stages())
        assertEquals("ammo is committed only at COMPLETE", 6, m.mag)
        val end = m.tick(3000)
        assertEquals(listOf(ReloadStage.COMPLETE), end.stages())
        assertEquals(10, m.mag)
        assertEquals(21, m.reserve)
        assertEquals(WeaponState.READY, m.state)
    }

    @Test fun emptyReloadAddsChamberStage() {
        val cfg = rifle().copy(magSize = 1)
        val m = ready(cfg)
        val ev = m.triggerDown(1000)
        assertTrue(m.reloadWasEmpty)
        val all = ev + m.tick(2000)
        assertEquals(
            listOf(ReloadStage.START, ReloadStage.MAG_OUT, ReloadStage.MAG_IN, ReloadStage.CHAMBER, ReloadStage.COMPLETE),
            all.stages(),
        )
    }

    @Test fun reloadNeverExceedsReserveOrGoesNegative() {
        val m = ready(rifle(), reserve = 3)
        repeat(8) { m.triggerDown(1000L + it * 200); m.triggerUp(1001L + it * 200) }
        assertEquals(2, m.mag)
        m.requestReload(3000); m.tick(4000)
        assertEquals(5, m.mag)
        assertEquals(0, m.reserve)
        assertFalse(m.canReload)
        assertTrue(m.requestReload(5000).isEmpty())
    }

    @Test fun cancelReloadPreservesAmmo() {
        val m = ready(rifle(), reserve = 30)
        m.triggerDown(1000); m.triggerUp(1001)
        m.requestReload(1200)
        val c = m.cancelReload(1500)
        assertTrue(c.single() is CombatEvent.ReloadCancelled)
        assertEquals(9, m.mag)
        assertEquals(30, m.reserve)
        assertTrue(m.tick(5000).stages().isEmpty())
    }

    @Test fun manualReloadIgnoredWhenFull() {
        val m = ready(rifle())
        assertTrue(m.requestReload(1000).isEmpty())
        assertFalse(m.reloading)
    }

    @Test fun shotgunReloadsShellByShellAndCanBeInterrupted() {
        val m = ready(pump, reserve = 20)
        repeat(3) { m.triggerDown(1000L + it * 1000); m.triggerUp(1001L + it * 1000) }
        assertEquals(3, m.mag)
        m.requestReload(5000)
        val per = pump.shellInsertMs
        val ev = m.tick(5000 + per * 2)
        assertEquals(2, ev.stages().count { it == ReloadStage.SHELL_INSERT })
        assertEquals(5, m.mag)
        assertEquals(18, m.reserve)
        // Pressing fire with shells loaded interrupts the reload and fires.
        val shot = m.triggerDown(5000 + per * 2 + 10)
        assertTrue(shot.any { it is CombatEvent.ReloadCancelled })
        assertEquals(1, shot.shots().size)
        assertEquals(4, m.mag)
        assertEquals(18, m.reserve)
    }

    @Test fun shotgunEmptyReloadRacksAtEnd() {
        val cfg = pump.copy(magSize = 2)
        val m = ready(cfg)
        m.triggerDown(1000); m.triggerUp(1001); m.triggerDown(2000)
        val ev = m.tick(10_000)
        assertEquals(
            listOf(ReloadStage.SHELL_INSERT, ReloadStage.SHELL_INSERT, ReloadStage.CHAMBER, ReloadStage.COMPLETE),
            ev.stages(),
        )
        assertEquals(2, m.mag)
    }

    @Test fun rapidPressesNeverDoubleSpend() {
        val m = ready(rifle(FireMode.SEMI, hold = false))
        var expected = m.mag
        var shots = 0
        var t = 1000L
        fun check(ev: List<CombatEvent>) = ev.forEach { e ->
            when (e) {
                is CombatEvent.ShotFired -> { expected -= 1; shots++; assertEquals(expected, e.ammoAfter); assertTrue(e.ammoAfter >= 0) }
                is CombatEvent.Reload -> if (e.stage == ReloadStage.COMPLETE) { assertEquals(10, e.magAfter); expected = e.magAfter }
                else -> Unit
            }
        }
        repeat(400) {
            check(m.triggerDown(t)); check(m.triggerUp(t)); check(m.triggerDown(t)); check(m.tick(t)); check(m.triggerUp(t))
            t += 7
        }
        assertEquals(expected, m.mag)
        assertTrue(shots in 12..30)
    }

    @Test fun duplicateTriggerDownIsIgnoredWhileHeld() {
        val m = ready(rifle(FireMode.SEMI, hold = false))
        assertEquals(1, m.triggerDown(1000).shots().size)
        assertEquals(0, m.triggerDown(1200).shots().size)
        assertEquals(9, m.mag)
    }

    @Test fun pauseFreezesReloadAndStopsFire() {
        val m = ready(rifle())
        m.triggerDown(1000)
        m.requestReload(1001)
        m.pause(1200)
        assertFalse(m.triggerHeld)
        assertTrue(m.tick(9000).isEmpty())
        assertTrue(m.triggerDown(9000).shots().isEmpty())
        m.resume(10_000)
        // 200 ms of reload had elapsed before the pause; 800 ms remain after resume.
        assertTrue(m.tick(10_700).stages().none { it == ReloadStage.COMPLETE })
        assertTrue(m.tick(10_801).stages().contains(ReloadStage.COMPLETE))
        assertEquals(10, m.mag)
    }

    @Test fun disableDuringFireAndReload() {
        val m = ready(rifle())
        m.triggerDown(1000)
        m.tick(1100)
        val ev = m.disable(1150)
        assertTrue(ev.isEmpty())
        assertTrue(m.tick(2000).shots().isEmpty())
        m.enable(3000)
        m.requestReload(3000)
        val dis = m.disable(3100)
        assertTrue(dis.single() is CombatEvent.ReloadCancelled)
        assertTrue(m.tick(9000).isEmpty())
        assertEquals(WeaponState.DISABLED, m.state)
        assertEquals(8, m.mag)
    }

    @Test fun gateRejectionDoesNotConsumeAmmo() {
        val m = ready(rifle(FireMode.SEMI, hold = false))
        val ev = m.triggerDown(1000, ShotGate { false })
        assertTrue(ev.shots().isEmpty())
        assertEquals(10, m.mag)
    }

    @Test fun weaponSwitchKeepsEachMagazine() {
        val a = rifle().copy(id = "a")
        val b = rifle().copy(id = "b", magSize = 30)
        val l = WeaponLoadout(listOf(a, b))
        l.switchTo("a", 0); l.current.tick(300)
        l.current.triggerDown(1000); l.current.tick(1100); l.current.triggerUp(1101)
        assertEquals(8, l.current.mag)
        l.current.requestReload(1200)
        val sw = l.switchTo("b", 1300)
        assertTrue(sw.any { it is CombatEvent.ReloadCancelled })
        assertTrue(sw.any { it is CombatEvent.Equipped })
        assertEquals(30, l.current.mag)
        l.switchTo("a", 2000)
        assertEquals("switching back keeps the old magazine", 8, l.current.mag)
        assertFalse(l.current.reloading)
    }

    @Test fun shotIdsAreUnique() {
        val m = ready(rifle())
        val ids = HashSet<Long>()
        var t = 1000L
        m.triggerDown(t)
        repeat(300) { t += 16; m.tick(t).shots().forEach { assertTrue(ids.add(it.shotId)) } }
    }

    // ---------------------------------------------------------------- feedback pipeline

    @Test fun missNeverConfirmsHit() {
        val miss = CombatFeedbackPlanner.plan(ShotResolution(1, ShotResultKind.MISS))
        assertFalse(miss.any { it.channel == FeedbackChannel.HIT_CONFIRM || it.channel == FeedbackChannel.ELIMINATION })
        assertFalse("unknown real surface: no impact", miss.any { it.channel == FeedbackChannel.ENVIRONMENT_IMPACT })
        val missWall = CombatFeedbackPlanner.plan(ShotResolution(2, ShotResultKind.MISS, missSurface = ImpactMaterial.CONCRETE))
        assertEquals(ImpactMaterial.CONCRETE, missWall.single { it.channel == FeedbackChannel.ENVIRONMENT_IMPACT }.material)
        assertFalse(missWall.any { it.channel == FeedbackChannel.HIT_CONFIRM })
    }

    @Test fun hitProducesImpactPlusConfirm() {
        val hit = CombatFeedbackPlanner.plan(ShotResolution(3, ShotResultKind.TARGET_HIT, ImpactMaterial.ARMOR))
        assertEquals(listOf(FeedbackChannel.SHOT_FIRED, FeedbackChannel.TARGET_IMPACT, FeedbackChannel.HIT_CONFIRM), hit.map { it.channel })
        assertEquals(ImpactMaterial.ARMOR, hit[1].material)
        val drone = CombatFeedbackPlanner.plan(ShotResolution(4, ShotResultKind.ELIMINATION, isDrone = true))
        assertEquals(ImpactMaterial.DRONE_BODY, drone[1].material)
        assertTrue(drone.any { it.channel == FeedbackChannel.DRONE_DAMAGE })
        assertTrue(drone.any { it.channel == FeedbackChannel.ELIMINATION })
        assertFalse(drone.any { it.channel == FeedbackChannel.HIT_CONFIRM })
    }

    @Test fun blockedAndShieldAreDistinct() {
        val b = CombatFeedbackPlanner.plan(ShotResolution(5, ShotResultKind.BLOCKED)).map { it.channel }
        assertTrue(FeedbackChannel.BLOCKED in b); assertFalse(FeedbackChannel.HIT_CONFIRM in b)
        val s = CombatFeedbackPlanner.plan(ShotResolution(6, ShotResultKind.SHIELD))
        assertTrue(s.any { it.channel == FeedbackChannel.SHIELD && it.material == ImpactMaterial.ENERGY_SHIELD })
        assertFalse(s.any { it.channel == FeedbackChannel.HIT_CONFIRM })
    }

    @Test fun pelletsAggregateIntoOneImpact() {
        val p = CombatFeedbackPlanner.plan(ShotResolution(7, ShotResultKind.TARGET_HIT, ImpactMaterial.METAL), pellets = 8)
        val impacts = p.filter { it.channel == FeedbackChannel.TARGET_IMPACT }
        assertEquals(1, impacts.size)
        assertEquals(8, impacts.single().impactCount)
    }

    @Test fun deduperAcceptsEachShotChannelOnce() {
        val d = CombatEventDeduper(capacity = 8)
        val k = CombatEventDeduper.key(42, FeedbackChannel.HIT_CONFIRM)
        assertTrue(d.firstTime(k)); assertFalse(d.firstTime(k))
        assertTrue(d.firstTime(CombatEventDeduper.key(42, FeedbackChannel.TARGET_IMPACT)))
        repeat(20) { d.firstTime(1000L + it) }
        assertTrue("evicted keys may be re-accepted (bounded memory)", d.firstTime(k))
    }

    @Test fun cueLimiter() {
        val l = CueLimiter(40)
        assertTrue(l.allow(0)); assertFalse(l.allow(20)); assertTrue(l.allow(40))
    }
}
