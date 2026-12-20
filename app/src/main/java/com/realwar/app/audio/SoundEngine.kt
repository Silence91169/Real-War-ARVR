package com.realwar.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.realwar.app.R
import com.realwar.core.combat.HapticProfile
import com.realwar.core.combat.ImpactMaterial
import com.realwar.core.combat.ReloadStage
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Low-latency combat + UI audio built on one preloaded [SoundPool]:
 * - every combat sample is decoded into memory before a match ([preloadCombat]); firing never
 *   touches the disk and never creates a MediaPlayer;
 * - per-group voice limits (fire / impact / reload / handling / feedback) stop the oldest voice
 *   instead of piling up streams, and overlapping fire voices are gain-compensated to avoid clipping;
 * - recorded variants are chosen randomly (never the same twice in a row) with subtle pitch/volume
 *   variation;
 * - equal-power stereo panning + distance attenuation for virtual sources (drones, bots);
 * - audio focus is requested while a match screen is active and released on pause/exit;
 * - [pauseAll]/[resumeAll] follow the activity lifecycle; [stopReload] silences a cancelled reload.
 *
 * Thread-safety: callers are normally on the main thread, but a few UI cues (e.g. the thermal
 * cooling alert from the AR GL thread) arrive from other threads, so every method that touches the
 * voice/sample bookkeeping is synchronized.
 */
class CombatAudioEngine(private val context: Context) {
    enum class Group(val maxVoices: Int, val priority: Int) {
        FIRE(4, 3), IMPACT(4, 2), RELOAD(2, 2), HANDLING(2, 1), FEEDBACK(3, 3), UI(2, 1),
    }

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(24)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val sampleIds = HashMap<String, Int>(160)
    private val ready = HashSet<Int>(160)
    private val rng = Random(SystemClock.uptimeMillis())
    private val lastVariant = HashMap<String, String>()
    private val voices = HashMap<Group, ArrayDeque<Pair<Int, Long>>>().apply { Group.values().forEach { put(it, ArrayDeque()) } }
    private val reloadStreams = ArrayDeque<Int>()

    var enabled: Boolean = true
    /**
     * Master headroom so stacked layers never reach full scale. 0.78 comes from
     * tools/audio/mix_headroom_sim.py: worst-case sustained fire for every weapon (max volume
     * jitter, impact + hit tick on every round, casings, a damage cue every 8th round) peaks at
     * -0.66 dBFS; at the old 0.85 it reached +1.15 dBFS (clipping).
     */
    var masterGain: Float = 0.78f

    /** Diagnostics: ms between the last accepted-shot callback and the SoundPool play call. */
    @Volatile var lastFireDispatchMs: Float = 0f
        private set
    @Volatile var playCount: Long = 0
        private set
    /** Diagnostics for the debug range: last sample started, and missing / not-yet-decoded requests. */
    @Volatile var lastPlayedKey: String = ""
        private set
    @Volatile var missingCount: Int = 0
        private set
    @Volatile var notReadyCount: Int = 0
        private set

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) synchronized(ready) { ready += sampleId } }
    }

    // ------------------------------------------------------------------ loading

    /** Loads [key] (a res/raw name) once. Returns false when no such resource exists. */
    @Synchronized
    fun load(key: String): Boolean {
        if (sampleIds.containsKey(key)) return true
        val res = context.resources.getIdentifier(key, "raw", context.packageName)
        if (res == 0) {
            missingCount++
            Log.w(TAG, "missing audio asset $key")
            return false
        }
        sampleIds[key] = pool.load(context, res, 1)
        return true
    }

    @Synchronized
    fun loadRes(key: String, resId: Int) {
        if (!sampleIds.containsKey(key)) sampleIds[key] = pool.load(context, resId, 1)
    }

    /** Preloads every sample the equipped weapon and the impact / feedback system can play. */
    fun preloadCombat(weaponId: String) {
        for (k in AudioAssetRegistry.combatKeys(weaponId)) load(k)
    }

    @Synchronized
    fun isLoaded(key: String): Boolean {
        val id = sampleIds[key] ?: return false
        return synchronized(ready) { id in ready }
    }

    fun loadedCount(): Int = synchronized(ready) { ready.size }

    // ------------------------------------------------------------------ playback

    /**
     * Plays [key]. [pan] is -1 (left) .. +1 (right). Returns the stream id (0 when muted, missing or
     * not decoded yet).
     */
    @Synchronized
    fun play(key: String, volume: Float, group: Group, pan: Float = 0f, rate: Float = 1f): Int {
        if (!enabled) return 0
        val id = sampleIds[key] ?: run { missingCount++; return 0 }
        if (!synchronized(ready) { id in ready }) { notReadyCount++; return 0 }
        val v = (volume * masterGain).coerceIn(0f, 1f)
        val a = ((pan.coerceIn(-1f, 1f) + 1f) * 0.25f * Math.PI).toFloat()
        val l = v * cos(a) * SQRT2
        val r = v * sin(a) * SQRT2
        val q = voices.getValue(group)
        val now = SystemClock.uptimeMillis()
        // Drop finished voices (approximation: 2.5 s max sample life), then enforce the voice limit.
        while (q.isNotEmpty() && now - q.first().second > 2500) q.removeFirst()
        while (q.size >= group.maxVoices) runCatching { pool.stop(q.removeFirst().first) }
        val stream = runCatching { pool.play(id, l.coerceIn(0f, 1f), r.coerceIn(0f, 1f), group.priority, 0, rate.coerceIn(0.5f, 2f)) }.getOrDefault(0)
        if (stream != 0) {
            q.addLast(stream to now)
            playCount++
            lastPlayedKey = key
        }
        return stream
    }

    /** Random variant, never the same as the previous pick for this group of variants. */
    @Synchronized
    fun pick(variants: List<String>): String? {
        if (variants.isEmpty()) return null
        if (variants.size == 1) return variants[0]
        val tag = variants[0]
        val prev = lastVariant[tag]
        var k: String
        do { k = variants[rng.nextInt(variants.size)] } while (k == prev)
        lastVariant[tag] = k
        return k
    }

    private fun jitter(amount: Float): Float = 1f + (rng.nextFloat() * 2f - 1f) * amount

    /** Accepted shot. [acceptedAtMs] is the uptime when the state machine accepted the shot. */
    @Synchronized
    fun fire(profile: WeaponAudioProfile, sustainIndex: Int, acceptedAtMs: Long = SystemClock.uptimeMillis()) {
        val key = pick(profile.fire) ?: return
        // Overlapping full-auto voices share headroom (1/sqrt(n)) so sustained fire cannot clip.
        val active = voices.getValue(Group.FIRE).size.coerceAtLeast(0)
        val stackComp = 1f / sqrt(1f + active * 0.6f)
        val sustainDuck = if (sustainIndex > 1) 0.9f else 1f
        val vol = profile.fireVolume * jitter(profile.volumeJitter) * stackComp * sustainDuck
        play(key, vol, Group.FIRE, pan = (rng.nextFloat() - 0.5f) * 0.06f, rate = jitter(profile.pitchJitter))
        lastFireDispatchMs = (SystemClock.uptimeMillis() - acceptedAtMs).toFloat()
    }

    fun fireTail(profile: WeaponAudioProfile) {
        val key = profile.tail ?: return
        play(key, profile.fireVolume * 0.55f, Group.FIRE)
    }

    fun mechanicalAction(profile: WeaponAudioProfile) {
        pick(profile.action)?.let { play(it, 0.75f, Group.HANDLING) }
    }

    fun casing(profile: WeaponAudioProfile) {
        pick(profile.casings)?.let { play(it, 0.22f, Group.HANDLING, pan = 0.35f, rate = jitter(0.05f)) }
    }

    @Synchronized
    fun reloadStage(profile: WeaponAudioProfile, stage: ReloadStage, shellIndex: Int = 0) {
        val key = profile.reloadKey(stage, shellIndex) ?: return
        val vol = when (stage) {
            ReloadStage.START -> 0.45f
            ReloadStage.CHAMBER -> 0.85f
            else -> 0.75f
        }
        val s = play(key, vol, Group.RELOAD, pan = 0.12f, rate = jitter(0.02f))
        if (s != 0) {
            reloadStreams.addLast(s)
            while (reloadStreams.size > 4) reloadStreams.removeFirst()
        }
    }

    /** Silences any reload sound still ringing (reload cancelled, match ended, death). */
    @Synchronized
    fun stopReload() {
        while (reloadStreams.isNotEmpty()) runCatching { pool.stop(reloadStreams.removeFirst()) }
        voices.getValue(Group.RELOAD).clear()
    }

    fun emptyClick(profile: WeaponAudioProfile) {
        pick(profile.emptyClick)?.let { play(it, 0.7f, Group.HANDLING) }
    }

    fun equip(profile: WeaponAudioProfile) {
        play(profile.equip, 0.6f, Group.HANDLING)
    }

    /**
     * Material impact at an optional virtual source position. [distanceM] attenuates
     * (inverse-distance, reference 2 m), [pan] places it left/right. [count] > 1 (shotgun pellets)
     * slightly widens and lifts one aggregated impact instead of stacking eight voices.
     */
    fun impact(material: ImpactMaterial, pan: Float = 0f, distanceM: Float = 3f, count: Int = 1, weight: Float = 1f) {
        val prof = AudioAssetRegistry.impacts[material] ?: return
        val key = pick(prof.variants) ?: return
        val att = distanceGain(distanceM)
        val agg = if (count > 1) 1.15f else 1f
        play(key, prof.volume * att * agg * weight.coerceIn(0.7f, 1.2f) * jitter(0.08f), Group.IMPACT, pan, jitter(0.04f))
    }

    fun hitConfirm() { play(AudioAssetRegistry.HIT_TICK, 0.42f, Group.FEEDBACK) }
    fun eliminationCue() { play(AudioAssetRegistry.KILL, 0.75f, Group.FEEDBACK) }
    fun blockedCue() { play(AudioAssetRegistry.BLOCKED, 0.5f, Group.FEEDBACK) }
    fun damageCue(pan: Float = 0f) { play(AudioAssetRegistry.DAMAGE, 0.55f, Group.FEEDBACK, pan) }

    fun pauseAll() { runCatching { pool.autoPause() } }
    fun resumeAll() { runCatching { pool.autoResume() } }

    fun release() { runCatching { pool.release() } }

    companion object {
        private const val TAG = "CombatAudio"
        private val SQRT2 = sqrt(2f)

        /** Inverse-distance attenuation, 1.0 inside 2 m, floor 0.2. */
        fun distanceGain(distanceM: Float): Float =
            if (!distanceM.isFinite() || distanceM <= 2f) 1f else (2f / distanceM).coerceIn(0.2f, 1f)

        /** -1..1 pan from a source's horizontal offset in the view (normalized x 0..1). */
        fun panFromScreenX(nx: Float): Float = ((nx - 0.5f) * 1.6f).coerceIn(-0.9f, 0.9f)
    }
}

/** Weapon-specific haptics. Rate-limited during sustained fire so the phone stays comfortable. */
class CombatHaptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    private val amplitude: Boolean = vibrator?.hasAmplitudeControl() == true
    var enabled: Boolean = true
    private var lastShotMs = 0L
    /** Count of pulses actually sent (for tests / debug overlay). */
    var pulses: Long = 0
        private set

    private fun oneShot(ms: Long, amp: Int) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(ms.coerceIn(5L, 80L), if (amplitude) amp.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE))
            pulses++
        }
    }

    private fun pattern(timings: LongArray, amps: IntArray) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (amplitude) v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
            else v.vibrate(VibrationEffect.createWaveform(timings, -1))
            pulses++
        }
    }

    fun shot(p: HapticProfile, sustainIndex: Int) {
        val now = SystemClock.uptimeMillis()
        if (sustainIndex > 1) {
            if (now - lastShotMs < p.sustainGapMs) return
            lastShotMs = now
            oneShot(p.shotMs * 2 / 3, p.sustainAmp)
        } else {
            lastShotMs = now
            oneShot(p.shotMs, p.shotAmp)
        }
    }

    fun reloadComplete() = oneShot(14, 120)
    fun empty() = oneShot(8, 70)
    fun hitConfirm() = pattern(longArrayOf(0, 16, 30, 22), intArrayOf(0, 110, 0, 160))
    fun elimination() = pattern(longArrayOf(0, 26, 40, 50), intArrayOf(0, 190, 0, 255))
    fun damage() = pattern(longArrayOf(0, 60, 30, 60), intArrayOf(0, 170, 0, 210))
    fun ui() = oneShot(10, 60)
}

/**
 * App-wide sound facade (kept for every existing caller). UI / match cues use the original pack;
 * combat sounds go through [combat] and [haptics].
 */
class SoundEngine(context: Context) {
    val combat = CombatAudioEngine(context)
    val haptics = CombatHaptics(context)
    private val focus = AudioFocusGate(context) { gained -> if (gained) combat.resumeAll() else combat.pauseAll() }

    var audioEnabled: Boolean = true
        set(v) { field = v; combat.enabled = v }
    var hapticsEnabled: Boolean = true
        set(v) { field = v; haptics.enabled = v }

    init {
        combat.loadRes("ui_tap", R.raw.ui_tap)
        combat.loadRes("respawn", R.raw.respawn)
        combat.loadRes("match_start", R.raw.match_start)
        combat.loadRes("match_end", R.raw.match_end)
        combat.loadRes("cooling_alert", R.raw.cooling_alert)
        // Recorded feedback cues replace the old synthesized beeps.
        for (k in listOf(AudioAssetRegistry.HIT_TICK, AudioAssetRegistry.KILL, AudioAssetRegistry.BLOCKED, AudioAssetRegistry.DAMAGE)) combat.load(k)
    }

    private fun ui(key: String, volume: Float, rate: Float = 1f) {
        combat.play(key, volume, CombatAudioEngine.Group.UI, rate = rate)
    }

    fun uiTap() { ui("ui_tap", 0.45f); haptics.ui() }
    fun hitConfirm() { combat.hitConfirm(); haptics.hitConfirm() }
    fun hitBlocked() { combat.blockedCue() }
    fun elimination() { combat.eliminationCue(); haptics.elimination() }
    fun damage() { combat.damageCue(); haptics.damage() }
    fun respawn() { ui("respawn", 0.65f) }
    /** Medkit / ammo pickup: bright respawn chime, pitched up, plus a short tick. */
    fun pickup() { ui("respawn", 0.75f, 1.35f); haptics.ui() }
    fun matchStart() { ui("match_start", 0.85f) }
    fun matchEnd() { ui("match_end", 0.9f) }
    fun coolingAlert() { ui("cooling_alert", 0.6f) }

    /** Match screens: take audio focus while visible. */
    fun enterCombat() = focus.request()
    fun exitCombat() = focus.abandon()

    fun release() {
        focus.abandon()
        combat.release()
    }
}

/** Requests game audio focus while a combat screen is visible; pauses combat audio on loss. */
class AudioFocusGate(context: Context, private val onChange: (Boolean) -> Unit) {
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var request: AudioFocusRequest? = null
    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> onChange(true)
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onChange(false)
            else -> Unit // LOSS_TRANSIENT_CAN_DUCK: SoundPool effects are short; keep playing.
        }
    }

    fun request() {
        val m = am ?: return
        if (request != null) return
        val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setOnAudioFocusChangeListener(listener)
            .setWillPauseWhenDucked(false)
            .build()
        request = r
        runCatching { m.requestAudioFocus(r) }
    }

    fun abandon() {
        val m = am ?: return
        val r = request ?: return
        request = null
        runCatching { m.abandonAudioFocusRequest(r) }
    }
}
