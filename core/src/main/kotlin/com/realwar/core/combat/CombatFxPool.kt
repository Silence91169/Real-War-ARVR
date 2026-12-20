package com.realwar.core.combat

/** Kinds of pooled cosmetic effect elements. */
enum class FxKind { TRACER, FLASH, SPARK, DUST, CHIP, GLASS, RIPPLE, SMOKE, ARC }

/**
 * Fixed-capacity, allocation-free pool of short-lived cosmetic combat effects in normalized
 * screen space (0..1). Struct-of-arrays storage; when full, the oldest element is recycled.
 * Effects are purely cosmetic: they never influence hit resolution.
 */
class CombatFxPool(val capacity: Int = 256) {
    val kind = arrayOfNulls<FxKind>(capacity)
    val t0 = LongArray(capacity)
    val life = LongArray(capacity)
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val x2 = FloatArray(capacity)
    val y2 = FloatArray(capacity)
    val vx = FloatArray(capacity)
    val vy = FloatArray(capacity)
    val size = FloatArray(capacity)
    val color = LongArray(capacity)
    /** Free per-element parameter (tracer streak fraction, flash prongs, ...). */
    val param = FloatArray(capacity)
    private var cursor = 0
    private var seed = 0x2545F491L

    /** 0 = low, 1 = medium, 2 = high particle density (DeviceProfile / thermal driven). */
    var quality: Int = 2

    /** Bumped whenever something is spawned (lets the UI stop redrawing when idle). */
    var lastSpawnMs: Long = Long.MIN_VALUE
        private set

    private fun rnd(): Float {
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        return ((seed ushr 40).toInt() and 0xFFFFFF) / 16777216f
    }

    private fun scaled(n: Int): Int = when (quality) {
        0 -> (n * 0.4f).toInt().coerceAtLeast(1)
        1 -> (n * 0.7f).toInt().coerceAtLeast(1)
        else -> n
    }

    private fun alloc(k: FxKind, now: Long, lifeMs: Long): Int {
        // Prefer a dead slot near the cursor; otherwise recycle the slot at the cursor (oldest-ish).
        var i = cursor
        for (n in 0 until capacity) {
            val j = (cursor + n) % capacity
            if (kind[j] == null || now - t0[j] > life[j]) { i = j; break }
        }
        cursor = (i + 1) % capacity
        kind[i] = k; t0[i] = now; life[i] = lifeMs
        vx[i] = 0f; vy[i] = 0f; x2[i] = 0f; y2[i] = 0f; param[i] = 0f
        lastSpawnMs = now
        return i
    }

    fun aliveCount(now: Long): Int {
        var c = 0
        for (i in 0 until capacity) if (kind[i] != null && now - t0[i] in 0..life[i]) c++
        return c
    }

    /** True when at least one effect is still within its lifetime at [now] (early exit). */
    fun hasAlive(now: Long): Boolean {
        for (i in 0 until capacity) {
            if (kind[i] != null) { val age = now - t0[i]; if (age >= 0 && age <= life[i]) return true }
        }
        return false
    }

    fun clear() { for (i in 0 until capacity) kind[i] = null }

    /** Narrow tapered streak from the muzzle towards the impact point. */
    fun spawnTracer(sx: Float, sy: Float, ex: Float, ey: Float, p: TracerProfile, now: Long, widthScale: Float = 1f) {
        val i = alloc(FxKind.TRACER, now, p.lifeMs)
        x[i] = sx; y[i] = sy; x2[i] = ex; y2[i] = ey
        size[i] = p.widthDp * widthScale
        color[i] = p.color
        param[i] = p.streakFrac
    }

    /** Pellet trails: [n] narrow streaks spread around the aim point (cosmetic only). */
    fun spawnPellets(sx: Float, sy: Float, ex: Float, ey: Float, p: TracerProfile, n: Int, now: Long): List<Pair<Float, Float>> {
        val count = scaled(n).coerceAtMost(n)
        val ends = ArrayList<Pair<Float, Float>>(count)
        for (k in 0 until count) {
            val a = rnd() * 6.2832f
            val r = p.pelletSpread * kotlin.math.sqrt(rnd())
            val px = ex + kotlin.math.cos(a) * r * 0.6f
            val py = ey + kotlin.math.sin(a) * r
            spawnTracer(sx, sy, px, py, p.copy(lifeMs = p.lifeMs - (k % 3) * 6), now, 0.75f)
            ends += px to py
        }
        return ends
    }

    fun spawnMuzzle(mx: Float, my: Float, p: MuzzleProfile, now: Long) {
        val i = alloc(FxKind.FLASH, now, p.lifeMs)
        x[i] = mx; y[i] = my
        size[i] = p.sizeDp * (0.85f + rnd() * 0.3f)
        color[i] = p.coreColor
        param[i] = p.prongs + rnd() * 0.99f // integer part = prongs, fraction = rotation seed
        x2[i] = rnd() // flash shape variation
        if (p.smoke && quality >= 1) {
            for (k in 0 until 2) {
                val s = alloc(FxKind.SMOKE, now + 20 + k * 25L, 520L)
                x[s] = mx + (rnd() - 0.5f) * 0.01f; y[s] = my
                vx[s] = (rnd() - 0.3f) * 0.03f; vy[s] = -0.05f - rnd() * 0.03f
                size[s] = p.sizeDp * 0.6f
                color[s] = 0x55B8B2A8
            }
        }
    }

    /** Material-specific, non-graphic impact particles at a normalized screen point. */
    fun spawnImpact(m: ImpactMaterial, ix: Float, iy: Float, now: Long, count: Int = 1) {
        val mul = if (count > 1) 0.6f else 1f // pellets: each impact lighter so the sum stays bounded
        fun burst(k: FxKind, n: Int, speed: Float, lifeMs: Long, sz: Float, c: Long, up: Float = 0f) {
            repeat(scaled((n * mul).toInt().coerceAtLeast(1))) {
                val i = alloc(k, now, (lifeMs * (0.7f + rnd() * 0.5f)).toLong())
                val a = rnd() * 6.2832f
                val s = speed * (0.4f + rnd() * 0.8f)
                x[i] = ix; y[i] = iy
                vx[i] = kotlin.math.cos(a) * s
                vy[i] = kotlin.math.sin(a) * s - up
                size[i] = sz * (0.7f + rnd() * 0.6f)
                color[i] = c
            }
        }
        when (m) {
            ImpactMaterial.METAL -> { burst(FxKind.SPARK, 7, 0.55f, 170, 1.6f, 0xFFFFD27A, 0.1f); burst(FxKind.FLASH, 1, 0f, 40, 7f, 0xFFFFF1D0) }
            ImpactMaterial.CONCRETE -> { burst(FxKind.DUST, 4, 0.06f, 460, 9f, 0x88A39E94, 0.03f); burst(FxKind.CHIP, 5, 0.32f, 380, 1.8f, 0xFF8E8A82, 0.18f) }
            ImpactMaterial.WOOD -> { burst(FxKind.CHIP, 6, 0.3f, 400, 2.2f, 0xFF8A5A2B, 0.2f); burst(FxKind.DUST, 2, 0.05f, 380, 7f, 0x66A0784E) }
            ImpactMaterial.GLASS -> burst(FxKind.GLASS, 7, 0.4f, 320, 1.8f, 0xDDE6F4FF, 0.15f)
            ImpactMaterial.DIRT -> burst(FxKind.DUST, 6, 0.07f, 520, 10f, 0x99735C44, 0.05f)
            ImpactMaterial.ARMOR -> { burst(FxKind.SPARK, 4, 0.4f, 140, 1.5f, 0xFFFFC870, 0.05f); burst(FxKind.FLASH, 1, 0f, 45, 9f, 0xFFFFE6B8) }
            ImpactMaterial.DRONE_BODY -> { burst(FxKind.SPARK, 6, 0.5f, 170, 1.6f, 0xFFFFD27A, 0.1f); burst(FxKind.ARC, 3, 0.12f, 120, 2.6f, 0xFFCFE6FF) }
            ImpactMaterial.ENERGY_SHIELD -> { val i = alloc(FxKind.RIPPLE, now, 280); x[i] = ix; y[i] = iy; size[i] = 26f; color[i] = 0xCC9FE3FF }
            ImpactMaterial.GENERIC_TARGET -> { burst(FxKind.CHIP, 4, 0.26f, 300, 1.6f, 0xFFB7B1A6, 0.12f); burst(FxKind.DUST, 1, 0.04f, 340, 7f, 0x66A8A196) }
            ImpactMaterial.UNKNOWN -> burst(FxKind.DUST, 2, 0.04f, 340, 6f, 0x55A8A196)
        }
    }
}
