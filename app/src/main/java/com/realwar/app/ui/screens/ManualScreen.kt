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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.data.ShareUtil
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.Panel
import com.realwar.app.ui.components.RwTopBar
import com.realwar.app.ui.components.SecondaryButton
import com.realwar.app.ui.components.SectionLabel
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.components.Tag
import com.realwar.app.ui.theme.BodyM
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.Chakra
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM

@Composable
fun ManualScreen(graph: AppGraph, onBack: () -> Unit) {
    val scroll = rememberScrollState()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().displayCutoutPadding()) {
        RwTopBar("Field Manual", "How Real War decides a hit", onBack = { graph.sound.uiTap(); onBack() })
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 10.dp)) {
            // Core principle callout
            Panel(Modifier.fillMaxWidth(), accent = Rw.Signal) {
                Column {
                    Text("CORE PRINCIPLE", style = LabelCaps, color = Rw.Signal)
                    Spacer(Modifier.height(4.dp))
                    Text("Identity comes from shared phone poses.\nVision and depth can only veto.", style = TitleM.copy(fontSize = 20.sp, lineHeight = 25.sp), color = Rw.Text)
                    Spacer(Modifier.height(6.dp))
                    Text("A person at the crosshair who matches no in-game player is a bystander. They never register as a hit.", style = BodyS, color = Rw.TextSoft)
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("01", "The hit pipeline", accent = Rw.Signal)
            Spacer(Modifier.height(8.dp))
            PipelineStep("1", "GEOMETRY CREATES", "Ray from the camera pose at frame timestamp t_f vs every tracked player's body capsule, interpolated to t_f (extrapolated <= 150 ms with capped velocity). Nearest hit is the only candidate. No candidate = MISS.", Rw.Cyan)
            Spacer(Modifier.height(8.dp))
            PipelineStep("2", "PERSON DETECTOR VETOES", "YOLO26n runs on a high-res crosshair crop. Detection matching target = confirm. Person at crosshair matching nobody = bystander block. No person at crosshair = strict under 15 m, lenient at range if pose confidence is good.", Rw.Amber)
            Spacer(Modifier.height(8.dp))
            PipelineStep("3", "DEPTH VETOES", "If ARCore Depth at the crosshair is valid, confident, fresh, and nearer than target minus margin(d) = 0.35 + 0.012·d², the shot is blocked by an occluder. Invalid/low-confidence depth has no opinion.", Rw.Success)
            Spacer(Modifier.height(8.dp))
            PipelineStep("4", "FINAL VERDICT", "HIT only if geometry exists and neither veto blocks. Shooter gives instant optimistic feedback, holds the verdict up to ~80 ms for late pose packets, then sends a HitClaim. Host applies health/damage/score; target logs a light sanity check.", Rw.Signal)

            Spacer(Modifier.height(18.dp))
            SectionLabel("02", "Arena setup", accent = Rw.Cyan)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    ManualBullet("PRINT", "Print Poster A. A3 paper: 100% / actual size. A4 paper: \"fit to page\", then choose A4 in How to play. All phones must use the same paper setting.")
                    ManualBullet("MOUNT A", "Tape Poster A flat on a wall at eye level in a bright room, with about 3 m x 4 m of open floor in front. Medkits and ammo crates appear on that floor.")
                    ManualBullet("POSTER B", "Optional, for big halls only: mount Poster B 8 m behind Poster A, facing the same way. At home, skip it.")
                    ManualBullet("SCAN", "Every phone scans Poster A until it says POSTER READY. If aim drifts, look at the poster and tap RE-SYNC.")
                    ManualBullet("LIGHT", "Avoid glare and heavy shadows. Keep the whole poster visible.")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SharePdfButton("Share poster A", "print/poster_main_A3.pdf", "RealWar_Poster_A_ALPHA_A3.pdf", Modifier.weight(1f)) { path, name ->
                            ShareUtil.copyAssetToCache(context, path, name)?.let { ShareUtil.shareFile(context, it, "application/pdf", "Share Real War Poster A") }
                        }
                        SharePdfButton("Share poster B", "print/poster_far_A3.pdf", "RealWar_Poster_B_BRAVO_A3.pdf", Modifier.weight(1f)) { path, name ->
                            ShareUtil.copyAssetToCache(context, path, name)?.let { ShareUtil.shareFile(context, it, "application/pdf", "Share Real War Poster B") }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("03", "Squad link & timing", accent = Rw.Cyan)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    ManualBullet("UDP-LAN", "One phone hosts on port 47800 (hotspot or shared Wi-Fi). Clients enter the host's IPv4 shown in the lobby. Pure UDP, no cloud.")
                    ManualBullet("NEARBY STAR", "Fallback with zero setup: host advertises, clients discover and connect. Uses Google Play services Nearby Connections in P2P_STAR.")
                    ManualBullet("CLOCK SYNC", "Clients NTP-ping the host every second. Offsets are median-filtered; every pose and frame timestamp is converted to host time before comparison.")
                    ManualBullet("BENCHMARK", "Network Lab measures RTT p50/p95/p99, jitter and loss at 20/30 Hz. Pick the transport by data, not theory.")
                    ManualBullet("LOSSLESS LOGS", "Every shot stores its camera, detector boxes, depth sample, peer pose window and policy so docs/replay can re-run the verdict offline.")
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("04", "Rules of engagement", accent = Rw.Amber)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    KeyValue("MODE", "Team Deathmatch 2v2 (supports 2–8, FFA)")
                    KeyValue("WEAPON", "Pulse Rifle · hitscan · 34 damage · 450 ms cooldown")
                    KeyValue("HEALTH / RESPAWN", "100 HP · 3 hits to eliminate · 3 s respawn")
                    KeyValue("VICTORY", "First team to 25 eliminations or leader at 5:00")
                    KeyValue("TRAINING SIM", "Solo FFA vs 3 bots; geometry-only, no camera veto; 3 min; first to 15")
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("05", "Device tiers", accent = Rw.Success)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TierCard("T1", "ARCore + Depth", "Full: geometry + detector + depth veto", Rw.Success, Modifier.weight(1f))
                TierCard("T2", "ARCore only", "Geometry + detector veto. Depth has no opinion.", Rw.Cyan, Modifier.weight(1f))
                TierCard("T3", "No ARCore", "Not a shooter. Training sim, network lab, scoreboard.", Rw.Amber, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text("Check your phone in Device Check. Only ARCore-certified phones can shoot in AR. Depth is on ~85%+ of certified devices, so T2 is expected.", style = BodyS, color = Rw.Muted)

            Spacer(Modifier.height(18.dp))
            SectionLabel("06", "Safety & privacy", accent = Rw.Signal)
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth(), accent = Rw.Signal) {
                Column {
                    Text("LOCAL ONLY. NO CLOUD. NO ACCOUNTS.", style = LabelCaps, color = Rw.Signal)
                    Spacer(Modifier.height(6.dp))
                    Text("This app is for friends playing together in a safe, agreed area. It is not a weapon and should never be used to harass or surprise bystanders. Play in a clear space, stay aware of traffic, stairs and obstacles, and stop if anyone feels uncomfortable. All camera frames, poses, depth samples, thermal data and logs stay on your phones. Nothing is uploaded.", style = BodyS, color = Rw.TextSoft)
                }
            }

            Spacer(Modifier.height(18.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Text("WORKING ASSUMPTIONS", style = LabelCaps, color = Rw.Cyan)
                    Spacer(Modifier.height(6.dp))
                    Text("4 players (2v2), indoor + outdoor, hitscan-only rules, any phone may host. These defaults are isolated in GameRules and can be changed without touching the hit resolver. Update them in docs/ASSUMPTIONS_AND_QUESTIONS.md.", style = BodyS, color = Rw.TextSoft)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Credits: Chakra Petch & JetBrains Mono (SIL OFL, see assets/licenses); posters use Unsplash-licensed photographs; YOLO26n (Ultralytics) exported to LiteRT. ARCore & Nearby Connections are Google Play services.", style = LabelS, color = Rw.Dim)
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun PipelineStep(num: String, title: String, body: String, accent: Color) {
    Panel(Modifier.fillMaxWidth()) {
        Row {
            Box(Modifier.size(30.dp).clip(RwCutSmall).background(accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Text(num, style = MonoM.copy(fontWeight = FontWeight.Bold), color = accent)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = BodyM.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.8.sp), color = accent)
                Spacer(Modifier.height(3.dp))
                Text(body, style = BodyS, color = Rw.TextSoft)
            }
        }
    }
}

@Composable
private fun ManualBullet(tag: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(tag, style = LabelCaps, color = Rw.Cyan, modifier = Modifier.width(104.dp).padding(top = 2.dp))
        Text(text, style = BodyS, color = Rw.TextSoft, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun KeyValue(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(k, style = LabelCaps, color = Rw.Muted, modifier = Modifier.width(120.dp).padding(top = 2.dp))
        Text(v, style = BodyS, color = Rw.Text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TierCard(tier: String, title: String, body: String, accent: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(RwCutSmall).background(Rw.Panel).border(1.dp, accent.copy(alpha = 0.35f), RwCutSmall).padding(10.dp)) {
        Text(tier, style = DisplayL.copy(fontSize = 24.sp, lineHeight = 26.sp), color = accent)
        Text(title.uppercase(), style = LabelCaps, color = Rw.Text, modifier = Modifier.padding(top = 3.dp))
        Spacer(Modifier.height(6.dp))
        Text(body, style = LabelS.copy(lineHeight = 14.sp), color = Rw.Muted)
    }
}

@Composable
private fun SharePdfButton(label: String, assetPath: String, exportName: String, modifier: Modifier = Modifier, onClick: (String, String) -> Unit) {
    Row(
        modifier.clip(RwCutSmall).background(Rw.PanelHigh).border(1.dp, Rw.Cyan.copy(alpha = 0.45f), RwCutSmall)
            .clickable { onClick(assetPath, exportName) }.padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TacticalIcon(IconKind.BOOK, Rw.Cyan, size = 16.dp)
        Spacer(Modifier.width(7.dp))
        Text(label.uppercase(), style = LabelCaps, color = Rw.Text)
    }
}
