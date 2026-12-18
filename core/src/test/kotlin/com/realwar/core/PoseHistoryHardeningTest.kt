package com.realwar.core

import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseHistoryBuffer
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseHistoryHardeningTest {
    private val ms = 1_000_000L

    @Test fun longMinTimestampCannotWipeValidHistoryByOverflow() {
        val b = PoseHistoryBuffer()
        for (i in 0..10) {
            b.add(PoseRecord(i, 1_000 * ms + i * 33 * ms, Vec3(i.toFloat(), 1f, 0f), Quat.IDENTITY))
        }
        val before = b.size
        // Long.MIN_VALUE - latest overflows to a positive number in the old check and cleared the buffer.
        b.add(PoseRecord(99, Long.MIN_VALUE, Vec3(99f, 99f, 99f), Quat.IDENTITY))
        assertEquals(before, b.size)
        val sampled = b.sampleAt(1_100 * ms)
        assertNotNull(sampled)
        assertTrue(sampled!!.pose.position.x < 99f)
        // A genuine far-future timestamp still starts a fresh history.
        b.add(PoseRecord(100, Long.MAX_VALUE, Vec3.ZERO, Quat.IDENTITY))
        assertEquals(1, b.size)
    }

    @Test fun overflowingExtrapolationDeltaIsRejected() {
        val b = PoseHistoryBuffer()
        b.add(PoseRecord(1, -2_000 * ms, Vec3.ZERO, Quat.IDENTITY))
        b.add(PoseRecord(2, -1_000 * ms, Vec3(0.1f, 1f, 0f), Quat.IDENTITY))
        // timeNs - last overflows negative; must not be treated as a tiny extrapolation.
        assertNull(b.sampleAt(Long.MAX_VALUE))
    }

    @Test fun sanitizeMarksNonFiniteRecordsLostAndNormalizesValidOnes() {
        val nanPos = PoseRecord(1, 1_000L, Vec3(Float.NaN, 0f, 0f), Quat.IDENTITY, confidence = 1f)
        assertEquals(TrackingState.LOST, nanPos.sanitized().tracking)
        assertEquals(0f, nanPos.sanitized().confidence, 0f)

        val nanQuat = PoseRecord(2, 1_000L, Vec3.ZERO, Quat(0f, Float.NaN, 0f, 1f))
        assertEquals(TrackingState.LOST, nanQuat.sanitized().tracking)

        val badConf = PoseRecord(3, 1_000L, Vec3(1f, 2f, 3f), Quat(0f, 0f, 0f, 2f), confidence = Float.NaN)
        val sane = badConf.sanitized()
        assertEquals(TrackingState.TRACKING, sane.tracking)
        assertEquals(0f, sane.confidence, 0f)
        assertEquals(1f, sane.rotation.w, 1e-6f)
        assertEquals(0f, sane.rotation.x, 1e-6f)

        val b = PoseHistoryBuffer()
        // A corrupt packet must never become a hit candidate.
        b.add(nanPos)
        assertEquals(TrackingState.LOST, b.sampleAt(1_000L)!!.tracking)
    }
}
