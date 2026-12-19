package com.realwar.app.ui.screens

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.data.PlayerRank
import com.realwar.app.ui.components.EmberField
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall

/** Compact chip for the Home top bar: name, rank and region. Tap to open the profile. */
@Composable
fun ProfileChip(graph: AppGraph, version: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val s = graph.settings
    @Suppress("UNUSED_EXPRESSION") version // recompose after edits
    val rank = s.rank
    Row(
        modifier.clip(RwCutSmall).background(Color(0x99113566)).border(1.dp, Rw.Line, RwCutSmall)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankBadge(rank.index, 24)
        Spacer(Modifier.width(7.dp))
        Column {
            Text(displayName(s.callsign), style = BodyS.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = Rw.Text, maxLines = 1)
            Text(
                rank.title + "  ·  " + s.region.ifBlank { "SET REGION" }.uppercase(),
                style = BodyS.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = Rw.Signal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun displayName(callsign: String) = if (callsign.equals("OPERATOR", true)) "SET YOUR NAME" else callsign

/** Chevron-stripe badge; more stripes for higher ranks. */
@Composable
fun RankBadge(index: Int, sizeDp: Int) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(Rw.Panel).border(1.5.dp, Rw.Signal, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("${index + 1}", style = DisplayL.copy(fontSize = (sizeDp * 0.5f).sp, lineHeight = (sizeDp * 0.55f).sp), color = Rw.Signal)
    }
}

/** Full-screen profile editor: name, region, rank progress and lifetime stats. */
@Composable
fun ProfileSheet(graph: AppGraph, onClose: () -> Unit) {
    val s = graph.settings
    var name by remember { mutableStateOf(if (s.callsign.equals("OPERATOR", true)) "" else s.callsign) }
    var region by remember { mutableStateOf(s.region) }
    val kills = s.careerKills
    val rank = PlayerRank.forKills(kills)
    fun save() {
        s.callsign = name.ifBlank { "OPERATOR" }
        s.region = region
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xE6060A10))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.displayCutoutPadding().fillMaxWidth(0.9f).fillMaxHeight(0.88f)
                .clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut).padding(16.dp),
        ) {
            // Left: rank card
            Column(Modifier.width(220.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("YOUR RANK", style = BodyS.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = Rw.Muted)
                Spacer(Modifier.height(6.dp))
                RankBadge(rank.index, 64)
                Spacer(Modifier.height(6.dp))
                Text(rank.title, style = DisplayL.copy(fontSize = 26.sp, lineHeight = 28.sp), color = Rw.Text)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RwCutSmall).background(Rw.Line)) {
                    Box(Modifier.fillMaxWidth(rank.progress(kills)).fillMaxHeight().background(Rw.Signal))
                }
                Text(
                    rank.nextKills?.let { "${it - kills} more eliminations to ${PlayerRank.LADDER[rank.index + 1].first}" } ?: "Top rank reached",
                    style = BodyS.copy(fontSize = 11.5.sp), color = Rw.TextSoft, modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("ELIMS", "$kills"); Stat("MATCHES", "${s.careerMatches}"); Stat("WINS", "${s.careerWins}")
                }
            }
            Spacer(Modifier.width(18.dp))
            // Right: name + region
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text("PROFILE", style = DisplayL.copy(fontSize = 24.sp, lineHeight = 26.sp), color = Rw.Text)
                Spacer(Modifier.height(6.dp))
                Text("NAME (friends see this in the room)", style = BodyS.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = Rw.Muted)
                EmberField(name, { name = it.filter { c -> c.isLetterOrDigit() || c == ' ' || c == '_' || c == '-' }.take(16).uppercase() }, Modifier.fillMaxWidth(), placeholder = "Type your name", textSize = 15)
                Spacer(Modifier.height(8.dp))
                Text("REGION", style = BodyS.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = Rw.Muted)
                Spacer(Modifier.height(4.dp))
                PlayerRank.REGIONS.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        row.forEach { r ->
                            val sel = r == region
                            Text(
                                r.uppercase(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = BodyS.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                                color = if (sel) Color(0xFF14181D) else Rw.TextSoft,
                                modifier = Modifier.weight(1f).clip(RwCutSmall).background(if (sel) Rw.Signal else Rw.PanelHigh)
                                    .clickable { graph.sound.uiTap(); region = r }.padding(horizontal = 6.dp, vertical = 7.dp),
                            )
                        }
                        repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MinButton("Cancel", { graph.sound.uiTap(); onClose() }, Modifier.width(110.dp), kind = MinButtonKind.GHOST, height = 38.dp, fontSize = 15)
                    Spacer(Modifier.weight(1f))
                    MinButton("Save", { graph.sound.uiTap(); save(); onClose() }, Modifier.width(140.dp), kind = MinButtonKind.PRIMARY, height = 38.dp, fontSize = 16)
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = DisplayL.copy(fontSize = 22.sp, lineHeight = 24.sp), color = Rw.Text)
        Text(label, style = BodyS.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = Rw.Muted)
    }
}
