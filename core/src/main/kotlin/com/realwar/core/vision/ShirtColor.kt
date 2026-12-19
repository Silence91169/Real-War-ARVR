package com.realwar.core.vision

import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import kotlin.math.max
import kotlin.math.min

/**
 * Team-bib colours for camera hits. Each player wears one bright colour (shirt, bib or armband);
 * the shooter's phone reads the colour of the person under the crosshair to know who was hit.
 * Hue ranges are in degrees on the HSV wheel. Black, white, grey and skin tones are never a
 * player colour (too common in rooms and on people).
 */
enum class ShirtColor(
    val label: String, val argb: Long, val hueFrom: Float, val hueTo: Float, val minSat: Float, val minValue: Float = 0.22f,
) {
    // Order = auto-assignment order (most reliable colours first; orange last, it is closest to skin).
    RED("RED", 0xFFE53935, 345f, 14f, 0.45f),
    BLUE("BLUE", 0xFF1E63E9, 205f, 250f, 0.40f),
    GREEN("GREEN", 0xFF43A047, 80f, 160f, 0.35f),
    YELLOW("YELLOW", 0xFFFDD835, 40f, 68f, 0.45f, 0.55f),
    PURPLE("PURPLE", 0xFF8E24AA, 262f, 292f, 0.32f),
    PINK("PINK", 0xFFEC407A, 300f, 344f, 0.38f),
    CYAN("CYAN", 0xFF00BCD4, 172f, 198f, 0.40f),
    ORANGE("ORANGE", 0xFFFF8F00, 18f, 36f, 0.65f, 0.75f);

    fun matches(h: Float, s: Float, v: Float): Boolean {
        if (s < minSat || v < minValue) return false
        return if (hueFrom <= hueTo) h >= hueFrom && h <= hueTo else h >= hueFrom || h <= hueTo
    }

    companion object {
        fun byOrdinal(i: Int): ShirtColor? = entries.getOrNull(i)
    }
}

object ShirtColorClassifier {
    /** Minimum brightness for a pixel to count (dark pixels have unreliable hue). */
    const val MIN_VALUE = 0.22f
    /** The winning colour must cover at least this share of the sampled torso pixels. */
    const val MIN_SHARE = 0.22f
    /** ...and beat the runner-up by this factor, so mixed patterns don't produce a confident answer. */
    const val MIN_LEAD = 1.6f

    /** RGB (0..255 each) -> (hue degrees 0..360, saturation 0..1, value 0..1). */
    fun hsv(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
        val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf))
        val d = mx - mn
        val h = when {
            d < 1e-6f -> 0f
            mx == rf -> 60f * (((gf - bf) / d) % 6f)
            mx == gf -> 60f * (((bf - rf) / d) + 2f)
            else -> 60f * (((rf - gf) / d) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val s = if (mx <= 0f) 0f else d / mx
        return Triple(h, s, mx)
    }

    /**
     * The torso area of a person box: the middle of the body, away from the head, hands and legs.
     * [headAtTop] is false when the camera image is upside down (reverse-landscape phone).
     */
    fun torsoRegion(box: NormRect, headAtTop: Boolean = true): NormRect {
        val x0 = box.left + box.width * 0.30f
        val x1 = box.left + box.width * 0.70f
        val (f0, f1) = if (headAtTop) 0.26f to 0.60f else 0.40f to 0.74f
        return NormRect(x0, box.top + box.height * f0, x1, box.top + box.height * f1)
    }

    /**
     * Dominant player colour inside [region] (normalized to an image of [width] x [height]).
     * [rgbAt] returns packed 0xRRGGBB for a pixel. Returns null when no colour is clear enough.
     */
    fun classify(width: Int, height: Int, region: NormRect, rgbAt: (Int, Int) -> Int, maxSamples: Int = 900): ShirtColor? {
        val x0 = (region.left * width).toInt().coerceIn(0, width - 1)
        val x1 = (region.right * width).toInt().coerceIn(0, width - 1)
        val y0 = (region.top * height).toInt().coerceIn(0, height - 1)
        val y1 = (region.bottom * height).toInt().coerceIn(0, height - 1)
        if (x1 <= x0 || y1 <= y0) return null
        val area = (x1 - x0 + 1).toLong() * (y1 - y0 + 1)
        val step = max(1, kotlin.math.sqrt(area.toDouble() / maxSamples).toInt())
        val counts = IntArray(ShirtColor.entries.size)
        var total = 0
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                val c = rgbAt(x, y)
                val (h, s, v) = hsv((c shr 16) and 255, (c shr 8) and 255, c and 255)
                total++
                if (v >= MIN_VALUE) {
                    for (sc in ShirtColor.entries) if (sc.matches(h, s, v)) { counts[sc.ordinal]++; break }
                }
                x += step
            }
            y += step
        }
        if (total == 0) return null
        val order = counts.indices.sortedByDescending { counts[it] }
        val best = order[0]
        val second = counts[order[1]]
        val share = counts[best].toFloat() / total
        if (share < MIN_SHARE) return null
        if (second > 0 && counts[best] < second * MIN_LEAD) return null
        return ShirtColor.entries[best]
    }
}

/** A player's colour-hit state as the shooter's phone knows it. */
data class ColorPlayer(val id: Int, val team: Int, val alive: Boolean, val color: ShirtColor?)

data class ColorHitResult(val targetId: Int?, val reason: String, val headshot: Boolean = false, val color: ShirtColor? = null)

/**
 * Who did the shooter hit? Uses only what the camera sees:
 *  - the person under the crosshair that is nearest the camera (biggest box) is the one hit;
 *  - their shirt colour picks the player;
 *  - a dead player, a teammate (no friendly fire), the shooter or an unknown colour absorbs the
 *    shot: it is a MISS and never passes damage to anyone else (shooting dead A never hurts C);
 *  - a player hidden behind a wall is not in the image, so they cannot be hit.
 */
object ColorHitRule {
    /** Aim in the top 16% of a person box counts as a headshot. */
    const val HEAD_ZONE = 0.16f

    fun resolve(
        persons: List<Detection>,
        colors: List<ShirtColor?>,
        aim: NormPoint,
        shooterId: Int,
        shooterTeam: Int,
        players: List<ColorPlayer>,
        friendlyFire: Boolean,
        headAtTop: Boolean = true,
    ): ColorHitResult {
        val under = persons.indices.filter { persons[it].containsAim(aim) }
        if (under.isEmpty()) return ColorHitResult(null, "NO_PERSON_UNDER_CROSSHAIR")
        val front = under.maxBy { persons[it].box.area }
        val color = colors.getOrNull(front) ?: return ColorHitResult(null, "COLOR_UNCLEAR")
        val target = players.firstOrNull { it.color == color } ?: return ColorHitResult(null, "NO_PLAYER_WEARS_${color.label}", color = color)
        if (target.id == shooterId) return ColorHitResult(null, "OWN_COLOR", color = color)
        if (!target.alive) return ColorHitResult(null, "BLOCKED_BY_DEAD_PLAYER", color = color)
        if (!friendlyFire && target.team == shooterTeam) return ColorHitResult(null, "TEAMMATE", color = color)
        val b = persons[front].box
        val rel = if (b.height > 0f) (aim.y - b.top) / b.height else 0.5f
        val head = if (headAtTop) rel <= HEAD_ZONE else rel >= 1f - HEAD_ZONE
        return ColorHitResult(target.id, "HIT", headshot = head, color = color)
    }
}

/** Host-side colour bookkeeping: one unique colour per player, first come first served. */
object ColorAssignments {
    /**
     * Gives every player in [playerIds] (join order) a unique colour: keeps [current] choices,
     * honours [requested] when free, and fills the rest with the first unused colour.
     */
    fun assign(playerIds: List<Int>, current: Map<Int, ShirtColor>, requested: Map<Int, ShirtColor> = emptyMap()): Map<Int, ShirtColor> {
        val out = LinkedHashMap<Int, ShirtColor>()
        val used = HashSet<ShirtColor>()
        for (id in playerIds) {
            val keep = current[id]
            if (keep != null && keep !in used && requested[id] == null) { out[id] = keep; used += keep }
        }
        for (id in playerIds) {
            if (id in out) continue
            val want = requested[id]
            if (want != null && want !in used) { out[id] = want; used += want }
        }
        for (id in playerIds) {
            if (id in out) continue
            val keep = current[id]
            val pick = if (keep != null && keep !in used) keep else ShirtColor.entries.firstOrNull { it !in used } ?: continue
            out[id] = pick; used += pick
        }
        return out
    }

    /** Next colour after [mine] that no other player wears (for a "change colour" button). */
    fun nextFree(mine: ShirtColor?, takenByOthers: Set<ShirtColor>): ShirtColor? {
        val all = ShirtColor.entries
        val start = (mine?.ordinal ?: -1) + 1
        for (k in 0 until all.size) {
            val c = all[(start + k) % all.size]
            if (c !in takenByOthers && c != mine) return c
        }
        return null
    }
}
