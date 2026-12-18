package com.realwar.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.data.ShareUtil
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.MonoBadge
import com.realwar.app.ui.components.Panel
import com.realwar.app.ui.components.PrimaryButton
import com.realwar.app.ui.components.RadarMark
import com.realwar.app.ui.components.ScanBar
import com.realwar.app.ui.components.SecondaryButton
import com.realwar.app.ui.components.SectionLabel
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.components.Tag
import com.realwar.app.ui.theme.BodyM
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.Chakra
import com.realwar.app.ui.theme.DisplayXL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.Mono
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM

@Composable
fun HomeScreen(
    graph: AppGraph,
    onDeployAr: () -> Unit,
    onSolo: () -> Unit,
    onNetworkLab: () -> Unit,
    onDeviceCheck: () -> Unit,
    onManual: () -> Unit,
    onSettings: () -> Unit,
    onShareLog: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scroll = rememberScrollState()
    val sessions = remember { graph.telemetry.listSessions() }
    val recent = sessions.firstOrNull()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
    ) {
        Spacer(Modifier.height(10.dp))
        // Brand strip
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RwCutSmall).background(Rw.Signal.copy(alpha = 0.16f)).border(1.dp, Rw.Signal.copy(alpha = 0.6f), RwCutSmall),
                contentAlignment = Alignment.Center,
            ) { TacticalIcon(IconKind.CROSSHAIR, Rw.Signal, size = 20.dp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("REAL WAR", style = BodyM.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 2.4.sp), color = Rw.Text)
                Text("LOCAL AR LASER TAG", style = LabelCaps, color = Rw.Muted)
            }
            Tag("OFFLINE", Rw.Success)
        }
        Spacer(Modifier.height(14.dp))
        ScanBar(Modifier.fillMaxWidth(), color = Rw.Signal.copy(alpha = 0.7f))

        // Hero block
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            RadarMark(Modifier.align(Alignment.TopEnd).size(232.dp).padding(top = 8.dp), accent = Rw.Signal, secondary = Rw.Cyan)
            Column(Modifier.align(Alignment.BottomStart).padding(bottom = 6.dp)) {
                Text("PERSONAL ARENA  //  BUILD 1.0", style = LabelCaps, color = Rw.Cyan)
                Spacer(Modifier.height(6.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Rw.Text)) { append("REAL ") }
                        withStyle(SpanStyle(color = Rw.Signal)) { append("WAR") }
                    },
                    style = DisplayXL.copy(fontSize = 54.sp, lineHeight = 54.sp, letterSpacing = 1.sp),
                )
                Spacer(Modifier.height(6.dp))
                Text("Shoot friends. Not bystanders.", style = BodyM.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.sp), color = Rw.TextSoft)
                Spacer(Modifier.height(5.dp))
                Text("Identity comes from shared phone poses.\nVision and depth can only veto a hit.", style = BodyS, color = Rw.Muted)
            }
        }

        Spacer(Modifier.height(12.dp))
        // Primary AR deploy
        PrimaryButton(
            text = "Deploy // AR Match",
            caption = "ARCore camera · scan poster · squad link",
            icon = IconKind.CROSSHAIR,
            onClick = { graph.sound.uiTap(); onDeployAr() },
            modifier = Modifier.fillMaxWidth(),
            height = 66.dp,
        )
        Spacer(Modifier.height(10.dp))
        SecondaryButton(
            text = "Solo Training Sim",
            caption = "3 bots · geometry-only · no camera veto",
            icon = IconKind.BOLT,
            accent = Rw.Cyan,
            onClick = { graph.sound.uiTap(); onSolo() },
            modifier = Modifier.fillMaxWidth(),
            height = 58.dp,
        )

        Spacer(Modifier.height(18.dp))
        // Operator card
        Panel(Modifier.fillMaxWidth(), accent = Rw.Cyan) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ACTIVE OPERATOR", style = LabelCaps, color = Rw.Muted)
                        Spacer(Modifier.height(2.dp))
                        Text(graph.settings.callsign, style = TitleM, color = Rw.Text)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("VISION POLICY", style = LabelCaps, color = Rw.Muted)
                        Spacer(Modifier.height(4.dp))
                        Tag(graph.settings.noDetectionPolicy.name, if (graph.settings.noDetectionPolicy.name == "AUTO") Rw.Cyan else Rw.Amber)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag("Local only", Rw.Success)
                    Tag("No cloud", Rw.Cyan)
                    Tag("No account", Rw.Muted)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("01", "Field kit", accent = Rw.Signal)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KitTile(Modifier.weight(1f), IconKind.WIFI, "Network Lab", "UDP / NEARBY · RTT + LOSS", Rw.Cyan) { onNetworkLab() }
            KitTile(Modifier.weight(1f), IconKind.PHONE, "Device Check", "M0 TIER · DEPTH · CAMERA", Rw.Amber) { onDeviceCheck() }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KitTile(Modifier.weight(1f), IconKind.BOOK, "Field Manual", "POSTERS · RULES · SAFETY", Rw.Success) { onManual() }
            KitTile(Modifier.weight(1f), IconKind.SLIDERS, "Settings", "CALLSIGN · VETO POLICY", Rw.Signal) { onSettings() }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("02", "Black box", accent = Rw.Signal)
        Spacer(Modifier.height(10.dp))
        Panel(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Rw.Success))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("LOG STREAM ACTIVE", style = LabelCaps, color = Rw.Success)
                        Text(recent?.id ?: graph.telemetry.currentSessionId, style = MonoM, color = Rw.Text)
                    }
                    Box(
                        Modifier.clip(RwCutSmall).border(1.dp, Rw.Line, RwCutSmall).clickable { graph.sound.uiTap(); onShareLog() }.padding(horizontal = 10.dp, vertical = 7.dp),
                    ) { Text("EXPORT", style = LabelCaps, color = Rw.Cyan) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MonoBadge("shots+s", "${graph.telemetry.totalLinesLogged()} lines", Rw.Cyan, Modifier.weight(1f))
                    MonoBadge("kept", "${sessions.size} sessions", Rw.Muted, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text("Every shot logs full geometry + policy context; per-second telemetry logs poses, depth, detector and thermal. Export JSONL and run tools/replay.", style = BodyS, color = Rw.Muted)
            }
        }

        Spacer(Modifier.height(22.dp))
        Text(
            "FRIENDS ONLY  •  NO ANTI-CHEAT  •  ARCore-certified phones for AR, any phone for training",
            style = LabelCaps, color = Rw.Dim, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TacticalIcon(IconKind.SHIELD, Rw.Dim, size = 14.dp)
            Spacer(Modifier.width(6.dp))
            Text("SESSION ${graph.telemetry.currentSessionId}  •  ${graph.telemetry.phoneModel.uppercase()}", style = LabelCaps, color = Rw.Dim)
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun KitTile(modifier: Modifier, icon: IconKind, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RwCutSmall)
            .background(Rw.Panel.copy(alpha = 0.94f))
            .border(1.dp, Rw.LineSoft, RwCutSmall)
            .clickable(onClick = onClick)
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RwCutSmall).background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) { TacticalIcon(icon, accent, size = 19.dp) }
            Spacer(Modifier.weight(1f))
            TacticalIcon(IconKind.CHEVRON_RIGHT, Rw.Dim, size = 15.dp)
        }
        Spacer(Modifier.height(12.dp))
        Text(title.uppercase(), style = BodyM.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.4.sp), color = Rw.Text)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, style = LabelCaps, color = Rw.Muted, maxLines = 2, lineHeight = 13.sp)
    }
}
