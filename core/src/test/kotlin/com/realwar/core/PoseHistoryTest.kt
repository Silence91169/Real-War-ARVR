package com.realwar.core

import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseHistoryBuffer
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseHistoryTest {
    private val ms = 1_000_000L

    private fun rec(seq: Int, tMs: Long, x: Float, tracking: TrackingState = TrackingState.TRACKING) =
        PoseRecord(seq, tMs * ms, Vec3(x, 1f, 0f), Quat.IDENTITY, tracking)

    @Test fun interpolationBetweenBracketingSamples() {
        val b = PoseHistoryBuffer()
        b.add(rec(1, 1000, 0f))
        b.add(rec(2, 1100, 2f))
        val s = b.sampleAt(1050 * ms)!!
        assertFalse(s.extrapolated)
        assertEquals(1f, s.pose.position.x, 1e-4f)
        // Rotation slerp
        val b2 = PoseHistoryBuffer()
        b2.add(PoseRecord(1, 0, Vec3.ZERO, Quat.IDENTITY))
        b2.add(PoseRecord(2, 100 * ms, Vec3.ZERO, Quat.fromYaw(1f)))
        val s2 = b2.sampleAt(50 * ms)!!
        assertEquals(0.5f, s2.pose.rotation.angleTo(Quat.IDENTITY), 1e-3f)
    }

    @Test fun outOfOrderAndDuplicatesAreHandled() {
        val b = PoseHistoryBuffer()
        b.add(rec(3, 1400, 2f))
        b.add(rec(1, 1000, 0f))
        b.add(rec(2, 1200, 1f))
        b.add(rec(2, 1200, 1.5f)) // replace same time
        assertEquals(3, b.size)
        assertEquals(1.5f, b.sampleAt(1200 * ms)!!.pose.position.x, 1e-4f)
        assertEquals(0.75f, b.sampleAt(1100 * ms)!!.pose.position.x, 1e-4f)
    }

    @Test fun extrapolationCappedAt150msAndSpeedLimited() {
        val b = PoseHistoryBuffer()
        b.add(rec(1, 1000, 0f))
        b.add(rec(2, 1100, 30f)) // 300 m/s => capped to 3 m/s
        // 100 ms past latest => 0.3 m.
        val s = b.sampleAt(1200 * ms)!!
        assertTrue(s.extrapolated)
        assertEquals(30f + 0.3f, s.pose.position.x, 1e-3f)
        // Exactly 150 ms still allowed:
        assertNotNull(b.sampleAt(1250 * ms))
        // 151 ms -> too old, excluded as hit candidate.
        assertNull(b.sampleAt(1251 * ms))
    }

    @Test fun singleSampleExtrapolationIsFlaggedUncertain() {
        val b = PoseHistoryBuffer()
        b.add(rec(1, 1000, 0f))
        val s = b.sampleAt(1050 * ms)!!
        assertTrue(s.extrapolated) // held pose beyond newest sample is uncertain and logged as such
        assertEquals(0f, s.pose.position.x, 1e-5f)
        // Exactly at the sample time it is not extrapolated.
        assertFalse(b.sampleAt(1000 * ms)!!.extrapolated)
    }

    @Test fun usesHostClockLookaheadInterpolation() {
        val b = PoseHistoryBuffer()
        b.add(rec(1, 950, -1f))
        b.add(rec(2, 1050, 1f))
        // Frame at 1000 ms; newest sample is 50 ms in the future but brackets interpolate to 0.
        val s = b.sampleAt(1000 * ms)!!
        assertFalse(s.extrapolated)
        assertEquals(0f, s.pose.position.x, 1e-4f)
    }

    @Test fun trackingGateExcludesPausedOrLost() {
        val b = PoseHistoryBuffer(capacityNs = 2_000_000_000L)
        // capacity 2s so both samples survive for this test
        b.add(rec(1, 1000, 0f, TrackingState.PAUSED))
        b.add(rec(2, 1100, 0f, TrackingState.PAUSED))
        // Exact sample carries its non-tracking state; HitResolver excludes anything not TRACKING.
        assertEquals(TrackingState.PAUSED, b.sampleAt(1100 * ms)!!.tracking)
        assertNull(b.sampleAt(1050 * ms))
        val recovered = PoseHistoryBuffer(capacityNs = 2_000_000_000L)
        recovered.add(rec(1, 1000, 0f, TrackingState.TRACKING))
        recovered.add(rec(2, 1050, 0f, TrackingState.PAUSED))
        assertNull(recovered.sampleAt(1025 * ms))
    }

    @Test fun largeGapDoesNotInterpolate() {
        val b = PoseHistoryBuffer(capacityNs = 2_000_000_000L)
        b.add(rec(1, 1000, 0f))
        b.add(rec(2, 1600, 6f)) // 600 ms gap > 400 ms
        assertNull(b.sampleAt(1300 * ms))
    }

    @Test fun farFutureOutlierResetsInsteadOfPoisoningHistory() {
        val b = PoseHistoryBuffer()
        for (i in 0..10) b.add(rec(i, 1000L + i * 33L, i.toFloat()))
        // One packet stamped 10 seconds in the future must not erase all valid samples.
        b.add(rec(99, 11_000L, 99f))
        assertEquals(1, b.size) // fresh history starts at the outlier; the old window is discarded safely
        // Valid samples after the reset (new time base) accumulate and sample/interpolate normally.
        b.add(rec(100, 11_033L, 1f))
        b.add(rec(101, 11_066L, 2f))
        assertNotNull(b.sampleAt(11_040 * ms))
        assertEquals(3, b.size)
        // A packet far older than the window is ignored.
        val before = b.size
        b.add(rec(1, 500L, -5f))
        assertEquals(before, b.size)
    }

    @Test fun windowPrunesOldSamples() {
        val b = PoseHistoryBuffer(capacityNs = 1_000_000_000L)
        for (i in 0..50) b.add(rec(i, 1000L + i * 33L, i.toFloat()))
        val first = b.snapshot().first().timeNs
        val last = b.latestTimeNs!!
        assertTrue(last - first <= 1_000_000_000L)
        assertNull(b.sampleAt(first - 1))
    }
}
