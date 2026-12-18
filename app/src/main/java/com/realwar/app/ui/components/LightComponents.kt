package com.realwar.app.ui.components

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.R
import com.realwar.app.ui.theme.BodyS
import com.realwar.app.ui.theme.DisplayL
import com.realwar.app.ui.theme.LabelCaps
import com.realwar.app.ui.theme.MonoM
import com.realwar.app.ui.theme.Rw
import com.realwar.app.ui.theme.RwCut
import com.realwar.app.ui.theme.RwCutSmall
import com.realwar.app.ui.theme.TitleM
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Primary cut-corner action button (legacy API kept): flat ember fill, dark label, 90 ms press
 * scale. No gloss, no sweep, no glow — the "Ember Carbon" focal style.
 */
@Composable
fun LwButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Rw.Signal,
    textColor: Color = Rw.OnAccent,
    subtitle: String? = null,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    fontSize: Int = 21,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(90), label = "lwpress")
    val shape = if (color == Rw.Signal || color == Rw.Orange) RwCut else RwCutSmall
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.35f }
            .height(height)
            .clip(shape)
            .background(color)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text.uppercase(), style = DisplayL.copy(fontSize = fontSize.sp, lineHeight = (fontSize + 1).sp, color = textColor), maxLines = 1)
            if (subtitle != null) Text(subtitle.uppercase(), style = LabelCaps, color = textColor.copy(alpha = 0.6f), maxLines = 1)
        }
    }
}

/** Borderless icon button (legacy API kept for back / gear / quick actions). */
@Composable
fun LwSquareButton(
    icon: IconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    tint: Color = Rw.Text,
    background: Color = Color.Transparent,
) {
    GhostIconButton(icon, onClick, modifier, size = size, tint = tint, backing = background != Color.Transparent)
}

/** Original minimal brand mark: ember hex outline + bone chevrons, single tone (no glow/fill). */
@Composable
fun BrandMark(modifier: Modifier = Modifier, color: Color = Rw.Signal) {
    Canvas(modifier) {
        val s = size.minDimension
        val c = Offset(size.width / 2, size.height / 2)
        val r = s * 0.42f
        val hex = Path().apply {
            for (i in 0..5) {
                val a = Math.toRadians(60.0 * i - 30.0)
                val p = Offset(c.x + cos(a).toFloat() * r, c.y + sin(a).toFloat() * r)
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        drawPath(hex, color, style = Stroke(s * 0.075f, join = StrokeJoin.Round))
        for (k in 0..1) {
            val y = c.y - r * 0.10f + k * r * 0.36f
            val w = r * (0.50f - k * 0.10f)
            val p = Path().apply { moveTo(c.x - w, y + r * 0.14f); lineTo(c.x, y); lineTo(c.x + w, y + r * 0.14f) }
            drawPath(p, if (k == 0) Rw.Text else color, style = Stroke(s * 0.065f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

enum class ModeKind { SOLO, FFA, TEAMS }

/**
 * Minimal mode art: carbon canvas + ember/bone composition. SOLO = PBR target on an ember glow,
 * FFA = crossed PBR weapons (graphite/ember after GLB regen), TEAMS = bone vs ember crystal crests.
 * No rainbow gradients, no ridges, no particles.
 */
@Composable
fun ModeArt(kind: ModeKind, modifier: Modifier = Modifier) {
    Box(modifier.background(Rw.Ink2)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            when (kind) {
                ModeKind.SOLO -> {
                    // Warm bright amber sunset arena gradient (inspired by Light Wars SOLO)
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFFF8F26), Color(0xFFE0561E), Color(0xFF8C2A1A))))
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0xFFFFE599), Color(0x66FFB347), Color.Transparent), center = Offset(w * 0.5f, h * 0.34f), radius = w * 0.52f),
                        w * 0.52f, Offset(w * 0.5f, h * 0.34f),
                    )
                }
                ModeKind.FFA -> {
                    // Vibrant magenta-coral → cobalt arena gradient
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFFF5277), Color(0xFFAE2F6B), Color(0xFF282E6B))))
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x66FF9EB5), Color.Transparent), center = Offset(w * 0.5f, h * 0.42f), radius = w * 0.55f),
                        w * 0.55f, Offset(w * 0.5f, h * 0.42f),
                    )
                }
                ModeKind.TEAMS -> {
                    // Energetic cyan-cobalt vs vivid orange split
                    drawRect(Brush.horizontalGradient(listOf(Color(0xFF1569C7), Color(0xFF224285), Color(0xFFC94B16))))
                    drawCircle(
                        Brush.radialGradient(listOf(Rw.TeamAlpha.copy(alpha = 0.50f), Color.Transparent), center = Offset(w * 0.28f, h * 0.46f), radius = w * 0.42f),
                        w * 0.42f, Offset(w * 0.28f, h * 0.46f),
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(Rw.TeamBravo.copy(alpha = 0.50f), Color.Transparent), center = Offset(w * 0.72f, h * 0.46f), radius = w * 0.42f),
                        w * 0.42f, Offset(w * 0.72f, h * 0.46f),
                    )
                }
            }
            // subtle bottom shade for crisp white title readability
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x990B254B)), startY = h * 0.62f, endY = h))
        }
        when (kind) {
            ModeKind.SOLO -> {
                Image(
                    painter = painterResource(R.drawable.art_target),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.Center).fillMaxSize().padding(horizontal = 30.dp, vertical = 8.dp),
                )
            }
            ModeKind.FFA -> {
                WeaponThumb("raptor", Modifier.align(Alignment.Center).fillMaxWidth(0.82f).height(46.dp).graphicsLayer {
                    rotationZ = 22f; translationX = -size.width * 0.03f; translationY = -size.height * 0.34f
                })
                WeaponThumb("hornet", Modifier.align(Alignment.Center).fillMaxWidth(0.66f).height(46.dp).graphicsLayer {
                    rotationZ = -22f; translationX = size.width * 0.04f; translationY = size.height * 0.34f
                })
            }
            ModeKind.TEAMS -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height; val s = min(w, h)
                    fun crest(cx: Float, cy: Float, r: Float, fill: Color, line: Color) {
                        val pts = listOf(
                            Offset(cx, cy - r), Offset(cx + r * 0.86f, cy - r * 0.45f), Offset(cx + r * 0.72f, cy + r * 0.36f),
                            Offset(cx, cy + r * 0.96f), Offset(cx - r * 0.72f, cy + r * 0.36f), Offset(cx - r * 0.86f, cy - r * 0.45f),
                        )
                        val sh = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
                        drawPath(sh, fill)
                        drawPath(sh, line, style = Stroke(r * 0.085f, join = StrokeJoin.Round))
                        val earL = Path().apply { moveTo(cx - r * 0.60f, cy - r * 0.44f); lineTo(cx - r * 0.86f, cy - r * 1.02f); lineTo(cx - r * 0.30f, cy - r * 0.72f); close() }
                        val earR = Path().apply { moveTo(cx + r * 0.60f, cy - r * 0.44f); lineTo(cx + r * 0.86f, cy - r * 1.02f); lineTo(cx + r * 0.30f, cy - r * 0.72f); close() }
                        drawPath(earL, fill); drawPath(earR, fill); drawPath(earL, line, style = Stroke(r * 0.06f)); drawPath(earR, line, style = Stroke(r * 0.06f))
                        val eyeL = Path().apply { moveTo(cx - r * 0.48f, cy - r * 0.10f); lineTo(cx - r * 0.12f, cy + r * 0.02f); lineTo(cx - r * 0.44f, cy + r * 0.14f); close() }
                        val eyeR = Path().apply { moveTo(cx + r * 0.48f, cy - r * 0.10f); lineTo(cx + r * 0.12f, cy + r * 0.02f); lineTo(cx + r * 0.44f, cy + r * 0.14f); close() }
                        drawPath(eyeL, line); drawPath(eyeR, line)
                    }
                    crest(w * 0.32f, h * 0.50f, s * 0.20f, Color(0xFF142433), Rw.TeamAlpha)
                    crest(w * 0.68f, h * 0.50f, s * 0.20f, Color(0xFF2B1911), Rw.TeamBravo)
                    // lightning split
                    val bolt = Path().apply {
                        moveTo(w * 0.535f, h * 0.40f); lineTo(w * 0.492f, h * 0.535f); lineTo(w * 0.518f, h * 0.535f)
                        lineTo(w * 0.482f, h * 0.64f); lineTo(w * 0.528f, h * 0.515f); lineTo(w * 0.502f, h * 0.515f); close()
                    }
                    drawPath(bolt, Rw.Text)
                }
            }
        }
        // hairline bottom edge (separates art from title strip)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
    }
}

/** Shared "CHECK YOUR SURROUNDINGS" safety sheet in the minimal Ember Carbon style. */
@Composable
fun SafetyModal(onAgree: () -> Unit, onBack: () -> Unit) {
    EmberSheet(Modifier.fillMaxWidth(0.84f)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TacticalIcon(IconKind.WARNING, Rw.Signal, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("PRE-DEPLOYMENT SAFETY BRIEF", style = DisplayL.copy(fontSize = 24.sp, lineHeight = 25.sp), color = Rw.Text)
            }
            Spacer(Modifier.height(10.dp))
            val rules = listOf(
                "My play space is open, well lit, and clear of stairs, traffic, water and fragile objects.",
                "I have permission to play here, and the people around me know about the game.",
                "I will watch where I am going. I will not run, climb, or play near roads or while driving or cycling.",
                "Flashing lights may trigger seizures. If I or a family member has a history of seizures, I have asked a doctor first. I will stop if I feel unwell.",
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f)) {
                    rules[0].let { RuleRow("01", it) }
                    Spacer(Modifier.height(8.dp))
                    RuleRow("02", rules[1])
                }
                Column(Modifier.weight(1f)) {
                    RuleRow("03", rules[2])
                    Spacer(Modifier.height(8.dp))
                    RuleRow("04", rules[3])
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MinButton("Back", onBack, Modifier.weight(1f), kind = MinButtonKind.GHOST, height = 44.dp, fontSize = 17)
                MinButton("I Agree", onAgree, Modifier.weight(1.4f), kind = MinButtonKind.PRIMARY, height = 44.dp, fontSize = 18)
            }
        }
    }
}

@Composable
private fun RuleRow(index: String, rule: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(index, style = LabelCaps, color = Rw.Signal, modifier = Modifier.width(22.dp).padding(top = 2.dp))
        Text(rule, style = BodyS, color = Rw.TextSoft)
    }
}
