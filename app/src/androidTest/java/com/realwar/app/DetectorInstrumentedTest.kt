package com.realwar.app

import android.content.Context
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.realwar.app.vision.LiteRtPersonDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DetectorInstrumentedTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun cpuInterpreterDetectsPeopleOnBusImage() {
        val bmp = context.assets.open("test/bus.jpg").use { BitmapFactory.decodeStream(it) }
        assertNotNull(bmp)
        val detector = LiteRtPersonDetector(context, preferGpu = false)
        try {
            assertTrue("CPU detector not ready", detector.isReady)
            assertTrue(detector.backendName.contains("CPU"))
            val result = detector.detectBitmap(bmp)
            println("DETECTOR_TEST cpu backend=${result.backend} latencyMs=${result.latencyMs} persons=${result.detections.size} error=${result.error}")
            result.detections.forEach { println("DETECTOR_TEST box=${it.box} score=${it.score}") }
            assertTrue("expected >= 3 people on bus.jpg, got ${result.detections.size} (error=${result.error})", result.detections.size >= 3)
            assertTrue("expected confident person", result.detections.any { it.score >= 0.70f })
            assertTrue("latency must be measured", result.latencyMs > 0f)
            // Warm second run should also work and return same count.
            val again = detector.detectBitmap(bmp)
            assertEquals(result.detections.size, again.detections.size)
        } finally {
            detector.close()
        }
    }

    @Test fun autoBackendPrefersGpuAndFallsBackToCpu() {
        val bmp = context.assets.open("test/bus.jpg").use { BitmapFactory.decodeStream(it) }
        val detector = LiteRtPersonDetector(context, preferGpu = true)
        try {
            assertTrue("auto detector not ready", detector.isReady)
            val result = detector.detectBitmap(bmp)
            println("DETECTOR_TEST auto backend=${result.backend} latencyMs=${result.latencyMs} persons=${result.detections.size} error=${result.error}")
            assertTrue("auto backend must produce detections", result.detections.size >= 3)
        } finally {
            detector.close()
        }
    }
}
