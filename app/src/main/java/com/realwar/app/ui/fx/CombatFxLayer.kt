package com.realwar.app.ui.fx

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.realwar.core.combat.CombatFxPool
import com.realwar.core.combat.FxKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Adaptive effect density from the device class (low-RAM / few cores -> fewer particles). */
object FxQuality {
    fun detect(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRam = am?.isLowRamDevice == true
        val memClass = am?.memoryClass ?: 256
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            lowRam || memClass < 192 || cores <= 4 -> 0
            memClass < 384 || cores <= 6 -> 1
            else -> 2
        }
    }
}

/**
 * Draws the pooled cosmetic combat effects (tracers, muzzle flashes, smoke, material particles).
 * Restrained palette: warm-white / amber streaks, no neon beams, no large glowing spheres.
 * Pure overlay: nothing here feeds back into hit resolution.
 */
@Composable
fun CombatFxLayer(pool: CombatFxPool, modifier: Modifier = Modifier) {
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(pool) {
        // Invalidate the canvas only while effects are alive (plus one frame to clear the last
        // one), so an idle combat screen does not redraw this layer every frame.
        var wasAlive = false
        while (true) withFrameMillis {
            val alive = pool.hasAlive(SystemClock.uptimeMillis())
            if (alive || wasAlive) frame = it
            wasAlive = alive
        }
    }
    Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION") frame
        drawCombatFx(pool, SystemClock.uptimeMillis())
    }
}

private fun argb(c: Long, alphaMul: Float): Color {
    val a = ((c ushr 24) and 0xFF) / 255f
    return Color((c and 0xFFFFFF) or 0xFF000000).copy(alpha = (a * alphaMul).coerceIn(0f, 1f))
}

fun DrawScope.drawCombatFx(pool: CombatFxPool, now: Long) {
    val w = size.width
    val h = size.height
    val dp = density
    for (i in 0 until pool.capacity) {
        val k = pool.kind[i] ?: continue
        val age = now - pool.t0[i]
        val life = pool.life[i]
        if (age < 0 || age > life) continue
        val p = age / life.toFloat()
        when (k) {
            FxKind.TRACER -> {
                // Head travels muzzle -> impact quickly; a short streak follows and fades.
                val sx = pool.x[i] * w; val sy = pool.y[i] * h
                val ex = pool.x2[i] * w; val ey = pool.y2[i] * h
                val head = sqrt(p.coerceIn(0f, 1f)) * 1.0f
                val tail = (head - pool.param[i]).coerceAtLeast(0f)
                val hx = sx + (ex - sx) * head; val hy = sy + (ey - sy) * head
                val tx = sx + (ex - sx) * tail; val ty = sy + (ey - sy) * tail
                val a = (1f - p) * 0.9f
                val col = argb(pool.color[i], 1f)
                drawLine(
                    Brush.linearGradient(listOf(col.copy(alpha = 0f), col.copy(alpha = a * 0.55f), col.copy(alpha = a)), Offset(tx, ty), Offset(hx, hy)),
                    Offset(tx, ty), Offset(hx, hy), strokeWidth = pool.size[i] * dp * (1f - 0.5f * head), cap = StrokeCap.Round,
                )
            }
            FxKind.FLASH -> {
                val c = Offset(pool.x[i] * w, pool.y[i] * h)
                val a = (1f - p)
                val r = pool.size[i] * dp * (0.75f + 0.35f * p)
                // Small hot core + soft warm bloom kept tight around the muzzle.
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF1D0).copy(alpha = 0.85f * a), Color(0xFFFFA64D).copy(alpha = 0.35f * a), Color.Transparent), c, r), r, c)
                val prongs = pool.param[i].toInt().coerceIn(3, 7)
                val rot = (pool.param[i] - prongs) * 360f
                rotate(rot, c) {
                    for (n in 0 until prongs) {
                        val ang = (n * 2.0 * PI / prongs).toFloat()
                        val len = r * (1.1f + 0.5f * ((n * 37 + (pool.x2[i] * 100).toInt()) % 5) / 5f)
                        drawLine(Color(0xFFFFE3B0).copy(alpha = 0.75f * a), c + Offset(cos(ang), sin(ang)) * (r * 0.25f), c + Offset(cos(ang), sin(ang)) * len, 1.4f * dp, StrokeCap.Round)
                    }
                }
            }
            FxKind.SMOKE -> {
                val t = age / 1000f
                val c = Offset((pool.x[i] + pool.vx[i] * t) * w, (pool.y[i] + pool.vy[i] * t) * h)
                drawCircle(argb(pool.color[i], (1f - p) * 0.7f), pool.size[i] * dp * (0.6f + 1.2f * p), c)
            }
            FxKind.SPARK, FxKind.CHIP, FxKind.GLASS -> {
                val t = age / 1000f
                val g = if (k == FxKind.SPARK) 0.6f else 1.6f
                val px = (pool.x[i] + pool.vx[i] * t) * w
                val py = (pool.y[i] + pool.vy[i] * t + 0.5f * g * t * t) * h
                val col = argb(pool.color[i], 1f - p * p)
                if (k == FxKind.SPARK) {
                    val bx = px - pool.vx[i] * 0.018f * w; val by = py - (pool.vy[i] + g * t) * 0.018f * h
                    drawLine(col, Offset(bx, by), Offset(px, py), pool.size[i] * dp, StrokeCap.Round)
                } else {
                    drawCircle(col, pool.size[i] * dp * (1f - 0.3f * p), Offset(px, py))
                }
            }
            FxKind.DUST -> {
                val t = age / 1000f
                val c = Offset((pool.x[i] + pool.vx[i] * t) * w, (pool.y[i] + pool.vy[i] * t) * h)
                drawCircle(argb(pool.color[i], (1f - p)), pool.size[i] * dp * (0.5f + 1.3f * p), c)
            }
            FxKind.ARC -> {
                val c = Offset(pool.x[i] * w, pool.y[i] * h)
                val a = 1f - p
                val col = argb(pool.color[i], a)
                var prev = c
                val seg = 4
                for (s in 1..seg) {
                    val f = s / seg.toFloat()
                    val nx = c.x + pool.vx[i] * f * 0.12f * w + ((s * 53 + i) % 7 - 3) * dp
                    val ny = c.y + pool.vy[i] * f * 0.12f * h + ((s * 31 + i) % 5 - 2) * dp
                    val n = Offset(nx, ny)
                    drawLine(col, prev, n, pool.size[i] * dp * 0.6f, StrokeCap.Round)
                    prev = n
                }
            }
            FxKind.RIPPLE -> {
                val c = Offset(pool.x[i] * w, pool.y[i] * h)
                drawCircle(argb(pool.color[i], (1f - p) * 0.8f), pool.size[i] * dp * (0.4f + p), c, style = Stroke(2f * dp * (1f - p) + 0.5f))
            }
        }
    }
}
