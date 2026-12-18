package com.realwar.app.drone

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.ui.theme.Rw
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Original vector art for Drone Assault, drawn over the ARCore camera preview:
 *  - hostile quadcopters projected from world positions through the live display camera
 *  - hit-sphere shield ring + HP arc, red wind-up telegraph, hit flash
 *  - minimal centre reticle, tracers, 4-stroke hit X, floating score, kill burst
 *  - ADS edge tunnel, damage vignette and HUD readability scrims
 */
fun DrawScope.drawDroneArScene(ui: DroneSoloUiState) {
    if (ui.error != null) return
    val s = ui.sim
    if (size.minDimension <= 0f) return

    val phase = s.phase
    val active = phase == DroneSoloPhase.PLAYING || phase == DroneSoloPhase.INTERMISSION
    if (phase == DroneSoloPhase.READY) return

    if (active) drawArHudScrims()
    if (phase == DroneSoloPhase.PLAYING && s.aiming) drawArAimTunnel()

    val lockedId: Int? = if (phase == DroneSoloPhase.PLAYING && ui.trackingOk && s.camera != null) {
        val ray = s.camera.rayThroughNormalized(0.5f, 0.5f)
        if (ray != null) {
            DroneHitMath.nearestTarget(ray, s.drones.map { DroneTarget(it.id, it.position) })?.id
        } else null
    } else null

    drawArDrones(s, lockedId)
    if (phase == DroneSoloPhase.PLAYING) drawArOffscreenAttackWarnings(s)

    if (active) {
        drawArReticle(aiming = s.aiming, locked = lockedId != null, trackingOk = ui.trackingOk)
        drawArShotFx(s)
        drawArDamageVignette(s)
    }
}

// ---------------------------------------------------------------------- scrims / vignette

private fun DrawScope.drawArHudScrims() {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.52f), Color.Black.copy(alpha = 0.16f), Color.Transparent),
            startY = 0f,
            endY = h * 0.30f,
        ),
        topLeft = Offset.Zero,
        size = Size(w, h * 0.30f),
    )
    drawRect(
        Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black.copy(alpha = 0.20f), Color.Black.copy(alpha = 0.54f)),
            startY = h * 0.68f,
            endY = h,
        ),
        topLeft = Offset(0f, h * 0.68f),
        size = Size(w, h * 0.32f),
    )
}

private fun DrawScope.drawArAimTunnel() {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)
    val radius = hypot(w * 0.5f, h * 0.5f) * 1.02f
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.34f)),
            center = center,
            radius = radius,
        ),
        topLeft = Offset.Zero,
        size = Size(w, h),
    )
}

private fun DrawScope.drawArDamageVignette(state: DroneSoloState) {
    if (state.lastDamageAtMs == Long.MIN_VALUE) return
    val age = state.simTimeMs - state.lastDamageAtMs
    if (age !in 0L..650L) return
    val p = age / 650f
    val a = (1f - p).coerceIn(0f, 1f)
    val w = size.width
    val h = size.height
    val radius = hypot(w * 0.5f, h * 0.5f) * 1.02f
    drawRect(
        Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                Rw.Danger.copy(alpha = 0.14f * a),
                Rw.Danger.copy(alpha = 0.44f * a),
                Rw.Danger.copy(alpha = 0.78f * a),
            ),
            center = Offset(w * 0.5f, h * 0.5f),
            radius = radius,
        ),
        topLeft = Offset.Zero,
        size = Size(w, h),
    )
    // Brief edge flash bars reinforce the hit read on very bright camera backgrounds.
    val barA = ((1f - p) * 0.35f).coerceIn(0f, 1f)
    val barH = h * 0.07f
    drawRect(
        Brush.verticalGradient(listOf(Rw.Danger.copy(alpha = barA), Color.Transparent), startY = 0f, endY = barH),
        topLeft = Offset.Zero,
        size = Size(w, barH),
    )
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, Rw.Danger.copy(alpha = barA)), startY = h - barH, endY = h),
        topLeft = Offset(0f, h - barH),
        size = Size(w, barH),
    )
}

// ---------------------------------------------------------------------- reticle

private fun DrawScope.drawArReticle(aiming: Boolean, locked: Boolean, trackingOk: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w * 0.5f, h * 0.5f)
    val dim = if (trackingOk) 1f else 0.35f
    val activeColor = if (locked) Rw.Signal else Rw.Text
    val dark = Color.Black.copy(alpha = 0.5f * dim)

    if (aiming) {
        val r = 25.dp.toPx()
        drawCircle(dark, r + 1.5f, c, style = Stroke(4.5f * dim))
        drawCircle(activeColor.copy(alpha = 0.9f * dim), r, c, style = Stroke(1.8f))
        // Four cardinal ticks reaching outward from the ADS ring.
        val inner = r + 5.dp.toPx()
        val outer = r + 13.dp.toPx()
        val tick = 2.2f.dp.toPx()
        for (d in CARDINALS) {
            drawLine(activeColor.copy(alpha = 0.9f * dim), c + d * inner, c + d * outer, tick, StrokeCap.Round)
        }
        // Ember focus notch at the bottom of the ring when a drone is in the ray.
        if (locked) {
            drawArc(
                Rw.Signal.copy(alpha = 0.95f * dim),
                startAngle = 60f,
                sweepAngle = 60f,
                useCenter = false,
                topLeft = Offset(c.x - r - 4.dp.toPx(), c.y - r - 4.dp.toPx()),
                size = Size((r + 4.dp.toPx()) * 2f, (r + 4.dp.toPx()) * 2f),
                style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        drawCircle(dark, 3.dp.toPx(), c)
        drawCircle(activeColor.copy(alpha = 0.95f * dim), 1.8.dp.toPx(), c)
    } else {
        val gap = 7.dp.toPx()
        val len = 5.dp.toPx()
        for (d in CARDINALS) {
            drawLine(dark, c + d * gap, c + d * (gap + len), 3.4f.dp.toPx(), StrokeCap.Round)
            drawLine(activeColor.copy(alpha = 0.72f * dim), c + d * gap, c + d * (gap + len), 1.6f.dp.toPx(), StrokeCap.Round)
        }
        drawCircle(dark, 3.dp.toPx(), c)
        drawCircle(activeColor.copy(alpha = 0.80f * dim), 1.7.dp.toPx(), c)
    }
}

// ---------------------------------------------------------------------- drones

private data class DroneDrawItem(
    val drone: DroneState,
    val x: Float,
    val y: Float,
    val depth: Float,
    val ppm: Float,
)

private const val QUAD_SPAN_M = 0.58f

private fun DrawScope.drawArDrones(state: DroneSoloState, lockedId: Int?) {
    val cam = state.camera ?: return
    val w = size.width
    val h = size.height
    val intr = cam.intrinsics
    val sx = w / intr.width.coerceAtLeast(1).toFloat()
    val sy = h / intr.height.coerceAtLeast(1).toFloat()
    val focalPx = (intr.fx * sx + intr.fy * sy) * 0.5f

    val items = ArrayList<DroneDrawItem>(state.drones.size)
    for (d in state.drones) {
        val n = cam.projectNormalized(d.position) ?: continue
        val x = n.x * w
        val y = n.y * h
        if (x < -w * 0.35f || x > w * 1.35f || y < -h * 0.35f || y > h * 1.35f) continue
        val depth = (d.position - cam.pose.position).length().coerceAtLeast(0.30f)
        // Cap apparent size so walking right up to a drone keeps the ring usable.
        val ppm = min(focalPx / depth, (h * 0.44f) / DroneSoloSim.HIT_RADIUS_M)
        items.add(DroneDrawItem(d, x, y, depth, ppm))
    }
    items.sortByDescending { it.depth }
    for (item in items) {
        drawArDrone(item, state.simTimeMs, item.drone.id == lockedId)
    }
}

private fun DrawScope.drawArDrone(item: DroneDrawItem, nowMs: Long, locked: Boolean) {
    val d = item.drone
    val c = Offset(item.x, item.y)
    val ppm = item.ppm
    val t = nowMs / 1000f
    val ringR = (ppm * DroneSoloSim.HIT_RADIUS_M).coerceAtLeast(24.dp.toPx())
    val danger = d.attacking
    val glow = if (danger) Rw.Danger else Rw.Signal
    val breach = if (danger) d.attackProgress.coerceIn(0f, 1f) else 0f

    // Ember/red halo behind the shield ring.
    drawCircle(
        Brush.radialGradient(
            colors = listOf(
                glow.copy(alpha = if (danger) 0.30f + 0.20f * breach else 0.20f),
                glow.copy(alpha = 0.06f),
                Color.Transparent,
            ),
            center = c,
            radius = ringR * 1.22f,
        ),
        radius = ringR * 1.22f,
        center = c,
    )

    // Red attack telegraph: pulsing outer ring + four inbound chevrons converging as impact nears.
    if (danger) {
        val pulse = 0.55f + 0.45f * sin(t * (13f + 9f * breach) + d.id)
        val warnR = ringR + 12.dp.toPx() + (1f - breach) * 22.dp.toPx()
        drawCircle(
            Rw.Danger.copy(alpha = (0.50f + 0.40f * breach) * (0.75f + 0.25f * pulse)),
            warnR,
            c,
            style = Stroke(3.dp.toPx()),
        )
        drawCircle(Rw.Danger.copy(alpha = 0.20f + 0.22f * breach), ringR * 0.62f, c)
        val chevR = ringR + 30.dp.toPx() + (1f - breach) * 42.dp.toPx()
        val arm = 8.dp.toPx()
        for (k in 0 until 4) {
            val ang = (PI / 4.0 + k * PI / 2.0 + (1.0 - breach) * 0.28).toFloat()
            val dir = Offset(cos(ang), sin(ang))
            val tip = c + dir * (chevR - arm)
            val base = c + dir * chevR
            val perp = Offset(-dir.y, dir.x) * (6.dp.toPx())
            val p = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x + perp.x, base.y + perp.y)
                lineTo(base.x - perp.x, base.y - perp.y)
                close()
            }
            drawPath(p, Rw.Danger.copy(alpha = 0.68f + 0.32f * pulse))
        }
    }

    // Hit-sphere shield ring (the exact 0.42 m hit volume projected to screen).
    drawCircle(Color.Black.copy(alpha = 0.42f), ringR + 1.6f, c, style = Stroke(4.6f.dp.toPx()))
    val baseRing = when {
        danger -> Rw.Danger.copy(alpha = 0.92f)
        locked -> Rw.Signal.copy(alpha = 0.88f)
        else -> Color.White.copy(alpha = 0.42f)
    }
    drawCircle(baseRing, ringR, c, style = Stroke((if (danger) 2.4f else 1.8f).dp.toPx()))

    // Three slow rotating shield ticks outside the ring.
    val tickR = ringR + 6.dp.toPx()
    for (k in 0 until 3) {
        val start = (t * 36f + k * 120f + d.id * 17f) % 360f
        drawArc(
            glow.copy(alpha = 0.55f),
            startAngle = start,
            sweepAngle = 28f,
            useCenter = false,
            topLeft = Offset(c.x - tickR, c.y - tickR),
            size = Size(tickR * 2f, tickR * 2f),
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
        )
    }

    // HP arc, clockwise from top.
    val hpColor = when {
        danger -> Rw.Amber
        d.shieldFraction <= 0.34f -> Rw.Amber
        else -> Color.White
    }
    drawArc(
        Color.Black.copy(alpha = 0.42f),
        startAngle = -90f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = Offset(c.x - ringR, c.y - ringR),
        size = Size(ringR * 2f, ringR * 2f),
        style = Stroke(4.6f.dp.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
        hpColor.copy(alpha = 0.96f),
        startAngle = -90f,
        sweepAngle = 360f * d.shieldFraction,
        useCenter = false,
        topLeft = Offset(c.x - ringR, c.y - ringR),
        size = Size(ringR * 2f, ringR * 2f),
        style = Stroke(3.2f.dp.toPx(), cap = StrokeCap.Round),
    )

    // White ring flash on hit.
    if (d.lastHitAtMs != Long.MIN_VALUE) {
        val hitAge = nowMs - d.lastHitAtMs
        if (hitAge in 0L..160L) {
            val p = hitAge / 160f
            drawCircle(
                Color.White.copy(alpha = 0.80f * (1f - p)),
                ringR + 20.dp.toPx() * p,
                c,
                style = Stroke(3.dp.toPx()),
            )
        }
    }

    // Quadcopter chassis, slightly tiled by hover motion (and a fast rattle under attack wind-up).
    val tilt = sin(t * 1.6f + d.id * 1.13f) * 4.5f + if (danger) sin(t * 23f) * 1.7f * breach else 0f
    rotate(degrees = tilt, pivot = c) {
        drawQuadcopter(c, ppm, t, d.id, glow, danger)
    }
}

/**
 * Edge-of-screen red warning arrows for attacking drones that are outside the camera view
 * (e.g. the player turned around). This keeps the 0.8–0.95 s attack telegraph fair even when
 * the anchored drone is off-screen.
 */
private fun DrawScope.drawArOffscreenAttackWarnings(state: DroneSoloState) {
    val cam = state.camera ?: return
    val anyAttacking = state.drones.any { it.attacking }
    if (!anyAttacking) return
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)
    val camPos = cam.pose.position
    val invRot = cam.pose.rotation.conjugate()
    val halfW = w * 0.5f - 40.dp.toPx()
    val halfH = h * 0.5f - 58.dp.toPx()
    if (halfW <= 0f || halfH <= 0f) return
    val now = state.simTimeMs / 1000f

    for (d in state.drones) {
        if (!d.attacking) continue
        val np = cam.projectNormalized(d.position)
        if (np != null && np.x in -0.02f..1.02f && np.y in -0.02f..1.02f) continue

        // Camera-local direction: +X right, +Y up, -Z forward.
        val local = invRot.rotate(d.position - camPos)
        var dx = local.x
        var dy = -local.y
        if (local.z > 0f) {
            // Behind the player: bias toward the side the drone is on and keep it near mid-height.
            dx = if (dx >= 0f) max(dx, 0.35f) else min(dx, -0.35f)
            dy *= 0.35f
        }
        val len = hypot(dx, dy)
        if (len < 1e-4f) {
            dx = 0f
            dy = -1f
        } else {
            dx /= len
            dy /= len
        }
        val tx = if (abs(dx) > 1e-4f) halfW / abs(dx) else Float.MAX_VALUE
        val ty = if (abs(dy) > 1e-4f) halfH / abs(dy) else Float.MAX_VALUE
        val tEdge = min(tx, ty)
        val p = Offset(center.x + dx * tEdge, center.y + dy * tEdge)
        val prog = d.attackProgress.coerceIn(0f, 1f)
        val pulse = 0.5f + 0.5f * sin(now * 14f + d.id)
        val dir = Offset(dx, dy)
        val perp = Offset(-dy, dx)
        val baseR = 22.dp.toPx()

        drawCircle(Color(0xE6101822), baseR, p)
        drawCircle(Rw.Danger.copy(alpha = 0.78f), baseR, p, style = Stroke(2.dp.toPx()))
        drawArc(
            Rw.Amber,
            startAngle = -90f,
            sweepAngle = 360f * prog,
            useCenter = false,
            topLeft = Offset(p.x - baseR, p.y - baseR),
            size = Size(baseR * 2f, baseR * 2f),
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
        )
        val tip = p + dir * (baseR + 8.dp.toPx() + 4.dp.toPx() * pulse)
        val base = p + dir * (baseR - 4.dp.toPx())
        val tri = Path().apply {
            moveTo(tip.x, tip.y)
            lineTo(base.x + perp.x * 12.dp.toPx(), base.y + perp.y * 12.dp.toPx())
            lineTo(base.x - perp.x * 12.dp.toPx(), base.y - perp.y * 12.dp.toPx())
            close()
        }
        drawPath(tri, Rw.Danger.copy(alpha = 0.88f))
        drawPath(tri, Color.Black.copy(alpha = 0.35f), style = Stroke(1.5.dp.toPx()))
    }
}

private fun DrawScope.drawQuadcopter(
    c: Offset,
    ppm: Float,
    t: Float,
    id: Int,
    glow: Color,
    danger: Boolean,
) {
    val hubR = ppm * 0.205f
    val rotorR = ppm * (QUAD_SPAN_M * 0.5f - 0.205f)
    val bodyR = ppm * 0.088f
    val armW = (ppm * 0.026f).coerceIn(2.4f, 9f)
    val carbon = Color(0xFF151B23)
    val plate = Color(0xFF2B3542)
    val bone = Color(0xFFFFEBD6)

    // Four arms in X configuration.
    for (angDeg in DRONE_ARM_ANGLES) {
        val a = Math.toRadians(angDeg.toDouble()).toFloat()
        val hub = Offset(c.x + cos(a) * hubR, c.y + sin(a) * hubR)
        drawLine(Color.Black.copy(alpha = 0.58f), c, hub, armW + 2.6f, StrokeCap.Round)
        drawLine(plate, c, hub, armW, StrokeCap.Round)
        drawLine(bone.copy(alpha = 0.55f), c, hub, (armW * 0.28f).coerceAtLeast(1f), StrokeCap.Round)
    }

    // Motor pods + spinning rotor discs.
    for ((idx, angDeg) in DRONE_ARM_ANGLES.withIndex()) {
        val a = Math.toRadians(angDeg.toDouble()).toFloat()
        val hub = Offset(c.x + cos(a) * hubR, c.y + sin(a) * hubR)
        drawCircle(Color.White.copy(alpha = 0.06f), rotorR, hub)
        drawCircle(glow.copy(alpha = if (danger) 0.82f else 0.50f), rotorR, hub, style = Stroke((ppm * 0.008f).coerceIn(1.2f, 3f)))
        val spin = t * (1500f + id * 137f) * (if (idx % 2 == 0) 1f else -1f) + idx * 47f
        val spinRad = Math.toRadians(spin.toDouble()).toFloat()
        // Three blade bars per rotor read as motion when spinning.
        for (b in 0..2) {
            val ba = spinRad + b * (PI.toFloat() / 3f)
            val dx = cos(ba) * rotorR * 0.88f
            val dy = sin(ba) * rotorR * 0.88f
            drawLine(
                Color.White.copy(alpha = 0.50f),
                Offset(hub.x - dx, hub.y - dy),
                Offset(hub.x + dx, hub.y + dy),
                (ppm * 0.010f).coerceIn(1.4f, 3.8f),
                StrokeCap.Round,
            )
        }
        drawCircle(carbon, (ppm * 0.034f).coerceIn(2.4f, 12f), hub)
        drawCircle(glow, (ppm * 0.014f).coerceIn(1.2f, 5f), hub)
    }

    // Hexagonal carbon chassis.
    val chassis = Path()
    val outer = arrayOf(
        Offset(0f, -1.10f), Offset(0.76f, -0.42f), Offset(0.76f, 0.46f),
        Offset(0f, 1.12f), Offset(-0.76f, 0.46f), Offset(-0.76f, -0.42f),
    )
    for ((i, p) in outer.withIndex()) {
        val x = c.x + p.x * bodyR
        val y = c.y + p.y * bodyR
        if (i == 0) chassis.moveTo(x, y) else chassis.lineTo(x, y)
    }
    chassis.close()
    drawPath(chassis, Color.Black.copy(alpha = 0.65f), style = Stroke((ppm * 0.036f).coerceIn(3f, 11f), join = StrokeJoin.Round))
    drawPath(chassis, carbon)

    val inner = Path()
    val innerPts = arrayOf(
        Offset(0f, -0.72f), Offset(0.48f, -0.27f), Offset(0.48f, 0.30f),
        Offset(0f, 0.74f), Offset(-0.48f, 0.30f), Offset(-0.48f, -0.27f),
    )
    for ((i, p) in innerPts.withIndex()) {
        val x = c.x + p.x * bodyR
        val y = c.y + p.y * bodyR
        if (i == 0) inner.moveTo(x, y) else inner.lineTo(x, y)
    }
    inner.close()
    drawPath(inner, plate)
    drawPath(
        chassis,
        if (danger) Rw.Danger.copy(alpha = 0.95f) else bone.copy(alpha = 0.86f),
        style = Stroke((ppm * 0.014f).coerceIn(1.6f, 4.5f), join = StrokeJoin.Round),
    )

    // Top vent bar.
    drawLine(
        glow.copy(alpha = 0.88f),
        Offset(c.x - bodyR * 0.32f, c.y - bodyR * 0.30f),
        Offset(c.x + bodyR * 0.32f, c.y - bodyR * 0.30f),
        (ppm * 0.018f).coerceIn(2f, 5f),
        StrokeCap.Round,
    )

    // Glowing sensor eye / ember core.
    val pulse = 0.82f + 0.18f * sin(t * (if (danger) 24f else 5f) + id)
    val coreR = bodyR * if (danger) (0.34f + 0.08f * sin(t * 24f)) else 0.26f
    drawCircle(glow.copy(alpha = 0.28f * pulse), coreR * 2.15f, c)
    drawCircle(glow, coreR, c)
    drawCircle(Color.White.copy(alpha = 0.92f), (coreR * 0.40f).coerceAtLeast(1.5f), c)

    // Nose sensor + two lower skid hints.
    drawCircle(bone.copy(alpha = 0.68f), (bodyR * 0.055f).coerceAtLeast(1.2f), Offset(c.x, c.y - bodyR * 0.68f))
    val skidW = (ppm * 0.016f).coerceIn(1.4f, 4f)
    drawLine(
        bone.copy(alpha = 0.34f),
        Offset(c.x - bodyR * 0.56f, c.y + bodyR * 0.84f),
        Offset(c.x - bodyR * 0.34f, c.y + bodyR * 0.40f),
        skidW,
        StrokeCap.Round,
    )
    drawLine(
        bone.copy(alpha = 0.34f),
        Offset(c.x + bodyR * 0.56f, c.y + bodyR * 0.84f),
        Offset(c.x + bodyR * 0.34f, c.y + bodyR * 0.40f),
        skidW,
        StrokeCap.Round,
    )
}

// ---------------------------------------------------------------------- shots / hits / particles

private fun DrawScope.drawArShotFx(state: DroneSoloState) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)

    // Muzzle flash + tracer from the first-person muzzle toward the hit point (or centre on a miss).
    if (state.lastShotAtMs != Long.MIN_VALUE) {
        val age = state.simTimeMs - state.lastShotAtMs
        if (age in 0L..130L) {
            val p = age / 130f
            val a = (1f - p).coerceIn(0f, 1f)
            val muzzle = Offset(w * 0.555f, h * 0.80f)
            val hit = state.lastHit?.takeIf { it.atSimMs == state.lastShotAtMs }
            val target = if (hit != null) Offset(hit.nx * w, hit.ny * h) else center
            drawLine(
                Brush.linearGradient(
                    colors = listOf(
                        Rw.Signal.copy(alpha = 0f),
                        Rw.Signal.copy(alpha = 0.85f * a),
                        Color.White.copy(alpha = 0.95f * a),
                    ),
                    start = muzzle,
                    end = target,
                ),
                start = muzzle,
                end = target,
                strokeWidth = 2f + 3.2f * a,
                cap = StrokeCap.Round,
            )
            val flashR = 18.dp.toPx() * (0.55f + 0.45f * a)
            drawCircle(Rw.Signal.copy(alpha = 0.35f * a), flashR * 1.8f, muzzle)
            drawCircle(Color.White.copy(alpha = 0.75f * a), flashR * 0.55f, muzzle)
            for (k in 0 until 4) {
                val ang = (k * PI / 2.0 + 0.5).toFloat()
                val dir = Offset(cos(ang), sin(ang))
                drawLine(
                    Rw.Amber.copy(alpha = 0.85f * a),
                    muzzle + dir * 6.dp.toPx(),
                    muzzle + dir * (18.dp.toPx() + 10.dp.toPx() * a),
                    2.2f.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
    }

    for (hit in state.recentHits) {
        drawHitEffects(hit, state.simTimeMs, w, h)
    }
}

private fun DrawScope.drawHitEffects(hit: DroneHitEvent, nowMs: Long, w: Float, h: Float) {
    val age = nowMs - hit.atSimMs
    if (age !in 0L..DroneSoloSim.HIT_FX_WINDOW_MS) return
    val c = Offset(hit.nx * w, hit.ny * h)

    // 4-stroke hit X (white for a hit, thick ember X for a kill).
    val markerDur = if (hit.killed) 460L else 260L
    if (age in 0L..markerDur) {
        val p = age / markerDur.toFloat()
        val a = (1f - p * p).coerceIn(0f, 1f)
        val inner = (if (hit.killed) 8.dp else 6.dp).toPx() + p * 5.dp.toPx()
        val outer = (if (hit.killed) 22.dp else 16.dp).toPx() + p * 8.dp.toPx()
        val stroke = (if (hit.killed) 4.2f else 2.8f).dp.toPx() * (1f - 0.4f * p)
        val col = if (hit.killed) Rw.Signal else Color.White
        for (sx in CORNERS_X) for (sy in CORNERS_Y) {
            val p1 = Offset(c.x + sx * inner * 0.7071f, c.y + sy * inner * 0.7071f)
            val p2 = Offset(c.x + sx * outer * 0.7071f, c.y + sy * outer * 0.7071f)
            drawLine(Color.Black.copy(alpha = 0.55f * a), p1, p2, stroke + 3f, StrokeCap.Round)
            drawLine(col.copy(alpha = a), p1, p2, stroke, StrokeCap.Round)
        }
    }

    if (!hit.killed) return

    // Kill burst: expanding rings + deterministic ember/amber/white particle spray.
    if (age in 0L..620L) {
        val p = age / 620f
        val a = (1f - p * p).coerceIn(0f, 1f)
        val spread = 26.dp.toPx() + 104.dp.toPx() * p
        drawCircle(Rw.Signal.copy(alpha = 0.55f * a), 18.dp.toPx() + 68.dp.toPx() * p, c, style = Stroke(3.dp.toPx() * a + 0.6f))
        drawCircle(Rw.Amber.copy(alpha = 0.42f * a), 8.dp.toPx() + 40.dp.toPx() * p, c, style = Stroke(2.dp.toPx() * a + 0.4f))
        drawCircle(Rw.Signal.copy(alpha = 0.26f * a), 30.dp.toPx() * (1f - p) + 4f, c)
        val seed = (hit.atSimMs % 29L).toInt()
        for (i in 0 until 18) {
            val ang = (i * (2.0 * PI / 18.0) + seed * 0.13 + i * 0.37).toFloat()
            val speed = 0.55f + ((i * 37) % 11) / 13f
            val dist = spread * speed
            val gravity = 28.dp.toPx() * p * p
            val dir = Offset(cos(ang), sin(ang))
            val pos = Offset(c.x + dir.x * dist, c.y + dir.y * dist + gravity)
            val back = 0.72f
            val prev = Offset(c.x + dir.x * dist * back, c.y + dir.y * dist * back + gravity * 0.6f)
            val col = when (i % 3) {
                0 -> Rw.Signal
                1 -> Rw.Amber
                else -> Color.White
            }
            drawLine(col.copy(alpha = a * 0.55f), prev, pos, 1.7f.dp.toPx(), StrokeCap.Round)
            val pr = (2.0f + (i % 3) * 1.0f).dp.toPx() * (1f - p * 0.45f)
            drawCircle(col.copy(alpha = a), pr, pos)
        }
    }
    // Floating score text rises from the hit point.
    if (age in 0L..900L && hit.scoreGain > 0) {
        val p = age / 900f
        val a = (1f - p * p).coerceIn(0f, 1f)
        val textY = c.y - 30.dp.toPx() - 42.dp.toPx() * p
        drawIntoCanvas { canvas ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb((255 * a).toInt().coerceIn(0, 255), 255, 200, 69)
                textSize = 24.sp.toPx()
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                setShadowLayer(6f, 0f, 2.dp.toPx(), android.graphics.Color.BLACK)
            }
            canvas.nativeCanvas.drawText("+${hit.scoreGain}", c.x, textY, paint)
        }
    }
}

private val CARDINALS = listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f))
private val CORNERS_X = floatArrayOf(-1f, 1f)
private val CORNERS_Y = floatArrayOf(-1f, 1f)
private val DRONE_ARM_ANGLES = floatArrayOf(45f, 135f, 225f, 315f)
