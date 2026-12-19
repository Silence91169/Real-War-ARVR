package com.realwar.core

import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.shared.SharedFrameEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

/** No-print alignment (stand on a spot, aim at a wall mark, tap ALIGN) and poster axes. */
class WallAlignTest {
    private fun near(a: Vec3, b: Vec3, tol: Float = 0.02f) =
        assertTrue("expected $b got $a", (a - b).length() < tol)

    private fun est() = SharedFrameEstimator(SharedFrameEstimator.defaultAnchors())

    @Test fun alignedPlayerIsInFrontOfTheWallFacingIt() {
        val e = est()
        // Phone in AR world at (2, 1.6, -3), facing AR -X (yaw +90 deg), tilted down 20 deg.
        val cam = Pose(Vec3(2f, 1.6f, -3f), Quat.fromYawPitch((PI / 2).toFloat(), (-20 * PI / 180).toFloat()))
        assertNotNull(e.alignFromStandingPose(cam, 1L))
        val shared = e.arToShared(cam)!!
        near(shared.position, Vec3(0f, 0f, SharedFrameEstimator.WALL_ALIGN_DISTANCE_M))
        // Facing the wall = shared -Z, pitch kept.
        val f = shared.forward
        assertTrue(f.z < -0.9f && abs(f.x) < 0.02f)
        // Gravity stays up.
        near(e.arToShared(Pose(Vec3(2f, 2.6f, -3f), Quat.IDENTITY))!!.position - shared.position, Vec3(0f, 1f, 0f))
    }

    @Test fun twoPhonesAlignedFromTheSameSpotAgreeOnAFriendsPosition() {
        // Phone A and phone B have different private AR worlds (B's is rotated 73 deg and shifted).
        val aWorldFromB = Pose(Vec3(5f, -0.2f, 1f), Quat.fromYaw(1.27f))
        val spotInA = Pose(Vec3(0.5f, 1.5f, 0.3f), Quat.fromYaw(0.4f))
        val spotInB = aWorldFromB.inverse() * spotInA
        val a = est().apply { alignFromStandingPose(spotInA, 1L) }
        val b = est().apply { alignFromStandingPose(spotInB, 1L) }
        // A friend somewhere in the room, expressed in each phone's own AR world.
        val friendInA = Pose(Vec3(-1f, 1.4f, 2.5f), Quat.IDENTITY)
        val friendInB = aWorldFromB.inverse() * friendInA
        near(a.arToShared(friendInA)!!.position, b.arToShared(friendInB)!!.position)
    }

    @Test fun pointingStraightDownIsRejected() {
        val down = Pose(Vec3.ZERO, Quat.fromPitch((-PI / 2).toFloat()))
        assertNull(est().alignFromStandingPose(down, 1L))
    }

    @Test fun reAlignCountsAsResync() {
        val e = est()
        e.alignFromStandingPose(Pose(Vec3.ZERO, Quat.IDENTITY), 1L)
        val ev = e.alignFromStandingPose(Pose(Vec3(0.1f, 0f, 0f), Quat.IDENTITY), 2L)!!
        assertEquals(1, e.resyncCount)
        assertTrue(ev.correctionMeters in 0.09f..0.11f)
    }

    @Test fun arcoreImagePoseBecomesYUpPosterFrame() {
        // ARCore image on a wall facing AR +Z: image normal (+Y_img) = AR +Z, image bottom (+Z_img) = AR -Y.
        // Rotation taking img axes to AR: X->X, Y->Z, Z->-Y  == +90 deg about X.
        val img = Pose(Vec3(0f, 1.5f, 0f), Quat.fromAxisAngle(Vec3.RIGHT, (PI / 2).toFloat()))
        val poster = img * Pose(Vec3.ZERO, SharedFrameEstimator.ARCORE_IMAGE_TO_POSTER)
        near(poster.up, Vec3(0f, 1f, 0f))
        near(poster.rotation.rotate(Vec3(0f, 0f, 1f)), Vec3(0f, 0f, 1f))
    }
}
