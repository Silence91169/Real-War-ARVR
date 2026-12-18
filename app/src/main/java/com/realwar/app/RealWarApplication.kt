package com.realwar.app

import android.app.Application
import android.content.Context
import com.realwar.app.audio.SoundEngine
import com.realwar.app.data.AppSettings
import com.realwar.app.data.TelemetryStore
import com.realwar.app.vision.LiteRtPersonDetector

class RealWarApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

/** Manual dependency graph: few moving parts, no DI framework. */
class AppGraph(val context: Context) {
    val settings = AppSettings(context)
    val telemetry = TelemetryStore(context)
    val sound = SoundEngine(context)
    val detector: LiteRtPersonDetector by lazy { LiteRtPersonDetector(context, preferGpu = true) }

    init {
        syncSound()
        // Start the JSONL session immediately so every screen logs from day one.
        telemetry.currentSessionId
        telemetry.logEvent(
            "app_start",
            mapOf(
                "version" to BuildConfig.VERSION_NAME,
                "sdk" to android.os.Build.VERSION.SDK_INT,
                "device" to telemetry.phoneModel,
            ),
        )
    }

    fun syncSound() {
        sound.audioEnabled = settings.audioEnabled
        sound.hapticsEnabled = settings.hapticsEnabled
    }
}
