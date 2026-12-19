package com.realwar.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.ui.components.FocusRow
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.Panel
import com.realwar.app.ui.components.PrimaryButton
import com.realwar.app.ui.components.RwTopBar
import com.realwar.app.ui.components.MinSwitch
import com.realwar.app.ui.components.SectionLabel
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.components.Tag
import com.realwar.app.ui.theme.BodyM
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.Chakra
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM
import com.realwar.core.vision.NoDetectionPolicy
import java.util.Locale

@Composable
fun SettingsScreen(graph: AppGraph, onBack: () -> Unit) {
    val scroll = rememberScrollState()
    var callsign by remember { mutableStateOf(graph.settings.callsign) }
    var audio by remember { mutableStateOf(graph.settings.audioEnabled) }
    var haptics by remember { mutableStateOf(graph.settings.hapticsEnabled) }
    var debug by remember { mutableStateOf(graph.settings.debugOverlay) }
    var showGun by remember { mutableStateOf(graph.settings.showGunInAr) }
    var colorHits by remember { mutableStateOf(graph.settings.colorHits) }
    var detector by remember { mutableStateOf(graph.settings.detectorEnabled) }
    var governor by remember { mutableStateOf(graph.settings.thermalGovernorEnabled) }
    var policy by remember { mutableStateOf(graph.settings.noDetectionPolicy) }
    var strictDist by remember { mutableStateOf(graph.settings.strictDistanceMeters) }
    var depthMargin by remember { mutableStateOf(graph.settings.baseDepthMarginMeters) }
    var savedNote by remember { mutableStateOf("Changes save instantly") }
    var calBack by remember { mutableStateOf(graph.settings.bodyCalibration.backOffsetMeters) }
    var calDown by remember { mutableStateOf(graph.settings.bodyCalibration.downOffsetMeters) }
    var calRadius by remember { mutableStateOf(graph.settings.bodyCalibration.radiusMeters) }

    Column(Modifier.fillMaxSize().displayCutoutPadding().imePadding()) {
        RwTopBar("Settings", "Operator · veto policy · feedback", onBack = {
            graph.settings.callsign = callsign
            graph.syncSound()
            graph.sound.uiTap(); onBack()
        })
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 10.dp)) {
            SectionLabel("01", "Operator", accent = Rw.Cyan)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth(), accent = Rw.Cyan) {
                Column {
                    Text("CALLSIGN", style = LabelCaps, color = Rw.Muted)
                    Spacer(Modifier.height(7.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2).border(1.dp, Rw.Line, RwCutSmall).padding(horizontal = 12.dp, vertical = 11.dp),
                    ) {
                        BasicTextField(
                            value = callsign,
                            onValueChange = { v ->
                                val clean = v.uppercase().filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.take(16)
                                callsign = clean
                                graph.settings.callsign = clean
                            },
                            singleLine = true,
                            textStyle = BodyM.copy(fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = Rw.Text, letterSpacing = 0.8.sp),
                            cursorBrush = SolidColor(Rw.Signal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Shown on the squad roster and scoreboard. 1–16 characters.", style = BodyS, color = Rw.Muted)
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("02", "Feedback", accent = Rw.Signal)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    ToggleRow("Audio pack", "Laser, hit confirm, elimination, cooling", audio) {
                        audio = it; graph.settings.audioEnabled = it; graph.syncSound(); if (it) graph.sound.uiTap()
                    }
                    Divider()
                    ToggleRow("Haptics", "Fire pulse, hit confirm, damage pattern", haptics) {
                        haptics = it; graph.settings.hapticsEnabled = it; graph.syncSound()
                    }
                    Divider()
                    ToggleRow("Camera colour hits", "Players wear colours; no line-up needed (host's choice applies)", colorHits) {
                        colorHits = it; graph.settings.colorHits = it
                    }
                    Divider()
                    ToggleRow("Show gun in AR", "3D gun model over the camera (off = clean view)", showGun) {
                        showGun = it; graph.settings.showGunInAr = it
                    }
                    Divider()
                    ToggleRow("Debug overlay", "Live tracking, depth, thermal, clock in AR HUD", debug) {
                        debug = it; graph.settings.debugOverlay = it
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("03", "Veto policy", accent = Rw.Amber)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Text("NO PERSON DETECTED AT CROSSHAIR", style = LabelCaps, color = Rw.Muted)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().clip(RwCutSmall).background(Rw.Ink2), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        NoDetectionPolicy.entries.forEach { p ->
                            val selected = policy == p
                            Box(
                                Modifier.weight(1f).clip(RwCutSmall).background(if (selected) Rw.Signal else Color.Transparent).clickable {
                                    policy = p; graph.settings.noDetectionPolicy = p; savedNote = "Saved: ${p.name}"
                                }.padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(p.name, style = LabelS.copy(fontWeight = FontWeight.Bold), color = if (selected) Color.White else Rw.Muted) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (policy) {
                            NoDetectionPolicy.AUTO -> "Default. Under ${String.format(Locale.US, "%.0f", strictDist)} m a missing detection blocks the hit (strict). At longer range geometry is trusted if pose confidence is good (lenient)."
                            NoDetectionPolicy.STRICT -> "Missing person detection always blocks. Safest for bystanders, but can reject honest hits when a person is small or the detector is stale."
                            NoDetectionPolicy.LENIENT -> "Geometry alone may score when no person is detected. Higher recall at range, higher bystander risk. Use only after reviewing your own logs."
                        },
                        style = BodyS, color = Rw.TextSoft,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("AUTO STRICT THRESHOLD  ${String.format(Locale.US, "%.1f", strictDist)} m", style = LabelCaps, color = Rw.Muted)
                    Slider(
                        value = strictDist, onValueChange = { strictDist = it; graph.settings.strictDistanceMeters = it; savedNote = "Saved: threshold" },
                        valueRange = 6f..25f, steps = 18,
                        colors = SliderDefaults.colors(thumbColor = Rw.Signal, activeTrackColor = Rw.Signal, inactiveTrackColor = Rw.Line),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("6 m", style = LabelCaps, color = Rw.Dim); Text("25 m", style = LabelCaps, color = Rw.Dim)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("DEPTH VETO BASE MARGIN  ${String.format(Locale.US, "%.2f", depthMargin)} m", style = LabelCaps, color = Rw.Muted)
                    Slider(
                        value = depthMargin, onValueChange = { depthMargin = it; graph.settings.baseDepthMarginMeters = it; savedNote = "Saved: depth margin" },
                        valueRange = 0.1f..1.2f, steps = 21,
                        colors = SliderDefaults.colors(thumbColor = Rw.Signal, activeTrackColor = Rw.Signal, inactiveTrackColor = Rw.Line),
                    )
                    Text("Depth blocks only when valid, confident, fresh, and nearer than target minus margin(d) = base + 0.012·d². It never blocks without a confident opinion.", style = BodyS, color = Rw.Muted)
                    Spacer(Modifier.height(10.dp))
                    Divider()
                    ToggleRow("Person detector veto", "YOLO26n on LiteRT, high-res crosshair crop", detector) {
                        detector = it; graph.settings.detectorEnabled = it
                    }
                    Divider()
                    ToggleRow("Thermal governor", "Lower detector rate/crop before the OS throttles", governor) {
                        governor = it; graph.settings.thermalGovernorEnabled = it
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("04", "Body model calibration", accent = Rw.Success)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Text("A phone is not a body. These offsets estimate the capsule from a friend's phone pose. Change them only after a real chest-aim calibration session.", style = BodyS, color = Rw.Muted)
                    Spacer(Modifier.height(8.dp))
                    Text("BACK OFFSET  ${String.format(Locale.US, "%.2f", calBack)} m  (phone → body centre)", style = LabelCaps, color = Rw.Muted)
                    Slider(value = calBack, onValueChange = {
                        calBack = it; graph.settings.bodyCalibration = graph.settings.bodyCalibration.copy(backOffsetMeters = it); savedNote = "Saved: body back offset"
                    }, valueRange = 0.1f..1.0f, colors = SliderDefaults.colors(thumbColor = Rw.Signal, activeTrackColor = Rw.Signal, inactiveTrackColor = Rw.Line))
                    Text("DOWN OFFSET  ${String.format(Locale.US, "%.2f", calDown)} m  (eye-level phone → body centre)", style = LabelCaps, color = Rw.Muted)
                    Slider(value = calDown, onValueChange = {
                        calDown = it; graph.settings.bodyCalibration = graph.settings.bodyCalibration.copy(downOffsetMeters = it); savedNote = "Saved: body down offset"
                    }, valueRange = 0.1f..1.0f, colors = SliderDefaults.colors(thumbColor = Rw.Signal, activeTrackColor = Rw.Signal, inactiveTrackColor = Rw.Line))
                    Text("CAPSULE RADIUS  ${String.format(Locale.US, "%.2f", calRadius)} m", style = LabelCaps, color = Rw.Muted)
                    Slider(value = calRadius, onValueChange = {
                        calRadius = it; graph.settings.bodyCalibration = graph.settings.bodyCalibration.copy(radiusMeters = it); savedNote = "Saved: capsule radius"
                    }, valueRange = 0.30f..0.60f, colors = SliderDefaults.colors(thumbColor = Rw.Signal, activeTrackColor = Rw.Signal, inactiveTrackColor = Rw.Line))
                    FocusRow("Capsule height", String.format(Locale.US, "%.2f m (fixed default)", graph.settings.bodyCalibration.heightMeters), icon = IconKind.SHIELD)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.clip(RwCutSmall).border(1.dp, Rw.Line, RwCutSmall).clickable {
                            val d = com.realwar.core.hit.BodyCalibration.DEFAULT
                            graph.settings.resetCalibration(); calBack = d.backOffsetMeters; calDown = d.downOffsetMeters; calRadius = d.radiusMeters
                            savedNote = "Body calibration reset to spec defaults"; graph.sound.uiTap()
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("RESET TO SPEC DEFAULTS", style = LabelCaps, color = Rw.Amber) }
                    Spacer(Modifier.height(6.dp))
                    Text("Tip: if real hits feel unfair, prefer increasing tolerance in logs (replay tool) before changing the body model.", style = LabelS, color = Rw.Dim)
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(savedNote.uppercase(), style = LabelCaps, color = Rw.Muted)
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Done", { graph.settings.callsign = callsign; graph.syncSound(); graph.sound.uiTap(); onBack() }, Modifier.fillMaxWidth(), accent = Rw.Signal, icon = IconKind.CHECK)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Rw.LineSoft))
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TitleM.copy(fontSize = 15.sp), color = Rw.Text)
            Text(subtitle, style = BodyS, color = Rw.Muted)
        }
        Spacer(Modifier.width(10.dp))
        MinSwitch(checked) { onChange(it) }
    }
}
