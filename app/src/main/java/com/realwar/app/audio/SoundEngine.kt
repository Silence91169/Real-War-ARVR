package com.realwar.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.realwar.app.R

/** Low-latency SoundPool pack + haptics. Volumes are gentle so 4 phones in a room are not overwhelming. */
class SoundEngine(context: Context) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val ids: Map<Int, Int> = mapOf(
        R.raw.laser_shot to pool.load(context, R.raw.laser_shot, 1),
        R.raw.hit_confirm to pool.load(context, R.raw.hit_confirm, 1),
        R.raw.hit_blocked to pool.load(context, R.raw.hit_blocked, 1),
        R.raw.elimination to pool.load(context, R.raw.elimination, 1),
        R.raw.damage to pool.load(context, R.raw.damage, 1),
        R.raw.respawn to pool.load(context, R.raw.respawn, 1),
        R.raw.ui_tap to pool.load(context, R.raw.ui_tap, 1),
        R.raw.match_start to pool.load(context, R.raw.match_start, 1),
        R.raw.match_end to pool.load(context, R.raw.match_end, 1),
        R.raw.cooling_alert to pool.load(context, R.raw.cooling_alert, 1),
    )
    private val ready = BooleanArray(64)
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    var audioEnabled: Boolean = true
    var hapticsEnabled: Boolean = true

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) ready[sampleId] = true }
    }

    fun play(resId: Int, volume: Float = 1f, rate: Float = 1f) {
        if (!audioEnabled) return
        val soundId = ids[resId] ?: return
        if (soundId in ready.indices && ready[soundId]) {
            runCatching { pool.play(soundId, volume * 0.8f, volume * 0.8f, 1, 0, rate) }
        }
    }

    private fun vibrate(pattern: LongArray, amplitudes: IntArray? = null) {
        if (!hapticsEnabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            val effect = if (amplitudes != null) {
                VibrationEffect.createWaveform(pattern, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(pattern, -1)
            }
            v.vibrate(effect)
        }
    }

    fun uiTap() { play(R.raw.ui_tap, 0.45f); vibrate(longArrayOf(0, 12)) }
    fun fire() { play(R.raw.laser_shot, 0.85f, (0.96f + (System.nanoTime() % 9) * 0.01f)); vibrate(longArrayOf(0, 28), intArrayOf(0, 200)) }
    fun hitConfirm() { play(R.raw.hit_confirm, 0.8f); vibrate(longArrayOf(0, 22, 35, 38), intArrayOf(0, 150, 0, 220)) }
    fun hitBlocked() { play(R.raw.hit_blocked, 0.65f); vibrate(longArrayOf(0, 45), intArrayOf(0, 90)) }
    fun elimination() { play(R.raw.elimination, 0.9f); vibrate(longArrayOf(0, 30, 50, 60), intArrayOf(0, 200, 0, 255)) }
    fun damage() { play(R.raw.damage, 0.8f); vibrate(longArrayOf(0, 70, 30, 70), intArrayOf(0, 180, 0, 220)) }
    fun respawn() { play(R.raw.respawn, 0.65f) }
    /** Medkit / ammo pickup: bright respawn chime, pitched up, plus a short double tick. */
    fun pickup() { play(R.raw.respawn, 0.75f, 1.35f); vibrate(longArrayOf(0, 18, 40, 18), intArrayOf(0, 160, 0, 160)) }
    fun matchStart() { play(R.raw.match_start, 0.85f) }
    fun matchEnd() { play(R.raw.match_end, 0.9f) }
    fun coolingAlert() { play(R.raw.cooling_alert, 0.6f) }

    fun release() {
        runCatching { pool.release() }
    }
}
