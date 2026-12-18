package com.realwar.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.os.SystemClock
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.realwar.core.math.RoiCrop
import com.realwar.core.vision.Detection
import com.realwar.core.vision.LetterboxTransform
import com.realwar.core.vision.YoloOutputParser
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

data class DetectionResult(
    val detections: List<Detection>,
    val latencyMs: Float,
    val backend: String,
    val inputWidth: Int,
    val inputHeight: Int,
    val error: String? = null,
)

/**
 * YOLO26n person-only detector on LiteRT. Default path: modern LiteRT CompiledModel with GPU
 * accelerator (auto-fallback CPU at compile time). Always-available fallback: classic TFLite
 * Interpreter on CPU with XNNPACK. Model: NCHW float32 [1,3,640,640] -> [1,84,8400].
 */
class LiteRtPersonDetector(
    private val context: Context,
    private val modelAsset: String = "models/yolo26n.tflite",
    preferGpu: Boolean = true,
) : Closeable {
    private interface Backend : Closeable {
        val name: String
        fun run(input: FloatArray): FloatArray
    }

    private class GpuBackend(model: CompiledModel) : Backend {
        override val name = "LiteRT-GPU"
        private val m = model
        private val inputs = m.createInputBuffers()
        private val outputs = m.createOutputBuffers()
        override fun run(input: FloatArray): FloatArray {
            inputs[0].writeFloat(input)
            m.run(inputs, outputs)
            return outputs[0].readFloat()
        }
        override fun close() {
            runCatching { m.close() }
            runCatching { inputs.forEach { it.close() } }
            runCatching { outputs.forEach { it.close() } }
        }
    }

    private class CpuBackend(modelBytes: ByteBuffer, threads: Int) : Backend {
        override val name = "LiteRT-CPU-XNNPACK"
        private val interpreter = Interpreter(
            modelBytes,
            Interpreter.Options().setNumThreads(threads).setUseXNNPACK(true),
        )
        private val inputBytes = INPUT_SIZE * INPUT_SIZE * 3 * 4
        private val outputBytes = OUTPUT_FLOATS * 4
        private val inBuf: ByteBuffer = ByteBuffer.allocateDirect(inputBytes).order(ByteOrder.nativeOrder())
        private val outBuf: ByteBuffer = ByteBuffer.allocateDirect(outputBytes).order(ByteOrder.nativeOrder())
        private val outFloats = FloatArray(OUTPUT_FLOATS)

        override fun run(input: FloatArray): FloatArray {
            inBuf.rewind()
            val fb = inBuf.asFloatBuffer()
            fb.put(input)
            inBuf.rewind()
            outBuf.rewind()
            interpreter.run(inBuf, outBuf)
            outBuf.rewind()
            outBuf.asFloatBuffer().get(outFloats)
            return outFloats
        }

        override fun close() {
            runCatching { interpreter.close() }
        }
    }

    private val lock = Any()
    private val closed = AtomicBoolean(false)
    private var backend: Backend? = null
    private var initError: String? = null
    val backendName: String get() = backend?.name ?: "uninitialized"

    init {
        val dummy = FloatArray(INPUT_SIZE * INPUT_SIZE * 3) { 114f / 255f }
        fun timeRun(b: Backend): Double {
            // Two warmups (delegate/weight upload), then median-ish second timed run.
            b.run(dummy); b.run(dummy)
            val t0 = SystemClock.elapsedRealtimeNanos()
            b.run(dummy)
            return (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
        }
        var gpu: Backend? = null
        if (preferGpu) {
            gpu = try {
                val env = Environment.create(context)
                val options = CompiledModel.Options(Accelerator.GPU, Accelerator.CPU)
                GpuBackend(CompiledModel.create(context.assets, modelAsset, options, env))
            } catch (t: Throwable) {
                initError = "GPU init failed: ${t.message}"
                null
            }
        }
        val cpu: Backend? = try {
            val bytes = context.assets.open(modelAsset).use { it.readBytes() }
            val bb = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            bb.put(bytes); bb.rewind()
            CpuBackend(bb, Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
        } catch (t: Throwable) {
            initError = (initError ?: "") + " CPU init failed: ${t.message}"
            null
        }
        val gpuMs = gpu?.let { runCatching { timeRun(it) }.getOrNull() }
        if (gpu != null && gpuMs == null) {
            initError = (initError ?: "") + " GPU run failed"
            runCatching { gpu.close() }
            gpu = null
        }
        val cpuMs = cpu?.let { runCatching { timeRun(it) }.getOrNull() }
        var chosen: Backend? = null
        if (gpu != null && gpuMs != null && cpu != null && cpuMs != null) {
            // Prefer GPU on a tie/near-tie, but pick CPU when the accelerator is clearly slower
            // (e.g. software-rendered emulators or old GPUs).
            if (gpuMs <= cpuMs * 1.15) {
                chosen = gpu; runCatching { cpu.close() }
                chosen.name
            } else {
                chosen = cpu; runCatching { gpu.close() }
            }
        } else if (gpu != null) {
            chosen = gpu; runCatching { cpu?.close() }
        } else if (cpu != null) {
            chosen = cpu
        }
        backend = chosen
        if (chosen != null) initError = null
    }

    val isReady: Boolean get() = backend != null

    /** Full-image detection on a decoded Bitmap (used by self-test and offline evaluation). */
    fun detectBitmap(bitmap: Bitmap, scoreThreshold: Float = 0.35f, iouThreshold: Float = 0.5f): DetectionResult {
        val b = backend ?: return DetectionResult(emptyList(), 0f, "unavailable", bitmap.width, bitmap.height, initError)
        val w = bitmap.width; val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val crop = RoiCrop.full(w, h)
        val input = FloatArray(INPUT_SIZE * INPUT_SIZE * 3)
        val t0 = SystemClock.elapsedRealtimeNanos()
        preprocessPixels(pixels, w, h, crop, input)
        val out = try {
            synchronized(lock) { b.run(input) }
        } catch (t: Throwable) {
            return DetectionResult(emptyList(), 0f, b.name, w, h, t.message)
        }
        val latency = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
        val dets = decode(out, crop, scoreThreshold, iouThreshold)
        return DetectionResult(dets, latency, b.name, w, h, initError)
    }

    /**
     * Copies/samples the YUV crosshair crop into a 640x640 CHW float input. Call this on the thread
     * owning the ARCore [Image] and close the Image immediately afterwards; ARCore frame images are
     * frame-scoped and must not be held while later Session.update() calls run.
     */
    fun prepareInput(image: Image, crop: RoiCrop): FloatArray? {
        if (backend == null) return null
        val input = FloatArray(INPUT_SIZE * INPUT_SIZE * 3)
        return try {
            preprocessYuv(image, crop, input)
            input
        } catch (_: Throwable) { null }
    }

    /** Runs the network on a prepared CHW input (worker thread) and returns full-image boxes. */
    fun detectPrepared(input: FloatArray, crop: RoiCrop, scoreThreshold: Float = 0.35f, iouThreshold: Float = 0.5f): DetectionResult {
        val b = backend ?: return DetectionResult(emptyList(), 0f, "unavailable", crop.sourceWidth, crop.sourceHeight, initError)
        val t0 = SystemClock.elapsedRealtimeNanos()
        val out = try {
            synchronized(lock) { b.run(input) }
        } catch (t: Throwable) {
            return DetectionResult(emptyList(), 0f, b.name, crop.sourceWidth, crop.sourceHeight, t.message)
        }
        val latency = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
        return DetectionResult(decode(out, crop, scoreThreshold, iouThreshold), latency, b.name, crop.sourceWidth, crop.sourceHeight, initError)
    }

    /** Convenience for callers that can hold the Image through inference (tests/tools). */
    fun detectYuvCrop(image: Image, crop: RoiCrop, scoreThreshold: Float = 0.35f, iouThreshold: Float = 0.5f): DetectionResult {
        val b = backend ?: return DetectionResult(emptyList(), 0f, "unavailable", crop.sourceWidth, crop.sourceHeight, initError)
        val input = prepareInput(image, crop)
            ?: return DetectionResult(emptyList(), 0f, b.name, crop.sourceWidth, crop.sourceHeight, "preprocess failed")
        return detectPrepared(input, crop, scoreThreshold, iouThreshold)
    }

    private fun decode(out: FloatArray, crop: RoiCrop, scoreThreshold: Float, iouThreshold: Float): List<Detection> {
        if (out.size < OUTPUT_FLOATS) return emptyList()
        val raw = YoloOutputParser.postprocess(
            rawShape = intArrayOf(1, 84, 8400), data = out, inputSize = INPUT_SIZE,
            scoreThreshold = scoreThreshold, iouThreshold = iouThreshold,
        )
        val lb = LetterboxTransform.forSource(crop.width, crop.height, INPUT_SIZE)
        return raw.map { d -> d.copy(box = lb.inputBoxToSource(d.box, crop)) }
    }

    private fun preprocessPixels(pixels: IntArray, w: Int, h: Int, crop: RoiCrop, out: FloatArray) {
        val lb = LetterboxTransform.forSource(crop.width, crop.height, INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        val pad = 114f / 255f
        java.util.Arrays.fill(out, pad)
        for (my in 0 until INPUT_SIZE) {
            val cy = (my - lb.padY) / lb.scale
            val sy = cy.toInt()
            if (cy < 0f || sy < 0 || sy >= crop.height) continue
            val srcRow = (crop.top + sy) * w
            for (mx in 0 until INPUT_SIZE) {
                val cx = (mx - lb.padX) / lb.scale
                val sx = cx.toInt()
                if (cx < 0f || sx < 0 || sx >= crop.width) continue
                val c = pixels[srcRow + crop.left + sx]
                val o = my * INPUT_SIZE + mx
                out[o] = ((c shr 16) and 0xFF) / 255f
                out[plane + o] = ((c shr 8) and 0xFF) / 255f
                out[2 * plane + o] = (c and 0xFF) / 255f
            }
        }
    }

    private fun preprocessYuv(image: Image, crop: RoiCrop, out: FloatArray) {
        val planes = image.planes
        val yBuf = planes[0].buffer
        val uBuf = planes[1].buffer
        val vBuf = planes[2].buffer
        val yRow = planes[0].rowStride
        val uRow = planes[1].rowStride
        val vRow = planes[2].rowStride
        val uPix = planes[1].pixelStride
        val vPix = planes[2].pixelStride
        val lb = LetterboxTransform.forSource(crop.width, crop.height, INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        val pad = 114f / 255f
        java.util.Arrays.fill(out, pad)
        for (my in 0 until INPUT_SIZE) {
            val cy = (my - lb.padY) / lb.scale
            val sy = cy.toInt()
            if (cy < 0f || sy < 0 || sy >= crop.height) continue
            val srcY = crop.top + sy
            val yRowOff = srcY * yRow
            val uvRow = srcY shr 1
            for (mx in 0 until INPUT_SIZE) {
                val cx = (mx - lb.padX) / lb.scale
                val sx = cx.toInt()
                if (cx < 0f || sx < 0 || sx >= crop.width) continue
                val srcX = crop.left + sx
                val y = yBuf.get(yRowOff + srcX).toInt() and 0xFF
                val uvX = srcX shr 1
                val u = (uBuf.get(uvRow * uRow + uvX * uPix).toInt() and 0xFF) - 128
                val v = (vBuf.get(uvRow * vRow + uvX * vPix).toInt() and 0xFF) - 128
                var r = y + 1.402f * v
                var g = y - 0.344136f * u - 0.714136f * v
                var bb = y + 1.772f * u
                r = r.coerceIn(0f, 255f); g = g.coerceIn(0f, 255f); bb = bb.coerceIn(0f, 255f)
                val o = my * INPUT_SIZE + mx
                out[o] = r / 255f
                out[plane + o] = g / 255f
                out[2 * plane + o] = bb / 255f
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(lock) {
            runCatching { backend?.close() }
            backend = null
        }
    }

    companion object {
        const val INPUT_SIZE = 640
        const val OUTPUT_FLOATS = 84 * 8400
    }
}
