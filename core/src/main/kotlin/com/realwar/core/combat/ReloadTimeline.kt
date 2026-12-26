package com.realwar.core.combat

/**
 * Deterministic schedule of reload stages. The same timeline drives ammunition updates (in
 * [WeaponStateMachine]), reload audio and the viewmodel choreography, so sound, animation and
 * ammo all derive from one authoritative start time + duration.
 *
 * Stage fractions are aligned to the viewmodel reload keyframes in WeaponStageView (lift 0-10 %,
 * swing out to the right ~16-43 %, back to centre for mag/rack work 58-85 %, upright settle).
 */
class ReloadTimeline private constructor(
    val action: ReloadAction,
    val startMs: Long,
    val durationMs: Long,
    val wasEmpty: Boolean,
    private val stages: List<Pair<Long, ReloadStage>>,
) {
    /** Index of the next stage that has not been emitted yet. */
    private var cursor = 0

    val endMs: Long get() = startMs + durationMs
    val done: Boolean get() = cursor >= stages.size
    val stageTimes: List<Pair<Long, ReloadStage>> get() = stages

    fun progress(nowMs: Long): Float =
        if (durationMs <= 0L) 1f else ((nowMs - startMs).toFloat() / durationMs).coerceIn(0f, 1f)

    /** Emits (in order) every stage whose time has been reached. */
    inline fun drain(nowMs: Long, sink: (ReloadStage, Long) -> Unit) {
        while (true) {
            val next = peek() ?: return
            if (next.first > nowMs) return
            advance()
            sink(next.second, next.first)
        }
    }

    fun peek(): Pair<Long, ReloadStage>? = stages.getOrNull(cursor)
    fun advance() { cursor++ }

    /** Shift every remaining stage (used across pause / resume). */
    fun shifted(deltaMs: Long): ReloadTimeline {
        val t = ReloadTimeline(action, startMs + deltaMs, durationMs, wasEmpty, stages.map { (it.first + deltaMs) to it.second })
        t.cursor = cursor
        return t
    }

    companion object {
        fun fractions(action: ReloadAction, wasEmpty: Boolean): List<Pair<Float, ReloadStage>> = when (action) {
            ReloadAction.MAGAZINE -> buildList {
                add(0f to ReloadStage.START); add(0.16f to ReloadStage.MAG_OUT); add(0.58f to ReloadStage.MAG_IN)
                if (wasEmpty) add(0.80f to ReloadStage.CHAMBER)
                add(1f to ReloadStage.COMPLETE)
            }
            ReloadAction.BOX_MAGAZINE -> listOf(
                0f to ReloadStage.START, 0.20f to ReloadStage.MAG_OUT, 0.55f to ReloadStage.MAG_IN,
                0.82f to ReloadStage.CHAMBER, 1f to ReloadStage.COMPLETE,
            )
            ReloadAction.REVOLVER_CYLINDER -> listOf(
                0f to ReloadStage.START, 0.14f to ReloadStage.MAG_OUT, 0.55f to ReloadStage.MAG_IN,
                0.84f to ReloadStage.CHAMBER, 1f to ReloadStage.COMPLETE,
            )
            ReloadAction.TUBE_SHELLS -> error("tube reloads are built shell by shell")
        }

        /** Magazine-style reload: ammo is committed once at COMPLETE. */
        fun magazine(action: ReloadAction, startMs: Long, durationMs: Long, wasEmpty: Boolean): ReloadTimeline {
            require(action != ReloadAction.TUBE_SHELLS)
            val d = durationMs.coerceAtLeast(1L)
            val st = fractions(action, wasEmpty).map { (f, s) -> (startMs + (d * f).toLong()) to s }
            return ReloadTimeline(action, startMs, d, wasEmpty, st)
        }

        /**
         * Shell-by-shell reload of [shells] rounds. Each SHELL_INSERT adds one round; a pump rack
         * (CHAMBER) follows when the reload started empty.
         */
        fun tube(startMs: Long, shellInsertMs: Long, shells: Int, wasEmpty: Boolean): ReloadTimeline {
            val n = shells.coerceAtLeast(1)
            val per = shellInsertMs.coerceAtLeast(1L)
            val total = per * n + (if (wasEmpty) per / 2 else 0L)
            val st = ArrayList<Pair<Long, ReloadStage>>(n + 3)
            st.add(startMs to ReloadStage.START)
            for (i in 0 until n) st.add((startMs + per * i + (per * 8) / 10) to ReloadStage.SHELL_INSERT)
            if (wasEmpty) st.add((startMs + per * n + per / 4) to ReloadStage.CHAMBER)
            st.add((startMs + total) to ReloadStage.COMPLETE)
            return ReloadTimeline(ReloadAction.TUBE_SHELLS, startMs, total, wasEmpty, st)
        }
    }
}
