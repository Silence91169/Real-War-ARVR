package com.realwar.app.ar

/**
 * A multiplayer client's short-lived prediction of its own magazine and reload, used between host
 * snapshots so the trigger, HUD and reload audio react at once. The host stays authoritative:
 * a prediction never adds ammo, only blocks shots the host would refuse anyway, and expires after
 * [GRACE_NS] if no snapshot confirms it.
 *
 * Before this existed every incoming game_state wiped the prediction, so a snapshot the host sent
 * just before it processed our last shot / reload request made the client briefly believe it still
 * had the old ammo (an extra, host-rejected shot with full fire feedback) and delayed client reload
 * audio until the next snapshot (~250 ms).
 */
data class ClientPrediction(
    /** Predicted rounds left, or -1 when there is no prediction. */
    val ammoLeft: Int = -1,
    /** Predicted reload end (host clock), or 0. */
    val reloadEndHostNs: Long = 0L,
    /** Host-clock time the prediction was last made. */
    val madeAtHostNs: Long = 0L,
) {
    val active: Boolean get() = ammoLeft >= 0 || reloadEndHostNs != 0L

    /**
     * Combines this prediction with a fresh host snapshot of our own player. Returns the
     * prediction to keep (possibly [NONE]).
     */
    fun reconcile(snapAmmoLeft: Int, snapReloadEndHostNs: Long, nowHostNs: Long): ClientPrediction {
        if (!active) return NONE
        // The host shows a reload in progress: its timing replaces ours.
        if (snapReloadEndHostNs > nowHostNs) return NONE
        // Too old to still be in flight: the host has had time to answer.
        if (nowHostNs - madeAtHostNs > GRACE_NS) return NONE
        // The snapshot already reflects our shots (or more): nothing left to predict.
        val keepAmmo = if (ammoLeft >= 0 && ammoLeft < snapAmmoLeft) ammoLeft else -1
        val keepReload = if (reloadEndHostNs > nowHostNs) reloadEndHostNs else 0L
        val next = ClientPrediction(keepAmmo, keepReload, madeAtHostNs)
        return if (next.active) next else NONE
    }

    companion object {
        val NONE = ClientPrediction()
        /** Longer than a LAN round trip plus one 250 ms snapshot interval. */
        const val GRACE_NS = 600_000_000L
    }
}
