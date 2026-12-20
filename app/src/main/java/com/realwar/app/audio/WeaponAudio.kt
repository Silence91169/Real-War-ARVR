package com.realwar.app.audio

import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.ReloadStage

/**
 * Explicit audio identity of one weapon. Every key is the name of a res/raw asset (without
 * extension) built by tools/audio/build_combat_audio.py from licensed recordings (AUDIO_CREDITS.md).
 */
data class WeaponAudioProfile(
    val weaponId: String,
    /** >= 3 recorded firing variants of this weapon's own source firearm. */
    val fire: List<String>,
    /** Room / reflection tail played when sustained fire stops. */
    val tail: String?,
    /** Base playback volume of the fire samples (0..1); category loudness lives here. */
    val fireVolume: Float,
    /** Mechanical action after each shot (pump rack), with its delay. */
    val action: List<String> = emptyList(),
    val actionDelayMs: Long = 0L,
    val reloadStart: String = "rl_start_cloth",
    val magOut: String,
    val magIn: String,
    val chamber: String,
    val shellInsert: List<String> = emptyList(),
    val emptyClick: List<String> = listOf("dry_click_1", "dry_click_2", "dry_click_3"),
    val equip: String,
    val casings: List<String> = emptyList(),
    /** Subtle variation only: +-pitch (e.g. 0.03 = +-3 %) and +-volume. */
    val pitchJitter: Float = 0.03f,
    val volumeJitter: Float = 0.08f,
) {
    fun reloadKey(stage: ReloadStage, shellIndex: Int = 0): String? = when (stage) {
        ReloadStage.START -> reloadStart
        ReloadStage.MAG_OUT -> magOut
        ReloadStage.MAG_IN -> magIn
        ReloadStage.SHELL_INSERT -> shellInsert.getOrNull(shellIndex % shellInsert.size.coerceAtLeast(1))
        ReloadStage.CHAMBER -> chamber
        ReloadStage.COMPLETE -> null
    }

    val allKeys: List<String>
        get() = (fire + listOfNotNull(tail) + action + listOf(reloadStart, magOut, magIn, chamber, equip) +
            shellInsert + emptyClick + casings).distinct()
}

/** Material impact audio: several recorded variations per material, with a base volume. */
data class ImpactAudioProfile(val material: ImpactMaterial, val variants: List<String>, val volume: Float)

/** Registry of every combat audio asset. Weapons are assigned explicitly, one by one. */
object AudioAssetRegistry {
    private val BRASS = listOf("shell_brass_1", "shell_brass_2", "shell_brass_3")
    private val SHELLS = listOf("shell_shotgun_1", "shell_shotgun_2")
    private fun fire(id: String) = listOf("wf_${id}_1", "wf_${id}_2", "wf_${id}_3")

    private fun pistol(id: String, vol: Float, pitch: Float = 0.03f) = WeaponAudioProfile(
        weaponId = id, fire = fire(id), tail = "wf_${id}_tail", fireVolume = vol,
        magOut = "rl_pistol_out", magIn = "rl_pistol_in", chamber = "rl_pistol_chamber",
        equip = "equip_pistol", casings = BRASS, pitchJitter = pitch,
    )

    private fun rifle(id: String, vol: Float, out: String, inn: String, ch: String, equip: String = "equip_rifle") = WeaponAudioProfile(
        weaponId = id, fire = fire(id), tail = "wf_${id}_tail", fireVolume = vol,
        magOut = out, magIn = inn, chamber = ch, equip = equip, casings = BRASS,
    )

    val weapons: Map<String, WeaponAudioProfile> = listOf(
        // Sidearms: compact, sharp, punchy.
        pistol("vx9", 0.80f),
        pistol("bravo45", 0.86f),
        // Revolver: cylinder reload (casings out, speedloader in, cylinder close).
        WeaponAudioProfile(
            weaponId = "kodiak", fire = fire("kodiak"), tail = "wf_kodiak_tail", fireVolume = 0.95f,
            magOut = "rl_rev_out", magIn = "rl_rev_in", chamber = "rl_rev_chamber", equip = "equip_pistol",
            pitchJitter = 0.025f,
        ),
        // SMGs / PDW: crisp, rapid, lightweight.
        rifle("vespa", 0.74f, "rl_smg_out", "rl_smg_in", "rl_smg_chamber"),
        rifle("warden", 0.55f, "rl_smg_out", "rl_smg_in", "rl_smg_chamber"),
        rifle("hornet", 0.76f, "rl_smg_out", "rl_smg_in", "rl_smg_chamber"),
        // Carbine / assault rifles: balanced, powerful, distinct recordings each.
        rifle("mk17", 0.84f, "rl_rifle_out", "rl_rifle_in", "rl_rifle_chamber"),
        rifle("ar556", 0.80f, "rl_rifle_out", "rl_rifle_in", "rl_rifle_chamber"),
        rifle("kestrel", 0.80f, "rl_rifle_out", "rl_rifle_in", "rl_rifle_chamber"),
        // Battle rifle: deeper, heavier.
        rifle("talon", 0.90f, "rl_heavy_out", "rl_rifle_in", "rl_rifle_chamber"),
        // LMG: weighty box reload with a heavy charging handle.
        rifle("anvil", 0.86f, "rl_heavy_out", "rl_heavy_in", "rl_heavy_chamber", equip = "equip_heavy"),
        // DMR / sniper: deliberate, heavy, cinematic.
        rifle("sentinel", 0.92f, "rl_rifle_out", "rl_rifle_in", "rl_heavy_chamber", equip = "equip_heavy"),
        rifle("raptor", 0.98f, "rl_heavy_out", "rl_heavy_in", "rl_heavy_chamber", equip = "equip_heavy"),
        // Pump shotgun: shell-by-shell reload, pump rack after every shot.
        WeaponAudioProfile(
            weaponId = "hammer12", fire = fire("hammer12"), tail = "wf_hammer12_tail", fireVolume = 0.98f,
            action = listOf("mech_pump_1", "mech_pump_2"), actionDelayMs = 330L,
            magOut = "rl_shell_1", magIn = "rl_shell_2", chamber = "mech_pump_1",
            shellInsert = listOf("rl_shell_1", "rl_shell_2", "rl_shell_3"),
            equip = "equip_shotgun", casings = SHELLS, pitchJitter = 0.025f,
        ),
        // Auto shotgun: heavy, box-fed magazine reload.
        rifle("breacher", 0.95f, "rl_heavy_out", "rl_heavy_in", "rl_rifle_chamber", equip = "equip_shotgun").copy(casings = SHELLS),
    ).associateBy { it.weaponId }

    fun forWeapon(id: String): WeaponAudioProfile? = weapons[id]

    val impacts: Map<ImpactMaterial, ImpactAudioProfile> = mapOf(
        ImpactMaterial.METAL to ImpactAudioProfile(ImpactMaterial.METAL, listOf("imp_metal_1", "imp_metal_2", "imp_metal_3"), 0.55f),
        ImpactMaterial.CONCRETE to ImpactAudioProfile(ImpactMaterial.CONCRETE, listOf("imp_concrete_1", "imp_concrete_2", "imp_concrete_3"), 0.55f),
        ImpactMaterial.WOOD to ImpactAudioProfile(ImpactMaterial.WOOD, listOf("imp_wood_1", "imp_wood_2", "imp_wood_3"), 0.55f),
        ImpactMaterial.GLASS to ImpactAudioProfile(ImpactMaterial.GLASS, listOf("imp_glass_1", "imp_glass_2", "imp_glass_3"), 0.5f),
        ImpactMaterial.DIRT to ImpactAudioProfile(ImpactMaterial.DIRT, listOf("imp_dirt_1", "imp_dirt_2", "imp_dirt_3"), 0.5f),
        ImpactMaterial.ARMOR to ImpactAudioProfile(ImpactMaterial.ARMOR, listOf("imp_armor_1", "imp_armor_2", "imp_armor_3"), 0.6f),
        ImpactMaterial.DRONE_BODY to ImpactAudioProfile(ImpactMaterial.DRONE_BODY, listOf("imp_drone_1", "imp_drone_2", "imp_drone_3"), 0.6f),
        ImpactMaterial.ENERGY_SHIELD to ImpactAudioProfile(ImpactMaterial.ENERGY_SHIELD, listOf("imp_shield_1", "imp_shield_2", "imp_shield_3"), 0.5f),
        ImpactMaterial.GENERIC_TARGET to ImpactAudioProfile(ImpactMaterial.GENERIC_TARGET, listOf("imp_generic_1", "imp_generic_2", "imp_generic_3"), 0.55f),
        ImpactMaterial.UNKNOWN to ImpactAudioProfile(ImpactMaterial.UNKNOWN, listOf("imp_unknown_1", "imp_unknown_2", "imp_unknown_3"), 0.35f),
    )

    /** Game feedback cues (recorded replacements for the old synthesized beeps). */
    const val HIT_TICK = "fb_hit_tick"
    const val KILL = "fb_kill_thud"
    const val BLOCKED = "fb_blocked"
    const val DAMAGE = "fb_damage"

    /** Everything combat-critical, preloaded at match start (no disk reads while firing). */
    fun combatKeys(weaponId: String): List<String> =
        (forWeapon(weaponId)?.allKeys.orEmpty() + impacts.values.flatMap { it.variants } + listOf(HIT_TICK, KILL, BLOCKED, DAMAGE)).distinct()

    val allKeys: List<String>
        get() = (weapons.values.flatMap { it.allKeys } + impacts.values.flatMap { it.variants } + listOf(HIT_TICK, KILL, BLOCKED, DAMAGE)).distinct()
}
