package com.realwar.core

import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.math.RoiCrop
import com.realwar.core.vision.Detection
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.DetectorVetoStatus
import com.realwar.core.vision.DetectorVetter
import com.realwar.core.vision.Hungarian
import com.realwar.core.vision.LetterboxTransform
import com.realwar.core.vision.MaskData
import com.realwar.core.vision.NoDetectionPolicy
import com.realwar.core.vision.YoloOutputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionTest {
    @Test fun yolo26NmsFreeHeadPixelsAndNormalized() {
        val rows = 3
        val data = floatArrayOf(
            64f, 64f, 192f, 320f, 0.92f, 0f,       // person
            400f, 100f, 500f, 300f, 0.80f, 0f,     // person
            10f, 10f, 100f, 100f, 0.99f, 2f,       // car -> ignored
        )
        val parsed = YoloOutputParser.postprocess(intArrayOf(1, rows, 6), data, 640, scoreThreshold = 0.35f)
        assertEquals(2, parsed.size)
        val first = parsed.first { it.score > 0.9f }
        assertEquals(0.1f, first.box.left, 1e-4f) // 64/640
        assertEquals(0.1f, first.box.top, 1e-4f)
        assertEquals(0.3f, first.box.right, 1e-4f) // 192/640
        assertEquals(0.5f, first.box.bottom, 1e-4f)
        assertTrue(parsed.all { it.classId == 0 })

        // Normalized [0..1] end-to-end coordinates also accepted.
        val normalized = floatArrayOf(0.1f, 0.2f, 0.6f, 0.7f, 0.9f, 0f, 0f, 0f, 0f, 0f, 0f, 0.1f)
        val p2 = YoloOutputParser.postprocess(intArrayOf(1, 2, 6), normalized, 640)
        assertEquals(1, p2.size)
        assertEquals(0.1f, p2[0].box.left, 1e-4f)
        assertEquals(0.7f, p2[0].box.bottom, 1e-4f)
    }

    @Test fun yoloChannelsFirstAndAnchorsFirstHeads() {
        val anchors = 20
        val channels = 84
        // constructs [84, anchors] channels-first
        val data = FloatArray(channels * anchors)
        fun setAnchor(i: Int, cx: Float, cy: Float, w: Float, h: Float, person: Float, otherClass: Int? = null, otherScore: Float = 0f) {
            data[0 * anchors + i] = cx; data[1 * anchors + i] = cy; data[2 * anchors + i] = w; data[3 * anchors + i] = h
            data[4 * anchors + i] = person
            if (otherClass != null) data[(4 + otherClass) * anchors + i] = otherScore
        }
        setAnchor(0, 320f, 320f, 128f, 256f, 0.9f)
        setAnchor(1, 100f, 100f, 64f, 128f, 0.8f, otherClass = 2, otherScore = 0.95f)
        setAnchor(2, 500f, 300f, 100f, 200f, 0.1f)
        val parsed = YoloOutputParser.postprocess(intArrayOf(1, channels, anchors), data, 640, scoreThreshold = 0.35f)
        assertEquals(1, parsed.size)
        assertEquals(0.5f, parsed[0].box.centerX, 1e-3f)
        assertEquals(0.5f, parsed[0].box.centerY, 1e-3f)
        assertEquals(0.2f, parsed[0].box.width, 1e-4f) // 128/640
        assertEquals(0.4f, parsed[0].box.height, 1e-4f) // 256/640
    }

    @Test fun nmsSuppressesDuplicateBoxes() {
        val a = Detection(NormRect(0.1f, 0.1f, 0.5f, 0.7f), 0.9f, 0)
        val b = Detection(NormRect(0.11f, 0.11f, 0.51f, 0.71f), 0.8f, 0)
        val c = Detection(NormRect(0.6f, 0.1f, 0.9f, 0.6f), 0.7f, 0)
        val kept = YoloOutputParser.nms(listOf(a, b, c), 0.5f)
        assertEquals(2, kept.size)
        assertEquals(0.9f, kept[0].score, 1e-5f)
    }

    @Test fun letterboxMappingWithNonSquareCrop() {
        // 1280x960 full image, crop [0,0,1280,960], input 640 => scale 0.5, padY=80.
        val crop = RoiCrop(0, 0, 1280, 960, 1280, 960)
        val lb = LetterboxTransform.forSource(1280, 960, 640)
        assertEquals(0.5f, lb.scale, 1e-5f)
        assertEquals(0f, lb.padX, 1e-5f)
        assertEquals(80f, lb.padY, 1e-5f)
        // Source pixel center (640,480) -> crop px (640,480) -> input px (320, 80+240=320) => normalized (.5,.5)
        val zeroPadBox = NormRect(0.5f - 0.1f, 0.5f - 0.1f, 0.5f + 0.1f, 0.5f + 0.1f)
        val src = lb.inputBoxToSource(zeroPadBox, crop)
        // Input px x: 0.4*640=256 -> /0.5=512 -> /1280=0.4. y: 256-80=176 -> /0.5=352 -> /960=0.3667.
        assertEquals(0.4f, src.left, 1e-3f)
        assertEquals(352f / 960f, src.top, 1e-3f)
        assertEquals(0.6f, src.right, 1e-3f)
        assertEquals(608f / 960f, src.bottom, 1e-3f)

        // 1920x1080 with 960 square centre crop -> 640 input.
        val crop2 = RoiCrop.centered(1920, 1080, 960)
        val lb2 = LetterboxTransform.forSource(960, 960, 640)
        val box = lb2.inputBoxToSource(NormRect(0.25f, 0.25f, 0.75f, 0.75f), crop2)
        assertEquals((480 + 240) / 1920f, box.left, 1e-4f)
        assertEquals((60 + 240) / 1080f, box.top, 1e-4f)
    }

    @Test fun hungarianOptimalAssignment() {
        val cost = arrayOf(
            doubleArrayOf(4.0, 1.0, 3.0),
            doubleArrayOf(2.0, 0.0, 5.0),
            doubleArrayOf(3.0, 2.0, 2.0),
        )
        val a = Hungarian.solve(cost)
        // Optimal: row0->col1 (1), row1->col0 (2), row2->col2 (2) total 5.
        assertEquals(1, a[0]); assertEquals(0, a[1]); assertEquals(2, a[2])
    }

    @Test fun associationUsesBoxSizeGateSoNearBystanderDoesNotMatchFarTarget() {
        val expectedFar = NormRect(0.46f, 0.44f, 0.54f, 0.58f) // ~10% tall far player
        val nearBystander = Detection(NormRect(0.33f, 0.28f, 0.67f, 0.82f), 0.95f, 0)
        val assoc = DetectorVetter.associate(mapOf(2 to expectedFar), listOf(nearBystander), DetectorVetoPolicy())
        assertTrue(assoc.isEmpty())
        // Same-size box at the target is associated.
        val matching = Detection(NormRect(0.44f, 0.42f, 0.56f, 0.60f), 0.9f, 0)
        val assoc2 = DetectorVetter.associate(mapOf(2 to expectedFar), listOf(matching), DetectorVetoPolicy())
        assertEquals(1, assoc2.size)
        assertEquals(2, assoc2[0].playerId)
    }

    @Test fun vetoRulesConfirmBystanderNoDetectionAndLenient() {
        val targetBox = NormRect(0.44f, 0.35f, 0.56f, 0.65f)
        val aim = NormPoint(0.5f, 0.5f)
        val matching = DetectorFrame(1000, 1280, 720, listOf(Detection(targetBox.expanded(0.03f, 0.03f), 0.9f, 0)))
        val confirm = DetectorVetter.evaluate(2, mapOf(2 to targetBox), matching, aim, 8f, true, true)
        assertEquals(DetectorVetoStatus.CONFIRMED_TARGET, confirm.status)
        assertFalse(confirm.blocking)

        // Person at crosshair not matching the target -> bystander block.
        val bystanderBox = NormRect(0.3f, 0.2f, 0.7f, 0.85f)
        val bystander = DetectorFrame(1000, 1280, 720, listOf(Detection(bystanderBox, 0.95f, 0)), crop = RoiCrop.centered(1280, 720, 720))
        val blocked = DetectorVetter.evaluate(2, mapOf(2 to targetBox), bystander, aim, 12f, true, true)
        assertEquals(DetectorVetoStatus.BLOCKED_BYSTANDER, blocked.status)
        assertTrue(blocked.blocking)
        assertTrue(blocked.reason.contains("BYSTANDER"))

        // Person off the crosshair + no person at crosshair: strict under 15m, lenient at range.
        val offTarget = DetectorFrame(1000, 1280, 720, listOf(Detection(NormRect(0.05f, 0.3f, 0.2f, 0.7f), 0.9f, 0)))
        val strict = DetectorVetter.evaluate(2, mapOf(2 to targetBox), offTarget, aim, 10f, true, true)
        assertEquals(DetectorVetoStatus.BLOCKED_NO_DETECTION, strict.status)
        val lenient = DetectorVetter.evaluate(2, mapOf(2 to targetBox), offTarget, aim, 18f, true, true)
        assertEquals(DetectorVetoStatus.ALLOWED_LENIENT, lenient.status)
        assertFalse(lenient.blocking)
        // At range but low confidence -> still strict block.
        val lowConf = DetectorVetter.evaluate(2, mapOf(2 to targetBox), offTarget, aim, 18f, true, false)
        assertEquals(DetectorVetoStatus.BLOCKED_NO_DETECTION, lowConf.status)
        // Explicit policies override distance.
        val strictAt20 = DetectorVetter.evaluate(2, mapOf(2 to targetBox), offTarget, aim, 20f, true, true, DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.STRICT))
        assertEquals(DetectorVetoStatus.BLOCKED_NO_DETECTION, strictAt20.status)
        val lenientAt5 = DetectorVetter.evaluate(2, mapOf(2 to targetBox), offTarget, aim, 5f, true, true, DetectorVetoPolicy(noDetectionPolicy = NoDetectionPolicy.LENIENT))
        assertEquals(DetectorVetoStatus.ALLOWED_LENIENT, lenientAt5.status)
        // Stale/unusable frame behaves like no detection.
        val stale = DetectorVetter.evaluate(2, mapOf(2 to targetBox), matching, aim, 10f, false, true)
        assertEquals(DetectorVetoStatus.BLOCKED_NO_DETECTION, stale.status)
        assertFalse(stale.frameUsable)
    }

    @Test fun overlappingUnassociatedPersonAtCrosshairBlocksEvenWhenTargetAlsoSeen() {
        val targetBox = NormRect(0.44f, 0.35f, 0.56f, 0.65f)
        val targetDet = Detection(targetBox.expanded(0.02f, 0.02f), 0.82f, 0)
        // A much larger person overlapping the crosshair (e.g. bystander in front). Its box cannot
        // match the far target due to the size-ratio gate, so it is unassociated.
        val bystanderDet = Detection(NormRect(0.30f, 0.22f, 0.70f, 0.86f), 0.95f, 0)
        val frame = DetectorFrame(1000, 1280, 720, listOf(targetDet, bystanderDet))
        val res = DetectorVetter.evaluate(2, mapOf(2 to targetBox), frame, NormPoint(0.5f, 0.5f), 12f, true, true)
        assertEquals(DetectorVetoStatus.BLOCKED_BYSTANDER, res.status)
        assertTrue(res.blocking)
        assertTrue(res.reason.contains("OVERLAP"))
    }

    @Test fun maskTestPreferredWhenAvailable() {
        val targetBox = NormRect(0.4f, 0.3f, 0.6f, 0.7f)
        // Mask only covers the left half of the box; crosshair (0.5,0.5) is outside.
        val maskValues = FloatArray(10 * 10) { i -> if ((i % 10) < 5) 0.9f else 0.1f }
        val det = Detection(targetBox, 0.9f, 0, MaskData(10, 10, maskValues))
        val frame = DetectorFrame(1000, 1280, 720, listOf(det))
        val result = DetectorVetter.evaluate(2, mapOf(2 to targetBox), frame, NormPoint(0.5f, 0.5f), 8f, true, true)
        // Box contains aim, but mask says crosshair is not on the person; no person at crosshair -> strict block.
        assertEquals(DetectorVetoStatus.BLOCKED_NO_DETECTION, result.status)
        // Aim inside mask -> confirm.
        val result2 = DetectorVetter.evaluate(2, mapOf(2 to targetBox), frame, NormPoint(0.45f, 0.5f), 8f, true, true)
        assertEquals(DetectorVetoStatus.CONFIRMED_TARGET, result2.status)
    }
}
