package com.realwar.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.realwar.app.data.WeaponSpec
import kotlin.math.min

/**
 * Original flat-vector weapon illustration (no third-party art): side profile of our Pulse line
 * pointing right. Different silhouettes per loadout keep the Armory cards recognisable.
 */
@Composable
fun WeaponArt(weapon: WeaponSpec, modifier: Modifier = Modifier, ghost: Boolean = false) {
    Canvas(modifier) {
        val s = min(size.width / 400f, size.height / 150f)
        val ox = (size.width - 400f * s) / 2f
        val oy = (size.height - 150f * s) / 2f
        withTransform({
            translate(ox, oy)
            scale(s, s, pivot = Offset.Zero)
        }) {
            val metalDark = Color(0xFF0E1829)
            val metal = Color(0xFF22324D)
            val metalLight = Color(0xFF3D5478)
            val accent = when (weapon.id) {
                "raptor" -> Color(0xFF6FE3FF)
                "hornet" -> Color(0xFFFFB13B)
                else -> Color(0xFF6FE3FF)
            }
            val alpha = if (ghost) 0.55f else 1f
            val body = Path().apply {
                // stock
                moveTo(34f, 66f); lineTo(92f, 54f); lineTo(96f, 86f); lineTo(50f, 102f); lineTo(30f, 96f); close()
            }
            drawPath(body, metal.copy(alpha = alpha))
            drawPath(body, metalLight.copy(alpha = 0.55f * alpha), style = Stroke(2f, join = StrokeJoin.Round))

            // main receiver
            val receiver = Path().apply {
                moveTo(92f, 52f); lineTo(262f, 52f); lineTo(276f, 64f); lineTo(270f, 92f)
                lineTo(214f, 98f); lineTo(108f, 96f); lineTo(88f, 84f); close()
            }
            drawPath(receiver, Brush.verticalGradient(listOf(metalLight, metal, metalDark), startY = 48f, endY = 104f))

            // barrel / handguard (length varies by weapon)
            val barrelEnd = when (weapon.id) { "raptor" -> 384f; "hornet" -> 312f; else -> 350f }
            drawRoundRect(
                color = metal, topLeft = Offset(258f, 60f), size = Size(barrelEnd - 258f, 24f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawLine(metalLight.copy(alpha = 0.7f * alpha), Offset(266f, 64f), Offset(barrelEnd - 8f, 64f), 2.2f, StrokeCap.Round)
            // muzzle brake
            drawRoundRect(
                color = metalDark, topLeft = Offset(barrelEnd - 18f, 54f), size = Size(22f, 36f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            // handguard vents
            for (i in 0 until 5) {
                val x = 290f + i * (if (weapon.id == "hornet") 9f else 13f)
                if (x < barrelEnd - 26f) drawLine(accent.copy(alpha = 0.8f * alpha), Offset(x, 72f), Offset(x + 6f, 72f), 2.4f, StrokeCap.Round)
            }

            // top rail + sight
            drawRoundRect(metalDark, topLeft = Offset(110f, 44f), size = Size(160f, 10f), cornerRadius = CornerRadius(2f, 2f))
            for (i in 0 until 12) drawLine(metalLight.copy(alpha = 0.7f * alpha), Offset(118f + i * 12f, 43f), Offset(118f + i * 12f, 50f), 1.6f)
            if (weapon.id == "raptor") {
                // long scope
                drawRoundRect(metal, topLeft = Offset(138f, 22f), size = Size(116f, 22f), cornerRadius = CornerRadius(6f, 6f))
                drawCircle(accent.copy(alpha = 0.9f * alpha), 6f, Offset(248f, 33f))
                drawRoundRect(metalDark, topLeft = Offset(150f, 40f), size = Size(14f, 8f), cornerRadius = CornerRadius(2f, 2f))
                drawRoundRect(metalDark, topLeft = Offset(226f, 40f), size = Size(14f, 8f), cornerRadius = CornerRadius(2f, 2f))
            } else {
                // holo sight
                drawRoundRect(metalDark, topLeft = Offset(152f, 26f), size = Size(44f, 20f), cornerRadius = CornerRadius(4f, 4f))
                drawRoundRect(accent.copy(alpha = 0.85f * alpha), topLeft = Offset(158f, 30f), size = Size(22f, 11f), cornerRadius = CornerRadius(2f, 2f))
            }

            // grip
            val grip = Path().apply {
                moveTo(112f, 94f); lineTo(146f, 94f); lineTo(136f, 142f); lineTo(100f, 142f); close()
            }
            drawPath(grip, metal)
            drawPath(grip, metalLight.copy(alpha = 0.4f * alpha), style = Stroke(1.6f, join = StrokeJoin.Round))
            // trigger guard
            drawArc(metalLight.copy(alpha = 0.8f * alpha), 20f, 140f, false, topLeft = Offset(140f, 92f), size = Size(34f, 26f), style = Stroke(3f, cap = StrokeCap.Round))

            // magazine (shape depends on weapon)
            val mag = Path().apply {
                when (weapon.id) {
                    "hornet" -> { moveTo(190f, 96f); lineTo(224f, 96f); lineTo(214f, 146f); lineTo(178f, 146f); close() }
                    "raptor" -> { moveTo(186f, 96f); lineTo(220f, 96f); lineTo(224f, 130f); lineTo(192f, 134f); close() }
                    else -> { moveTo(184f, 96f); lineTo(222f, 96f); lineTo(212f, 140f); lineTo(174f, 136f); close() }
                }
            }
            drawPath(mag, metalDark)
            drawPath(mag, accent.copy(alpha = 0.85f * alpha), style = Stroke(2.4f, join = StrokeJoin.Round))
            // accent stripe on receiver
            drawLine(accent.copy(alpha = 0.9f * alpha), Offset(118f, 78f), Offset(168f, 78f), 4f, StrokeCap.Round)
            drawLine(metalLight.copy(alpha = 0.6f * alpha), Offset(118f, 86f), Offset(210f, 86f), 1.6f, StrokeCap.Round)
            drawCircle(accent.copy(alpha = 0.9f * alpha), 3.2f, Offset(236f, 68f))
        }
    }
}
