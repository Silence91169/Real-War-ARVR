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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.ui.components.CornerBrackets
import com.realwar.app.ui.components.EmberTopBar
import com.realwar.app.ui.components.FlatTag
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.components.ModeArt
import com.realwar.app.ui.components.ModeKind
import com.realwar.app.ui.components.RwBackdrop
import com.realwar.app.ui.components.SafetyModal
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut

/**
 * UI v3 Choose Mode: 3 flat carbon cards (art + title + one line, no boxes/brackets); TEAMS
 * carries the only nested actions (CREATE ROOM ember primary + JOIN ROOM ghost).
 */
@Composable
fun ChooseModeScreen(
    graph: AppGraph,
    onSolo: () -> Unit,
    onArHost: (String) -> Unit,
    onArJoin: (String) -> Unit,
    onBack: () -> Unit,
) {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showGuide by remember { mutableStateOf(!graph.settings.arGuideSeen) }
    fun gated(action: () -> Unit) {
        graph.sound.uiTap()
        if (graph.settings.safetyAccepted) action() else pending = action
    }
    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            EmberTopBar("Choose Mode", onBack = { graph.sound.uiTap(); onBack() }, trailing = {
                MinButton("How to play  ·  Poster", { graph.sound.uiTap(); showGuide = true }, Modifier.width(230.dp), kind = MinButtonKind.GHOST, height = 34.dp, fontSize = 14)
            })
            Row(
                Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 32.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ModeCard(
                    kind = ModeKind.SOLO, title = "SOLO", accent = Rw.Success,
                    who = "1 phone  ·  practice on your own",
                    how = "Shoot AR drones that fly around your real room. Survive the waves.",
                    primary = "Play" to { gated(onSolo) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                ModeCard(
                    kind = ModeKind.FFA, title = "FREE FOR ALL", accent = Rw.Signal,
                    who = "2 to 8 phones  ·  everyone vs everyone",
                    how = "No teams. Shoot anyone you see. First to 15 eliminations wins.",
                    primary = "Host Game" to { gated { onArHost("FREE_FOR_ALL") } },
                    secondary = "Join Game" to { gated { onArJoin("FREE_FOR_ALL") } },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                ModeCard(
                    kind = ModeKind.TEAMS, title = "TEAMS", accent = Rw.Cyan,
                    who = "2 to 8 phones  ·  ALPHA vs BRAVO",
                    how = "Split into two teams. No friendly fire. First team to 25 eliminations wins.",
                    primary = "Host Game" to { gated { onArHost("TEAM_DEATHMATCH") } },
                    secondary = "Join Game" to { gated { onArJoin("TEAM_DEATHMATCH") } },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        if (showGuide) ArSetupGuide(graph, onClose = { showGuide = false })
        pending?.let { action ->
            SafetyModal(
                onAgree = {
                    graph.settings.safetyAccepted = true
                    pending = null
                    action()
                },
                onBack = { pending = null },
            )
        }
    }
}

@Composable
private fun ModeCard(
    kind: ModeKind, title: String, accent: Color, who: String, how: String,
    primary: Pair<String, () -> Unit>, secondary: Pair<String, () -> Unit>? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            ModeArt(kind, Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, style = DisplayL.copy(fontSize = 24.sp, lineHeight = 24.sp), color = Rw.Text, maxLines = 1)
            Text(who, style = BodyS.copy(fontSize = 12.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(how, style = BodyS.copy(fontSize = 12.sp, lineHeight = 15.sp), color = Rw.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MinButton(primary.first, primary.second, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 38.dp, fontSize = 15)
                secondary?.let { MinButton(it.first, it.second, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 38.dp, fontSize = 15) }
            }
        }
    }
}
