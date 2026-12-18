package com.realwar.app.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.google.ar.core.ArCoreApk
import com.google.ar.core.CameraConfig
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.realwar.core.telemetry.MiniJson
import java.util.Locale

data class CameraConfigRow(
    val cpuImage: String,
    val texture: String,
    val fps: String,
    val depthSensor: String,
    val facing: String,
)

data class DeviceProfile(
    val capturedAtMs: Long,
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val abis: List<String>,
    val cpuCores: Int,
    val ramMb: Int,
    val arcoreAvailability: String,
    val arcoreInstalled: Boolean,
    val depthSupported: Boolean,
    val depthNote: String,
    val cameraConfigs: List<CameraConfigRow>,
    val maxCpuImage: String,
    val maxTextureSize: String,
    val supports60Fps: Boolean,
    val thermalApi: String,
    val thermalStatus: String,
    val thermalHeadroom: Float?,
    val batteryPct: Int?,
    val batteryTempC: Float?,
    val tier: String,
    val tierReason: String,
    val errors: List<String>,
) {
    fun toMap(): Map<String, Any?> = linkedMapOf(
        "capturedAtMs" to capturedAtMs,
        "manufacturer" to manufacturer, "model" to model, "device" to device,
        "androidRelease" to androidRelease, "sdkInt" to sdkInt, "abis" to abis,
        "cpuCores" to cpuCores, "ramMb" to ramMb,
        "arcoreAvailability" to arcoreAvailability, "arcoreInstalled" to arcoreInstalled,
        "depthSupported" to depthSupported, "depthNote" to depthNote,
        "cameraConfigs" to cameraConfigs.map {
            mapOf("cpuImage" to it.cpuImage, "texture" to it.texture, "fps" to it.fps, "depthSensor" to it.depthSensor, "facing" to it.facing)
        },
        "maxCpuImage" to maxCpuImage, "maxTextureSize" to maxTextureSize, "supports60Fps" to supports60Fps,
        "thermalApi" to thermalApi, "thermalStatus" to thermalStatus,
        "thermalHeadroom" to thermalHeadroom, "batteryPct" to batteryPct, "batteryTempC" to batteryTempC,
        "tier" to tier, "tierReason" to tierReason, "errors" to errors,
    )

    fun toJson(): String = MiniJson.stringify(toMap())

    fun toCsv(): String {
        val header = "captured_at,manufacturer,model,device,android,sdk,abis,cpu_cores,ram_mb,arcore_availability,arcore_installed,depth_supported,depth_note,tier,tier_reason,max_cpu_image,max_texture,supports_60fps,camera_configs,thermal_api,thermal_status,thermal_headroom,battery_pct,battery_temp_c,errors"
        fun esc(s: Any?): String = "\"" + s.toString().replace("\"", "\"\"") + "\""
        val configs = cameraConfigs.joinToString(" | ") { "${it.cpuImage} cpu / ${it.texture} tex / ${it.fps} / depth=${it.depthSensor}" }
        return header + "\n" + listOf(
            capturedAtMs, manufacturer, model, device, androidRelease, sdkInt, abis.joinToString("+"), cpuCores, ramMb,
            arcoreAvailability, arcoreInstalled, depthSupported, depthNote, tier, tierReason, maxCpuImage, maxTextureSize,
            supports60Fps, configs, thermalApi, thermalStatus, thermalHeadroom ?: "n/a", batteryPct ?: "n/a",
            batteryTempC ?: "n/a", errors.joinToString(" | "),
        ).joinToString(",") { esc(it) }
    }
}

/** M0 device matrix probe: Android/ARCore/Depth/camera-config/thermal classification. */
object DeviceProbe {
    fun collect(context: Context): DeviceProfile {
        val errors = ArrayList<String>()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val ramMb = (mi.totalMem / (1024 * 1024)).toInt()

        // ARCore availability. checkAvailability can be transiently UNKNOWN_CHECKING while Play
        // services responds; retry briefly so a supported phone is not misclassified as T3.
        var attempts = 0
        var availability = ArCoreApk.Availability.UNKNOWN_CHECKING
        while (attempts < 10) {
            availability = try {
                ArCoreApk.getInstance().checkAvailability(context)
            } catch (t: Throwable) {
                errors += "ArCoreApk.checkAvailability: ${t.message}"
                ArCoreApk.Availability.UNKNOWN_ERROR
            }
            if (availability.isTransient || availability == ArCoreApk.Availability.UNKNOWN_CHECKING) {
                attempts++
                runCatching { Thread.sleep(120) }
            } else break
        }
        val installed = availability == ArCoreApk.Availability.SUPPORTED_INSTALLED
        val supported = availability.isSupported
        var depthSupported = false
        var depthNote = "not queried"
        val configs = ArrayList<CameraConfigRow>()
        var tier = "T3"
        var tierReason = ""
        if (supported) {
            if (!installed) {
                depthNote = "ARCore supported but Google Play Services for AR is not installed on this device"
                tier = "T3"
                tierReason = "ARCore package missing (install Play Services for AR, then re-run Device Check)"
            } else {
                var session: Session? = null
                try {
                    session = Session(context)
                    depthSupported = session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                    depthNote = if (depthSupported) "Depth API (AUTOMATIC) supported" else "Depth API not supported on this device"
                    val raw = session.supportedCameraConfigs
                    raw.forEach { c ->
                        configs += CameraConfigRow(
                            cpuImage = "${c.imageSize.width}x${c.imageSize.height}",
                            texture = "${c.textureSize.width}x${c.textureSize.height}",
                            fps = "${c.fpsRange.lower}–${c.fpsRange.upper}",
                            depthSensor = c.depthSensorUsage.name,
                            facing = c.facingDirection.name,
                        )
                    }
                    tier = if (depthSupported) "T1" else "T2"
                    tierReason = if (depthSupported) "ARCore + Depth API available" else "ARCore available, no Depth API"
                } catch (t: Throwable) {
                    errors += "ARCore Session probe: ${t.javaClass.simpleName}: ${t.message}"
                    depthNote = "Session could not be created"
                    tier = "T3"
                    tierReason = "ARCore session unavailable: ${t.javaClass.simpleName}"
                } finally {
                    runCatching { session?.close() }
                }
            }
        } else if (availability.isUnknown) {
            depthNote = "ARCore availability still unknown (${availability.name}) after retries"
            tier = "T3"
            tierReason = "ARCore availability unknown — re-run Device Check (not proven incapable)"
        } else {
            depthNote = "ARCore not available (${availability.name})"
            tier = "T3"
            tierReason = "Device is not ARCore-capable (${availability.name})"
        }

        fun area(s: String): Int = s.split("x").let { if (it.size == 2) (it[0].toIntOrNull() ?: 0) * (it[1].toIntOrNull() ?: 0) else 0 }
        val maxCpu = configs.maxByOrNull { area(it.cpuImage) }?.cpuImage ?: "n/a"
        val maxTex = configs.maxByOrNull { area(it.texture) }?.texture ?: "n/a"
        val supports60 = configs.any { it.fps.contains("60") }

        val thermalStatus = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
                when (pm.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> "NONE"
                    PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
                    PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
                    PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
                    PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
                    PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
                    else -> "UNKNOWN(${pm.currentThermalStatus})"
                }
            } else "API<29"
        } catch (t: Throwable) { "ERROR" }
        val headroom: Float? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pm != null) {
                pm.getThermalHeadroom(10).takeIf { it.isFinite() }
            } else null
        } catch (t: Throwable) { null }
        val thermalApi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Thermal status + getThermalHeadroom (API 30+)" else "Thermal status only (API 29)"

        val batteryIntent = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val batteryPct = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)?.takeIf { it >= 0 }?.let { level ->
            val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            (level * 100 / scale)
        }
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val batteryTempC = if (tempTenths != Int.MIN_VALUE) tempTenths / 10f else null

        return DeviceProfile(
            capturedAtMs = System.currentTimeMillis(),
            manufacturer = Build.MANUFACTURER ?: "unknown",
            model = Build.MODEL ?: "unknown",
            device = Build.DEVICE ?: "unknown",
            androidRelease = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            abis = Build.SUPPORTED_ABIS.toList(),
            cpuCores = Runtime.getRuntime().availableProcessors(),
            ramMb = ramMb,
            arcoreAvailability = availability.name,
            arcoreInstalled = installed,
            depthSupported = depthSupported,
            depthNote = depthNote,
            cameraConfigs = configs,
            maxCpuImage = maxCpu,
            maxTextureSize = maxTex,
            supports60Fps = supports60,
            thermalApi = thermalApi,
            thermalStatus = thermalStatus,
            thermalHeadroom = headroom,
            batteryPct = batteryPct,
            batteryTempC = batteryTempC,
            tier = tier,
            tierReason = tierReason,
            errors = errors,
        )
    }
}
