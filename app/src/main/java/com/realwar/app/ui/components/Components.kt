package com.realwar.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.realwar.app.R
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.ui.theme.BodyM
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.Chakra
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.LabelS
import com.realwar.app.ui.theme.Mono
import com.realwar.app.ui.theme.MonoL
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.TitleM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Bright cobalt-blue city studio backdrop inspired by Light Wars AR & Overwatch 2:
 * luminous royal-blue gradient over visible aerial skyline, diagonal light shafts,
 * bright cerulean center spotlight behind the 3D weapon, and a crisp warm orange floor glow.
 */
@Composable
fun RwBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(Color(0xFF144B91))) {
        Image(
            painter = painterResource(R.drawable.bg_city),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.32f),
        )
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            // Vibrant royal-blue → cerulean studio sky wash
            drawRect(
                Brush.verticalGradient(
                    listOf(Color(0xB8103E80), Color(0x9E1960B8), Color(0xD90E356B)),
                ),
            )
            // Bright luminous diagonal studio light shaft (like Light Wars / Overwatch)
            val beam = Path().apply {
                moveTo(w * 0.28f, 0f); lineTo(w * 0.68f, 0f)
                lineTo(w * 0.44f, h); lineTo(w * 0.06f, h); close()
            }
            drawPath(
                beam,
                Brush.linearGradient(
                    listOf(Color(0x385CC6FF), Color(0x164AA8FF), Color.Transparent),
                    start = Offset(w * 0.5f, 0f),
                    end = Offset(w * 0.2f, h),
                ),
            )
            // Secondary crisp thin accent shaft
            val beam2 = Path().apply {
                moveTo(w * 0.72f, 0f); lineTo(w * 0.80f, 0f)
                lineTo(w * 0.56f, h); lineTo(w * 0.48f, h); close()
            }
            drawPath(beam2, Color(0x1E7FD7FF))
            // Broad bright cyan-blue center halo directly behind the 3D weapon stage
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xAA3FA2FF), Color(0x442273D6), Color.Transparent),
                    center = Offset(w * 0.50f, h * 0.44f),
                    radius = w * 0.44f,
                ),
                w * 0.44f,
                Offset(w * 0.50f, h * 0.44f),
            )
            // Soft unclipped warm rim glow on the stage floor
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0x40FF7A26), Color(0x12FF7A26), Color.Transparent),
                    center = Offset(w * 0.50f, h * 0.82f),
                    radius = w * 0.34f,
                ),
                radius = w * 0.34f,
                center = Offset(w * 0.50f, h * 0.82f),
            )
        }
        content()
    }
}

enum class IconKind { PLAY, CROSSHAIR, NETWORK, PULSE, PHONE, BOOK, SLIDERS, BACK, BOLT, EXIT, PAUSE, SHIELD, WIFI, CHECK, CHEVRON_RIGHT, WARNING, CAMERA, LOCK, TEAM }

@Composable
fun TacticalIcon(kind: IconKind, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp, stroke: Float = 1.9f) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = stroke * s
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            IconKind.PLAY -> {
                val path = Path().apply { moveTo(8f * s, 5f * s); lineTo(19f * s, 12f * s); lineTo(8f * s, 19f * s); close() }
                drawPath(path, tint)
            }
            IconKind.CROSSHAIR -> {
                drawCircle(tint, radius = 6.5f * s, center = p(12f, 12f), style = st)
                drawCircle(tint, radius = 1.6f * s, center = p(12f, 12f))
                drawLine(tint, p(12f, 1.5f), p(12f, 6.5f), sw, StrokeCap.Round)
                drawLine(tint, p(12f, 17.5f), p(12f, 22.5f), sw, StrokeCap.Round)
                drawLine(tint, p(1.5f, 12f), p(6.5f, 12f), sw, StrokeCap.Round)
                drawLine(tint, p(17.5f, 12f), p(22.5f, 12f), sw, StrokeCap.Round)
            }
            IconKind.NETWORK -> {
                drawCircle(tint, 2.6f * s, p(5f, 12f), style = st)
                drawCircle(tint, 2.6f * s, p(19f, 5.5f), style = st)
                drawCircle(tint, 2.6f * s, p(19f, 18.5f), style = st)
                drawLine(tint, p(7.3f, 10.8f), p(16.6f, 6.5f), sw, StrokeCap.Round)
                drawLine(tint, p(7.3f, 13.2f), p(16.6f, 17.5f), sw, StrokeCap.Round)
            }
            IconKind.PULSE -> {
                val path = Path().apply {
                    moveTo(1.5f * s, 12.5f * s); lineTo(6f * s, 12.5f * s); lineTo(8.5f * s, 6.5f * s)
                    lineTo(12f * s, 18f * s); lineTo(15f * s, 9f * s); lineTo(17.2f * s, 12.5f * s); lineTo(22.5f * s, 12.5f * s)
                }
                drawPath(path, tint, style = st)
            }
            IconKind.PHONE -> {
                drawRoundRect(tint, topLeft = p(6.5f, 2.5f), size = Size(11f * s, 19f * s), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.2f * s), style = st)
                drawLine(tint, p(10.5f, 18.2f), p(13.5f, 18.2f), sw, StrokeCap.Round)
                drawLine(tint, p(9.5f, 15.2f), p(14.5f, 15.2f), sw * 0.8f, StrokeCap.Round)
                drawLine(tint, p(10f, 9f), p(14f, 9f), sw * 0.8f, StrokeCap.Round)
            }
            IconKind.BOOK -> {
                drawRoundRect(tint, topLeft = p(4f, 3f), size = Size(16f * s, 18f * s), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * s), style = st)
                drawLine(tint, p(8f, 3f), p(8f, 21f), sw, StrokeCap.Round)
                drawLine(tint, p(11f, 8f), p(17f, 8f), sw * 0.85f, StrokeCap.Round)
                drawLine(tint, p(11f, 12f), p(17f, 12f), sw * 0.85f, StrokeCap.Round)
            }
            IconKind.SLIDERS -> {
                drawLine(tint, p(3f, 6f), p(21f, 6f), sw, StrokeCap.Round)
                drawLine(tint, p(3f, 12f), p(21f, 12f), sw, StrokeCap.Round)
                drawLine(tint, p(3f, 18f), p(21f, 18f), sw, StrokeCap.Round)
                drawCircle(tint, 2.5f * s, p(9f, 6f), style = Stroke(sw, cap = StrokeCap.Round))
                drawCircle(tint, 2.5f * s, p(15f, 12f), style = Stroke(sw, cap = StrokeCap.Round))
                drawCircle(tint, 2.5f * s, p(7f, 18f), style = Stroke(sw, cap = StrokeCap.Round))
            }
            IconKind.BACK -> {
                drawLine(tint, p(15f, 4.5f), p(8f, 12f), sw, StrokeCap.Round)
                drawLine(tint, p(8f, 12f), p(15f, 19.5f), sw, StrokeCap.Round)
            }
            IconKind.BOLT -> {
                val path = Path().apply {
                    moveTo(13.5f * s, 2f * s); lineTo(5f * s, 13.5f * s); lineTo(11f * s, 13.5f * s)
                    lineTo(9.5f * s, 22f * s); lineTo(19f * s, 10f * s); lineTo(12.8f * s, 10f * s); close()
                }
                drawPath(path, tint)
            }
            IconKind.EXIT -> {
                drawLine(tint, p(10f, 4f), p(4.5f, 4f), sw, StrokeCap.Round)
                drawLine(tint, p(4.5f, 4f), p(4.5f, 20f), sw, StrokeCap.Round)
                drawLine(tint, p(4.5f, 20f), p(10f, 20f), sw, StrokeCap.Round)
                drawLine(tint, p(9f, 12f), p(21f, 12f), sw, StrokeCap.Round)
                drawLine(tint, p(21f, 12f), p(16.5f, 7.5f), sw, StrokeCap.Round)
                drawLine(tint, p(21f, 12f), p(16.5f, 16.5f), sw, StrokeCap.Round)
            }
            IconKind.PAUSE -> {
                drawLine(tint, p(8f, 5f), p(8f, 19f), sw * 1.6f, StrokeCap.Round)
                drawLine(tint, p(16f, 5f), p(16f, 19f), sw * 1.6f, StrokeCap.Round)
            }
            IconKind.SHIELD -> {
                val path = Path().apply {
                    moveTo(12f * s, 2.5f * s); lineTo(20f * s, 5.5f * s); lineTo(20f * s, 12f * s)
                    quadraticBezierTo(19.5f * s, 18f * s, 12f * s, 21.5f * s)
                    quadraticBezierTo(4.5f * s, 18f * s, 4f * s, 12f * s); lineTo(4f * s, 5.5f * s); close()
                }
                drawPath(path, tint, style = st)
                drawLine(tint, p(8.5f, 12f), p(11f, 14.5f), sw, StrokeCap.Round)
                drawLine(tint, p(11f, 14.5f), p(15.5f, 9.5f), sw, StrokeCap.Round)
            }
            IconKind.WIFI -> {
                drawArc(tint, 205f, 130f, false, topLeft = p(1.5f, 3f), size = Size(21f * s, 21f * s), style = st)
                drawArc(tint, 215f, 110f, false, topLeft = p(5f, 8f), size = Size(14f * s, 14f * s), style = st)
                drawCircle(tint, 1.8f * s, p(12f, 18f))
            }
            IconKind.CHECK -> {
                drawLine(tint, p(4.5f, 12.5f), p(9.5f, 17.5f), sw, StrokeCap.Round)
                drawLine(tint, p(9.5f, 17.5f), p(19.5f, 6.5f), sw, StrokeCap.Round)
            }
            IconKind.CHEVRON_RIGHT -> {
                drawLine(tint, p(9f, 4.5f), p(16f, 12f), sw, StrokeCap.Round)
                drawLine(tint, p(16f, 12f), p(9f, 19.5f), sw, StrokeCap.Round)
            }
            IconKind.WARNING -> {
                val path = Path().apply { moveTo(12f * s, 3f * s); lineTo(22f * s, 20f * s); lineTo(2f * s, 20f * s); close() }
                drawPath(path, tint, style = st)
                drawLine(tint, p(12f, 9f), p(12f, 14.2f), sw, StrokeCap.Round)
                drawCircle(tint, 1.2f * s, p(12f, 17f))
            }
            IconKind.CAMERA -> {
                drawRoundRect(tint, topLeft = p(3f, 6.5f), size = Size(18f * s, 13f * s), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.2f * s), style = st)
                drawCircle(tint, 3.6f * s, p(12f, 13f), style = st)
                drawLine(tint, p(8f, 6.5f), p(9.5f, 4f), sw, StrokeCap.Round)
                drawLine(tint, p(9.5f, 4f), p(14.5f, 4f), sw, StrokeCap.Round)
                drawLine(tint, p(14.5f, 4f), p(16f, 6.5f), sw, StrokeCap.Round)
            }
            IconKind.LOCK -> {
                drawRoundRect(tint, topLeft = p(5f, 10.5f), size = Size(14f * s, 10.5f * s), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * s), style = st)
                drawArc(tint, 180f, 180f, false, topLeft = p(8f, 3f), size = Size(8f * s, 11f * s), style = st)
                drawCircle(tint, 1.6f * s, p(12f, 15.8f))
            }
            IconKind.TEAM -> {
                drawCircle(tint, 3.2f * s, p(8f, 8f), style = st)
                drawCircle(tint, 3.2f * s, p(16.5f, 9f), style = st)
                drawArc(tint, 190f, 160f, false, topLeft = p(2f, 13f), size = Size(12f * s, 10f * s), style = st)
                drawArc(tint, 195f, 150f, false, topLeft = p(10.5f, 14f), size = Size(12f * s, 10f * s), style = st)
            }
        }
    }
}

@Composable
fun RwTopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                LwSquareButton(IconKind.BACK, onBack, size = 36.dp)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title.uppercase(),
                    style = DisplayL.copy(fontSize = 26.sp, lineHeight = 27.sp, color = Rw.Text),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) MicroLabel(subtitle, Rw.Muted)
            }
            trailing()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Rw.LineSoft))
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Rw.Signal,
    icon: IconKind? = null,
    caption: String? = null,
    height: Dp = 50.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "press")
    val fill = when (accent) {
        Rw.Danger, Rw.Pink -> Rw.Danger
        Rw.Success -> Rw.Success
        else -> Rw.Signal
    }
    val onAccent = if (fill == Rw.Danger) Rw.Text else Rw.OnAccent
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.35f }
            .height(height)
            .clip(RwCutSmall)
            .background(fill)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            TacticalIcon(icon, onAccent, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(text.uppercase(), style = TitleM.copy(fontSize = 20.sp, lineHeight = 21.sp, color = onAccent), maxLines = 1)
            if (caption != null) {
                Text(caption.uppercase(), style = LabelCaps, color = onAccent.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TacticalIcon(IconKind.CHEVRON_RIGHT, onAccent.copy(alpha = 0.9f), size = 15.dp)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Rw.Blue,
    icon: IconKind? = null,
    caption: String? = null,
    height: Dp = 46.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "press2")
    val danger = accent == Rw.Danger || accent == Rw.Pink
    val textColor = if (danger) Rw.Danger else Rw.Text
    val stroke = if (danger) Rw.Danger.copy(alpha = 0.55f) else Rw.Line
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.35f }
            .height(height)
            .clip(RwCutSmall)
            .background(Color.Transparent)
            .border(1.dp, stroke, RwCutSmall)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            TacticalIcon(icon, textColor, size = 17.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(text.uppercase(), style = TitleM.copy(fontSize = 17.sp, lineHeight = 18.sp, color = textColor), maxLines = 1)
            if (caption != null) Text(caption.uppercase(), style = LabelCaps, color = textColor.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TacticalIcon(IconKind.CHEVRON_RIGHT, textColor.copy(alpha = 0.7f), size = 14.dp)
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    padding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .clip(RwCut)
            .background(Rw.Panel.copy(alpha = 0.94f))
            .border(1.dp, Rw.Line, RwCut)
            .then(
                if (accent != null) Modifier.drawBehind {
                    drawRect(accent, topLeft = Offset.Zero, size = Size(3.dp.toPx(), size.height))
                } else Modifier,
            )
            .padding(padding),
        content = content,
    )
}

@Composable
fun Tag(text: String, color: Color, filled: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RwCutSmall)
            .background(if (filled) color else Color.Transparent)
            .border(1.dp, color.copy(alpha = if (filled) 0f else 0.45f), RwCutSmall)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text.uppercase(),
            style = LabelCaps,
            color = if (filled) Rw.OnAccent else color,
            maxLines = 1,
        )
    }
}

@Composable
fun SectionLabel(number: String, title: String, modifier: Modifier = Modifier, accent: Color = Rw.Signal) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(2.dp).background(Rw.Signal))
        Spacer(Modifier.width(8.dp))
        Text(title.uppercase(), style = LabelCaps, color = Rw.Muted)
    }
}

@Composable
fun FocusRow(label: String, value: String, valueColor: Color = Rw.Text, icon: IconKind? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            TacticalIcon(icon, Rw.Muted, size = 15.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(label.uppercase(), style = LabelCaps, color = Rw.Muted, modifier = Modifier.weight(1f))
        Text(
            value, style = MonoM, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1.35f),
        )
    }
}

@Composable
fun StatTile(label: String, value: String, unit: String? = null, accent: Color = Rw.Cyan, modifier: Modifier = Modifier, valueStyle: TextStyle = MonoL) {
    Column(
        modifier
            .clip(RwCutSmall)
            .background(Rw.Panel)
            .border(1.dp, Rw.LineSoft, RwCutSmall)
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Text(label.uppercase(), style = LabelCaps, color = Rw.Muted, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = valueStyle.copy(color = accent), maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(3.dp))
                Text(unit, style = LabelS, color = accent.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 3.dp))
            }
        }
    }
}

/** Animated radar reticle used as the home hero mark. */
@Composable
fun RadarMark(modifier: Modifier = Modifier, accent: Color = Rw.Signal, secondary: Color = Rw.Cyan) {
    val transition = rememberInfiniteTransition(label = "radar")
    val sweep by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5600, easing = LinearEasing), RepeatMode.Restart), label = "sweep",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "pulse",
    )
    androidx.compose.foundation.Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = min(size.width, size.height) / 2f
        drawCircle(accent.copy(alpha = 0.06f), radius = r, center = c)
        for (f in listOf(0.32f, 0.54f, 0.76f, 0.98f)) {
            drawCircle(if (f == 0.98f) accent.copy(alpha = 0.65f) else accent.copy(alpha = 0.16f), radius = r * f, center = c, style = Stroke(1.2f))
        }
        drawLine(Rw.Line.copy(alpha = 0.6f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1f)
        drawLine(Rw.Line.copy(alpha = 0.6f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1f)
        // sweep wedge
        val a = (sweep - 90f) * PI.toFloat() / 180f
        val p = Offset(c.x + cos(a) * r * 0.98f, c.y + sin(a) * r * 0.98f)
        val path = Path().apply {
            moveTo(c.x, c.y); lineTo(p.x, p.y)
            arcTo(androidx.compose.ui.geometry.Rect(c.x - r * 0.98f, c.y - r * 0.98f, c.x + r * 0.98f, c.y + r * 0.98f), sweep - 90f, -34f, false)
            close()
        }
        drawPath(path, Brush.radialGradient(listOf(secondary.copy(alpha = 0.32f), secondary.copy(alpha = 0.0f)), center = c, radius = r))
        drawLine(secondary.copy(alpha = 0.8f), c, p, 2f)
        // expanding pulse
        drawCircle(accent.copy(alpha = (1f - pulse) * 0.45f), radius = r * (0.2f + 0.78f * pulse), center = c, style = Stroke(2f))
        // blips
        drawCircle(secondary, 3.6f.dp.toPx(), Offset(c.x + r * 0.38f * cos(0.8f), c.y + r * 0.38f * sin(0.8f)))
        drawCircle(accent, 4.4f.dp.toPx(), Offset(c.x + r * 0.56f * cos(2.7f), c.y + r * 0.56f * sin(2.7f)))
        drawCircle(Rw.Success, 2.6f.dp.toPx(), Offset(c.x + r * 0.2f * cos(4.3f), c.y + r * 0.2f * sin(4.3f)))
    }
}

@Composable
fun ScanBar(modifier: Modifier = Modifier, color: Color = Rw.Cyan) {
    val transition = rememberInfiniteTransition(label = "scan")
    val x by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Restart), label = "scanx")
    Box(
        modifier
            .height(2.dp)
            .background(Rw.LineSoft)
            .drawBehind {
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent)),
                    topLeft = Offset(size.width * x - 60.dp.toPx(), 0f),
                    size = Size(120.dp.toPx(), size.height),
                )
            },
    )
}

@Composable
fun MonoBadge(prefix: String, value: String, color: Color = Rw.Cyan, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RwCutSmall)
            .background(Rw.Panel.copy(alpha = 0.86f))
            .border(1.dp, Rw.LineSoft, RwCutSmall)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(prefix.uppercase(), style = LabelCaps, color = Rw.Muted)
        Spacer(Modifier.width(6.dp))
        Text(value, style = LabelS, color = color, maxLines = 1)
    }
}
