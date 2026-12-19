package com.realwar.app.data

import android.content.Context
import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.telemetry.MiniJson
import com.realwar.core.telemetry.bool
import com.realwar.core.telemetry.int
import com.realwar.core.telemetry.long
import com.realwar.core.telemetry.str
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy

/** Local-only settings and per-player calibration, stored in SharedPreferences. */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("real_war_settings", Context.MODE_PRIVATE)

    var callsign: String
        get() = prefs.getString("callsign", "OPERATOR").orEmpty().ifBlank { "OPERATOR" }
        set(v) { prefs.edit().putString("callsign", v.trim().uppercase().take(16).ifBlank { "OPERATOR" }).apply() }

    var audioEnabled: Boolean
        get() = prefs.getBoolean("audio", true)
        set(v) { prefs.edit().putBoolean("audio", v).apply() }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean("haptics", true)
        set(v) { prefs.edit().putBoolean("haptics", v).apply() }

    var debugOverlay: Boolean
        get() = prefs.getBoolean("debug_overlay", false)
        set(v) { prefs.edit().putBoolean("debug_overlay", v).apply() }

    var detectorEnabled: Boolean
        get() = prefs.getBoolean("detector_enabled", true)
        set(v) { prefs.edit().putBoolean("detector_enabled", v).apply() }

    var noDetectionPolicy: NoDetectionPolicy
        get() = runCatching { NoDetectionPolicy.valueOf(prefs.getString("no_detection_policy", "AUTO") ?: "AUTO") }.getOrDefault(NoDetectionPolicy.AUTO)
        set(v) { prefs.edit().putString("no_detection_policy", v.name).apply() }

    var strictDistanceMeters: Float
        get() = prefs.getFloat("strict_distance_m", 15f)
        set(v) { prefs.edit().putFloat("strict_distance_m", v.coerceIn(6f, 25f)).apply() }

    var baseDepthMarginMeters: Float
        get() = prefs.getFloat("depth_base_margin_m", 0.35f)
        set(v) { prefs.edit().putFloat("depth_base_margin_m", v.coerceIn(0.1f, 1.2f)).apply() }

    var thermalGovernorEnabled: Boolean
        get() = prefs.getBoolean("thermal_governor", true)
        set(v) { prefs.edit().putBoolean("thermal_governor", v).apply() }

    var hostPort: Int
        get() = prefs.getInt("host_port", 47800)
        set(v) { prefs.edit().putInt("host_port", v.coerceIn(1024, 65000)).apply() }

    var lastHostAddress: String
        get() = prefs.getString("last_host", "").orEmpty()
        set(v) { prefs.edit().putString("last_host", v.trim()).apply() }

    var trainingSeconds: Int
        get() = prefs.getInt("training_seconds", 180)
        set(v) { prefs.edit().putInt("training_seconds", v.coerceIn(60, 600)).apply() }

    var weaponId: String
        get() {
            // One-time switch to the full-auto AR-556 (players asked for rapid fire by default).
            if (!prefs.getBoolean("default_ar556_applied", false)) {
                prefs.edit().putString("weapon_id", "ar556").putBoolean("default_ar556_applied", true).apply()
            }
            return prefs.getString("weapon_id", "ar556").orEmpty().ifBlank { "ar556" }
        }
        set(v) { prefs.edit().putString("weapon_id", v).putBoolean("default_ar556_applied", true).apply() }

    val weapon: WeaponSpec get() = Weapons.byId(weaponId)

    /** One-time "check your surroundings" acknowledgement before the first deployment. */
    /** Posters printed on A4 instead of A3 (changes the size ARCore assumes). */
    var posterA4: Boolean
        get() = prefs.getBoolean("poster_a4", false)
        set(v) { prefs.edit().putBoolean("poster_a4", v).apply() }

    /**
     * Camera colour hits (default): each player wears a bright colour, the phone reads the colour
     * of the person under the crosshair. No lining up needed. Off = pose/geometry hits (needs ALIGN).
     */
    var colorHits: Boolean
        get() = prefs.getBoolean("color_hits", true)
        set(v) { prefs.edit().putBoolean("color_hits", v).apply() }

    /** Show the 3D gun model over the camera in AR modes. Off by default: a clean camera view. */
    var showGunInAr: Boolean
        get() = prefs.getBoolean("show_gun_in_ar", false)
        set(v) { prefs.edit().putBoolean("show_gun_in_ar", v).apply() }

    /** The "how to play / poster setup" guide was shown once. */
    var arGuideSeen: Boolean
        get() = prefs.getBoolean("ar_guide_seen", false)
        set(v) { prefs.edit().putBoolean("ar_guide_seen", v).apply() }

    var safetyAccepted: Boolean
        get() = prefs.getBoolean("safety_accepted", false)
        set(v) { prefs.edit().putBoolean("safety_accepted", v).apply() }

    /** Local-only best Solo runs (no server, no account). */
    var bestRuns: List<SoloRunRecord>
        get() = runCatching {
            val raw = prefs.getString("best_runs", "[]") ?: "[]"
            val rawList = MiniJson.parse(raw) as? List<*> ?: emptyList<Any?>()
            rawList.mapNotNull { item ->
                val mm = (item as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value } ?: return@mapNotNull null
                SoloRunRecord(
                    callsign = mm.str("callsign", "OPERATOR"), kills = mm.int("kills"), deaths = mm.int("deaths"),
                    shotsFired = mm.int("shots"), shotsHit = mm.int("hits"), weapon = mm.str("weapon", "MK-17 PULSE"),
                    wallMs = mm.long("wallMs"), durationMs = mm.long("durationMs"),
                )
            }.sortedWith(compareByDescending<SoloRunRecord> { it.kills }.thenByDescending { it.accuracy }).take(10)
        }.getOrDefault(emptyList())
        set(v) {
            val json = v.take(10).map {
                mapOf(
                    "callsign" to it.callsign, "kills" to it.kills, "deaths" to it.deaths,
                    "shots" to it.shotsFired, "hits" to it.shotsHit, "weapon" to it.weapon, "wallMs" to it.wallMs,
                    "durationMs" to it.durationMs,
                )
            }
            prefs.edit().putString("best_runs", MiniJson.stringify(json)).apply()
        }

    /** Player region shown on the profile (empty = not set). */
    var region: String
        get() = prefs.getString("region", "").orEmpty()
        set(v) { prefs.edit().putString("region", v.take(24)).apply() }

    /** Lifetime eliminations across Solo, Drone Solo and AR matches (drives the rank). */
    var careerKills: Int
        get() = prefs.getInt("career_kills", -1).let { if (it < 0) bestRuns.sumOf { r -> r.kills } else it }
        set(v) { prefs.edit().putInt("career_kills", v.coerceAtLeast(0)).apply() }

    var careerMatches: Int
        get() = prefs.getInt("career_matches", -1).let { if (it < 0) bestRuns.size else it }
        set(v) { prefs.edit().putInt("career_matches", v.coerceAtLeast(0)).apply() }

    var careerWins: Int
        get() = prefs.getInt("career_wins", 0)
        set(v) { prefs.edit().putInt("career_wins", v.coerceAtLeast(0)).apply() }

    fun recordCareerMatch(kills: Int, won: Boolean) {
        careerKills = careerKills + kills.coerceAtLeast(0)
        careerMatches = careerMatches + 1
        if (won) careerWins = careerWins + 1
    }

    val rank: PlayerRank get() = PlayerRank.forKills(careerKills)

    fun recordSoloRun(run: SoloRunRecord) {
        recordCareerMatch(run.kills, won = false)
        bestRuns = (bestRuns + run).sortedWith(compareByDescending<SoloRunRecord> { it.kills }.thenByDescending { it.accuracy }).take(10)
    }

    var bodyCalibration: BodyCalibration
        get() = BodyCalibration(
            backOffsetMeters = prefs.getFloat("body_back_m", 0.50f),
            downOffsetMeters = prefs.getFloat("body_down_m", 0.55f),
            heightMeters = prefs.getFloat("body_height_m", 1.72f),
            radiusMeters = prefs.getFloat("body_radius_m", 0.42f),
        ).sanitized()
        set(v) {
            val c = v.sanitized()
            prefs.edit()
                .putFloat("body_back_m", c.backOffsetMeters)
                .putFloat("body_down_m", c.downOffsetMeters)
                .putFloat("body_height_m", c.heightMeters)
                .putFloat("body_radius_m", c.radiusMeters)
                .apply()
        }

    fun resetCalibration() { bodyCalibration = BodyCalibration.DEFAULT }

    /** Hit policy applied to real AR matches; training uses LENIENT (no camera veto) and never calls this. */
    fun hitPolicy(friendlyFire: Boolean = false): HitPolicy = HitPolicy(
        detector = DetectorVetoPolicy(
            noDetectionPolicy = noDetectionPolicy,
            strictNoDetectionDistanceMeters = strictDistanceMeters,
        ),
        depth = DepthVetoPolicy(
            baseMarginMeters = baseDepthMarginMeters,
        ),
        friendlyFire = friendlyFire,
    )
}
