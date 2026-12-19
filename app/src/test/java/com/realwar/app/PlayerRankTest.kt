package com.realwar.app

import com.realwar.app.data.PlayerRank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerRankTest {
    @Test fun ladderBoundaries() {
        assertEquals("RECRUIT", PlayerRank.forKills(0).title)
        assertEquals("RECRUIT", PlayerRank.forKills(-5).title)
        assertEquals("RECRUIT", PlayerRank.forKills(9).title)
        assertEquals("PRIVATE", PlayerRank.forKills(10).title)
        assertEquals("SERGEANT", PlayerRank.forKills(119).title)
        assertEquals("LIEUTENANT", PlayerRank.forKills(120).title)
        val top = PlayerRank.forKills(5000)
        assertEquals("GENERAL", top.title)
        assertNull(top.nextKills)
        assertEquals(1f, top.progress(5000), 0f)
    }

    @Test fun progressTowardNextRank() {
        val r = PlayerRank.forKills(20) // PRIVATE 10..30
        assertEquals("PRIVATE", r.title)
        assertEquals(0.5f, r.progress(20), 0.001f)
    }
}
