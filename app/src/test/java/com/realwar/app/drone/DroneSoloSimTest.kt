package com.realwar.app.drone

import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Ray
import com.realwar.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min

class DroneSoloSimTest {
    private val intr = CameraIntrinsics(fx = 1500f, fy = 1500f, cx = 960f, cy = 540f, width = 1920, height = 1080)
    private val startPos = Vec3(0f, 1.5f, 0f)

    // Real loadout numbers from Weapons.kt, kept as literals so the pure sim test stays Android-free.
    private val mk17 = DroneWeapon(damage = 34, cooldownMs = 450L, magSize = 17, reloadMs = 1400L, autoFire = false)
    private val hornet = DroneWeapon(damage = 22, cooldownMs = 280L, magSize = 24, reloadMs = 1200L, autoFire = true)
    private val oneShot = DroneWeapon(damage = 1000, cooldownMs = 10L, magSize = 300, reloadMs = 100L)

    private fun cameraAt(pos: Vec3 = startPos, yawDeg: Float = 0f, pitchDeg: Float = 0f): CameraModel =
        CameraModel(
            Pose(
                pos,
                Quat.fromYawPitch(
                    Math.toRadians(yawDeg.toDouble()).toFloat(),
                    Math.toRadians(pitchDeg.toDouble()).toFloat(),
                ),
            ),
            intr,
        )

    private fun lookingAt(target: Vec3, pos: Vec3 = startPos): CameraModel =
        CameraModel(Pose.lookingAt(pos, target), intr)

    /** Advances the sim by exactly [ms] in whole-millisecond ticks (last chunk may be shorter). */
    private fun advance(sim: DroneSoloSim, ms: Long, camera: CameraModel, chunkMs: Long = 16L) {
        var remaining = ms
        while (remaining > 0L) {
            val step = min(chunkMs, remaining)
            sim.tick(camera, step.toFloat())
            remaining -= step
        }
    }

    // ------------------------------------------------------------------ camera math

    @Test fun projectionMatrixExtractionMatchesPinholeProjectionAndFallsBackSafely() {
        val w = 1920
        val h = 1080
        val f = 1500f
        // Synthetic ARCore-style display projection with a slightly off-centre principal point.
        val proj = FloatArray(16)
        proj[0] = 2f * f / w
        proj[5] = 2f * f / h
        proj[8] = 0.08f
        proj[9] = -0.04f
        proj[10] = -1.0f
        proj[11] = -0.1f
        proj[15] = 0f
        val intr = DroneSoloCameraMath.intrinsicsFromProjection(proj, w, h)
        assertEquals(f, intr.fx, 1e-3f)
        assertEquals(f, intr.fy, 1e-3f)
        assertEquals(w / 2f * (1f - 0.08f), intr.cx, 1e-3f)
        assertEquals(h / 2f * (1f - 0.04f), intr.cy, 1e-3f)
        assertEquals(w, intr.width)
        assertEquals(h, intr.height)

        // CameraModel projection with those intrinsics matches clip-space projection through `proj`.
        val cam = CameraModel(Pose(Vec3.ZERO, Quat.IDENTITY), intr)
        val local = Vec3(0.42f, 0.31f, -2.0f)
        val np = cam.projectNormalized(local)!!
        val clipX = proj[0] * local.x + proj[8] * local.z
        val clipY = proj[5] * local.y + proj[9] * local.z
        val clipW = -local.z
        val ndcX = clipX / clipW
        val ndcY = clipY / clipW
        assertEquals(ndcX * 0.5f + 0.5f, np.x, 1e-4f)
        assertEquals(0.5f - ndcY * 0.5f, np.y, 1e-4f)
        // Screen-centre ray passes through the pixel at (w/2, h/2), which is offset from the shifted principal point.
        val centreRay = cam.rayThroughNormalized(0.5f, 0.5f)!!
        val lx = (0.5f - intr.cx / w) / (intr.fx / w)
        val ly = -(0.5f - intr.cy / h) / (intr.fy / h)
        val dirLen = kotlin.math.sqrt(lx * lx + ly * ly + 1f)
        assertEquals(lx / dirLen, centreRay.unitDirection.x, 1e-4f)
        assertEquals(ly / dirLen, centreRay.unitDirection.y, 1e-4f)
        assertEquals(-1f / dirLen, centreRay.unitDirection.z, 1e-4f)
        // A centred principal point makes the screen-centre ray equal the camera forward (-Z).
        val centred = CameraModel(Pose(Vec3.ZERO, Quat.IDENTITY), intr.copy(cx = w / 2f, cy = h / 2f))
        val forwardRay = centred.rayThroughNormalized(0.5f, 0.5f)!!
        assertEquals(0f, forwardRay.unitDirection.x, 1e-5f)
        assertEquals(0f, forwardRay.unitDirection.y, 1e-5f)
        assertEquals(-1f, forwardRay.unitDirection.z, 1e-5f)

        // Degenerate matrices fall back to the default 60° pinhole instead of producing NaNs/zeros.
        val bad = DroneSoloCameraMath.intrinsicsFromProjection(FloatArray(16), w, h)
        // Default 60° horizontal FOV: (1920/2)/tan(30°) ≈ 1662.8
        assertEquals(1662.77f, bad.fx, 0.5f)
        assertEquals(960f, bad.cx, 1e-3f)
        assertEquals(540f, bad.cy, 1e-3f)
        val short = DroneSoloCameraMath.intrinsicsFromProjection(FloatArray(4), w, h)
        assertEquals(1662.77f, short.fx, 0.5f)
        // Non-finite / zero quaternion pose is rejected, valid pose is normalized.
        assertNull(DroneSoloCameraMath.corePose(Float.NaN, 0f, 0f, 0f, 0f, 0f, 1f))
        assertNull(DroneSoloCameraMath.corePose(0f, 0f, 0f, 0f, 0f, 0f, 0f))
        val pose = DroneSoloCameraMath.corePose(1f, 2f, -3f, 0f, 0f, 0f, 2f)!!
        assertEquals(1f, pose.position.x, 0f)
        assertEquals(-3f, pose.position.z, 0f)
        assertEquals(1f, pose.rotation.w, 1e-5f)
    }

    // ------------------------------------------------------------------ geometry

    @Test fun hitMathPicksNearestSphereWithinRangeAndIgnoresMissesBehindAndOutOfRange() {
        val ray = Ray(Vec3(0f, 1.5f, 0f), Vec3(0f, 0f, -1f))
        val targets = listOf(
            DroneTarget(1, Vec3(0f, 1.5f, -5f)),
            DroneTarget(2, Vec3(0f, 1.5f, -3f)),
            DroneTarget(3, Vec3(0.80f, 1.5f, -2f)), // 0.80 m off-axis > 0.42 m radius: miss
            DroneTarget(4, Vec3(0f, 1.5f, -9f)), // entry at 8.58 m: outside 8 m range
            DroneTarget(5, Vec3(0f, 1.5f, 2f)), // behind the camera
        )
        val hit = DroneHitMath.nearestTarget(ray, targets)
        assertNotNull(hit)
        assertEquals(2, hit!!.id)
        assertEquals(3f - DroneSoloSim.HIT_RADIUS_M, hit.distance, 1e-4f)
        assertEquals(-2.58f, hit.point.z, 1e-3f)
        assertEquals(1.5f, hit.point.y, 1e-3f)

        // Order of the target list must not change the nearest hit.
        assertEquals(2, DroneHitMath.nearestTarget(ray, targets.reversed())!!.id)

        // Edge of the bounding sphere still counts.
        val edgeHit = DroneHitMath.nearestTarget(ray, listOf(DroneTarget(7, Vec3(0.41f, 1.5f, -3f))))
        assertEquals(7, edgeHit!!.id)
        val edgeMiss = DroneHitMath.nearestTarget(ray, listOf(DroneTarget(7, Vec3(0.43f, 1.5f, -3f))))
        assertNull(edgeMiss)

        // Out-of-range only, behind only, empty list, and a too-short max range all miss.
        assertNull(DroneHitMath.nearestTarget(ray, listOf(DroneTarget(9, Vec3(0f, 1.5f, -9f)))))
        assertNull(DroneHitMath.nearestTarget(ray, listOf(DroneTarget(9, Vec3(0f, 1.5f, 2f)))))
        assertNull(DroneHitMath.nearestTarget(ray, emptyList()))
        assertNull(DroneHitMath.nearestTarget(ray, listOf(DroneTarget(2, Vec3(0f, 1.5f, -3f))), maxRangeMeters = 2f))
        // Origin inside the sphere is an immediate hit at t = 0.
        assertEquals(0f, DroneHitMath.raySphere(ray, Vec3(0f, 1.5f, 0.1f), 0.42f)!!, 0f)
    }

    @Test fun cameraCenterRayHitsDroneCenteredInView() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 11L))
        val startCam = cameraAt()
        sim.startRun(startCam)
        val target = sim.state.drones.first()
        val aim = lookingAt(target.position)
        val ray = aim.rayThroughNormalized(0.5f, 0.5f)!!
        val nearest = DroneHitMath.nearestTarget(ray, sim.state.drones.map { DroneTarget(it.id, it.position) })
        assertEquals(target.id, nearest?.id)

        val out = sim.fire(aim)
        assertTrue(out.fired)
        assertTrue(out.hit)
        assertFalse(out.killed)
        assertEquals(0, out.scoreGain)
        val after = sim.state
        assertEquals(1, after.shotsFired)
        assertEquals(1, after.shotsHit)
        assertEquals(0, after.kills)
        assertEquals(0, after.score)
        assertEquals(mk17.magSize - 1, after.ammoLeft)
        assertEquals(DroneSoloSim.droneHp(1) - mk17.damage, after.drones.first { it.id == target.id }.hp)
        val marker = after.lastHit!!
        assertTrue(marker.atSimMs == 0L)
        assertEquals(target.id, marker.droneId)
        assertFalse(marker.killed)
        assertEquals(0.5f, marker.nx, 1e-3f)
        assertEquals(0.5f, marker.ny, 1e-3f)
    }

    @Test fun firingAwayFromDronesMissesWithoutHitOrScore() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 11L))
        sim.startRun(cameraAt())
        val behind = cameraAt(yawDeg = 180f)
        val out = sim.fire(behind)
        assertTrue(out.fired)
        assertFalse(out.hit)
        assertFalse(out.killed)
        assertEquals(0, out.scoreGain)
        val s = sim.state
        assertEquals(1, s.shotsFired)
        assertEquals(0, s.shotsHit)
        assertEquals(mk17.magSize - 1, s.ammoLeft)
        assertNull(s.lastHit)
        assertEquals(0, s.score)
    }

    // ------------------------------------------------------------------ spawning

    @Test fun waveOneSpawnsThreeDronesInViewEnvelope() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 1234L))
        val cam = cameraAt()
        sim.startRun(cam)
        val s = sim.state
        assertEquals(DroneSoloPhase.PLAYING, s.phase)
        assertEquals(1, s.wave)
        assertEquals(3, s.waveTotal)
        assertEquals(3, s.waveSpawned)
        assertEquals(0, s.waveRemainingToSpawn)
        assertEquals(3, s.drones.size)
        assertEquals(72, DroneSoloSim.droneHp(1))
        assertEquals(72, s.drones.first().hp)
        assertEquals(DroneSoloSim.START_HEALTH, s.health)
        assertEquals(mk17.magSize, s.ammoLeft)
        assertTrue(s.canFire)

        val fwd = cam.pose.forward.horizontalForward()
        val right = fwd.cross(Vec3.UP).normalized()
        val anchors = s.drones.map { it.anchor }
        assertEquals(3, anchors.map { it.x to it.z }.toSet().size)
        for (d in s.drones) {
            val delta = d.anchor - cam.pose.position
            val dist = delta.length()
            assertTrue("anchor distance $dist outside 2.4..5.0", dist in 2.4f..5.0f)
            assertTrue("anchor must be in front of camera", delta.dot(fwd) > 0f)
            val yaw = Math.toDegrees(atan2(delta.dot(right).toDouble(), delta.dot(fwd).toDouble())).toFloat()
            assertTrue("anchor yaw $yaw outside ±35°", abs(yaw) <= 35f)
            assertTrue("anchor y offset outside ±1.2 m", abs(delta.y) <= 1.2f)
            assertTrue("drone hovers near its anchor", (d.position - d.anchor).length() <= 0.6f)
        }
        assertTrue(s.drones.none { it.attacking })

        // The centre-slot drone spawns above eye line so the first-person viewmodel never hides it.
        val centreAnchor = s.drones.map { it.anchor }.minBy { kotlin.math.abs(it.x - cam.pose.position.x) }
        assertTrue("centre drone should spawn above eye line", centreAnchor.y - cam.pose.position.y > 0.1f)
    }

    // ------------------------------------------------------------------ weapons

    @Test fun cooldownMagazineAutoReloadDryFireAndManualReloadForMk17AndHornet() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 7L))
        val away = cameraAt(yawDeg = 180f)
        sim.startRun(cameraAt())
        assertEquals(17, sim.state.magSize)
        assertEquals(17, sim.state.ammoLeft)

        // Magazine empties after 17 shots at 450 ms cadence; 18th is not accepted on cooldown.
        for (i in 1..17) {
            assertTrue("shot $i should be ready", sim.state.canFire)
            val out = sim.fire(away)
            assertTrue("shot $i fired", out.fired)
            assertEquals(i, out.shotIndex)
            assertFalse(out.hit)
            if (i < 17) {
                advance(sim, 449L, away)
                assertFalse("cooldown not elapsed before shot ${i + 1}", sim.state.canFire)
                assertFalse(sim.fire(away).fired)
                assertEquals(i, sim.state.shotsFired)
                advance(sim, 1L, away)
            }
        }
        var s = sim.state
        assertEquals(17, s.shotsFired)
        assertEquals(0, s.ammoLeft)
        assertTrue("empty magazine auto-starts reload", s.reloading)
        assertEquals(1400L, s.reloadEndMs - s.reloadStartMs)
        assertFalse(s.canFire)

        // Dry fire while reloading: no shot, no ammo change, dryFire flag set.
        val dry = sim.fire(away)
        assertFalse(dry.fired)
        assertTrue(dry.dryFire)
        assertEquals(17, sim.state.shotsFired)

        advance(sim, 700L, away)
        s = sim.state
        assertTrue(s.reloading)
        assertEquals(0.5f, s.reloadProgress, 0.01f)
        assertEquals(700L, s.reloadRemainingMs)
        assertFalse(sim.fire(away).fired)

        advance(sim, 700L, away)
        s = sim.state
        assertFalse(s.reloading)
        assertEquals(17, s.ammoLeft)
        assertTrue(s.canFire)

        // Manual reload of a partial magazine.
        advance(sim, 450L, away)
        assertTrue(sim.fire(away).fired)
        assertEquals(16, sim.state.ammoLeft)
        assertTrue(sim.state.canReload)
        assertTrue(sim.reload())
        assertTrue(sim.state.reloading)
        assertFalse("cannot restart an active reload", sim.reload())
        assertFalse("cannot fire while reloading", sim.fire(away).fired)
        advance(sim, 1399L, away)
        assertTrue(sim.state.reloading)
        advance(sim, 1L, away)
        assertFalse(sim.state.reloading)
        assertEquals(17, sim.state.ammoLeft)
        assertFalse("full magazine needs no reload", sim.reload())
        assertFalse(sim.state.canReload)

        // HORNET-9 (auto-fire flag is consumed by the controller; the sim enforces its 280 ms cadence).
        val hornetSim = DroneSoloSim(DroneSoloConfig(hornet, seed = 7L))
        hornetSim.startRun(cameraAt())
        assertTrue(hornet.autoFire)
        assertEquals(24, hornetSim.state.magSize)
        assertTrue(hornetSim.fire(away).fired)
        val blocked = hornetSim.fire(away)
        assertFalse(blocked.fired)
        assertFalse("cooldown is not a dry fire", blocked.dryFire)
        advance(hornetSim, 279L, away)
        assertFalse(hornetSim.fire(away).fired)
        advance(hornetSim, 1L, away)
        assertTrue(hornetSim.fire(away).fired)
        assertEquals(2, hornetSim.state.shotsFired)
        assertEquals(22, hornetSim.state.ammoLeft)
    }

    @Test fun hornetModeScalesDamageAndUsesAllTwentyFourRounds() {
        val sim = DroneSoloSim(DroneSoloConfig(hornet, seed = 3L))
        val cam = cameraAt()
        sim.startRun(cam)
        // Stay in wave 1: target one drone until it dies (4 hits at 22 damage vs 72 HP).
        val id = sim.state.drones.first().id
        var hits = 0
        var guard = 0
        while (sim.state.drones.any { it.id == id } && guard++ < 20) {
            val target = sim.state.drones.first { it.id == id }
            if (sim.state.canFire) {
                val out = sim.fire(lookingAt(target.position))
                assertTrue(out.fired && out.hit)
                hits++
            }
            advance(sim, 280L, cam)
        }
        assertEquals(4, hits)
        assertEquals(1, sim.state.kills)
        assertEquals(100, sim.state.score)
        // 4 shots fired, no reload has happened yet.
        assertEquals(20, sim.state.ammoLeft)
        assertFalse(sim.state.reloading)
    }

    // ------------------------------------------------------------------ damage / kill / waves

    @Test fun mk17ThreeHitsKillAwardScoreAndRemoveDrone() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 21L))
        val tickCam = cameraAt()
        sim.startRun(tickCam)
        val targetId = sim.state.drones.first().id
        var hits = 0
        var lastOutcome: FireOutcome? = null
        var guard = 0
        while (guard++ < 12) {
            val target = sim.state.drones.firstOrNull { it.id == targetId } ?: break
            assertTrue("weapon should be ready for hit ${hits + 1}", sim.state.canFire)
            val out = sim.fire(lookingAt(target.position))
            lastOutcome = out
            assertTrue(out.fired)
            assertTrue(out.hit)
            hits++
            if (out.killed) break
            assertFalse(out.killed)
            assertEquals(0, out.scoreGain)
            advance(sim, 450L, tickCam)
        }
        assertEquals(3, hits)
        val lethal = lastOutcome!!
        assertTrue(lethal.killed)
        assertFalse("two drones remain in wave 1", lethal.waveCleared)
        assertEquals(100, lethal.scoreGain)
        val s = sim.state
        assertEquals(2, s.drones.size)
        assertTrue(s.drones.none { it.id == targetId })
        assertEquals(1, s.kills)
        assertEquals(1, s.waveKills)
        assertEquals(100, s.score)
        assertEquals(3, s.shotsFired)
        assertEquals(3, s.shotsHit)
        assertEquals(mk17.magSize - 3, s.ammoLeft)
        assertEquals(DroneSoloPhase.PLAYING, s.phase)
        val marker = s.lastHit!!
        assertTrue(marker.killed)
        assertEquals(100, marker.scoreGain)
        assertEquals(targetId, marker.droneId)
        // Every hit stays in recentHits for overlapping markers/bursts, then ages out.
        assertEquals(3, s.recentHits.size)
        assertEquals(listOf(false, false, true), s.recentHits.map { it.killed })
        advance(sim, 1_200L, tickCam)
        assertTrue("expired hit effects should be pruned", sim.state.recentHits.isEmpty())
    }

    @Test fun killingLastDroneClearsWaveHealsTenAndStartsNextWaveAfterIntermission() {
        val sim = DroneSoloSim(DroneSoloConfig(oneShot, seed = 5L))
        val cam = cameraAt()
        sim.startRun(cam)
        // Let the drones land a couple of hits so the +10 wave-clear heal is observable.
        var guard = 0
        while (sim.state.health > 85 && guard++ < 2000) advance(sim, 16L, cam)
        val hpBeforeClear = sim.state.health
        assertTrue("expected damage before clear, hp=$hpBeforeClear", hpBeforeClear in 60..90)

        var cleared: FireOutcome? = null
        var clearHpBefore = hpBeforeClear
        guard = 0
        while (sim.state.phase == DroneSoloPhase.PLAYING && guard++ < 100) {
            val s = sim.state
            val target = s.drones.firstOrNull() ?: continue
            if (s.canFire) {
                val isLast = s.hostilesLeft == 1
                val hpNow = s.health
                val out = sim.fire(lookingAt(target.position))
                if (out.waveCleared) {
                    cleared = out
                    clearHpBefore = hpNow
                    break
                }
            }
            advance(sim, 11L, cam)
        }
        assertNotNull(cleared)
        val clearedOutcome = cleared ?: error("wave never cleared")
        assertTrue(clearedOutcome.killed)
        assertTrue(clearedOutcome.waveCleared)
        assertEquals(100 + 250, clearedOutcome.scoreGain)
        var s = sim.state
        assertEquals(DroneSoloPhase.INTERMISSION, s.phase)
        assertEquals(DroneBannerKind.WAVE_CLEAR, s.bannerKind)
        assertEquals(s.simTimeMs, s.bannerAtMs)
        assertEquals(250, s.lastWaveBonus)
        assertEquals(min(100, clearHpBefore + DroneSoloSim.WAVE_CLEAR_HEAL), s.health)
        assertEquals(clearHpBefore + 10, s.health) // 84 + 10 = 94, not clamped
        assertEquals(3, s.kills)
        assertEquals(3, s.waveKills)
        assertEquals(3, s.shotsFired)
        assertEquals(3, s.shotsHit)
        assertEquals(550, s.score)
        assertEquals(DroneSoloSim.INTERMISSION_MS, s.intermissionRemainingMs)
        assertTrue(s.drones.isEmpty())
        assertFalse("cannot shoot during intermission", sim.fire(cam).fired)
        assertEquals(3, sim.state.shotsFired)

        advance(sim, 1100L, cam)
        s = sim.state
        assertEquals(DroneSoloPhase.INTERMISSION, s.phase)
        assertEquals(1100L, s.intermissionRemainingMs)
        assertEquals(1, s.wave)

        advance(sim, 1100L, cam)
        s = sim.state
        assertEquals(DroneSoloPhase.PLAYING, s.phase)
        assertEquals(2, s.wave)
        assertEquals(4, s.waveTotal)
        assertEquals(4, s.drones.size)
        assertEquals(0, s.waveRemainingToSpawn)
        assertEquals(DroneSoloSim.droneHp(2), s.drones.first().hp)
        assertEquals(84, s.drones.first().hp)
        assertEquals(0, s.waveKills)
        assertEquals(0, s.lastWaveBonus)
        assertEquals(DroneBannerKind.WAVE_START, s.bannerKind)
        assertEquals(s.simTimeMs, s.bannerAtMs)
        assertEquals(550, s.score)
        assertEquals(94, s.health)
        assertEquals(0L, s.intermissionRemainingMs)
        assertTrue(s.canFire)

        // Wave 2 spawns still respect the forward envelope.
        val fwd = cam.pose.forward.horizontalForward()
        val right = fwd.cross(Vec3.UP).normalized()
        for (d in s.drones) {
            val delta = d.anchor - cam.pose.position
            val yaw = Math.toDegrees(atan2(delta.dot(right).toDouble(), delta.dot(fwd).toDouble())).toFloat()
            assertTrue(delta.length() in 2.4f..5.0f)
            assertTrue(abs(yaw) <= 35f)
            assertTrue(abs(delta.y) <= 1.2f)
        }
    }

    @Test fun wavesScaleByOneDroneCapAliveAtSevenAndReinforceWhenTotalExceedsSeven() {
        val sim = DroneSoloSim(DroneSoloConfig(oneShot, seed = 99L))
        val cam = cameraAt()
        sim.startRun(cam)
        var totalKills = 0
        var expectedScore = 0
        for (wave in 1..6) {
            var s = sim.state
            assertEquals("wave $wave phase", DroneSoloPhase.PLAYING, s.phase)
            assertEquals(wave, s.wave)
            assertEquals(2 + wave, s.waveTotal)
            assertEquals(min(2 + wave, DroneSoloSim.MAX_ALIVE), s.drones.size)
            assertEquals((2 + wave - DroneSoloSim.MAX_ALIVE).coerceAtLeast(0), s.waveRemainingToSpawn)
            assertEquals(DroneSoloSim.droneHp(wave), s.drones.first().hp)
            assertEquals(DroneSoloSim.droneHp(wave), s.drones.first().maxHp)
            assertEquals(60 + 12 * wave, s.drones.first().hp)

            var guard = 0
            var sawReinforcement = false
            var prevIds = s.drones.map { it.id }.toSet()
            while (sim.state.phase == DroneSoloPhase.PLAYING && guard++ < 80) {
                s = sim.state
                assertTrue("alive cap exceeded", s.drones.size <= 7)
                val ids = s.drones.map { it.id }.toSet()
                if (ids.any { it !in prevIds } && wave > 5) sawReinforcement = true
                prevIds = ids
                val target = s.drones.firstOrNull()
                if (target != null && s.canFire) {
                    val out = sim.fire(lookingAt(target.position))
                    assertTrue(out.fired && out.hit && out.killed)
                    totalKills++
                }
                advance(sim, 11L, cam)
            }
            assertTrue("wave $wave did not clear", guard < 80)
            if (wave > 5) assertTrue("wave $wave should reinforce after a slot frees", sawReinforcement)
            s = sim.state
            assertEquals(DroneSoloPhase.INTERMISSION, s.phase)
            assertEquals("kills this wave", 2 + wave, s.waveKills)
            assertEquals(totalKills, s.kills)
            assertEquals(DroneSoloSim.START_HEALTH, s.health) // cleared fast; no drone attack landed
            expectedScore += DroneSoloSim.killScore(wave) * (2 + wave) + DroneSoloSim.waveClearBonus(wave)
            assertEquals("score after wave $wave", expectedScore, s.score)
            if (wave < 6) advance(sim, DroneSoloSim.INTERMISSION_MS, cam, chunkMs = 275L)
        }
        assertEquals(3 + 4 + 5 + 6 + 7 + 8, totalKills)
        assertEquals(33, sim.state.kills)
        assertEquals(18550, sim.state.score)
        assertEquals(6, sim.state.wave)
        assertEquals(8, sim.state.waveKills)
        assertEquals(DroneSoloSim.waveClearBonus(6), sim.state.lastWaveBonus)
    }

    // ------------------------------------------------------------------ attacks / health / end

    @Test fun droneAttacksAreTelegraphedThenDealDeterministicDamageAndZeroHealthEndsRun() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 31L))
        val cam = cameraAt()
        sim.startRun(cam)

        // No attacks before the initial delay.
        advance(sim, 5500L, cam)
        assertEquals(100, sim.state.health)
        assertTrue(sim.state.drones.none { it.attacking })

        // First windup begins: health must still be full while the red telegraph is showing.
        advance(sim, 160L, cam) // t = 5660 > 5600
        var s = sim.state
        val attacking = s.drones.filter { it.attacking }
        assertEquals(1, attacking.size)
        assertEquals(100, s.health)
        val d = attacking.first()
        assertEquals(950L, d.windupEndMs - d.windupStartMs)
        assertTrue(d.attackProgress in 0f..0.2f)
        val windupEnd = d.windupEndMs
        val windupStart = d.windupStartMs
        assertEquals(Long.MIN_VALUE, s.lastDamageAtMs)
        assertTrue(s.lastDamageAtMs == Long.MIN_VALUE)

        // Advancing fewer than the remaining windup ms deals no damage.
        advance(sim, 700L, cam) // t = 6360 < 6550
        assertEquals(100, sim.state.health)
        assertEquals(DroneSoloSim.attackDamage(1), 8)
        assertEquals(8, DroneSoloSim.attackDamage(1))

        // Once the windup completes, exactly 8 damage lands.
        advance(sim, 300L, cam) // t = 6660 > 6550
        s = sim.state
        assertEquals(92, s.health)
        assertEquals(8, s.lastDamageAmount)
        assertTrue(s.lastDamageAtMs in windupEnd..6660L)
        assertTrue(s.lastDamageAtMs >= windupStart + 950L)
        assertTrue("only the first windup should have landed", s.drones.none { it.attacking && it.windupStartMs == windupStart })

        // Stop shooting: the player is eventually eliminated.
        var guard = 0
        while (sim.state.phase == DroneSoloPhase.PLAYING && guard++ < 5000) advance(sim, 16L, cam)
        assertTrue("player should die within 80 s", guard < 5000)
        s = sim.state
        assertEquals(DroneSoloPhase.ENDED, s.phase)
        assertEquals(0, s.health)
        assertEquals(8, s.lastDamageAmount)
        assertTrue(s.endedAtMs in 1..s.simTimeMs)
        assertTrue(s.drones.none { it.attacking })
        val endTime = s.simTimeMs
        val endedAt = s.endedAtMs

        // Ended is terminal for shots and further ticks.
        val shot = sim.fire(cam)
        assertFalse(shot.fired)
        assertFalse(shot.dryFire)
        advance(sim, 1000L, cam)
        assertEquals(0, sim.state.health)
        assertEquals(endTime, sim.state.simTimeMs)
        assertEquals(endedAt, sim.state.endedAtMs)
        assertEquals(0, sim.state.shotsFired)
    }

    @Test fun readOnlyGuardsAimingAndReset() {
        val sim = DroneSoloSim(DroneSoloConfig(mk17, seed = 2L))
        val cam = cameraAt()
        // READY: nothing works yet.
        assertEquals(DroneSoloPhase.READY, sim.state.phase)
        assertEquals(mk17.magSize, sim.state.ammoLeft)
        assertFalse(sim.fire(cam).fired)
        assertFalse(sim.reload())
        sim.setAiming(true)
        assertFalse(sim.state.aiming)

        sim.startRun(cam)
        sim.setAiming(true)
        assertTrue(sim.state.aiming)
        assertEquals(1, sim.state.wave)
        sim.setAiming(false)
        assertFalse(sim.state.aiming)

        // Clearing and restarting returns to READY with fresh stats and full ammo.
        sim.fire(lookingAt(sim.state.drones.first().position))
        advance(sim, 100L, cam)
        sim.reset()
        val s = sim.state
        assertEquals(DroneSoloPhase.READY, s.phase)
        assertEquals(0, s.shotsFired)
        assertEquals(0, s.shotsHit)
        assertEquals(0, s.kills)
        assertEquals(0, s.score)
        assertEquals(DroneSoloSim.START_HEALTH, s.health)
        assertEquals(mk17.magSize, s.ammoLeft)
        assertFalse(s.reloading)
        assertTrue(s.drones.isEmpty())
        assertNull(s.lastHit)
        sim.setAiming(true)
        assertFalse("cannot aim from READY", sim.state.aiming)
    }

    // ------------------------------------------------------------------ determinism

    @Test fun sameSeedIsDeterministicAndDifferentSeedChangesSpawns() {
        val config = DroneSoloConfig(mk17, seed = 4242L)
        val a = DroneSoloSim(config)
        val b = DroneSoloSim(config)
        val startCam = cameraAt()
        a.startRun(startCam)
        b.startRun(startCam)
        assertEquals(a.state, b.state)
        assertTrue(a.state.drones.isNotEmpty())

        val tickCam = cameraAt(yawDeg = 2.5f, pitchDeg = 1f)
        advance(a, 1200L, tickCam)
        advance(b, 1200L, tickCam)
        assertEquals(a.state, b.state)

        val target = a.state.drones.first()
        val aim = CameraModel(Pose.lookingAt(startPos, target.position), intr)
        val outA = a.fire(aim)
        val outB = b.fire(aim)
        assertEquals(outA, outB)
        assertEquals(a.state, b.state)

        // A different seed changes anchors for the same starting camera.
        val c = DroneSoloSim(DroneSoloConfig(mk17, seed = 4243L))
        c.startRun(startCam)
        assertNotEquals(a.state.drones.map { it.anchor }, c.state.drones.map { it.anchor })
    }
}
