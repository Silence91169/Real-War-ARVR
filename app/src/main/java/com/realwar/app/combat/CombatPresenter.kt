package com.realwar.app.combat

import android.os.SystemClock
import com.realwar.app.audio.AudioAssetRegistry
import com.realwar.app.audio.CombatAudioEngine
import com.realwar.app.audio.SoundEngine
import com.realwar.app.audio.WeaponAudioProfile
import com.realwar.app.data.WeaponSpec
import com.realwar.core.combat.CombatEvent
import com.realwar.core.combat.CombatEventDeduper
import com.realwar.core.combat.CombatFeedbackPlanner
import com.realwar.core.combat.CombatFxPool
import com.realwar.core.combat.CombatFxProfile
import com.realwar.core.combat.CombatFxProfiles
import com.realwar.core.combat.CueLimiter
import com.realwar.core.combat.FeedbackChannel
import com.realwar.core.combat.FireRejectReason
import com.realwar.core.combat.ReloadStage
import com.realwar.core.combat.ShotResolution

/** Screen-space context of a shot: where the muzzle is and where the shot visually ends. */
data class ShotVisual(
    val muzzleX: Float,
    val muzzleY: Float,
    val endX: Float = 0.5f,
    val endY: Float = 0.5f,
    /** Virtual distance to the resolved impact (m), for audio attenuation. */
    val distanceM: Float = 4f,
)

/**
 * The single place where combat events become sound, haptics, muzzle flash, tracers, recoil and
 * impact particles. Every game mode feeds it the same [CombatEvent]s from its weapon state machine
 * and the same [ShotResolution]s from its existing hit logic, so all modes share one pipeline:
 *
 *   input -> WeaponStateMachine -> ShotFired (ammo already spent) -> [onShotFired]: audio + flash +
 *   recoil + tracer -> game hit resolution -> [onShotResolved]: impact audio/particles + confirm.
 *
 * Feedback is de-duplicated per (shot id, channel) so a shot observed twice (local prediction +
 * host confirmation) never plays twice. All calls are main-thread.
 */
class CombatPresenter(
    val spec: WeaponSpec,
    private val sound: SoundEngine,
    val fx: CombatFxPool = CombatFxPool(),
) {
    val audio: WeaponAudioProfile = requireNotNull(AudioAssetRegistry.forWeapon(spec.id)) { "no audio profile for ${spec.id}" }
    val profile: CombatFxProfile = CombatFxProfiles.forClass(spec.weaponClass)
    private val engine: CombatAudioEngine get() = sound.combat
    private val dedupe = CombatEventDeduper()
    private val impactLimiter = CueLimiter(35)
    private val clickLimiter = CueLimiter(120)
    private val pelletsByShot = HashMap<Long, Int>()
    private var shellIndex = 0
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var sustain = 0

    /** Increments once per accepted shot: drives the viewmodel recoil spring. */
    @Volatile var recoilSignal: Int = 0
        private set
    @Volatile var lastShotAtMs: Long = 0L
        private set
    /** Recoil strength for the latest shot (weapon spec scale x class profile). */
    val recoilKick: Float get() = profile.recoil.kick

    /** Counters for tests / the debug range. */
    var shotsPresented = 0; private set
    var impactsPresented = 0; private set
    var confirmsPresented = 0; private set
    var clicksPresented = 0; private set
    var reloadCuesPresented = 0; private set

    fun preload() = engine.preloadCombat(spec.id)

    /** Routes weapon state machine events. Shots also need [onShotFired] with their visual. */
    fun onEvents(events: List<CombatEvent>) {
        for (e in events) when (e) {
            is CombatEvent.Equipped -> engine.equip(audio)
            is CombatEvent.FireRejected -> if (e.reason == FireRejectReason.EMPTY && clickLimiter.allow(e.atMs)) {
                engine.emptyClick(audio); sound.haptics.empty(); clicksPresented++
            }
            is CombatEvent.Reload -> onReloadStage(e.stage)
            is CombatEvent.ReloadCancelled -> engine.stopReload()
            is CombatEvent.ShotFired -> Unit // needs a ShotVisual: see onShotFired
        }
    }

    private fun onReloadStage(stage: ReloadStage) {
        if (stage == ReloadStage.START) shellIndex = 0
        if (stage == ReloadStage.COMPLETE) {
            sound.haptics.reloadComplete()
            return
        }
        engine.reloadStage(audio, stage, shellIndex)
        if (stage == ReloadStage.SHELL_INSERT) shellIndex++
        reloadCuesPresented++
    }

    /** Accepted shot: audio, haptics, muzzle flash, recoil, cosmetic tracer(s). */
    fun onShotFired(shot: CombatEvent.ShotFired, v: ShotVisual) {
        if (!dedupe.firstTime(CombatEventDeduper.key(shot.shotId, FeedbackChannel.SHOT_FIRED))) return
        val now = SystemClock.uptimeMillis()
        sustain = shot.sustainIndex
        engine.fire(audio, shot.sustainIndex, now)
        sound.haptics.shot(profile.haptic, shot.sustainIndex)
        if (audio.action.isNotEmpty() && shot.ammoAfter > 0) {
            handler.postDelayed({ engine.mechanicalAction(audio) }, audio.actionDelayMs)
        }
        if (profile.muzzle.casing && audio.casings.isNotEmpty() && (shot.sustainIndex % 2 == 1)) {
            handler.postDelayed({ engine.casing(audio) }, 240L)
        }
        recoilSignal++
        lastShotAtMs = now
        shotsPresented++
        fx.spawnMuzzle(v.muzzleX, v.muzzleY, profile.muzzle, now)
        // Tracer starts a little ahead of the muzzle so it never cuts through the weapon model.
        val sx = v.muzzleX + (v.endX - v.muzzleX) * 0.06f
        val sy = v.muzzleY + (v.endY - v.muzzleY) * 0.06f
        if (shot.pellets > 1) {
            fx.spawnPellets(sx, sy, v.endX, v.endY, profile.tracer, shot.pellets, now)
            pelletsByShot[shot.shotId] = shot.pellets
            if (pelletsByShot.size > 32) pelletsByShot.keys.firstOrNull()?.let { pelletsByShot.remove(it) }
        } else if (CombatFxProfiles.shouldDrawTracer(profile.tracer, shot.sustainIndex)) {
            fx.spawnTracer(sx, sy, v.endX, v.endY, profile.tracer, now)
        }
    }

    /** Trigger released after sustained fire: environmental tail. */
    fun onTriggerReleased() {
        if (sustain >= 3) engine.fireTail(audio)
        sustain = 0
    }

    /**
     * Resolved shot (from the game's own hit logic). Plays the material impact (aggregated for
     * pellets) and the separate hit-confirmation channel. A miss never confirms a hit.
     */
    fun onShotResolved(res: ShotResolution, v: ShotVisual) {
        val pellets = pelletsByShot.remove(res.shotId) ?: 1
        val now = SystemClock.uptimeMillis()
        val pan = CombatAudioEngine.panFromScreenX(v.endX)
        for (f in CombatFeedbackPlanner.plan(res, pellets)) {
            if (f.channel == FeedbackChannel.SHOT_FIRED) continue
            if (!dedupe.firstTime(CombatEventDeduper.key(res.shotId, f.channel))) continue
            when (f.channel) {
                FeedbackChannel.TARGET_IMPACT, FeedbackChannel.ENVIRONMENT_IMPACT -> {
                    val m = f.material ?: continue
                    if (impactLimiter.allow(now)) {
                        engine.impact(m, pan, v.distanceM, f.impactCount, weight = profile.recoil.kick)
                    }
                    if (f.impactCount > 1) {
                        // Visual pellet impacts spread around the impact point, bounded by the pool.
                        val spread = profile.tracer.pelletSpread * 0.5f
                        for (k in 0 until minOf(f.impactCount, 4)) {
                            fx.spawnImpact(m, v.endX + (k - 1.5f) * spread * 0.4f, v.endY + ((k % 2) - 0.5f) * spread * 0.5f, now, f.impactCount)
                        }
                    } else {
                        fx.spawnImpact(m, v.endX, v.endY, now)
                    }
                    impactsPresented++
                }
                FeedbackChannel.HIT_CONFIRM -> { sound.hitConfirm(); confirmsPresented++ }
                FeedbackChannel.ELIMINATION -> { sound.elimination(); confirmsPresented++ }
                FeedbackChannel.BLOCKED -> sound.hitBlocked()
                FeedbackChannel.SHIELD -> Unit // shield impact audio + ripple already played
                FeedbackChannel.DRONE_DAMAGE -> Unit // drone body material covers metal + electrical
                FeedbackChannel.MISS, FeedbackChannel.SHOT_FIRED -> Unit
            }
        }
    }

    /** Match end / pause / death: silence anything mechanical that is still ringing. */
    fun stopTransient() {
        handler.removeCallbacksAndMessages(null)
        engine.stopReload()
        sustain = 0
    }
}
