package com.realwar.app.data

/** Rank ladder earned by lifetime eliminations. Local only (no server, no account). */
data class PlayerRank(val index: Int, val title: String, val minKills: Int, val nextKills: Int?) {
    /** 0..1 progress toward the next rank (1 at the top rank). */
    fun progress(kills: Int): Float =
        if (nextKills == null) 1f else ((kills - minKills).toFloat() / (nextKills - minKills)).coerceIn(0f, 1f)

    companion object {
        val LADDER: List<Pair<String, Int>> = listOf(
            "RECRUIT" to 0,
            "PRIVATE" to 10,
            "CORPORAL" to 30,
            "SERGEANT" to 60,
            "LIEUTENANT" to 120,
            "CAPTAIN" to 220,
            "MAJOR" to 400,
            "COLONEL" to 700,
            "GENERAL" to 1200,
        )

        fun forKills(kills: Int): PlayerRank {
            val k = kills.coerceAtLeast(0)
            val i = LADDER.indexOfLast { k >= it.second }.coerceAtLeast(0)
            return PlayerRank(i, LADDER[i].first, LADDER[i].second, LADDER.getOrNull(i + 1)?.second)
        }

        val REGIONS = listOf(
            "North India", "South India", "East India", "West India", "Central India",
            "NE India", "South Asia", "East Asia", "SE Asia", "Middle East",
            "Europe", "Africa", "N. America", "S. America", "Oceania",
        )
    }
}
