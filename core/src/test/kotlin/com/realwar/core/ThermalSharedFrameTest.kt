package com.realwar.core

import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.shared.PosterAnchor
import com.realwar.core.shared.SharedFrameEstimator
import com.realwar.core.thermal.ThermalGovernor
import com.realwar.core.thermal.ThermalLevel
import com.realwar.core.thermal.ThermalSnapshot
import com.realwar.core.thermal.ThermalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ThermalSharedFrameTest {
    @Test fun governorStepsDownAndUpWithHysteresis() {
        val g = ThermalGovernor()
        assertEquals(ThermalLevel.NORMAL, g.level)
        assertEquals(10, g.decision.detectorHz); assertEquals(960, g.decision.detectorCropSide)

        // One warm reading isn't enough (needs 2 consecutive).
        g.update(ThermalSnapshot(ThermalStatus.MODERATE, 0.72f))
        assertEquals(ThermalLevel.NORMAL, g.level)
        val warm = g.update(ThermalSnapshot(ThermalStatus.MODERATE, 0.72f))
        assertEquals(ThermalLevel.WARM, warm.level)
        assertTrue(warm.cooling); assertEquals("COOLING", warm.label)
        assertEquals(5, warm.detectorHz); assertEquals(640, warm.detectorCropSide); assertEquals(2, warm.depthSampleEveryN); assertEquals(30, warm.poseRateHz)

        // Severe / high headroom steps straight to CRITICAL.
        val critical = g.update(ThermalSnapshot(ThermalStatus.SEVERE, 0.95f))
        assertEquals(ThermalLevel.CRITICAL, critical.level)
        assertEquals("THERMAL LIMIT", critical.label)
        assertEquals(3, critical.detectorHz); assertEquals(480, critical.detectorCropSide); assertEquals(4, critical.depthSampleEveryN); assertEquals(20, critical.poseRateHz)

        // Recovery requires 3 consecutive cool readings.
        g.update(ThermalSnapshot(ThermalStatus.NONE, 0.2f))
        assertEquals(ThermalLevel.CRITICAL, g.level)
        g.update(ThermalSnapshot(ThermalStatus.NONE, 0.2f))
        assertEquals(ThermalLevel.CRITICAL, g.level)
        val cooledOnce = g.update(ThermalSnapshot(ThermalStatus.NONE, 0.2f))
        assertEquals(ThermalLevel.WARM, cooledOnce.level) // one level at a time
        g.update(ThermalSnapshot(ThermalStatus.NONE, 0.2f)); g.update(ThermalSnapshot(ThermalStatus.NONE, 0.2f))
        val normal = g.update(ThermalSnapshot(ThermalStatus.NONE, 0.2f))
        assertEquals(ThermalLevel.NORMAL, normal.level)
        assertFalse(normal.cooling)
    }

    @Test fun unknownOrUnsupportedHeadroomIsTolerated() {
        val g = ThermalGovernor()
        val d = g.update(ThermalSnapshot(ThermalStatus.UNKNOWN, Float.NaN))
        assertEquals(ThermalLevel.NORMAL, d.level)
        assertTrue(d.reason.contains("N/A"))
        val d2 = g.update(ThermalSnapshot(ThermalStatus.LIGHT, null))
        assertEquals(ThermalLevel.NORMAL, d2.level)
    }

    @Test fun primaryPosterCalibrationAndTransformRoundTrip() {
        val est = SharedFrameEstimator(SharedFrameEstimator.defaultAnchors())
        assertFalse(est.isCalibrated)
        assertNull(est.arToShared(Pose.IDENTITY))
        // Primary poster seen in AR at p=(2,1,-3), yaw 30deg.
        val imagePose = Pose(Vec3(2f, 1f, -3f), Quat.fromYaw((PI / 6).toFloat()))
        val ev = est.observe("poster_main", imagePose, 1_000_000L)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.INITIAL_SNAP, ev.kind)
        assertTrue(est.isCalibrated)
        // Poster's pose in shared frame is identity.
        val sharedPoster = est.arToShared(imagePose)!!
        assertEquals(0f, sharedPoster.position.length(), 1e-4f)
        assertEquals(0f, sharedPoster.rotation.angleTo(Quat.IDENTITY), 1e-4f)
        // Round trip a camera pose.
        val arCam = Pose(Vec3(2.5f, 1.4f, 0.5f), Quat.fromYaw(0.2f))
        val shared = est.arToShared(arCam)!!
        val back = est.sharedToAr(shared)!!
        assertEquals(0f, (back.position - arCam.position).length(), 1e-3f)
        // Same poster observation is now UNCHANGED.
        val again = est.observe("poster_main", imagePose, 2_000_000_000L)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.UNCHANGED, again.kind)
    }

    @Test fun farPosterAnchorProducesSameSharedFrameAsPrimary() {
        val est = SharedFrameEstimator(SharedFrameEstimator.defaultAnchors(8f))
        // Define a true shared frame: AR world == shared world for simplicity.
        val primaryInAr = Pose.IDENTITY
        // Far poster is at (0,0,-8) facing +Z, which equals its preset sharedPose.
        val farInAr = Pose(Vec3(0f, 0f, -8f), Quat.IDENTITY)
        est.observe("poster_main", primaryInAr, 0L)
        val before = est.currentTransform()!!
        val ev = est.observe("poster_far", farInAr, 1_000_000_000L, resync = true)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.RESYNC_SNAP, ev.kind)
        assertEquals(before.position.length(), ev.worldFromAr.position.length(), 1e-4f)
        assertEquals(0f, ev.worldFromAr.rotation.angleTo(Quat.IDENTITY), 1e-4f)
        assertEquals(1, est.resyncCount)
    }

    @Test fun driftedRescanCorrectsFrameAndSmoothingConverges() {
        val est = SharedFrameEstimator(SharedFrameEstimator.defaultAnchors(), smoothFactor = 0.5f, minSmoothIntervalNs = 0L)
        est.observe("poster_main", Pose(Vec3.ZERO, Quat.IDENTITY), 0L)
        // AR world drifted: the poster now appears 0.2 m away and rotated 2 degrees.
        val drifted = Pose(Vec3(0.2f, 0f, 0f), Quat.fromYaw(Math.toRadians(2.0).toFloat()))
        var ev = est.observe("poster_main", drifted, 1_000_000_000L)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.SMOOTHED, ev.kind)
        assertEquals(0.2f, ev.correctionMeters, 1e-3f)
        assertTrue(ev.correctionDegrees in 1.9f..2.1f)
        // Repeated observations converge to the corrected transform (which is the inverse of the drifted poster pose).
        val corrected = drifted.inverse()
        repeat(12) { i -> ev = est.observe("poster_main", drifted, 2_000_000_000L + i * 1_000_000L)!! }
        assertTrue((ev.worldFromAr.position - corrected.position).length() < 0.01f)
        assertTrue(ev.worldFromAr.rotation.angleTo(corrected.rotation) < 0.01f)
        // Explicit resync snaps immediately.
        val snap = est.observe("poster_main", drifted, 3_000_000_000L, resync = true)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.RESYNC_SNAP, snap.kind)
        assertTrue((snap.worldFromAr.position - corrected.position).length() < 1e-4f)
        assertTrue(snap.worldFromAr.rotation.angleTo(corrected.rotation) < 1e-4f)
    }

    @Test fun hugeAutomaticPosterOutlierIsRejectedUnlessResync() {
        val est = SharedFrameEstimator(SharedFrameEstimator.defaultAnchors())
        est.observe("poster_main", Pose.IDENTITY, 0L)
        val before = est.currentTransform()!!
        // A false poster detection 2.5 m away would yank the shared frame for everyone; reject it.
        val outlier = Pose(Vec3(2.5f, 0f, 0f), Quat.IDENTITY)
        val ev = est.observe("poster_main", outlier, 1_000_000_000L)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.REJECTED, ev.kind)
        assertEquals(0f, (est.currentTransform()!!.position - before.position).length(), 1e-6f)
        // Explicit user RE-SYNC still snaps (e.g. arena re-anchoring).
        val snap = est.observe("poster_main", outlier, 1_200_000_000L, resync = true)!!
        assertEquals(com.realwar.core.shared.SharedFrameEvent.Kind.RESYNC_SNAP, snap.kind)
    }

    @Test fun unknownPosterNameIgnored() {
        val est = SharedFrameEstimator(listOf(PosterAnchor("poster_main", 0.297f, 0.42f)))
        assertNull(est.observe("nope", Pose.IDENTITY, 0L))
        assertFalse(est.isCalibrated)
    }
}
