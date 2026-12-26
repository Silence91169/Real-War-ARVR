package com.realwar.app.debug

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.RealWarApplication
import com.realwar.app.combat.CombatPresenter
import com.realwar.app.combat.ShotVisual
import com.realwar.app.data.Weapons
import com.realwar.app.ui.fx.CombatFxLayer
import com.realwar.app.ui.fx.FxQuality
import com.realwar.core.combat.CombatEvent
import com.realwar.core.combat.CombatIdSource
import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.ShotResolution
import com.realwar.core.combat.ShotResultKind
import com.realwar.core.combat.WeaponStateMachine

/**
 * Debug-only virtual firing range (src/debug: never packaged in release builds, no launcher icon).
 * Exercises every weapon's state machine, audio profile, tracer, muzzle flash and the impact of a
 * chosen virtual target material, without ARCore or other players. Everything here is fictional
 * game content: virtual targets only.
 */
class CombatRangeActivity : ComponentActivity() {
    private val sound by lazy { (application as RealWarApplication).graph.sound }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Range() }
    }

    override fun onResume() { super.onResume(); sound.enterCombat(); sound.combat.resumeAll() }
    override fun onPause() { super.onPause(); sound.combat.pauseAll(); sound.exitCombat() }

    private enum class Outcome { HIT, KILL, MISS_SURFACE, MISS_AIR, BLOCKED, SHIELD, DRONE }

    @Composable
    private fun Range() {
        var weaponIdx by remember { mutableIntStateOf(0) }
        var material by remember { mutableStateOf(ImpactMaterial.METAL) }
        var outcome by remember { mutableStateOf(Outcome.HIT) }
        var status by remember { mutableStateOf("") }
        var lastEventId by remember { mutableStateOf(0L) }
        val ids = remember { CombatIdSource() }
        val spec = Weapons.all[weaponIdx]
        val presenter = remember(spec.id) {
            CombatPresenter(spec, sound).also { it.preload(); it.fx.quality = FxQuality.detect(this) }
        }
        val gun = remember(spec.id) {
            WeaponStateMachine(spec.combatConfig(400), ids, initialReserve = spec.magSize * 4)
                .also { presenter.onEvents(it.equip(SystemClock.uptimeMillis())) }
        }
        val visual = ShotVisual(0.62f, 1.02f, 0.5f, 0.47f, 6f)

        fun handle(events: List<CombatEvent>) {
            events.lastOrNull()?.let { lastEventId = it.eventId }
            presenter.onEvents(events)
            for (e in events) if (e is CombatEvent.ShotFired) {
                presenter.onShotFired(e, visual)
                val res = when (outcome) {
                    Outcome.HIT -> ShotResolution(e.shotId, ShotResultKind.TARGET_HIT, targetMaterial = material)
                    Outcome.KILL -> ShotResolution(e.shotId, ShotResultKind.ELIMINATION, targetMaterial = material)
                    Outcome.MISS_SURFACE -> ShotResolution(e.shotId, ShotResultKind.MISS, missSurface = material)
                    Outcome.MISS_AIR -> ShotResolution(e.shotId, ShotResultKind.MISS)
                    Outcome.BLOCKED -> ShotResolution(e.shotId, ShotResultKind.BLOCKED, targetMaterial = material)
                    Outcome.SHIELD -> ShotResolution(e.shotId, ShotResultKind.SHIELD, targetMaterial = ImpactMaterial.ENERGY_SHIELD)
                    Outcome.DRONE -> ShotResolution(e.shotId, ShotResultKind.TARGET_HIT, targetMaterial = ImpactMaterial.DRONE_BODY, isDrone = true)
                }
                presenter.onShotResolved(res, visual)
            }
        }

        LaunchedEffect(gun) {
            var fpsFrames = 0
            var fpsStart = 0L
            var fps = 0f
            while (true) withFrameMillis { frameMs ->
                val now = SystemClock.uptimeMillis()
                handle(gun.tick(now))
                if (fpsStart == 0L) fpsStart = frameMs
                fpsFrames++
                if (frameMs - fpsStart >= 1000L) { fps = fpsFrames * 1000f / (frameMs - fpsStart); fpsFrames = 0; fpsStart = frameMs }
                val a = sound.combat
                status = "${spec.id}  ${gun.state}  MAG ${gun.mag}/${spec.magSize}  RES ${gun.reserve}  lastEvent #$lastEventId  " +
                    "shots ${presenter.shotsPresented} impacts ${presenter.impactsPresented} confirms ${presenter.confirmsPresented} " +
                    "clicks ${presenter.clicksPresented} reloadCues ${presenter.reloadCuesPresented}\n" +
                    "fx ${presenter.fx.aliveCount(now)}/${presenter.fx.capacity}  fps ${"%.0f".format(fps)}  " +
                    "audio last '${a.lastPlayedKey}' plays ${a.playCount} dispatch ${"%.1f".format(a.lastFireDispatchMs)} ms  " +
                    "loaded ${a.loadedCount()}  missing ${a.missingCount}  notReady ${a.notReadyCount}"
            }
        }

        Box(Modifier.fillMaxSize().background(Color(0xFF1C2229))) {
            CombatFxLayer(presenter.fx, Modifier.fillMaxSize())
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(status, color = Color.White, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Weapons.all.size) { i -> Chip(Weapons.all[i].id, i == weaponIdx) { presenter.stopTransient(); weaponIdx = i } }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ImpactMaterial.values().toList()) { m -> Chip(m.name, m == material) { material = m } }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Outcome.values().toList()) { o -> Chip(o.name, o == outcome) { outcome = o } }
                }
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    Modifier.size(84.dp).background(Color(0xFF39424D)).clickable { handle(gun.requestReload(SystemClock.uptimeMillis())) },
                    contentAlignment = Alignment.Center,
                ) { Text("RELOAD", color = Color.White) }
                Box(
                    Modifier.size(110.dp).background(Color(0xFFB8471A)).pointerInput(gun) {
                        awaitEachGesture {
                            awaitFirstDown()
                            handle(gun.triggerDown(SystemClock.uptimeMillis()))
                            waitForUpOrCancellation()
                            gun.triggerUp(SystemClock.uptimeMillis()); presenter.onTriggerReleased()
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Text("FIRE", color = Color.White, fontSize = 20.sp) }
            }
        }
    }

    @Composable
    private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
        Box(
            Modifier.background(if (selected) Color(0xFFB8471A) else Color(0xFF39424D)).clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) { Text(label, color = Color.White, fontSize = 11.sp) }
    }
}
