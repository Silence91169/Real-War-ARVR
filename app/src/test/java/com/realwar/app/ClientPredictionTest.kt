package com.realwar.app

import com.realwar.app.ar.ClientPrediction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ClientPredictionTest {
    private val ms = 1_000_000L

    @Test fun staleSnapshotDoesNotRestoreSpentAmmo() {
        // We fired our last-but-one round at t=1000 ms; a snapshot from before that shot arrives.
        val p = ClientPrediction(ammoLeft = 4, madeAtHostNs = 1000 * ms)
        val kept = p.reconcile(snapAmmoLeft = 5, snapReloadEndHostNs = 0, nowHostNs = 1100 * ms)
        assertEquals(4, kept.ammoLeft)
    }

    @Test fun snapshotThatCaughtUpClearsAmmoPrediction() {
        val p = ClientPrediction(ammoLeft = 4, madeAtHostNs = 1000 * ms)
        assertFalse(p.reconcile(4, 0, 1100 * ms).active)
        assertFalse(p.reconcile(3, 0, 1100 * ms).active)
    }

    @Test fun predictionNeverAddsAmmo() {
        // Host refilled (pickup): snapshot has more than we predicted -> we keep the lower value
        // only while young, and it only ever blocks, it never grants rounds.
        val p = ClientPrediction(ammoLeft = 0, reloadEndHostNs = 0, madeAtHostNs = 1000 * ms)
        assertEquals(0, p.reconcile(30, 0, 1200 * ms).ammoLeft)
        assertFalse(p.reconcile(30, 0, 1000 * ms + ClientPrediction.GRACE_NS + 1).active)
    }

    @Test fun hostReloadReplacesPredictedReload() {
        val p = ClientPrediction(ammoLeft = 0, reloadEndHostNs = 3000 * ms, madeAtHostNs = 1000 * ms)
        assertFalse(p.reconcile(0, 3050 * ms, 1200 * ms).active)
    }

    @Test fun predictedReloadSurvivesStaleSnapshotThenExpires() {
        val p = ClientPrediction(ammoLeft = -1, reloadEndHostNs = 2700 * ms, madeAtHostNs = 1000 * ms)
        assertEquals(2700 * ms, p.reconcile(10, 0, 1200 * ms).reloadEndHostNs)
        // Host never confirmed (e.g. no spare rounds): gone after the grace window.
        assertFalse(p.reconcile(10, 0, 1700 * ms).active)
    }

    @Test fun inactiveStaysInactive() {
        assertFalse(ClientPrediction.NONE.reconcile(5, 0, 0).active)
    }
}
