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
 * Choose Mode: 3 vibrant cards; both FREE FOR ALL and TEAMS offer explicit CREATE and JOIN
 * actions so players can host or join either AR multiplayer mode directly.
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
    fun gated(action: () -> Unit) {
        graph.sound.uiTap()
        if (graph.settings.safetyAccepted) action() else pending = action
    }
    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            EmberTopBar("Choose Mode", onBack = { graph.sound.uiTap(); onBack() })
            Row(
                Modifier.fillMaxWidth().weight(1f).displayCutoutPadding().padding(horizontal = 32.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ModeCard(
                    kind = ModeKind.SOLO, title = "SOLO", accent = Rw.Success,
                    desc = "AR drones  ·  wave defense",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { gated(onSolo) },
                )
                MultiplayerModeCard(
                    kind = ModeKind.FFA,
                    title = "FREE FOR ALL",
                    desc = "AR  ·  Last one standing",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onCreate = { gated { onArHost("FREE_FOR_ALL") } },
                    onJoin = { gated { onArJoin("FREE_FOR_ALL") } },
                )
                MultiplayerModeCard(
                    kind = ModeKind.TEAMS,
                    title = "TEAMS",
                    desc = "AR  ·  2v2 squad match",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onCreate = { gated { onArHost("TEAM_DEATHMATCH") } },
                    onJoin = { gated { onArJoin("TEAM_DEATHMATCH") } },
                )
            }
        }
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
private fun ModeCard(kind: ModeKind, title: String, accent: Color, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            ModeArt(kind, Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = DisplayL.copy(fontSize = 26.sp, lineHeight = 26.sp), color = Rw.Text, maxLines = 1)
            Text(desc, style = BodyS.copy(fontSize = 12.5.sp), color = Rw.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            MinButton("Play Solo", onClick, Modifier.fillMaxWidth().height(40.dp), kind = MinButtonKind.PRIMARY, height = 40.dp, fontSize = 16)
        }
    }
}

@Composable
private fun MultiplayerModeCard(
    kind: ModeKind,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
) {
    Column(modifier.clip(RwCut).background(Rw.Panel).border(1.dp, Rw.Line, RwCut)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            ModeArt(kind, Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = DisplayL.copy(fontSize = 26.sp, lineHeight = 26.sp), color = Rw.Text, maxLines = 1)
            Text(desc, style = BodyS.copy(fontSize = 12.5.sp), color = Rw.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MinButton("Create", onCreate, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 40.dp, fontSize = 16)
                MinButton("Join", onJoin, Modifier.weight(1f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 40.dp, fontSize = 16)
            }
        }
    }
}
