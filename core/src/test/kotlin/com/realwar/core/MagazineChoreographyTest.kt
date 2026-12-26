package com.realwar.core

import com.realwar.core.combat.MagazineChoreography
import com.realwar.core.combat.ReloadAction
import com.realwar.core.combat.ReloadStage
import com.realwar.core.combat.ReloadTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagazineChoreographyTest {
    private fun frac(a: ReloadAction, s: ReloadStage) = ReloadTimeline.fractions(a, false).first { it.second == s }.first

    @Test fun seatedOutsideReload() {
        for (p in listOf(-1f, 0f, 1f, 2f)) assertEquals(MagazineChoreography.Pose(0f, true), MagazineChoreography.pose(ReloadAction.MAGAZINE, p))
    }

    @Test fun leavesAtMagOutAndSeatsAtMagIn() {
        for (a in listOf(ReloadAction.MAGAZINE, ReloadAction.BOX_MAGAZINE)) {
            val out = frac(a, ReloadStage.MAG_OUT)
            val inn = frac(a, ReloadStage.MAG_IN)
            assertTrue(MagazineChoreography.pose(a, out).drop > 0f)
            assertFalse(MagazineChoreography.pose(a, (out + inn) / 2f).visible)
            assertTrue(MagazineChoreography.pose(a, inn - 0.01f).drop in 0f..0.2f)
            assertEquals(0f, MagazineChoreography.pose(a, inn).drop, 0f)
            assertTrue(MagazineChoreography.pose(a, inn).visible)
        }
    }

    @Test fun dropIsContinuousAndBounded() {
        var prev = 0f
        var p = 0f
        while (p <= 1f) {
            val pose = MagazineChoreography.pose(ReloadAction.MAGAZINE, p)
            assertTrue(pose.drop in 0f..1f)
            if (pose.visible) assertTrue("jump at $p", kotlin.math.abs(pose.drop - prev) < 0.15f)
            prev = pose.drop
            p += 0.002f
        }
    }

    @Test fun shotgunAndRevolverDoNotMoveAMagazine() {
        for (p in listOf(0.2f, 0.5f)) {
            assertEquals(0f, MagazineChoreography.pose(ReloadAction.TUBE_SHELLS, p).drop, 0f)
            assertEquals(0f, MagazineChoreography.pose(ReloadAction.REVOLVER_CYLINDER, p).drop, 0f)
        }
    }
}
