package com.realwar.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.data.DeviceProfile
import com.realwar.app.data.DeviceProbe
import com.realwar.app.data.ShareUtil
import com.realwar.app.ui.components.FocusRow
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.Panel
import com.realwar.app.ui.components.PrimaryButton
import com.realwar.app.ui.components.RwTopBar
import com.realwar.app.ui.components.ScanBar
import com.realwar.app.ui.components.SecondaryButton
import com.realwar.app.ui.components.SectionLabel
import com.realwar.app.ui.components.StatTile
import com.realwar.app.ui.components.Tag
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.TitleM
import com.realwar.app.vision.DetectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.min

@Composable
fun DeviceCheckScreen(graph: AppGraph, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    var profile by remember { mutableStateOf<DeviceProfile?>(null) }
    var detecting by remember { mutableStateOf(false) }
    var detResult by remember { mutableStateOf<DetectionResult?>(null) }
    var detBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(Unit) {
        profile = withContext(Dispatchers.Main) { DeviceProbe.collect(context) }
        profile?.let { p ->
            graph.telemetry.logEvent("device_probe", p.toMap())
        }
    }
    val accentFor = { tier: String -> when (tier) { "T1" -> Rw.Success; "T2" -> Rw.Cyan; else -> Rw.Amber } }

    Column(Modifier.fillMaxSize().displayCutoutPadding()) {
        RwTopBar("Device Check", "M0 device matrix · T1 / T2 / T3", onBack = { graph.sound.uiTap(); onBack() })
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 10.dp)) {
            val p = profile
            if (p == null) {
                Panel(Modifier.fillMaxWidth(), accent = Rw.Cyan) {
                    Column {
                        Text("PROBING HARDWARE", style = TitleM, color = Rw.Text)
                        Spacer(Modifier.height(6.dp))
                        Text("Checking ARCore availability, Depth API, camera configs, thermal APIs and battery…", style = BodyS, color = Rw.Muted)
                        Spacer(Modifier.height(12.dp))
                        ScanBar(Modifier.fillMaxWidth(), Rw.Cyan)
                    }
                }
            } else {
                val accent = accentFor(p.tier)
                // Compact landscape tier hero: identity left, KPI tiles right
                Panel(Modifier.fillMaxWidth(), accent = accent, padding = 14.dp) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.weight(1.05f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("CLASSIFICATION", style = LabelCaps, color = accent)
                                Tag(when (p.tier) { "T1" -> "FULL AR + DEPTH"; "T2" -> "AR · NO DEPTH"; else -> "NO AR SHOOTER" }, accent)
                            }
                            Text("TIER ${p.tier}", style = DisplayL.copy(fontSize = 36.sp, lineHeight = 38.sp), color = accent)
                            Text(p.tierReason, style = BodyS, color = Rw.TextSoft)
                            Spacer(Modifier.height(4.dp))
                            Text("${p.manufacturer.uppercase()} ${p.model.uppercase()}  //  ${p.device}", style = MonoM, color = Rw.Text)
                            Text("ABI ${p.abis.joinToString(" · ")}", style = LabelS, color = Rw.Muted)
                        }
                        Row(Modifier.weight(1.1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("ANDROID", p.androidRelease, "API ${p.sdkInt}", accent, Modifier.weight(1f))
                            StatTile("RAM", "${p.ramMb}", "MB", Rw.Text, Modifier.weight(1f))
                            StatTile("CORES", "${p.cpuCores}", "CPU", Rw.Success, Modifier.weight(1f))
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel("01", "ARCore · Depth · cameras", accent = Rw.Cyan)
                Spacer(Modifier.height(8.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column {
                        FocusRow("ARCore availability", p.arcoreAvailability, if (p.arcoreInstalled) Rw.Success else Rw.Amber)
                        FocusRow("ARCore installed", if (p.arcoreInstalled) "YES" else "NO", if (p.arcoreInstalled) Rw.Success else Rw.Amber)
                        FocusRow("Depth API (AUTOMATIC)", if (p.depthSupported) "SUPPORTED" else "NOT AVAILABLE", if (p.depthSupported) Rw.Success else Rw.Amber)
                        FocusRow("Max CPU image", p.maxCpuImage, Rw.Text)
                        FocusRow("Max GPU texture", p.maxTextureSize, Rw.Text)
                        FocusRow("60 fps camera config", if (p.supports60Fps) "AVAILABLE" else "NO", if (p.supports60Fps) Rw.Success else Rw.Muted)
                        FocusRow("Thermal API", p.thermalApi, Rw.TextSoft)
                        FocusRow("Thermal status", p.thermalStatus, Rw.Text)
                        FocusRow("Thermal headroom", p.thermalHeadroom?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A", Rw.Text)
                        FocusRow("Battery", (p.batteryPct?.let { "$it%" } ?: "N/A") + (p.batteryTempC?.let { String.format(Locale.US, "  ·  %.1f°C", it) } ?: ""), Rw.TextSoft)
                        Spacer(Modifier.height(8.dp))
                        Text(p.depthNote, style = LabelS, color = Rw.Muted)
                        if (p.errors.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            p.errors.forEach { Text("! $it", style = LabelS, color = Rw.Amber) }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column {
                        Text("SUPPORTED CAMERA CONFIGS (${p.cameraConfigs.size})", style = LabelCaps, color = Rw.Muted)
                        Spacer(Modifier.height(4.dp))
                        if (p.cameraConfigs.isEmpty()) {
                            Text("No configs reported — ARCore session unavailable. Install/update Google Play Services for AR on an ARCore-certified phone, then re-run.", style = BodyS, color = Rw.Muted)
                        } else {
                            p.cameraConfigs.forEach { c ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("CPU ${c.cpuImage}  →  TEX ${c.texture}", style = MonoM, color = Rw.Text)
                                        Text("FPS ${c.fps}  ·  DEPTH SENSOR ${c.depthSensor}  ·  ${c.facing}", style = LabelCaps, color = Rw.Muted)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel("02", "YOLO26n LiteRT self-test", accent = Rw.Signal)
                Spacer(Modifier.height(8.dp))
                Panel(Modifier.fillMaxWidth(), accent = Rw.Signal) {
                    Column {
                        Text("Runs the real bundled model on test/bus.jpg (people on a street). Validates LiteRT backend, preprocessing, NCHW input, output parser and NMS on this device.", style = BodyS, color = Rw.Muted)
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = if (detecting) "Running inference…" else if (detResult == null) "Run detector self-test" else "Run again",
                            caption = "YOLO26n · 640×640 · FP32 LiteRT · person only",
                            icon = IconKind.PULSE,
                            accent = Rw.Signal,
                            enabled = !detecting,
                            onClick = {
                                graph.sound.uiTap()
                                detecting = true
                                scope.launch {
                                    val out = withContext(Dispatchers.IO) {
                                        try {
                                            val bmp = context.assets.open("test/bus.jpg").use { BitmapFactory.decodeStream(it) }
                                            val res = graph.detector.detectBitmap(bmp)
                                            bmp to res
                                        } catch (t: Throwable) {
                                            null to DetectionResult(emptyList(), 0f, "error", 0, 0, t.message)
                                        }
                                    }
                                    detBitmap = out.first
                                    detResult = out.second
                                    detecting = false
                                    out.second.let { r ->
                                        graph.telemetry.logEvent(
                                            "detector_selftest",
                                            mapOf(
                                                "backend" to r.backend, "latencyMs" to r.latencyMs,
                                                "persons" to r.detections.size, "error" to r.error,
                                                "scores" to r.detections.map { it.score },
                                            ),
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val r = detResult
                        if (r != null) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("BACKEND", r.backend.removePrefix("LiteRT-"), null, Rw.Cyan, Modifier.weight(1f))
                                StatTile("LATENCY", String.format(Locale.US, "%.1f", r.latencyMs), "ms", Rw.Signal, Modifier.weight(1f))
                                StatTile("PERSONS", "${r.detections.size}", "found", Rw.Success, Modifier.weight(1f))
                            }
                            if (r.error != null) {
                                Spacer(Modifier.height(6.dp))
                                Text("NOISE: ${r.error}", style = LabelS, color = Rw.Amber)
                            }
                            val bmp = detBitmap
                            if (bmp != null) {
                                Spacer(Modifier.height(10.dp))
                                DetectorPreview(bmp, r)
                                Spacer(Modifier.height(6.dp))
                                r.detections.forEachIndexed { i, d ->
                                    Text(
                                        "#${i + 1}  score ${String.format(Locale.US, "%.2f", d.score)}  box [${String.format(Locale.US, "%.2f, %.2f, %.2f, %.2f", d.box.left, d.box.top, d.box.right, d.box.bottom)}]",
                                        style = LabelS, color = Rw.TextSoft,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel("03", "Export matrix row", accent = Rw.Amber)
                Spacer(Modifier.height(8.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column {
                        Text("Run Device Check on every friend's phone, export CSV/JSON and paste the rows into docs/device-matrix.md. The gate passes when every phone is classified T1/T2/T3.", style = BodyS, color = Rw.Muted)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton("Export CSV", {
                                graph.sound.uiTap()
                                val f = graph.telemetry.writeTextExport("realwar_device_${p.model.replace(' ', '_')}.csv", p.toCsv())
                                if (f != null) ShareUtil.shareFile(context, f, "text/csv", "Share device matrix CSV")
                            }, Modifier.weight(1f), accent = Rw.Cyan, icon = IconKind.CHECK)
                            SecondaryButton("Export JSON", {
                                graph.sound.uiTap()
                                val f = graph.telemetry.writeTextExport("realwar_device_${p.model.replace(' ', '_')}.json", p.toJson())
                                if (f != null) ShareUtil.shareFile(context, f, "application/json", "Share device profile JSON")
                            }, Modifier.weight(1f), accent = Rw.Amber, icon = IconKind.CHECK)
                        }
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Re-run probe", {
                            profile = null
                            scope.launch {
                                profile = withContext(Dispatchers.Main) { DeviceProbe.collect(context) }
                                profile?.let { graph.telemetry.logEvent("device_probe", it.toMap()) }
                            }
                        }, Modifier.fillMaxWidth(), accent = Rw.Cyan, icon = IconKind.PULSE, caption = "re-check after installing ARCore or changing camera state")
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun DetectorPreview(bitmap: Bitmap, result: DetectionResult) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Column(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).background(Rw.Ink2).padding(6.dp)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())) {
            val iw = image.width.toFloat(); val ih = image.height.toFloat()
            val scale = min(size.width / iw, size.height / ih)
            val dw = iw * scale; val dh = ih * scale
            val ox = (size.width - dw) / 2f; val oy = (size.height - dh) / 2f
            drawImage(image = image, dstOffset = androidx.compose.ui.unit.IntOffset(ox.toInt(), oy.toInt()), dstSize = androidx.compose.ui.unit.IntSize(dw.toInt(), dh.toInt()))
            result.detections.forEach { d ->
                val l = ox + d.box.left * dw; val t = oy + d.box.top * dh
                val w = d.box.width * dw; val h = d.box.height * dh
                drawRect(Rw.Signal, topLeft = Offset(l, t), size = Size(w, h), style = Stroke(2.5.dp.toPx()))
            }
        }
        Text("Signal boxes are person detections mapped back to source image coordinates.", style = LabelCaps, color = Rw.Muted, modifier = Modifier.padding(top = 4.dp))
    }
}
