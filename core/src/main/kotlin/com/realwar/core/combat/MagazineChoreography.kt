package com.realwar.core.combat

/**
 * Cosmetic magazine motion for viewmodels whose model has a separate "magazine" node. Driven by the
 * same reload progress (0..1) as the whole-gun choreography and keyed to the [ReloadTimeline]
 * stage fractions, so the magazine leaves the gun when MAG_OUT plays and seats exactly when MAG_IN
 * plays. Purely visual: ammo is still committed by the state machine / host.
 */
object MagazineChoreography {
    data class Pose(
        /** 0 = seated, 1 = fully withdrawn (the view scales this by the model's drop distance). */
        val drop: Float,
        /** False while the old magazine is gone and the new one is not yet in hand. */
        val visible: Boolean,
    )

    private val SEATED = Pose(0f, true)

    fun pose(action: ReloadAction, progress: Float): Pose {
        if (action == ReloadAction.TUBE_SHELLS || action == ReloadAction.REVOLVER_CYLINDER) return SEATED
        if (!(progress > 0f && progress < 1f)) return SEATED
        val f = ReloadTimeline.fractions(action, wasEmpty = false)
        val out = f.first { it.second == ReloadStage.MAG_OUT }.first
        val inn = f.first { it.second == ReloadStage.MAG_IN }.first
        val outStart = (out - 0.02f).coerceAtLeast(0f)
        val outEnd = out + 0.10f
        val inStart = (inn - 0.14f).coerceAtLeast(outEnd + 0.02f)
        val p = progress
        return when {
            p < outStart -> SEATED
            // Released: falls out, accelerating.
            p < outEnd -> { val t = (p - outStart) / (outEnd - outStart); Pose(t * t, true) }
            // Old magazine gone, new one being fetched.
            p < inStart -> Pose(1f, false)
            // New magazine pushed up, decelerating, seated at MAG_IN.
            p < inn -> { val t = (p - inStart) / (inn - inStart); val e = 1f - (1f - t) * (1f - t); Pose(1f - e, true) }
            else -> SEATED
        }
    }
}
