package com.realwar.app

import com.realwar.app.combat.MuzzleTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MuzzleTrackerTest {
    private val identity = DoubleArray(16).also { it[0] = 1.0; it[5] = 1.0; it[10] = 1.0; it[15] = 1.0 }

    /** Simple perspective (column-major): x' = x, y' = y, w = -z. */
    private val persp = DoubleArray(16).also { it[0] = 1.0; it[5] = 1.0; it[10] = -1.0; it[11] = -1.0; it[14] = -0.1 }

    @Test fun projectsCentreAndCorners() {
        val c = MuzzleTracker.project(identity, persp, 0.0, 0.0, -2.0)!!
        assertEquals(0.5f, c.first, 1e-5f); assertEquals(0.5f, c.second, 1e-5f)
        val tr = MuzzleTracker.project(identity, persp, 2.0, 2.0, -2.0)!!
        assertEquals(1f, tr.first, 1e-5f); assertEquals(0f, tr.second, 1e-5f) // up = top of screen
    }

    @Test fun behindCameraIsRejected() {
        assertNull(MuzzleTracker.project(identity, persp, 0.0, 0.0, 2.0))
    }

    @Test fun staleOrClearedFallsBack() {
        MuzzleTracker.report(0.3f, 0.7f, nowMs = 1000)
        assertEquals(0.3f to 0.7f, MuzzleTracker.resolve(0.6f, 0.8f, nowMs = 1100))
        assertEquals(0.6f to 0.8f, MuzzleTracker.resolve(0.6f, 0.8f, nowMs = 2000))
        MuzzleTracker.report(0.3f, 0.7f, nowMs = 3000)
        MuzzleTracker.clear()
        assertEquals(0.6f to 0.8f, MuzzleTracker.resolve(0.6f, 0.8f, nowMs = 3010))
    }
}
