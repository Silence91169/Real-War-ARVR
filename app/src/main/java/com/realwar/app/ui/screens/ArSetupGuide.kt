package com.realwar.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.data.ShareUtil
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut

private data class GuideStep(val title: String, val lines: List<String>)

private val guideSteps = listOf(
    GuideStep(
        "HOW HITS WORK",
        listOf(
            "Every player wears one bright colour. The room gives each player their own colour (tap CHANGE MY COLOUR to swap).",
            "Aim the + at a person and fire. The camera sees their colour, so the game knows who you hit and takes their health.",
            "Someone behind a wall can't be seen, so they can't be hit. Shooting an eliminated player never hurts anyone else.",
        ),
    ),
    GuideStep(
        "WHAT TO WEAR",
        listOf(
            "A solid, bright colour on your chest: a T-shirt, a sports bib or a wide armband. Red, blue, green, yellow, purple, pink, cyan or orange.",
            "Two players must never wear the same colour. Black, white, grey and skin are ignored.",
            "Play in good light. Aim at the body (chest); the top of the head counts as a headshot.",
        ),
    ),
    GuideStep(
        "HOST AND JOIN",
        listOf(
            "Everyone connects to the same Wi-Fi, or to the host's phone hotspot.",
            "One phone taps HOST GAME. The others tap JOIN GAME, then tap the room that appears (or type the 6-digit code).",
            "Check everyone's colour in the list, put it on, and the host taps START.",
        ),
    ),
    GuideStep(
        "PLAY",
        listOf(
            "Hold FIRE to keep shooting. Reload when the magazine is empty.",
            "You come back 3 seconds after being eliminated, with a 2-second shield.",
            "Most eliminations wins. Your rank goes up with every elimination.",
        ),
    ),
    GuideStep(
        "MEDKITS AND AMMO (OPTIONAL)",
        listOf(
            "Medkits and ammo crates sit on the floor in front of one wall. To see and grab them, every phone lines up once:",
            "stand on the same spot 2 steps from the wall, aim the + at the same mark (a switch) and tap ALIGN at the top.",
            "Or print Poster A, tape it on that wall at eye level and point at it. A3: print at 100%. A4: \"fit to page\" and pick A4 below.",
        ),
    ),
)

/**
 * Step-by-step "how to play" guide: print and mount the poster, scan it, host/join, play.
 * [onPaperChanged] is told when the A3/A4 choice changes (the AR screen must reopen to apply it).
 */
@Composable
fun ArSetupGuide(graph: AppGraph, onClose: () -> Unit, onPaperChanged: (() -> Unit)? = null) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var a4 by remember { mutableStateOf(graph.settings.posterA4) }
    val poster: ImageBitmap? = remember {
        runCatching {
            context.assets.open("posters/poster_main.jpg").use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
            }
        }.getOrNull()
    }
    val s = guideSteps[step]
    Box(
        Modifier.fillMaxSize().background(Color(0xE6060A10))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.displayCutoutPadding().fillMaxWidth(0.9f).fillMaxHeight(0.86f)
                .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut).padding(18.dp),
        ) {
            // Left: poster preview + share buttons (only on the optional-poster step)
            if (step == 4) Column(Modifier.width(150.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (poster != null) {
                    Image(
                        poster, contentDescription = "Poster A",
                        modifier = Modifier.weight(1f).fillMaxWidth().border(2.dp, Rw.Cyan, RwCut),
                        contentScale = ContentScale.Fit,
                    )
                } else Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(8.dp))
                MinButton("Poster A (optional)", {
                    graph.sound.uiTap()
                    ShareUtil.copyAssetToCache(context, "print/poster_main_A3.pdf", "RealWar_Poster_A.pdf")
                        ?.let { ShareUtil.shareFile(context, it, "application/pdf", "Print Real War Poster A") }
                }, Modifier.fillMaxWidth(), kind = MinButtonKind.GHOST, height = 34.dp, fontSize = 13)
                Spacer(Modifier.height(4.dp))
                MinButton("Poster B (optional)", {
                    graph.sound.uiTap()
                    ShareUtil.copyAssetToCache(context, "print/poster_far_A3.pdf", "RealWar_Poster_B.pdf")
                        ?.let { ShareUtil.shareFile(context, it, "application/pdf", "Print Real War Poster B") }
                }, Modifier.fillMaxWidth(), kind = MinButtonKind.GHOST, height = 30.dp, fontSize = 11)
            }
            if (step == 4) Spacer(Modifier.width(18.dp))
            // Right: the current step
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("HOW TO PLAY", style = BodyS.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = Rw.Signal)
                    Spacer(Modifier.weight(1f))
                    guideSteps.indices.forEach { i ->
                        Box(
                            Modifier.padding(start = 5.dp).size(if (i == step) 10.dp else 7.dp).clip(CircleShape)
                                .background(if (i <= step) Rw.Signal else Rw.Line)
                                .clickable { step = i },
                        )
                    }
                }
                Text("STEP ${step + 1}  ·  ${s.title}", style = DisplayL.copy(fontSize = 24.sp, lineHeight = 26.sp), color = Rw.Text)
                Spacer(Modifier.height(6.dp))
                s.lines.forEachIndexed { i, line ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("${i + 1}.", style = BodyS.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold), color = Rw.Signal, modifier = Modifier.width(20.dp))
                        Text(line, style = BodyS.copy(fontSize = 13.5.sp, lineHeight = 18.sp), color = Rw.TextSoft)
                    }
                }
                if (step == 4) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("I PRINTED ON", style = BodyS.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = Rw.Muted)
                        listOf(false to "A3 (best)", true to "A4").forEach { (isA4, label) ->
                            MinButton(label, {
                                graph.sound.uiTap()
                                if (a4 != isA4) {
                                    a4 = isA4
                                    graph.settings.posterA4 = isA4
                                    onPaperChanged?.invoke()
                                }
                            }, Modifier.width(110.dp), kind = if (a4 == isA4) MinButtonKind.PRIMARY else MinButtonKind.GHOST, height = 32.dp, fontSize = 13)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MinButton("Skip", { graph.sound.uiTap(); graph.settings.arGuideSeen = true; onClose() }, Modifier.width(90.dp), kind = MinButtonKind.TEXT, height = 38.dp, fontSize = 14)
                    Spacer(Modifier.weight(1f))
                    if (step > 0) {
                        MinButton("Back", { graph.sound.uiTap(); step-- }, Modifier.width(110.dp), kind = MinButtonKind.GHOST, height = 38.dp, fontSize = 15)
                        Spacer(Modifier.width(8.dp))
                    }
                    val last = step == guideSteps.lastIndex
                    MinButton(if (last) "Got it" else "Next", {
                        graph.sound.uiTap()
                        if (last) { graph.settings.arGuideSeen = true; onClose() } else step++
                    }, Modifier.width(130.dp), kind = MinButtonKind.PRIMARY, height = 38.dp, fontSize = 16)
                }
            }
        }
    }
}
