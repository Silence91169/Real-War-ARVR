package com.realwar.core.combat

/**
 * Artistic per-class audiovisual profiles. All values are fictional game-feel tuning, not real-world
 * ballistic, recoil or firearm data.
 */
data class TracerProfile(
    /** Visible streak length as a fraction of the muzzle-to-impact path. */
    val streakFrac: Float,
    /** Core line width in dp at the muzzle end (tapers towards the impact). */
    val widthDp: Float,
    val lifeMs: Long,
    /** ARGB core colour (restrained warm white / amber). */
    val color: Long,
    /** Draw a tracer on every n-th round of sustained fire (1 = every round). */
    val everyNth: Int = 1,
    /** Max cosmetic pellet spread around the aim point, as a fraction of screen height. */
    val pelletSpread: Float = 0f,
)

data class MuzzleProfile(
    val sizeDp: Float,
    val lifeMs: Long,
    val prongs: Int,
    val smoke: Boolean,
    val casing: Boolean,
    val coreColor: Long = 0xFFFFF1D0,
    val outerColor: Long = 0xFFFFA64D,
)

data class RecoilProfile(
    /** Viewmodel kick strength passed to WeaponStageView.kick (multiplied by WeaponSpec.recoilScale). */
    val kick: Float,
    /** Extra multiplier while aiming down sights (in addition to the stage's own ADS damping). */
    val adsMul: Float,
    /** Screen-space scene kick in degrees (Solo sim view only; AR camera is never moved). */
    val sceneKickDeg: Float,
)

data class HapticProfile(
    val shotMs: Long,
    /** 1..255 amplitude where the device supports amplitude control. */
    val shotAmp: Int,
    /** Minimum gap between shot pulses during sustained fire (keeps the phone comfortable). */
    val sustainGapMs: Long,
    val sustainAmp: Int,
)

data class CombatFxProfile(
    val tracer: TracerProfile,
    val muzzle: MuzzleProfile,
    val recoil: RecoilProfile,
    val haptic: HapticProfile,
)

object CombatFxProfiles {
    private const val WARM = 0xFFFFE6B8
    private const val AMBER = 0xFFFFC47A
    private const val PALE = 0xFFFFF4E0

    fun forClass(c: WeaponClass): CombatFxProfile = when (c) {
        WeaponClass.SIDEARM -> CombatFxProfile(
            TracerProfile(0.30f, 1.6f, 70, WARM),
            MuzzleProfile(15f, 38, 4, smoke = false, casing = true),
            RecoilProfile(0.85f, 0.80f, 0.9f), HapticProfile(18, 150, 60, 110),
        )
        WeaponClass.REVOLVER -> CombatFxProfile(
            TracerProfile(0.34f, 2.0f, 80, AMBER),
            MuzzleProfile(24f, 50, 5, smoke = true, casing = false),
            RecoilProfile(1.25f, 0.85f, 1.6f), HapticProfile(34, 230, 90, 200),
        )
        WeaponClass.SMG, WeaponClass.PDW -> CombatFxProfile(
            TracerProfile(0.24f, 1.3f, 55, WARM, everyNth = 2),
            MuzzleProfile(13f, 30, 4, smoke = false, casing = true),
            RecoilProfile(0.55f, 0.75f, 0.6f), HapticProfile(12, 110, 55, 80),
        )
        WeaponClass.CARBINE, WeaponClass.ASSAULT_RIFLE -> CombatFxProfile(
            TracerProfile(0.28f, 1.5f, 62, WARM, everyNth = 2),
            MuzzleProfile(17f, 34, 4, smoke = false, casing = true),
            RecoilProfile(0.8f, 0.72f, 0.9f), HapticProfile(16, 140, 60, 100),
        )
        WeaponClass.BATTLE_RIFLE -> CombatFxProfile(
            TracerProfile(0.32f, 1.9f, 72, AMBER),
            MuzzleProfile(21f, 40, 5, smoke = true, casing = true),
            RecoilProfile(1.05f, 0.75f, 1.2f), HapticProfile(24, 190, 70, 150),
        )
        WeaponClass.LMG -> CombatFxProfile(
            TracerProfile(0.30f, 1.8f, 66, AMBER, everyNth = 3),
            MuzzleProfile(19f, 36, 5, smoke = true, casing = true),
            RecoilProfile(0.75f, 0.80f, 0.8f), HapticProfile(18, 160, 70, 120),
        )
        WeaponClass.DMR -> CombatFxProfile(
            TracerProfile(0.38f, 1.8f, 85, PALE),
            MuzzleProfile(20f, 42, 4, smoke = true, casing = true),
            RecoilProfile(1.05f, 0.70f, 1.2f), HapticProfile(26, 200, 90, 160),
        )
        WeaponClass.SNIPER -> CombatFxProfile(
            // Distinctive but restrained: longer, thin pale streak with a short lingering trail.
            TracerProfile(0.55f, 2.0f, 120, PALE),
            MuzzleProfile(26f, 55, 6, smoke = true, casing = true),
            RecoilProfile(1.3f, 0.65f, 1.8f), HapticProfile(40, 255, 120, 220),
        )
        WeaponClass.PUMP_SHOTGUN -> CombatFxProfile(
            TracerProfile(0.22f, 1.1f, 60, AMBER, pelletSpread = 0.055f),
            MuzzleProfile(28f, 48, 6, smoke = true, casing = false),
            RecoilProfile(1.4f, 0.85f, 2.0f), HapticProfile(42, 255, 120, 230),
        )
        WeaponClass.AUTO_SHOTGUN -> CombatFxProfile(
            TracerProfile(0.22f, 1.1f, 58, AMBER, pelletSpread = 0.05f),
            MuzzleProfile(25f, 44, 6, smoke = true, casing = true),
            RecoilProfile(1.2f, 0.85f, 1.6f), HapticProfile(34, 230, 100, 200),
        )
    }

    /** Cosmetic pellet count per class (hit authority stays one hitscan ray). */
    fun pellets(c: WeaponClass): Int = when (c) {
        WeaponClass.PUMP_SHOTGUN -> 8
        WeaponClass.AUTO_SHOTGUN -> 7
        else -> 1
    }

    fun shouldDrawTracer(profile: TracerProfile, sustainIndex: Int): Boolean =
        profile.everyNth <= 1 || sustainIndex <= 1 || (sustainIndex - 1) % profile.everyNth == 0
}
