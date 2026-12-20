package com.realwar.app.data

import androidx.compose.ui.graphics.Color
import com.realwar.app.ui.theme.Rw
import com.realwar.core.combat.CombatFxProfiles
import com.realwar.core.combat.FireMode
import com.realwar.core.combat.ReloadAction
import com.realwar.core.combat.WeaponClass
import com.realwar.core.combat.WeaponConfig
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
    /** Weapon family shown in the Armory (PISTOL, SMG, RIFLE, SHOTGUN, MARKSMAN, LMG...). */
    val category: String = "RIFLE",
    /** Full damage out to this distance (m); beyond it damage falls off to 50 % at twice the range. */
    val rangeM: Float = 18f,
    /** Artistic combat class (audio identity, tracer / muzzle / recoil / haptic profile). */
    val weaponClass: WeaponClass = WeaponClass.ASSAULT_RIFLE,
    /** Mechanical fire mode. Hold-to-repeat still follows [autoFire] (every armory gun holds to fire). */
    val fireMode: FireMode = FireMode.AUTO,
    /** Reload choreography used for staged reload audio. */
    val reloadAction: ReloadAction = ReloadAction.MAGAZINE,
) {
    /**
     * Combat configuration for the weapon state machine. Every balance number (cycle, magazine,
     * reload) comes from this spec, so it is never duplicated elsewhere.
     */
    fun combatConfig(equipMs: Long = 0L): WeaponConfig = WeaponConfig(
        id = id, weaponClass = weaponClass, fireMode = fireMode, cycleMs = cooldownMs, magSize = magSize,
        reloadMs = reloadMs, equipMs = equipMs, holdToRepeat = autoFire,
        pellets = CombatFxProfiles.pellets(weaponClass), reloadAction = reloadAction,
    )

    val rpm: Int get() = (60_000f / cooldownMs).roundToInt()
    val statBars: List<Pair<String, Pair<String, Float>>>
        get() = listOf(
            "DAMAGE" to (damage.toString() to (damage / 60f).coerceIn(0.12f, 1f)),
            "FIRE RATE" to ("$rpm RPM" to (rpm / 230f).coerceIn(0.12f, 1f)),
            "MAG" to (magSize.toString() to (magSize / 26f).coerceIn(0.12f, 1f)),
            "RELOAD" to (String.format(java.util.Locale.US, "%.2f S", reloadMs / 1000f) to (1f - (reloadMs - 900) / 1600f).coerceIn(0.15f, 1f)),
            "RANGE" to ("${rangeM.roundToInt()} M" to (rangeM / 40f).coerceIn(0.15f, 1f)),
        )
}

object Weapons {
    val MK17 = WeaponSpec(
        id = "mk17", name = "MK-17 PULSE", classLabel = "PRIMARY", rarity = "UNCOMMON", rarityColor = Rw.Signal,
        damage = 34, cooldownMs = 450, magSize = 17, reloadMs = 1400, accuracyBar = 0.78f,
        cardTop = Color(0xFF1F6B4D), cardBottom = Color(0xFF57D68D),
        blurb = "Balanced burst-carbine. 3 hits to eliminate, 17-round cell, fast reload. The default Real War loadout.",
        aimMs = 150, adsZoomAdd = 0.22f, recoilScale = 1.00f, autoFire = true,
        category = "CARBINE", rangeM = 18f,
        weaponClass = WeaponClass.CARBINE, fireMode = FireMode.SEMI,
    )
    val RAPTOR = WeaponSpec(
        id = "raptor", name = "RAPTOR-50", classLabel = "PRIMARY", rarity = "RARE", rarityColor = Rw.Cyan,
        damage = 50, cooldownMs = 900, magSize = 8, reloadMs = 1800, accuracyBar = 0.95f,
        cardTop = Color(0xFF1E4E9E), cardBottom = Color(0xFF6DB9FF),
        blurb = "Long-range rail rifle. 2 hits to eliminate, slower cycle, 8-round magazine. Built for 20 m poster lanes.",
        aimMs = 200, adsZoomAdd = 0.80f, recoilScale = 1.20f, autoFire = true,
        category = "SNIPER", rangeM = 40f,
        weaponClass = WeaponClass.SNIPER, fireMode = FireMode.SEMI,
    )
    val HORNET = WeaponSpec(
        id = "hornet", name = "HORNET-9", classLabel = "PRIMARY", rarity = "UNCOMMON", rarityColor = Rw.Signal,
        damage = 22, cooldownMs = 280, magSize = 24, reloadMs = 1200, accuracyBar = 0.55f,
        cardTop = Color(0xFF1F6B4D), cardBottom = Color(0xFF57D68D),
        blurb = "Close-quarters autocarbine. 5 hits to eliminate but the fastest follow-up in the armory.",
        aimMs = 110, adsZoomAdd = 0.28f, recoilScale = 0.60f, autoFire = true,
        category = "PDW", rangeM = 12f,
        weaponClass = WeaponClass.PDW, fireMode = FireMode.AUTO,
    )

    private val green = Color(0xFF1F6B4D) to Color(0xFF57D68D)
    private val blue = Color(0xFF1E4E9E) to Color(0xFF6DB9FF)
    private val gold = Color(0xFF7A4F12) to Color(0xFFE8B04B)
    private val red = Color(0xFF7A1E1E) to Color(0xFFE5675B)

    private fun w(
        id: String, name: String, category: String, rarity: String, rc: Color, colors: Pair<Color, Color>,
        damage: Int, cooldownMs: Long, magSize: Int, reloadMs: Long, accuracy: Float, rangeM: Float,
        blurb: String, aimMs: Long = 140, zoom: Float = 0.22f, recoil: Float = 1f, auto: Boolean = true,
        cls: WeaponClass, mode: FireMode, reload: ReloadAction = ReloadAction.MAGAZINE,
    ) = WeaponSpec(
        id = id, name = name, classLabel = if (category == "PISTOL" || category == "REVOLVER") "SECONDARY" else "PRIMARY",
        rarity = rarity, rarityColor = rc, damage = damage, cooldownMs = cooldownMs, magSize = magSize, reloadMs = reloadMs,
        accuracyBar = accuracy, cardTop = colors.first, cardBottom = colors.second, blurb = blurb,
        aimMs = aimMs, adsZoomAdd = zoom, recoilScale = recoil, autoFire = auto, category = category, rangeM = rangeM,
        weaponClass = cls, fireMode = mode, reloadAction = reload,
    )

    // ---- Pistols ----
    val VX9 = w("vx9", "VX-9 SIDEARM", "PISTOL", "COMMON", Rw.Muted, green, 20, 220, 15, 1100, 0.55f, 12f,
        "Compact striker-fired 9 mm. Fast to aim and quick to reload; 5 hits to eliminate.", aimMs = 95, zoom = 0.15f, recoil = 0.55f, cls = WeaponClass.SIDEARM, mode = FireMode.SEMI)
    val BRAVO45 = w("bravo45", "BRAVO-45", "PISTOL", "UNCOMMON", Rw.Signal, green, 28, 330, 8, 1250, 0.60f, 14f,
        "Full-size .45 with weapon light. Heavier hits, 8-round magazine.", aimMs = 105, zoom = 0.16f, recoil = 0.8f, cls = WeaponClass.SIDEARM, mode = FireMode.SEMI)
    val KODIAK = w("kodiak", "KODIAK .50", "REVOLVER", "EPIC", Rw.Amber, gold, 50, 750, 6, 2300, 0.70f, 18f,
        "Heavy six-shot revolver. 2 hits to eliminate, but every miss costs you.", aimMs = 130, zoom = 0.20f, recoil = 1.4f, cls = WeaponClass.REVOLVER, mode = FireMode.SEMI, reload = ReloadAction.REVOLVER_CYLINDER)
    // ---- SMGs ----
    val VESPA = w("vespa", "VESPA SMG", "SMG", "UNCOMMON", Rw.Signal, green, 16, 95, 30, 1500, 0.45f, 10f,
        "Folding-stock 9 mm SMG. Highest fire rate in the armory; shreds at close range.", aimMs = 110, zoom = 0.2f, recoil = 0.45f, auto = true, cls = WeaponClass.SMG, mode = FireMode.AUTO)
    val WARDEN = w("warden", "WARDEN-10", "SMG", "RARE", Rw.Cyan, blue, 19, 115, 25, 1600, 0.50f, 12f,
        "Integrally suppressed 10 mm SMG. Quiet, steady and controllable.", aimMs = 115, zoom = 0.22f, recoil = 0.5f, auto = true, cls = WeaponClass.SMG, mode = FireMode.AUTO)
    // ---- Rifles ----
    val AR556 = w("ar556", "AR-556 RANGER", "RIFLE", "RARE", Rw.Cyan, blue, 20, 80, 30, 1700, 0.70f, 22f,
        "Full-auto 5.56 carbine, about 750 rounds a minute. Hold FIRE and it keeps going. The all-rounder.", aimMs = 150, zoom = 0.32f, recoil = 0.7f, auto = true, cls = WeaponClass.ASSAULT_RIFLE, mode = FireMode.AUTO)
    val TALON = w("talon", "TALON-762", "BATTLE RIFLE", "EPIC", Rw.Amber, gold, 36, 260, 20, 1900, 0.80f, 28f,
        "7.62 battle rifle. Three hits to eliminate with real reach; kicks hard on full auto.", aimMs = 170, zoom = 0.3f, recoil = 1.0f, auto = true, cls = WeaponClass.BATTLE_RIFLE, mode = FireMode.AUTO)
    val KESTREL = w("kestrel", "KESTREL BULLPUP", "RIFLE", "RARE", Rw.Cyan, blue, 21, 115, 30, 1900, 0.68f, 20f,
        "Compact bullpup with a long barrel in a short package. Fast handling, fast fire.", aimMs = 135, zoom = 0.3f, recoil = 0.65f, auto = true, cls = WeaponClass.ASSAULT_RIFLE, mode = FireMode.AUTO)
    // ---- Shotguns ----
    val HAMMER12 = w("hammer12", "HAMMER-12 PUMP", "SHOTGUN", "UNCOMMON", Rw.Signal, red, 70, 950, 6, 2600, 0.30f, 7f,
        "Pump-action 12 gauge. Two hits up close; damage drops fast past 7 m.", aimMs = 150, zoom = 0.12f, recoil = 1.5f, cls = WeaponClass.PUMP_SHOTGUN, mode = FireMode.SEMI, reload = ReloadAction.TUBE_SHELLS)
    val BREACHER = w("breacher", "BREACHER AUTO-12", "SHOTGUN", "EPIC", Rw.Amber, red, 45, 420, 8, 2300, 0.32f, 8f,
        "Semi-auto box-fed shotgun. Fast follow-ups for room clearing.", aimMs = 150, zoom = 0.14f, recoil = 1.2f, cls = WeaponClass.AUTO_SHOTGUN, mode = FireMode.SEMI)
    // ---- Marksman / support ----
    val SENTINEL = w("sentinel", "SENTINEL DMR", "MARKSMAN", "EPIC", Rw.Amber, gold, 42, 500, 10, 1900, 0.90f, 35f,
        "Semi-auto marksman rifle with scope and bipod. Rewards careful aim at long range.", aimMs = 190, zoom = 0.6f, recoil = 1.1f, cls = WeaponClass.DMR, mode = FireMode.SEMI)
    val ANVIL = w("anvil", "ANVIL LMG", "LMG", "LEGENDARY", Rw.Danger, red, 20, 100, 100, 4200, 0.55f, 25f,
        "Box-fed light machine gun. 100 rounds of suppression, but a very slow reload.", aimMs = 220, zoom = 0.25f, recoil = 0.8f, auto = true, cls = WeaponClass.LMG, mode = FireMode.AUTO, reload = ReloadAction.BOX_MAGAZINE)

    /** Order is the wire index: never reorder, only append (MK-17, RAPTOR, HORNET stay 0..2). */
    val all = listOf(MK17, RAPTOR, HORNET, VX9, BRAVO45, KODIAK, VESPA, WARDEN, AR556, TALON, KESTREL, HAMMER12, BREACHER, SENTINEL, ANVIL)
    val categories: List<String> get() = all.map { it.category }.distinct()
    fun byId(id: String): WeaponSpec = all.firstOrNull { it.id == id } ?: MK17
    /** Stable wire/loadout index (0..14); unknown ids fall back to MK-17's index. */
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
