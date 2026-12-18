package com.realwar.core

import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.BodyModelCalibrator
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.Capsule
import com.realwar.core.math.Geometry
import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Ray
import com.realwar.core.math.RoiCrop
import com.realwar.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class MathGeometryTest {
    private val eps = 1e-4f

    @Test fun quatYawPitchDirections() {
        val f = Quat.fromYawPitch(0f, 0f).rotate(Vec3.FORWARD)
        assertEquals(0f, f.x, eps); assertEquals(0f, f.y, eps); assertEquals(-1f, f.z, eps)
        // +90deg yaw turns left: forward becomes -X.
        val left = Quat.fromYaw((PI / 2).toFloat()).rotate(Vec3.FORWARD)
        assertEquals(-1f, left.x, eps); assertEquals(0f, left.z, 0.001f)
        // +pitch looks up.
        val up = Quat.fromPitch((PI / 4).toFloat()).rotate(Vec3.FORWARD)
        assertTrue(up.y > 0.7f)
        val yaw = Pose(Vec3.ZERO, Quat.fromYaw(0.7f)).yawRadians()
        assertEquals(0.7f, yaw, 1e-3f)
    }

    @Test fun poseComposeInverseAndSlerp() {
        val a = Pose(Vec3(1f, 2f, 3f), Quat.fromYaw(0.5f))
        val b = Pose(Vec3(-2f, 0f, 5f), Quat.fromPitch(0.3f))
        val identity = a * a.inverse()
        assertEquals(0f, identity.position.length(), eps)
        assertEquals(0f, identity.rotation.angleTo(Quat.IDENTITY), eps)
        val p = Vec3(0.3f, -0.2f, -4f)
        val round = a.inverse().transformPoint(a.transformPoint(p))
        assertEquals(p.x, round.x, eps); assertEquals(p.y, round.y, eps); assertEquals(p.z, round.z, eps)
        val half = Quat.IDENTITY.slerp(Quat.fromYaw((PI / 2).toFloat()), 0.5f)
        val fwd = half.rotate(Vec3.FORWARD)
        assertEquals(-0.7071f, fwd.x, 1e-3f)
        assertEquals(-0.7071f, fwd.z, 1e-3f)
        val look = Quat.lookRotation(Vec3(1f, 0f, 0f))
        val lf = look.rotate(Vec3.FORWARD)
        assertEquals(1f, lf.x, eps)
    }

    @Test fun rayCapsuleBodyCapsAndMiss() {
        // Capsule at x=0,z=-5, standing on y=0.3, height 1.72, r=0.42.
        val cap = Capsule(Vec3(0f, 0.3f, -5f), 1.72f, 0.42f)
        val rayCenter = Ray(Vec3(0f, 1.2f, 0f), Vec3(0f, 0f, -1f))
        val t = Geometry.rayCapsuleIntersection(rayCenter, cap)
        assertNotNull(t)
        // Entry should be ~ 5 - 0.42 = 4.58 from ray origin.
        assertEquals(4.58f, t!!, 0.02f)

        // Head cap: ray at y=2.05 (top=2.02 + cap radius already included in height, so top exactly 2.02).
        // At y=2.10, 8cm above top, ray grazes if lateral 0 -> miss; at y=2.0 hits cap/cylinder.
        val rayTop = Ray(Vec3(0f, 2.0f, 0f), Vec3(0f, 0f, -1f))
        assertNotNull(Geometry.rayCapsuleIntersection(rayTop, cap))
        val rayAbove = Ray(Vec3(0f, 2.10f, 0f), Vec3(0f, 0f, -1f))
        assertNull(Geometry.rayCapsuleIntersection(rayAbove, cap))

        // Grazing ray just outside radius misses, inside hits.
        val d = 0.42f
        assertNull(Geometry.rayCapsuleIntersection(Ray(Vec3(d + 0.02f, 1.2f, 0f), Vec3(0f, 0f, -1f)), cap))
        assertNotNull(Geometry.rayCapsuleIntersection(Ray(Vec3(d - 0.02f, 1.2f, 0f), Vec3(0f, 0f, -1f)), cap))

        // Angled ray aimed at chest hits with expected parameter.
        val dir = (Vec3(0f, 1.2f, -5f) - Vec3(1f, 1.5f, 0f)).normalized()
        val angled = Ray(Vec3(1f, 1.5f, 0f), dir)
        val hit = Geometry.rayCapsuleIntersection(angled, cap)
        assertNotNull(hit)
        assertEquals(Vec3(0f, 1.2f, -5f).distanceTo(Vec3(1f, 1.5f, 0f)) - 0.42f, hit!!, 0.06f)

        // Completely sideways misses.
        assertNull(Geometry.rayCapsuleIntersection(Ray(Vec3(0f, 1.2f, 0f), Vec3(0f, 0f, 1f)), cap))
    }

    private fun Vec3.distanceTo(o: Vec3): Float = (this - o).length()

    @Test fun cameraProjectionRoundTripAndCapsuleBox() {
        val cam = TestWorld.camera()
        val center = cam.project(Vec3(0f, 1.5f, -5f))!!
        assertEquals(640f, center.x, 0.01f)
        assertEquals(360f, center.y, 0.01f)
        val above = cam.project(Vec3(0f, 2.5f, -5f))!!
        assertTrue(above.y < 360f)
        val back = cam.unprojectNormalized(0.5f, 0.5f, 5f)
        assertEquals(0f, back.x, 1e-3f); assertEquals(1.5f, back.y, 1e-3f); assertEquals(-5f, back.z, 1e-3f)

        val pose = TestWorld.targetPose(0f, -6f)
        val cap = BodyCalibration.DEFAULT.estimateCapsule(pose)
        val box = cam.projectCapsuleBox(cap)!!
        assertTrue(box.contains(0.5f, 0.5f) || (box.left < 0.5f && box.right > 0.5f && box.top < 0.55f && box.bottom > 0.45f))
        assertTrue(box.area > 0.01f)
        // Behind camera -> null.
        assertNull(cam.projectCapsuleBox(Capsule(Vec3(0f, 0f, 3f), 1.7f, 0.4f)))
    }

    @Test fun normRectIouAndCropMapping() {
        val a = NormRect(0f, 0f, 0.5f, 0.5f)
        val b = NormRect(0.25f, 0.25f, 0.75f, 0.75f)
        assertEquals(1f / 7f, a.iou(b), 1e-4f)
        assertTrue(a.contains(NormPoint(0.5f, 0.5f)))
        assertFalse(a.contains(NormPoint(0.51f, 0.5f)))

        // 1920x1080 image, square 960 crop centred => left=480, top=60.
        val crop = RoiCrop.centered(1920, 1080, 960)
        assertEquals(480, crop.left); assertEquals(60, crop.top); assertEquals(960, crop.width); assertEquals(960, crop.height)
        // Box [0.5,0.5] in crop => center of source => normalized 0.5, 0.5.
        val mapped = crop.mapBoxToSource(NormRect(0.25f, 0.25f, 0.75f, 0.75f))
        assertEquals((480 + 0.25f * 960) / 1920f, mapped.left, 1e-5f)
        assertEquals((60 + 0.25f * 960) / 1080f, mapped.top, 1e-5f)
        val cropPoint = crop.sourcePointIntoCrop(0.5f, 0.5f)
        assertEquals(0.5f, cropPoint.x, 1e-5f); assertEquals(0.5f, cropPoint.y, 1e-5f)

        // Square 960 crop scaled down to 640 input.
        val lb = com.realwar.core.vision.LetterboxTransform.forSource(960, 960, 640)
        assertEquals(640f / 960f, lb.scale, 1e-5f)
        val src = lb.inputBoxToSource(NormRect(0.1f, 0.2f, 0.6f, 0.8f), crop)
        assertEquals((480 + 0.1f * 960) / 1920f, src.left, 1e-5f)
    }

    @Test fun bodyModelEstimateAndCalibration() {
        val cal = BodyCalibration.DEFAULT
        // Phone at (1.5,1.5,0), facing -Z => body centre shifted back (+Z) 0.5 and down 0.55.
        val phone = Pose(Vec3(1.5f, 1.5f, 0f), Quat.IDENTITY)
        val cap = cal.estimateCapsule(phone)
        assertEquals(1.5f, cap.center.x, eps)
        assertEquals(0.95f, cap.center.y, eps)
        assertEquals(0.5f, cap.center.z, eps)
        assertEquals(0.95f - 0.86f, cap.base.y, eps)
        assertEquals(1.72f, cap.height, eps)

        // Calibrate from a chest point 0.7m behind phone and 0.8m below it.
        val chest = Vec3(1.5f, 0.7f, 0.7f)
        val calibrated = BodyModelCalibrator.calibrateFromChestPoint(phone, chest, cal)
        assertEquals(0.7f, calibrated.backOffsetMeters, eps)
        assertEquals(0.8f, calibrated.downOffsetMeters, eps)
        assertEquals(1.72f, calibrated.heightMeters, eps)
        // Sanity clamp.
        val wild = BodyModelCalibrator.calibrateFromChestPoint(phone, Vec3(1.5f, -20f, 50f), cal)
        assertEquals(1.2f, wild.backOffsetMeters, eps)
        assertEquals(1.2f, wild.downOffsetMeters, eps)
    }
}
