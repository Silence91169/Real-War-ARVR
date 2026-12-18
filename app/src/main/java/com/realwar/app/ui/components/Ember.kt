package com.realwar.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.TitleM

/** Bright frosted royal-blue sheet (94%) used by modals / pause / end sheets. */
val RwSheet = Color(0xF014396E)

enum class MinButtonKind { PRIMARY, GHOST, DANGER, TEXT }

/**
 * The single focal action style of UI v3: flat ember fill (cut corner) / flat graphite ghost /
 * danger fill / bare text. No gloss, sweep, gradient or glow.
 */
@Composable
fun MinButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: MinButtonKind = MinButtonKind.PRIMARY,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    fontSize: Int = 19,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(90), label = "minpress")
    val bg = when (kind) {
        MinButtonKind.PRIMARY -> Rw.Signal
        MinButtonKind.GHOST -> Rw.PanelHigh
        MinButtonKind.DANGER -> Rw.Danger
        MinButtonKind.TEXT -> Color.Transparent
    }
    val borderColor = when (kind) {
        MinButtonKind.PRIMARY -> Color(0xFFFF8F4A)
        MinButtonKind.GHOST -> Rw.Line
        MinButtonKind.DANGER -> Color(0xFFFF6D66)
        MinButtonKind.TEXT -> Color.Transparent
    }
    val fg = when (kind) {
        MinButtonKind.PRIMARY -> Rw.OnAccent
        MinButtonKind.GHOST -> Rw.Text
        MinButtonKind.DANGER -> Rw.Text
        MinButtonKind.TEXT -> Rw.Signal
    }
    val shape = if (kind == MinButtonKind.PRIMARY || kind == MinButtonKind.DANGER) com.realwar.app.ui.theme.RwCut else com.realwar.app.ui.theme.RwCutSmall
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.35f }
            .height(height)
            .clip(shape)
            .background(bg)
            .then(
                if (kind != MinButtonKind.TEXT) Modifier.border(1.dp, borderColor.copy(alpha = 0.55f), shape) else Modifier,
            )
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (kind == MinButtonKind.TEXT) 8.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            style = DisplayL.copy(
                fontSize = fontSize.sp, lineHeight = (fontSize + 1).sp, color = fg,
                fontWeight = if (kind == MinButtonKind.TEXT) FontWeight.Bold else FontWeight.Bold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Borderless icon button (optional flat circle backing when floating over the AR camera). */
@Composable
fun GhostIconButton(
    icon: IconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = Rw.Text,
    backing: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(90), label = "ghostpress")
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .then(if (backing) Modifier.background(RwSheet) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        TacticalIcon(icon, tint, size = (size.value * 0.48f).dp)
    }
}

/** Text-only tag (no border, no pill). */
@Composable
fun FlatTag(text: String, tone: Color = Rw.Muted, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MicroTech, color = tone, modifier = modifier, maxLines = 1)
}

@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = Rw.LineSoft) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** Crisp 5 dp tactical progress bar. */
@Composable
fun StatBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Rw.Signal) {
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(420), label = "statbar")
    Box(modifier.height(5.dp).background(Rw.LineSoft).border(0.5.dp, Rw.Line)) {
        Box(Modifier.fillMaxWidth(anim).height(5.dp).background(color))
    }
}

/**
 * One stat line: mono label (left) · optional 4 dp bar (middle) · mono value (right).
 * Mirrors the Armory / Home pattern.
 */
@Composable
fun StatRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    barFraction: Float? = null,
    barColor: Color = Rw.Signal,
    labelWidth: Dp = 76.dp,
    valueWidth: Dp = 68.dp,
    valueColor: Color = Rw.Text,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), style = LabelCaps, color = Rw.Muted, modifier = Modifier.width(labelWidth), maxLines = 1)
        if (barFraction != null) {
            StatBar(barFraction, Modifier.weight(1f), barColor)
            Spacer(Modifier.width(10.dp))
        } else {
            Spacer(Modifier.weight(1f))
        }
        Text(
            value.uppercase(), style = MonoM.copy(fontWeight = FontWeight.Bold), color = valueColor,
            modifier = Modifier.width(valueWidth), textAlign = TextAlign.End, maxLines = 1,
        )
    }
}

/** Compact label + big value block (used on Device Check, Network Lab, AR sheets). */
@Composable
fun EmberStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    tone: Color = Rw.Text,
    valueSize: Int = 22,
) {
    Column(modifier) {
        Text(label.uppercase(), style = MicroTech, color = Rw.Muted, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = DisplayL.copy(fontSize = valueSize.sp, lineHeight = (valueSize + 1).sp, color = tone), maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(3.dp))
                Text(unit.uppercase(), style = MicroTech, color = Rw.Muted, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
    }
}

/** Compact screen header (replaces RwTopBar in v3 screens): ghost back + display title + trailing. */
@Composable
fun EmberTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().background(Color(0xCC113566))) {
        Row(
            Modifier.fillMaxWidth().displayCutoutPadding().height(50.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                GhostIconButton(IconKind.BACK, onBack, size = 38.dp)
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title.uppercase(), style = DisplayL.copy(fontSize = 26.sp, lineHeight = 26.sp, color = Rw.Text), maxLines = 1)
                if (subtitle != null) FlatTag(subtitle, Rw.Muted)
            }
            trailing()
        }
        Hairline(Modifier.fillMaxWidth(), color = Rw.Line.copy(alpha = 0.75f))
    }
}

/** Section kicker: mono label + hairline rule. */
@Composable
fun EmberSection(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = MicroTech, color = Rw.Muted, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Rw.LineSoft))
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            FlatTag(trailing, Rw.Dim)
        }
    }
}

/** Underline text tabs (44 dp tall touch targets). */
@Composable
fun EmberTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
) {
    val scroll = rememberScrollState()
    val rowMod = if (scrollable) Modifier.horizontalScroll(scroll) else Modifier
    Row(modifier.then(rowMod), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Column(
                Modifier.height(42.dp).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                ) { onSelect(i) }.padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Spacer(Modifier.weight(1f))
                Text(
                    label.uppercase(),
                    style = TitleM.copy(fontSize = 16.sp, lineHeight = 18.sp),
                    color = if (selected) Rw.Text else Rw.Muted,
                    maxLines = 1,
                )
                Spacer(Modifier.height(5.dp))
                Box(Modifier.width(26.dp).height(2.dp).background(if (selected) Rw.Signal else Color.Transparent))
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/** Minimal tactical toggle: 40×22 track + square-chamfered knob (orange when on). */
@Composable
fun MinSwitch(checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val t by animateFloatAsState(if (checked) 1f else 0f, tween(140), label = "switch")
    Box(
        modifier
            .size(width = 40.dp, height = 22.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (checked) Rw.Signal else Rw.PanelHigh)
            .border(1.dp, if (checked) Rw.Signal else Rw.Line, RoundedCornerShape(3.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                role = Role.Switch,
            ) { onChange(!checked) }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.size(16.dp).graphicsLayer { translationX = t * 18.dp.toPx() }
                .clip(RoundedCornerShape(2.dp)).background(if (checked) Rw.OnAccent else Rw.TextSoft),
        )
    }
}

/** Flat tactical text field (slate surface, hairline border, orange caret). */
@Composable
fun EmberField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textSize: Int = 14,
) {
    Box(
        modifier
            .clip(com.realwar.app.ui.theme.RwCutSmall)
            .background(Rw.PanelHigh)
            .border(1.dp, Rw.Line, com.realwar.app.ui.theme.RwCutSmall)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, style = MonoM.copy(fontSize = textSize.sp), color = Rw.Dim, maxLines = 1)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = MonoM.copy(color = Rw.Text, fontSize = textSize.sp),
            cursorBrush = SolidColor(Rw.Signal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Scrim + chamfered tactical sheet with steel border and subtle orange top accent rule. */
@Composable
fun EmberSheet(
    modifier: Modifier = Modifier,
    onScrimClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Color(0xB80A2142)).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { onScrimClick?.invoke() },
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier
                .clip(RwCut)
                .background(RwSheet)
                .border(1.dp, Rw.Line, RwCut),
        ) {
            Box(Modifier.align(Alignment.TopStart).fillMaxWidth().height(2.dp).background(Rw.Signal))
            content()
        }
    }
}

/** Expandable group used by Settings (veto policy / calibration folded by default). */
@Composable
fun EmberCollapse(
    title: String,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(initiallyExpanded) }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(44.dp).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
            ) { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title.uppercase(), style = MicroTech, color = Rw.Muted, modifier = Modifier.weight(1f))
            Text(if (open) "–" else "+", style = TitleM.copy(fontSize = 20.sp), color = Rw.Text)
        }
        AnimatedVisibility(visible = open) { content() }
    }
}
