package com.realwar.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.AppGraph
import com.realwar.app.R
import com.realwar.app.data.SoloRunRecord
import com.realwar.app.data.WeaponSpec
import com.realwar.app.data.Weapons
import com.realwar.app.ui.components.BrandMark
import com.realwar.app.ui.components.CornerBrackets
import com.realwar.app.ui.components.EmberTabs
import com.realwar.app.ui.components.FlatTag
import com.realwar.app.ui.components.GhostIconButton
import com.realwar.app.ui.components.Hairline
import com.realwar.app.ui.components.HoloPedestal
import com.realwar.app.ui.components.IconKind
import com.realwar.app.ui.components.MinButton
import com.realwar.app.ui.components.MinButtonKind
import com.realwar.app.ui.components.RwBackdrop
import com.realwar.app.ui.components.RwSheet
import com.realwar.app.ui.components.StageLoadingIndicator
import com.realwar.app.ui.components.StatRow
import com.realwar.app.ui.components.TacticalIcon
import com.realwar.app.ui.components.WeaponThumb
import com.realwar.app.ui.gl.StageBone
import com.realwar.app.ui.gl.WeaponStage3D
import com.realwar.app.ui.gl.weaponModelAsset
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.DisplayXL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.MonoL
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM

private enum class HomeTab(val label: String) { HOME("HOME"), ARMORY("ARMORY"), RANKINGS("RANKINGS") }

/**
 * UI v3 "Ember Carbon" home shell: carbon backdrop, 3 text tabs + gear menu, 3D weapon stage,
 * one ember focal CTA. Nothing else.
 */
@Composable
fun LightHomeShell(
    graph: AppGraph,
    onPlay: () -> Unit,
    onGuide: () -> Unit,
    onSettings: () -> Unit,
    onNetworkLab: () -> Unit,
    onDeviceCheck: () -> Unit,
) {
    var tab by remember { mutableStateOf(HomeTab.HOME) }
    var menuOpen by remember { mutableStateOf(false) }
    var profileOpen by remember { mutableStateOf(false) }
    var profileVersion by remember { mutableStateOf(0) }
    val lines = graph.telemetry.totalLinesLogged()
    RwBackdrop {
        Column(Modifier.fillMaxSize()) {
            LightTopBar(
                active = tab.label,
                callsign = graph.settings.callsign,
                profile = { ProfileChip(graph, profileVersion, onClick = { graph.sound.uiTap(); profileOpen = true }) },
                onHome = { tab = HomeTab.HOME },
                onArmory = { tab = HomeTab.ARMORY },
                onRankings = { tab = HomeTab.RANKINGS },
                onMenu = { menuOpen = true },
            )
            Box(Modifier.fillMaxWidth().weight(1f).displayCutoutPadding()) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                    label = "hometab",
                    modifier = Modifier.fillMaxSize(),
                ) { t ->
                    when (t) {
                        HomeTab.HOME -> HomeHeroTab(graph, onPlay)
                        HomeTab.ARMORY -> ArmoryTab(graph, onTry = { onPlay() })
                        HomeTab.RANKINGS -> RankingsTab(graph)
                    }
                }
            }
        }
        if (profileOpen) ProfileSheet(graph, onClose = { profileOpen = false; profileVersion++ })
        if (menuOpen) {
            HomeMenuSheet(
                lines = lines,
                onDismiss = { menuOpen = false },
                onGuide = { menuOpen = false; onGuide() },
                onNetworkLab = { menuOpen = false; onNetworkLab() },
                onDeviceCheck = { menuOpen = false; onDeviceCheck() },
                onSettings = { menuOpen = false; onSettings() },
            )
        }
    }
}

@Composable
private fun LightTopBar(
    active: String,
    callsign: String,
    profile: @Composable () -> Unit,
    onHome: () -> Unit,
    onArmory: () -> Unit,
    onRankings: () -> Unit,
    onMenu: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().displayCutoutPadding().height(52.dp).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                BrandMark(Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                profile()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf(
                    Triple("HOME", active == "HOME", onHome),
                    Triple("ARMORY", active == "ARMORY", onArmory),
                    Triple("RANKINGS", active == "RANKINGS", onRankings),
                ).forEach { (label, sel, onClick) ->
                    Column(
                        Modifier.fillMaxHeight().clickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
                        ).padding(horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            label,
                            style = TitleM.copy(fontSize = 17.sp, lineHeight = 18.sp, letterSpacing = 1.4.sp),
                            color = if (sel) Rw.Text else Rw.Muted,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(7.dp))
                        Box(Modifier.width(30.dp).height(2.5.dp).background(if (sel) Rw.Signal else Color.Transparent))
                    }
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                GhostIconButton(IconKind.SLIDERS, onMenu, size = 38.dp, tint = Rw.TextSoft)
            }
        }
        Hairline(Modifier.fillMaxWidth(), color = Rw.Line.copy(alpha = 0.55f))
    }
}

@Composable
private fun HomeMenuSheet(
    lines: Long,
    onDismiss: () -> Unit,
    onGuide: () -> Unit,
    onNetworkLab: () -> Unit,
    onDeviceCheck: () -> Unit,
    onSettings: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().displayCutoutPadding()
            .background(Color(0xC0050709))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = 50.dp, end = 14.dp).width(292.dp)
                .clip(RwCut).background(RwSheet).border(1.dp, Rw.Line, RwCut)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(Rw.Signal))
            MenuRow(IconKind.BOOK, "Field Manual", onGuide)
            Hairline(Modifier.padding(horizontal = 14.dp), color = Rw.LineSoft)
            MenuRow(IconKind.WIFI, "Network Lab", onNetworkLab)
            Hairline(Modifier.padding(horizontal = 14.dp), color = Rw.LineSoft)
            MenuRow(IconKind.PHONE, "Device Check", onDeviceCheck)
            Hairline(Modifier.padding(horizontal = 14.dp), color = Rw.LineSoft)
            MenuRow(IconKind.SLIDERS, "Settings", onSettings)
            Hairline(Modifier.fillMaxWidth(), color = Rw.Line)
            Text(
                "LOCAL OPS  ·  $lines LOGGED  ·  NO ACCOUNT",
                style = MicroTech, color = Rw.Dim, maxLines = 1,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun MenuRow(icon: IconKind, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
        ).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TacticalIcon(icon, Rw.TextSoft, size = 18.dp)
        Spacer(Modifier.width(12.dp))
        Text(label, style = TitleM.copy(fontSize = 16.sp, lineHeight = 18.sp), color = Rw.Text, modifier = Modifier.weight(1f))
        Text("›", style = TitleM.copy(fontSize = 18.sp), color = Rw.Dim)
    }
}

// ---------------------------------------------------------------------------------------------
// HOME — weapon name + 3 stats + 3D stage + PLAY
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomeHeroTab(graph: AppGraph, onPlay: () -> Unit) {
    val weapon = graph.settings.weapon
    var stageReady by remember(weapon.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        // Full-width unobstructed 3D weapon showcase centered above the studio floor
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth(0.76f).fillMaxHeight(0.84f).padding(bottom = 34.dp),
        ) {
            HoloPedestal(
                StageBone,
                Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.62f).height(64.dp),
                intensity = 0.72f,
            )
            WeaponStage3D(
                assetPath = weaponModelAsset(weapon.id),
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (stageReady) 1f else 0f },
                initialYaw = 158f,
                initialPitch = -6f,
                autoSpinDeg = 0f,
                zoom = 0.88f,
                interactive = true,
                onStageReady = { stageReady = true },
            )
            if (!stageReady) StageLoadingIndicator(Modifier.align(Alignment.Center).size(24.dp), Rw.Signal)
        }

        // Aligned lower-third anchor bar: weapon identity (left) + PLAY CTA (right) on one baseline
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 32.dp, vertical = 22.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                FlatTag("${weapon.classLabel}  ·  ${weapon.rarity}", Rw.Signal)
                Spacer(Modifier.height(2.dp))
                Text(
                    weapon.name,
                    style = DisplayXL.copy(fontSize = 48.sp, lineHeight = 46.sp),
                    color = Rw.Text,
                    maxLines = 1,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    HeroStatInline("DMG", "${weapon.damage}")
                    Box(Modifier.width(1.dp).height(14.dp).background(Rw.Line))
                    HeroStatInline("MAG", "${weapon.magSize}")
                    Box(Modifier.width(1.dp).height(14.dp).background(Rw.Line))
                    HeroStatInline("RPM", "${weapon.rpm}")
                }
            }
            MinButton(
                "PLAY",
                onPlay,
                Modifier.width(204.dp).height(58.dp),
                kind = MinButtonKind.PRIMARY,
                height = 58.dp,
                fontSize = 28,
            )
        }
    }
}

@Composable
private fun HeroStatInline(label: String, value: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MicroTech, color = Rw.Muted, modifier = Modifier.padding(bottom = 2.dp))
        Text(value, style = MonoL.copy(fontSize = 22.sp, lineHeight = 22.sp), color = Rw.Text)
    }
}

// ---------------------------------------------------------------------------------------------
// ARMORY
// ---------------------------------------------------------------------------------------------

@Composable
private fun ArmoryTab(graph: AppGraph, onTry: () -> Unit) {
    var kit by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf(graph.settings.weaponId) }
    val selected = Weapons.byId(selectedId)
    val equipped = graph.settings.weaponId
    var stageReady by remember(selected.id, kit) { mutableStateOf(false) }
    Row(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp)) {
        // Left: open brightly-lit 3D stage + bottom weapon selector cards
        Column(Modifier.weight(0.55f).fillMaxHeight()) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (!kit) {
                    HoloPedestal(
                        StageBone,
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.70f).height(54.dp).padding(bottom = 2.dp),
                        intensity = 0.72f,
                    )
                    WeaponStage3D(
                        assetPath = weaponModelAsset(selected.id),
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (stageReady) 1f else 0f },
                        initialYaw = 158f, initialPitch = -6f, autoSpinDeg = 0f, zoom = 0.86f, interactive = true,
                        onStageReady = { stageReady = true },
                    )
                    if (!stageReady) StageLoadingIndicator(Modifier.align(Alignment.Center).size(22.dp), Rw.Signal)
                } else {
                    KitFlow(Modifier.fillMaxSize().padding(end = 10.dp, bottom = 10.dp))
                }
            }
            if (!kit) {
                Spacer(Modifier.height(8.dp))
                // 15 weapons: horizontally scrolling armory strip (equipped weapon first in view).
                val listState = androidx.compose.foundation.lazy.rememberLazyListState(
                    initialFirstVisibleItemIndex = Weapons.all.indexOfFirst { it.id == equipped }.coerceAtLeast(0),
                )
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.fillMaxWidth().height(64.dp), state = listState,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(Weapons.all.size) { i ->
                        val w = Weapons.all[i]
                        WeaponCard(w, selected = w.id == selectedId, equipped = w.id == equipped, modifier = Modifier.width(112.dp).fillMaxHeight()) {
                            selectedId = w.id
                            graph.sound.uiTap()
                        }
                    }
                }
            }
        }
        // Right: title + mode switch + clean borderless stats + bottom-aligned actions
        Column(Modifier.weight(0.45f).fillMaxHeight().padding(start = 28.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlatTag(if (!kit) "${selected.classLabel}  ·  ${selected.rarity}" else "AR VETO PIPELINE", Rw.Signal, Modifier.weight(1f))
                EmberTabs(
                    listOf("WEAPONS", "KIT"),
                    selectedIndex = if (kit) 1 else 0,
                    onSelect = { kit = it == 1 },
                )
            }
            Text(
                if (!kit) selected.name else "VETO KIT",
                style = DisplayL.copy(fontSize = 32.sp, lineHeight = 32.sp),
                color = Rw.Text, maxLines = 1,
            )
            Spacer(Modifier.height(10.dp))
            if (!kit) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    selected.statBars.forEach { (label, pair) ->
                        StatRow(
                            label, pair.first,
                            Modifier.fillMaxWidth().height(19.dp),
                            barFraction = pair.second,
                            barColor = Rw.Signal,
                            labelWidth = 74.dp, valueWidth = 64.dp,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    selected.blurb,
                    style = BodyS.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                    color = Rw.TextSoft, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MinButton("Try", {
                        graph.settings.weaponId = selectedId
                        graph.sound.uiTap(); onTry()
                    }, Modifier.weight(0.85f).fillMaxHeight(), kind = MinButtonKind.GHOST, height = 48.dp, fontSize = 18)
                    if (equipped == selected.id) {
                        Row(
                            Modifier.weight(1.25f).fillMaxHeight()
                                .clip(RwCut)
                                .background(Rw.Success.copy(alpha = 0.16f))
                                .border(1.dp, Rw.Success.copy(alpha = 0.7f), RwCut),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TacticalIcon(IconKind.CHECK, Rw.Success, size = 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("EQUIPPED", style = DisplayL.copy(fontSize = 19.sp, lineHeight = 19.sp), color = Rw.Success)
                        }
                    } else {
                        MinButton("Equip", {
                            graph.settings.weaponId = selectedId
                            graph.sound.uiTap()
                        }, Modifier.weight(1.25f).fillMaxHeight(), kind = MinButtonKind.PRIMARY, height = 48.dp, fontSize = 19)
                    }
                }
            } else {
                Text(
                    "Veto modules run inside AR matches: shared poses create hits; detection and depth can only cancel them.",
                    style = BodyS.copy(fontSize = 13.sp, lineHeight = 18.sp), color = Rw.TextSoft,
                )
                Spacer(Modifier.height(14.dp))
                val mods = listOf(
                    Triple("Person detector", "YOLO26n · LiteRT", 0.86f),
                    Triple("Depth veto", "ARCore depth confidence", 0.74f),
                    Triple("Clock sync", "NTP 4-timestamp", 0.92f),
                    Triple("Thermal governor", "10 → 5 → 3 Hz", 0.80f),
                )
                mods.forEachIndexed { i, (name, sub, bar) ->
                    if (i > 0) Hairline(Modifier.fillMaxWidth(), color = Rw.LineSoft)
                    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = TitleM.copy(fontSize = 16.sp, lineHeight = 17.sp), color = Rw.Text)
                            FlatTag(sub, Rw.Muted)
                        }
                        Box(Modifier.width(104.dp).height(4.dp).background(Rw.LineSoft)) {
                            Box(Modifier.fillMaxWidth(bar).fillMaxHeight().background(Rw.Success))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponCard(w: WeaponSpec, selected: Boolean, equipped: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RwCutSmall)
            .background(if (selected) Rw.PanelHigh else Rw.Panel)
            .border(1.dp, if (selected) Rw.Signal else Rw.Line, RwCutSmall)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        if (selected) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.5.dp).background(Rw.Signal))
        WeaponThumb(w.id, Modifier.fillMaxSize().padding(start = 4.dp, end = 4.dp, top = 3.dp, bottom = 15.dp))
        Text(
            w.name,
            style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp, lineHeight = 11.sp),
            color = if (selected) Rw.Text else Rw.Muted,
            maxLines = 1, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp),
        )
        Text(
            w.category, style = MonoM.copy(fontSize = 7.5.sp, lineHeight = 8.sp), color = Rw.Muted,
            maxLines = 1, modifier = Modifier.align(Alignment.TopStart).padding(start = 5.dp, top = 3.dp),
        )
        if (equipped) {
            TacticalIcon(IconKind.CHECK, Rw.Success, size = 12.dp, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp))
        }
    }
}

/** Field-kit small visual: 2×2 tactical module tiles. */
@Composable
private fun KitFlow(modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 8.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitTile("DETECTOR", "LIVE", 0.86f, Modifier.weight(1f).fillMaxHeight())
            KitTile("DEPTH", "VETO", 0.74f, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitTile("CLOCK", "SYNCED", 0.92f, Modifier.weight(1f).fillMaxHeight())
            KitTile("THERMAL", "GOVERNED", 0.80f, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun KitTile(label: String, state: String, fraction: Float, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RwCutSmall).background(Rw.Panel).border(1.dp, Rw.Line, RwCutSmall).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp), color = Rw.Text)
        Spacer(Modifier.height(2.dp))
        FlatTag(state, Rw.Success)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).background(Rw.LineSoft).border(0.5.dp, Rw.Line)) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Rw.Success))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// RANKINGS
// ---------------------------------------------------------------------------------------------

@Composable
private fun RankingsTab(graph: AppGraph) {
    var refresh by remember { mutableIntStateOf(0) }
    val runs = remember(refresh) { graph.settings.bestRuns }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth(0.86f).fillMaxHeight().padding(top = 12.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("RANKINGS", style = DisplayL.copy(fontSize = 30.sp, lineHeight = 30.sp), color = Rw.Text)
                Spacer(Modifier.width(12.dp))
                FlatTag("TOP 10  ·  LOCAL", Rw.Muted)
                Spacer(Modifier.weight(1f))
                GhostIconButton(IconKind.PULSE, { refresh++; graph.sound.uiTap() }, size = 38.dp, tint = Rw.TextSoft)
            }
            if (runs.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.art_target),
                        contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size(72.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("NO LOCAL RUNS YET", style = DisplayL.copy(fontSize = 28.sp, lineHeight = 28.sp), color = Rw.Text)
                    Spacer(Modifier.height(4.dp))
                    Text("Play a Solo match to record your first standing.", style = BodyS, color = Rw.Muted, textAlign = TextAlign.Center)
                }
            } else {
                Spacer(Modifier.height(6.dp))
                // Competitive leaderboard table header
                Row(
                    Modifier.fillMaxWidth().height(30.dp).background(Rw.PanelHigh.copy(alpha = 0.85f)).padding(start = 12.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("RANK", style = MicroTech, color = Rw.Muted, modifier = Modifier.width(36.dp))
                    Spacer(Modifier.width(62.dp))
                    Text("OPERATOR", style = MicroTech, color = Rw.Muted, modifier = Modifier.weight(1f))
                    Text("LOADOUT", style = MicroTech, color = Rw.Muted, modifier = Modifier.width(102.dp))
                    Text("ACCURACY", style = MicroTech, color = Rw.Muted, modifier = Modifier.width(84.dp), textAlign = TextAlign.End)
                    Spacer(Modifier.width(16.dp))
                    Text("ELIMS", style = MicroTech, color = Rw.Muted, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
                }
                Spacer(Modifier.height(4.dp))
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    runs.forEachIndexed { i, r ->
                        RankingRow(i + 1, r)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun RankingRow(rank: Int, r: SoloRunRecord) {
    val rankColor = when (rank) {
        1 -> Rw.Signal
        2 -> Rw.Text
        3 -> Rw.Amber
        else -> Rw.Muted
    }
    Row(
        Modifier.fillMaxWidth().height(46.dp)
            .clip(RwCutSmall)
            .background(if (rank == 1) Rw.PanelHigh else Rw.Panel)
            .border(1.dp, if (rank == 1) Rw.Signal.copy(alpha = 0.55f) else Rw.LineSoft, RwCutSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (rank <= 3) rankColor else Color.Transparent))
        Spacer(Modifier.width(9.dp))
        Text(
            "#%02d".format(rank),
            style = MonoM.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
            color = rankColor,
            modifier = Modifier.width(36.dp),
        )
        val w = Weapons.all.firstOrNull { it.name == r.weapon } ?: Weapons.MK17
        WeaponThumb(w.id, Modifier.width(52.dp).height(28.dp))
        Spacer(Modifier.width(10.dp))
        Text(r.callsign, style = TitleM.copy(fontSize = 16.sp, lineHeight = 18.sp), color = Rw.Text, modifier = Modifier.weight(1f), maxLines = 1)
        Text(r.weapon, style = MicroTech, color = Rw.Muted, modifier = Modifier.width(102.dp), maxLines = 1)
        Row(Modifier.width(84.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            Box(Modifier.width(36.dp).height(4.dp).background(Rw.LineSoft)) {
                Box(Modifier.fillMaxWidth(r.accuracy.coerceIn(0f, 1f)).fillMaxHeight().background(if (r.accuracy >= 0.5f) Rw.Success else Rw.Signal))
            }
            Spacer(Modifier.width(6.dp))
            Text("${(r.accuracy * 100).toInt()}%", style = MonoM.copy(fontSize = 11.5.sp), color = Rw.TextSoft, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
        }
        Spacer(Modifier.width(16.dp))
        Text("${r.kills}", style = MonoL.copy(fontSize = 17.sp, lineHeight = 19.sp), color = if (rank == 1) Rw.Signal else Rw.Text, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
        Spacer(Modifier.width(12.dp))
    }
}
