package com.realwar.core.vision

import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.math.RoiCrop
import kotlin.math.max
import kotlin.math.min

/** Optional segmentation mask in full-image normalized coordinates. Values are probabilities/logits. */
class MaskData(val width: Int, val height: Int, val values: FloatArray, val threshold: Float = 0.5f) {
    fun contains(nx: Float, ny: Float): Boolean {
        if (width <= 0 || height <= 0 || values.isEmpty()) return false
        if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return false
        val x = (nx * width).toInt().coerceIn(0, width - 1)
        val y = (ny * height).toInt().coerceIn(0, height - 1)
        return values[y * width + x] > threshold
    }
}

data class Detection(
    val box: NormRect,
    val score: Float,
    val classId: Int = 0,
    val mask: MaskData? = null,
) {
    /**
     * Whether the crosshair is considered on this person. With a mask, the aim must be inside the
     * mask (preferred when segmentation is enabled); otherwise inside the box.
     */
    fun containsAim(aim: NormPoint): Boolean {
        val m = mask
        if (m != null) {
            // Require both mask and a slightly expanded box so stray mask specks far away cannot confirm.
            return m.contains(aim.x, aim.y) && box.expanded(0.02f, 0.02f).contains(aim)
        }
        return box.contains(aim)
    }
}

/**
 * One detector result set. [timestampNs] is the host-synchronised camera frame timestamp that the
 * detections were computed from. Detections are normalized in the full CPU image coordinates.
 */
data class DetectorFrame(
    val timestampNs: Long,
    val imageWidth: Int,
    val imageHeight: Int,
    val detections: List<Detection>,
    val latencyMs: Float = 0f,
    val crop: RoiCrop? = null,
    val detector: String = "yolo26n",
    val visionFps: Float? = null,
) {
    val persons: List<Detection> get() = detections.filter { it.classId == 0 }
}

/** Letterbox mapping from a source crop to a square network input (pixels, top-left origin). */
data class LetterboxTransform(val inputSize: Int, val scale: Float, val padX: Float, val padY: Float) {
    fun inputPixelToCropNormalized(xIn: Float, yIn: Float, cropWidth: Int, cropHeight: Int): NormPoint =
        NormPoint(
            ((xIn - padX) / scale / cropWidth).coerceIn(0f, 1f),
            ((yIn - padY) / scale / cropHeight).coerceIn(0f, 1f),
        )

    /** Maps a box normalized in network-input space into crop-normalized [0,1] space. */
    fun inputBoxToCropBox(box: NormRect): NormRect {
        val x1 = (box.left * inputSize - padX) / scale
        val y1 = (box.top * inputSize - padY) / scale
        val x2 = (box.right * inputSize - padX) / scale
        val y2 = (box.bottom * inputSize - padY) / scale
        // cropWidth == cropHeight for our pipeline; caller divides by the crop side below.
        return NormRect(x1, y1, x2, y2)
    }

    /** Maps a box normalized in network-input space to full source-image normalized space. */
    fun inputBoxToSource(box: NormRect, crop: RoiCrop): NormRect {
        val x1 = (crop.left + (box.left * inputSize - padX) / scale) / crop.sourceWidth
        val y1 = (crop.top + (box.top * inputSize - padY) / scale) / crop.sourceHeight
        val x2 = (crop.left + (box.right * inputSize - padX) / scale) / crop.sourceWidth
        val y2 = (crop.top + (box.bottom * inputSize - padY) / scale) / crop.sourceHeight
        return NormRect(x1.coerceIn(0f, 1f), y1.coerceIn(0f, 1f), x2.coerceIn(0f, 1f), y2.coerceIn(0f, 1f))
    }

    companion object {
        fun forSource(sourceWidth: Int, sourceHeight: Int, inputSize: Int): LetterboxTransform {
            val scale = min(inputSize / sourceWidth.toFloat(), inputSize / sourceHeight.toFloat())
            val padX = (inputSize - sourceWidth * scale) * 0.5f
            val padY = (inputSize - sourceHeight * scale) * 0.5f
            return LetterboxTransform(inputSize, scale, padX, padY)
        }
    }
}

object DetectorPreprocess {
    /** Square center crop is our default; the model input is always square (e.g. 640). */
    fun defaultCrop(sourceWidth: Int, sourceHeight: Int, maxCropSide: Int = 960): RoiCrop =
        RoiCrop.centered(sourceWidth, sourceHeight, maxCropSide)
}

/**
 * Parser for Ultralytics YOLO exports on LiteRT. Handles the NMS-free YOLO26 head
 * ([1,N,6] -> x1,y1,x2,y2,score,class) and raw YOLOv8/11-style heads ([1,4+C,N] or [1,N,4+C]).
 * Boxes are returned normalized to network-input coordinates (0..1).
 */
object YoloOutputParser {
    private const val PERSON_CLASS = 0

    fun parseRaw(rawShape: IntArray, data: FloatArray, inputSize: Int): List<Detection> {
        val dims = rawShape.filter { it > 0 }
        if (dims.isEmpty()) return emptyList()
        val a = dims[dims.size - 2]
        val b = dims[dims.size - 1]
        val out = ArrayList<Detection>()

        fun pushNormalizedBox(x1: Float, y1: Float, x2: Float, y2: Float, score: Float, cls: Int) {
            if (cls != PERSON_CLASS) return
            val l = min(x1, x2).coerceIn(0f, 1f)
            val t = min(y1, y2).coerceIn(0f, 1f)
            val r = max(x1, x2).coerceIn(0f, 1f)
            val bt = max(y1, y2).coerceIn(0f, 1f)
            if (r - l < 0.002f || bt - t < 0.002f) return
            out += Detection(NormRect(l, t, r, bt), score, cls)
        }

        when {
            // NMS-free head: [N, 6] or [1, N, 6] -> x1,y1,x2,y2,score,class.
            b == 6 && dims.size >= 2 && data.size >= a * 6 -> {
                var maxAbs = 0f
                for (i in 0 until a) {
                    for (k in 0 until 4) {
                        val v = kotlin.math.abs(data[i * 6 + k])
                        if (v > maxAbs) maxAbs = v
                    }
                }
                val asPixels = maxAbs > 2.0f
                val div = if (asPixels) inputSize.toFloat() else 1f
                for (i in 0 until a) {
                    val o = i * 6
                    val score = data[o + 4]
                    val cls = data[o + 5].toInt()
                    if (score <= 0f || cls != PERSON_CLASS) continue
                    pushNormalizedBox(data[o] / div, data[o + 1] / div, data[o + 2] / div, data[o + 3] / div, score, cls)
                }
            }
            // Channels-first: [4+C, N], e.g. [84, 8400] or [1, 84, 8400].
            a in 5..300 && b >= 16 && data.size >= a * b -> {
                var maxAbs = 0f
                for (c in 0 until b) {
                    for (ch in 0 until 4) {
                        val v = kotlin.math.abs(data[ch * b + c])
                        if (v > maxAbs) maxAbs = v
                    }
                }
                val asPixels = maxAbs > 2.0f
                val div = if (asPixels) inputSize.toFloat() else 1f
                for (i in 0 until b) {
                    val score = data[4 * b + i]
                    if (score < 0.001f) continue
                    var isPersonBest = true
                    val classCount = (a - 4).coerceAtMost(80)
                    for (c in 1 until classCount) {
                        if (data[(4 + c) * b + i] > score) { isPersonBest = false; break }
                    }
                    if (!isPersonBest) continue
                    val cx = data[i] / div
                    val cy = data[b + i] / div
                    val w = data[2 * b + i] / div
                    val h = data[3 * b + i] / div
                    pushNormalizedBox(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f, score, PERSON_CLASS)
                }
            }
            // Anchors-first: [N, 4+C], e.g. [8400, 84].
            a >= 16 && b in 5..300 && data.size >= a * b -> {
                var maxAbs = 0f
                for (i in 0 until a) {
                    for (k in 0 until 4) {
                        val v = kotlin.math.abs(data[i * b + k])
                        if (v > maxAbs) maxAbs = v
                    }
                }
                val asPixels = maxAbs > 2.0f
                val div = if (asPixels) inputSize.toFloat() else 1f
                for (i in 0 until a) {
                    val o = i * b
                    val score = data[o + 4]
                    if (score < 0.001f) continue
                    var isPersonBest = true
                    for (c in 5 until b) {
                        if (data[o + c] > score) { isPersonBest = false; break }
                    }
                    if (!isPersonBest) continue
                    val cx = data[o] / div
                    val cy = data[o + 1] / div
                    val w = data[o + 2] / div
                    val h = data[o + 3] / div
                    pushNormalizedBox(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f, score, PERSON_CLASS)
                }
            }
        }
        return out
    }

    fun nms(detections: List<Detection>, iouThreshold: Float = 0.5f, maxDetections: Int = 20): List<Detection> {
        val sorted = detections.sortedByDescending { it.score }
        val kept = ArrayList<Detection>(maxDetections)
        for (d in sorted) {
            if (kept.size >= maxDetections) break
            if (kept.none { it.classId == d.classId && it.box.iou(d.box) > iouThreshold }) kept += d
        }
        return kept
    }

    /**
     * Full post-processing: parse raw model output, threshold, NMS. Returned boxes are in
     * network-input normalized coordinates; map them through [LetterboxTransform.inputBoxToSource]
     * to full-image coordinates.
     */
    fun postprocess(
        rawShape: IntArray,
        data: FloatArray,
        inputSize: Int,
        scoreThreshold: Float = 0.35f,
        iouThreshold: Float = 0.5f,
        alreadyNmsFree: Boolean? = null,
    ): List<Detection> {
        val parsed = parseRaw(rawShape, data, inputSize).filter { it.score >= scoreThreshold }
        val nmsFree = alreadyNmsFree ?: (rawShape.filter { it > 0 }.lastOrNull() == 6)
        val result = if (nmsFree && parsed.size <= maxOf(12, 0)) {
            // YOLO26 end-to-end head: already deduplicated. Still guard against exact duplicates.
            nms(parsed, iouThreshold, 20)
        } else {
            nms(parsed, iouThreshold, 20)
        }
        return result
    }
}
