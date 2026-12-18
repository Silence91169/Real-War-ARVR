package com.realwar.app.data

import androidx.compose.ui.graphics.Color
import com.realwar.app.ui.theme.Rw
import kotlin.math.roundToInt

/** Local loadout. Stats map directly onto GameRules (damage, cooldown, magazine, reload). */
data class WeaponSpec(
    val id: String,
    val name: String,
    val classLabel: String,
    val rarity: String,
    val rarityColor: Color,
    val damage: Int,
    val cooldownMs: Long,
    val magSize: Int,
    val reloadMs: Long,
    val accuracyBar: Float,
    val cardTop: Color,
    val cardBottom: Color,
    val blurb: String,
    /** ADS / aim-hold transition duration in ms (per-weapon original baseline, see gun-motion spec). */
    val aimMs: Long = 150L,
    /** Extra scene zoom while aiming (1.0 = no zoom; scene zoom = 1 + adsZoomAdd). */
    val adsZoomAdd: Float = 0.22f,
    /** Viewmodel recoil strength multiplier relative to the baseline kick. */
    val recoilScale: Float = 1f,
    /** True for full-auto weapons that support press-and-hold FIRE (HORNET-9). */
    val autoFire: Boolean = false,
) {
    val rpm: Int get() = (60_000f / cooldownMs).roundToInt()
    val statBars: List<Pair<String, Pair<String, Float>>>
        get() = listOf(
            "DAMAGE" to (damage.toString() to (damage / 60f).coerceIn(0.12f, 1f)),
            "FIRE RATE" to ("$rpm RPM" to (rpm / 230f).coerceIn(0.12f, 1f)),
            "MAG" to (magSize.toString() to (magSize / 26f).coerceIn(0.12f, 1f)),
            "RELOAD" to (String.format(java.util.Locale.US, "%.2f S", reloadMs / 1000f) to (1f - (reloadMs - 900) / 1600f).coerceIn(0.15f, 1f)),
            "RANGE" to ("ARENA" to accuracyBar.coerceIn(0.15f, 1f)),
        )
}

object Weapons {
    val MK17 = WeaponSpec(
        id = "mk17", name = "MK-17 PULSE", classLabel = "PRIMARY", rarity = "UNCOMMON", rarityColor = Rw.Signal,
        damage = 34, cooldownMs = 450, magSize = 17, reloadMs = 1400, accuracyBar = 0.78f,
        cardTop = Color(0xFF1F6B4D), cardBottom = Color(0xFF57D68D),
        blurb = "Balanced burst-carbine. 3 hits to eliminate, 17-round cell, fast reload. The default Real War loadout.",
        aimMs = 150, adsZoomAdd = 0.22f, recoilScale = 1.00f, autoFire = false,
    )
    val RAPTOR = WeaponSpec(
        id = "raptor", name = "RAPTOR-50", classLabel = "PRIMARY", rarity = "RARE", rarityColor = Rw.Cyan,
        damage = 50, cooldownMs = 900, magSize = 8, reloadMs = 1800, accuracyBar = 0.95f,
        cardTop = Color(0xFF1E4E9E), cardBottom = Color(0xFF6DB9FF),
        blurb = "Long-range rail rifle. 2 hits to eliminate, slower cycle, 8-round magazine. Built for 20 m poster lanes.",
        aimMs = 200, adsZoomAdd = 0.80f, recoilScale = 1.20f, autoFire = false,
    )
    val HORNET = WeaponSpec(
        id = "hornet", name = "HORNET-9", classLabel = "PRIMARY", rarity = "UNCOMMON", rarityColor = Rw.Signal,
        damage = 22, cooldownMs = 280, magSize = 24, reloadMs = 1200, accuracyBar = 0.55f,
        cardTop = Color(0xFF1F6B4D), cardBottom = Color(0xFF57D68D),
        blurb = "Close-quarters autocarbine. 5 hits to eliminate but the fastest follow-up in the armory.",
        aimMs = 110, adsZoomAdd = 0.28f, recoilScale = 0.60f, autoFire = true,
    )
    val all = listOf(MK17, RAPTOR, HORNET)
    fun byId(id: String): WeaponSpec = all.firstOrNull { it.id == id } ?: MK17
    /** Stable wire/loadout index (0..2); unknown ids fall back to MK-17's index. */
    fun indexOf(id: String): Int = all.indexOfFirst { it.id == byId(id).id }.coerceAtLeast(0)
    fun byIndex(index: Int): WeaponSpec = all.getOrElse(index) { MK17 }
}

data class SoloRunRecord(
    val callsign: String,
    val kills: Int,
    val deaths: Int,
    val shotsFired: Int,
    val shotsHit: Int,
    val weapon: String,
    val wallMs: Long,
    /** Match time played in ms (additive; older saved records default to 0). */
    val durationMs: Long = 0L,
) {
    val accuracy: Float get() = if (shotsFired <= 0) 0f else shotsHit.toFloat() / shotsFired
}
