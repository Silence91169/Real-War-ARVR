package com.realwar.app.combat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.realwar.app.ui.fx.drawCombatFx
import com.realwar.core.combat.CombatFxPool
import com.realwar.core.combat.CombatFxProfiles
import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.WeaponClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders frozen frames of the combat effects (tracers, muzzle flash, material impacts) to PNG so
 * their look can be reviewed without a phone. Output: app/build/previews/fx_*.png.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w792dp-h360dp-land-xhdpi")
class CombatFxPreviewTest {
    @get:Rule val compose = createComposeRule()
    init { System.setProperty("roborazzi.test.record", "true") }

    private fun render(name: String, pool: CombatFxPool, now: Long) {
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF6B6F73), Color(0xFF8D8A84), Color(0xFF5A5650))))) {
                Canvas(Modifier.fillMaxSize()) { drawCombatFx(pool, now) }
            }
        }
        compose.onRoot().captureRoboImage("build/previews/$name.png")
    }

    @Test fun rifleShot() {
        val pool = CombatFxPool()
        val p = CombatFxProfiles.forClass(WeaponClass.ASSAULT_RIFLE)
        pool.spawnMuzzle(0.62f, 1.02f, p.muzzle, 1000)
        pool.spawnTracer(0.62f + (0.5f - 0.62f) * 0.06f, 1.02f + (0.5f - 1.02f) * 0.06f, 0.5f, 0.5f, p.tracer, 1000)
        pool.spawnImpact(ImpactMaterial.ARMOR, 0.5f, 0.5f, 1030)
        render("fx_01_rifle_shot_25ms", pool, 1025)
    }

    @Test fun shotgunPellets() {
        val pool = CombatFxPool()
        val p = CombatFxProfiles.forClass(WeaponClass.PUMP_SHOTGUN)
        pool.spawnMuzzle(0.62f, 1.02f, p.muzzle, 1000)
        pool.spawnPellets(0.613f, 0.99f, 0.5f, 0.5f, p.tracer, 8, 1000)
        render("fx_02_shotgun_pellets_30ms", pool, 1030)
    }

    @Test fun sniperShot() {
        val pool = CombatFxPool()
        val p = CombatFxProfiles.forClass(WeaponClass.SNIPER)
        pool.spawnMuzzle(0.62f, 1.02f, p.muzzle, 1000)
        pool.spawnTracer(0.613f, 0.99f, 0.5f, 0.5f, p.tracer, 1000)
        render("fx_03_sniper_shot_25ms", pool, 1025)
    }

    @Test fun materialImpacts() {
        val pool = CombatFxPool()
        val mats = ImpactMaterial.values()
        mats.forEachIndexed { i, m ->
            val x = 0.1f + (i % 5) * 0.2f
            val y = if (i < 5) 0.3f else 0.72f
            pool.spawnImpact(m, x, y, 1000)
        }
        render("fx_04_material_impacts_60ms", pool, 1060)
    }
}
