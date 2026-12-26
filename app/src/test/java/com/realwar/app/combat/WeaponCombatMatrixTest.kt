package com.realwar.app.combat

import com.realwar.app.audio.AudioAssetRegistry
import com.realwar.app.data.WeaponSpec
import com.realwar.app.data.Weapons
import com.realwar.core.combat.CombatEvent
import com.realwar.core.combat.CombatFxPool
import com.realwar.core.combat.CombatFxProfiles
import com.realwar.core.combat.FireMode
import com.realwar.core.combat.FireRejectReason
import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.ReloadAction
import com.realwar.core.combat.ReloadStage
import com.realwar.core.combat.WeaponLoadout
import com.realwar.core.combat.WeaponState
import com.realwar.core.combat.WeaponStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Runs the same combat scenarios against every weapon in [Weapons.all] (real balance values, real
 * audio profiles) and writes the results to build/reports/combat/weapon_matrix.md. The matrix in
 * COMBAT_TEST_REPORT.md is copied from that generated file, never typed by hand.
 */
class WeaponCombatMatrixTest {
    private val equipMs = 400L

    private data class Check(val name: String, val ok: Boolean, val detail: String)

    private fun ready(spec: WeaponSpec, reserve: Int = WeaponStateMachine.INFINITE): WeaponStateMachine =
        WeaponStateMachine(spec.combatConfig(equipMs), initialReserve = reserve).also { it.equip(0); it.tick(equipMs) }

    private fun List<CombatEvent>.shots() = filterIsInstance<CombatEvent.ShotFired>()

    /** Advances the machine in 5 ms steps, collecting every event. */
    private fun run(m: WeaponStateMachine, from: Long, to: Long, out: MutableList<CombatEvent>) {
        var t = from
        while (t <= to) { out += m.tick(t); t += 5 }
    }

    private fun scenarios(spec: WeaponSpec): List<Check> {
        val cfg = spec.combatConfig(equipMs)
        val checks = ArrayList<Check>()

        // 1. Equip gate.
        run {
            val m = WeaponStateMachine(cfg)
            m.equip(0)
            val early = m.triggerDown(equipMs / 2)
            m.triggerUp(equipMs / 2 + 1)
            val ok = early.shots().isEmpty() && (early.lastOrNull() as? CombatEvent.FireRejected)?.reason == FireRejectReason.EQUIPPING &&
                m.triggerDown(equipMs).shots().size == 1
            checks += Check("equip", ok, "no shot while equipping, fires at ${equipMs} ms")
        }
        // 2. One press = one round.
        run {
            val m = ready(spec)
            val ev = m.triggerDown(1000)
            val s = ev.shots()
            val ok = s.size == 1 && m.mag == spec.magSize - 1 && s[0].ammoAfter == spec.magSize - 1 && s[0].pellets == CombatFxProfiles.pellets(spec.weaponClass)
            checks += Check("single", ok, "mag ${spec.magSize}->${m.mag}")
        }
        // 3. Hold for 1 s: cadence respects cycle, never exceeds the magazine.
        run {
            val m = ready(spec)
            val ev = ArrayList<CombatEvent>()
            ev += m.triggerDown(1000)
            run(m, 1005, 2000, ev)
            m.triggerUp(2000)
            val s = ev.shots()
            val gaps = s.zipWithNext { a, b -> b.atMs - a.atMs }
            val minGap = gaps.minOrNull() ?: Long.MAX_VALUE
            val expected = if (cfg.repeatsWhileHeld) minOf(spec.magSize, (1000 / cfg.cycleMs + 1).toInt()) else 1
            val ok = s.size == expected && minGap >= cfg.cycleMs && m.mag >= 0
            checks += Check("hold1s", ok, "${s.size} shots (expected $expected), min gap ${if (gaps.isEmpty()) "-" else "$minGap ms"}")
        }
        // 4 + 5. Empty magazine -> automatic staged reload -> full magazine at the end.
        run {
            val m = ready(spec)
            val ev = ArrayList<CombatEvent>()
            var t = 1000L
            var guard = 0
            var lastAmmo = spec.magSize
            while (lastAmmo > 0 && guard++ < 500) {
                val e = m.triggerDown(t); m.triggerUp(t + 1); t += cfg.cycleMs + 5
                e.shots().lastOrNull()?.let { lastAmmo = it.ammoAfter }
                ev += e
            }
            // The round that empties the magazine starts the reload at once (existing game rule);
            // a press during a magazine reload is refused, never fired.
            val started = m.reloading && m.mag == 0
            // (A tube-fed shotgun may interrupt its reload to fire: covered by core tests.)
            val press = if (cfg.incrementalReload) emptyList() else m.triggerDown(t).also { m.triggerUp(t + 1) }
            val refused = press.shots().isEmpty()
            ev += press
            val clicked = refused
            run(m, t, t + cfg.reloadMs * 2 + 2000, ev)
            val stages = ev.filterIsInstance<CombatEvent.Reload>().map { it.stage }
            val shells = stages.count { it == ReloadStage.SHELL_INSERT }
            val shapeOk = when (cfg.reloadAction) {
                ReloadAction.TUBE_SHELLS -> shells == spec.magSize && stages.contains(ReloadStage.CHAMBER)
                else -> stages.containsAll(listOf(ReloadStage.MAG_OUT, ReloadStage.MAG_IN)) && stages.contains(ReloadStage.CHAMBER)
            }
            val ok = clicked && started && stages.first() == ReloadStage.START && stages.last() == ReloadStage.COMPLETE &&
                shapeOk && m.mag == spec.magSize && !m.reloading
            checks += Check("emptyReload", ok, "${stages.joinToString(">") { it.name.take(4) }.let { if (it.length > 60) "START>${shells}xSHEL>CHAM>COMP" else it }}")
        }
        // 6. Dry fire with no spare rounds: click, no shot, no reload, ammo stays 0.
        run {
            val m = WeaponStateMachine(cfg, initialMag = 0, initialReserve = 0).also { it.equip(0); it.tick(equipMs) }
            val ev = m.triggerDown(1000)
            val ok = ev.shots().isEmpty() && (ev.last() as CombatEvent.FireRejected).reason == FireRejectReason.EMPTY &&
                !m.reloading && m.mag == 0 && m.state == WeaponState.EMPTY
            checks += Check("dryFire", ok, "click only")
        }
        // 7. Manual reload cancelled halfway: ammo consistent, never duplicated.
        run {
            val m = ready(spec)
            m.triggerDown(1000); m.triggerUp(1001)
            val before = m.mag
            m.requestReload(1100)
            val ev = ArrayList<CombatEvent>()
            run(m, 1100, 1100 + cfg.reloadMs / 2, ev)
            m.cancelReload(1100 + cfg.reloadMs / 2)
            val inserted = ev.filterIsInstance<CombatEvent.Reload>().count { it.stage == ReloadStage.SHELL_INSERT }
            val expectMag = if (cfg.incrementalReload) minOf(spec.magSize, before + inserted) else before
            val ok = !m.reloading && m.mag == expectMag && m.mag <= spec.magSize
            checks += Check("cancel", ok, "mag $before->${m.mag}")
        }
        // 8. Pause freezes fire; resume restores it.
        run {
            val m = ready(spec)
            m.pause(1000)
            val p = m.triggerDown(1010)
            m.resume(1500)
            m.triggerUp(1501)
            val ok = p.shots().isEmpty() && m.triggerDown(1600).shots().size == 1
            checks += Check("pause", ok, "blocked while paused")
        }
        // 9. Disabled (death / match end): no shot, no reload.
        run {
            val m = ready(spec)
            m.disable(1000)
            val ev = m.triggerDown(1010) + m.requestReload(1020)
            checks += Check("disabled", ev.shots().isEmpty() && !m.reloading, "no fire after death/end")
        }
        // 10. Randomised input fuzz with finite reserve: rounds are conserved, never negative,
        //     shot ids unique.
        run {
            val rnd = Random(spec.id.hashCode())
            val reserve = spec.magSize * 3
            val m = ready(spec, reserve)
            val total0 = m.mag + m.reserve
            var t = 1000L
            val ids = HashSet<Long>()
            var shots = 0
            var neg = false
            repeat(3000) {
                t += rnd.nextLong(1, 60)
                val ev = when (rnd.nextInt(6)) {
                    0, 1 -> m.triggerDown(t)
                    2 -> m.triggerUp(t)
                    3 -> m.requestReload(t)
                    4 -> if (rnd.nextInt(8) == 0) m.cancelReload(t) else m.tick(t)
                    else -> m.tick(t)
                }
                for (s in ev.shots()) { shots++; if (!ids.add(s.shotId)) neg = true }
                if (m.mag < 0 || m.mag > spec.magSize || m.reserve < 0) neg = true
            }
            val ok = !neg && m.mag + m.reserve + shots == total0
            checks += Check("fuzz", ok, "$shots shots, ${m.mag}+${m.reserve} left of $total0")
        }
        // 11. Switching away and back keeps this weapon's magazine.
        run {
            val other = Weapons.all.first { it.id != spec.id }
            val l = WeaponLoadout(listOf(spec.combatConfig(equipMs), other.combatConfig(equipMs)))
            l.switchTo(spec.id, 0); l.current.tick(equipMs)
            l.current.triggerDown(1000); l.current.triggerUp(1001)
            val after = l.current.mag
            l.switchTo(other.id, 1100)
            l.switchTo(spec.id, 1200)
            checks += Check("switch", l.current.mag == after, "mag kept at $after")
        }
        // 12. Audio profile: explicit, >= 3 fire variants, every file present, unique fire set.
        run {
            val a = AudioAssetRegistry.forWeapon(spec.id)
            val missing = a?.allKeys?.filter { !rawFile(it).isFile } ?: listOf("<no profile>")
            val ok = a != null && a.fire.size >= 3 && a.fire.distinct().size == a.fire.size && missing.isEmpty()
            checks += Check("audio", ok, if (missing.isEmpty()) "${a?.fire?.size} fire variants" else "missing $missing")
        }
        return checks
    }

    private fun rawFile(key: String): File {
        val base = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }
        return File(base, "$key.ogg")
    }

    @Test fun everyWeaponPassesEveryScenario() {
        val rows = Weapons.all.map { it to scenarios(it) }
        val names = rows.first().second.map { it.name }
        val sb = StringBuilder()
        sb.appendLine("| Weapon | Class | Mode | Mag | Cycle ms | Reload ms | " + names.joinToString(" | ") + " |")
        sb.appendLine("|" + "---|".repeat(6 + names.size))
        for ((w, cs) in rows) {
            sb.append("| ${w.name} (`${w.id}`) | ${w.weaponClass} | ${w.fireMode}${if (w.autoFire) "+hold" else ""} | ${w.magSize} | ${w.cooldownMs} | ${w.reloadMs} | ")
            sb.appendLine(cs.joinToString(" | ") { (if (it.ok) "PASS" else "FAIL") } + " |")
        }
        sb.appendLine()
        sb.appendLine("Details:")
        for ((w, cs) in rows) sb.appendLine("- `${w.id}`: " + cs.joinToString("; ") { "${it.name} ${if (it.ok) "PASS" else "FAIL"} (${it.detail})" })
        val out = File("build/reports/combat").apply { mkdirs() }
        File(out, "weapon_matrix.md").writeText(sb.toString())
        val failures = rows.flatMap { (w, cs) -> cs.filter { !it.ok }.map { "${w.id}.${it.name}: ${it.detail}" } }
        assertTrue("failures:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun impactsHaveThreeVariantsPerMaterialAndFilesExist() {
        for (m in ImpactMaterial.values()) {
            val p = AudioAssetRegistry.impacts[m]
            assertTrue("no impact profile for $m", p != null)
            assertTrue("$m has < 3 variants", p!!.variants.distinct().size >= 3)
        }
        val missing = AudioAssetRegistry.allKeys.filter { !rawFile(it).isFile }
        assertTrue("missing raw assets $missing", missing.isEmpty())
    }

    @Test fun weaponsInSameClassSoundDifferent() {
        val byClass = Weapons.all.groupBy { it.weaponClass }
        for ((c, ws) in byClass) {
            val sets = ws.map { AudioAssetRegistry.forWeapon(it.id)!!.fire.toSet() }
            assertEquals("$c weapons share fire samples", sets.size, sets.toSet().size)
            for (i in sets.indices) for (j in i + 1 until sets.size) {
                assertTrue("$c ${ws[i].id}/${ws[j].id} overlap", sets[i].intersect(sets[j]).isEmpty())
            }
        }
    }

    @Test fun fxPoolStaysBoundedUnderSustainedFire() {
        val pool = CombatFxPool()
        pool.quality = 2
        val prof = CombatFxProfiles.forClass(Weapons.all.first { it.fireMode == FireMode.AUTO }.weaponClass)
        var t = 0L
        repeat(5000) {
            pool.spawnMuzzle(0.6f, 0.8f, prof.muzzle, t)
            pool.spawnTracer(0.6f, 0.8f, 0.5f, 0.5f, prof.tracer, t)
            pool.spawnImpact(ImpactMaterial.values()[it % ImpactMaterial.values().size], 0.5f, 0.5f, t)
            t += 16
            assertTrue(pool.aliveCount(t) <= pool.capacity)
        }
        pool.clear()
        assertEquals(0, pool.aliveCount(t))
    }
}
