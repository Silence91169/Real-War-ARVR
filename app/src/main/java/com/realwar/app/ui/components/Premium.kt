package com.realwar.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.R
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.MicroTech
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Small tech-styled micro label (JetBrains Mono, tracked, uppercase). */
@Composable
fun MicroLabel(text: String, color: Color = Rw.Muted, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MicroTech, color = color, modifier = modifier, maxLines = 1)
}

/** Static status dot (v3: no pulse animation). */
@Composable
fun PulseDot(color: Color, size: Dp = 8.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(50)).background(color))
}

/**
 * Clean studio floor reflection under the 3D weapon stage: soft light pool + single razor-thin ring.
 */
@Composable
fun HoloPedestal(accent: Color, modifier: Modifier = Modifier, intensity: Float = 1f) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val cx = w * 0.5f; val cy = h * 0.55f
        val rx = w * 0.44f; val ry = h * 0.36f
        val a = intensity.coerceIn(0f, 1.5f)
        drawOval(
            Brush.radialGradient(listOf(Color(0x665AC8FF), accent.copy(alpha = 0.16f * a), Color.Transparent), center = Offset(cx, cy), radius = rx),
            topLeft = Offset(cx - rx, cy - ry), size = Size(rx * 2f, ry * 2f),
        )
        drawOval(Color(0xFF7FD7FF).copy(alpha = 0.32f * a), topLeft = Offset(cx - rx * 0.86f, cy - ry * 0.86f), size = Size(rx * 1.72f, ry * 1.72f), style = Stroke(1.2.dp.toPx()))
    }
}

/** Translucent glass panel with gradient border, inner top highlight and soft accent glow. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    accent: Color = Rw.Cyan,
    shape: Shape = RwCut,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.clip(shape).background(Rw.Panel).padding(contentPadding),
        content = content,
    )
}

/** v3: shimmer retired — kept as a no-op so untouched screens compile. */
@Composable
fun ScanShine(modifier: Modifier = Modifier, color: Color = Rw.Cyan) {
}

/** Pre-rendered PBR thumbnails of the bundled 3D weapons (software-rendered from the same GLBs). */
@Composable
fun WeaponThumb(weaponId: String, modifier: Modifier = Modifier) {
    val res = when (weaponId) {
        "raptor" -> R.drawable.thumb_raptor
        "hornet" -> R.drawable.thumb_hornet
        "vx9" -> R.drawable.thumb_vx9
        "bravo45" -> R.drawable.thumb_bravo45
        "kodiak" -> R.drawable.thumb_kodiak
        "vespa" -> R.drawable.thumb_vespa
        "warden" -> R.drawable.thumb_warden
        "ar556" -> R.drawable.thumb_ar556
        "talon" -> R.drawable.thumb_talon
        "kestrel" -> R.drawable.thumb_kestrel
        "hammer12" -> R.drawable.thumb_hammer12
        "breacher" -> R.drawable.thumb_breacher
        "sentinel" -> R.drawable.thumb_sentinel
        "anvil" -> R.drawable.thumb_anvil
        else -> R.drawable.thumb_mk17
    }
    Image(
        painter = painterResource(res),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}

/** Stat line with a thin 4 dp bar (legacy name kept; v3 retires the 12-block confetti). */
@Composable
fun StatSegments(
    label: String,
    value: String,
    fraction: Float,
    accent: Color,
    modifier: Modifier = Modifier,
    segments: Int = 12,
) {
    StatRow(label, value, modifier, barFraction = fraction, barColor = accent)
}

/** Subtle tactical corner reticle brackets for focal framing. */
@Composable
fun BoxScope.CornerBrackets(color: Color, size: Dp = 14.dp, inset: Dp = 6.dp, stroke: Dp = 1.6.dp) {
    Canvas(Modifier.fillMaxSize()) {
        val i = inset.toPx()
        val l = size.toPx()
        val sw = stroke.toPx()
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(i, i), Offset(i + l, i), sw, StrokeCap.Square)
        drawLine(color, Offset(i, i), Offset(i, i + l), sw, StrokeCap.Square)
        drawLine(color, Offset(w - i, i), Offset(w - i - l, i), sw, StrokeCap.Square)
        drawLine(color, Offset(w - i, i), Offset(w - i, i + l), sw, StrokeCap.Square)
        drawLine(color, Offset(i, h - i), Offset(i + l, h - i), sw, StrokeCap.Square)
        drawLine(color, Offset(i, h - i), Offset(i, h - i - l), sw, StrokeCap.Square)
        drawLine(color, Offset(w - i, h - i), Offset(w - i - l, h - i), sw, StrokeCap.Square)
        drawLine(color, Offset(w - i, h - i), Offset(w - i, h - i - l), sw, StrokeCap.Square)
    }
}

/** Staggered entrance: fades + slides a composable in, delayed by [index]. */
@Composable
fun Modifier.staggerIn(index: Int, fromY: Float = 16f, durationMs: Int = 460): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 55L)
        a.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * fromY
    }
}

/** Cut-corner dark chip used for quick secondary actions and tags. */
@Composable
fun TechChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: IconKind? = null,
    color: Color = Rw.TextSoft,
    iconColor: Color = Rw.Cyan,
    onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val base = modifier
        .clip(RwCutSmall)
        .background(Brush.verticalGradient(listOf(Color(0xCC10294F), Color(0xCC0A1B3C))))
        .border(1.dp, Brush.verticalGradient(listOf(Rw.Line.copy(alpha = 0.9f), Rw.LineSoft.copy(alpha = 0.6f))), RwCutSmall)
        .then(if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick) else Modifier)
    Row(base.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            TacticalIcon(icon, iconColor, size = 14.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text.uppercase(), style = MicroTech, color = color, maxLines = 1)
    }
}

/** v3: slash motif retired — renders a short hairline instead. */
@Composable
fun SlashDivider(color: Color, modifier: Modifier = Modifier, bars: Int = 4) {
    Box(modifier.height(2.dp).background(color.copy(alpha = 0.8f)))
}

/** Small circular arc spinner used for stage loading. */
@Composable
fun StageLoadingIndicator(modifier: Modifier = Modifier, color: Color = Rw.Cyan) {
    val t = rememberInfiniteTransition(label = "load")
    val rot by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "rot")
    Canvas(modifier) {
        val s = min(size.width, size.height)
        val pad = 2.dp.toPx()
        drawArc(
            color = color.copy(alpha = 0.25f), startAngle = 0f, sweepAngle = 360f, useCenter = false,
            topLeft = Offset((size.width - s) / 2f + pad, (size.height - s) / 2f + pad),
            size = Size(s - pad * 2, s - pad * 2),
            style = Stroke(2.dp.toPx()),
        )
        drawArc(
            color = color, startAngle = rot, sweepAngle = 90f, useCenter = false,
            topLeft = Offset((size.width - s) / 2f + pad, (size.height - s) / 2f + pad),
            size = Size(s - pad * 2, s - pad * 2),
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
