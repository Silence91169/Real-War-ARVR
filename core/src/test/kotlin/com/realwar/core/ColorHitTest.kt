package com.realwar.core

import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.vision.ColorAssignments
import com.realwar.core.vision.ColorHitRule
import com.realwar.core.vision.ColorPlayer
import com.realwar.core.vision.Detection
import com.realwar.core.vision.ShirtColor
import com.realwar.core.vision.ShirtColorClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorHitTest {
    private val aim = NormPoint(0.5f, 0.5f)
    private fun person(l: Float, t: Float, r: Float, b: Float) = Detection(NormRect(l, t, r, b), 0.9f)

    // A (red, id 2), B (blue, id 3), C (green, id 4); shooter is id 1 (yellow). Free for all.
    private fun players(aAlive: Boolean = true) = listOf(
        ColorPlayer(1, 0, true, ShirtColor.YELLOW),
        ColorPlayer(2, 1, aAlive, ShirtColor.RED),
        ColorPlayer(3, 0, true, ShirtColor.BLUE),
        ColorPlayer(4, 1, true, ShirtColor.GREEN),
    )

    private fun resolve(persons: List<Detection>, colors: List<ShirtColor?>, ps: List<ColorPlayer> = players(), ff: Boolean = true, at: NormPoint = aim) =
        ColorHitRule.resolve(persons, colors, at, shooterId = 1, shooterTeam = 0, players = ps, friendlyFire = ff)

    @Test fun shootingThePersonInRedHitsPlayerA() {
        val r = resolve(listOf(person(0.4f, 0.2f, 0.6f, 0.9f)), listOf(ShirtColor.RED))
        assertEquals(2, r.targetId)
        assertFalse(r.headshot)
    }

    @Test fun deadARoamingInFrontOfBNeverDamagesAnyone() {
        // Dead A (red) walks between me and B (blue): A's box is bigger (closer) and both are under the crosshair.
        val a = person(0.35f, 0.1f, 0.65f, 0.95f)
        val b = person(0.45f, 0.3f, 0.55f, 0.6f)
        val r = resolve(listOf(b, a), listOf(ShirtColor.BLUE, ShirtColor.RED), ps = players(aAlive = false))
        assertNull(r.targetId)
        assertEquals("BLOCKED_BY_DEAD_PLAYER", r.reason)
    }

    @Test fun shootingDeadAAloneNeverHitsC() {
        val r = resolve(listOf(person(0.4f, 0.2f, 0.6f, 0.9f)), listOf(ShirtColor.RED), ps = players(aAlive = false))
        assertNull(r.targetId)
    }

    @Test fun playerHiddenBehindAWallCannotBeHit() {
        // B is behind a wall: the detector sees nobody under the crosshair.
        val r = resolve(emptyList(), emptyList())
        assertNull(r.targetId)
        assertEquals("NO_PERSON_UNDER_CROSSHAIR", r.reason)
        // A person who is visible but not under the crosshair is not hit either.
        assertNull(resolve(listOf(person(0.0f, 0.2f, 0.2f, 0.9f)), listOf(ShirtColor.BLUE)).targetId)
    }

    @Test fun unclearOrUnknownColourIsAMiss() {
        assertEquals("COLOR_UNCLEAR", resolve(listOf(person(0.4f, 0.2f, 0.6f, 0.9f)), listOf(null)).reason)
        assertNull(resolve(listOf(person(0.4f, 0.2f, 0.6f, 0.9f)), listOf(ShirtColor.PINK)).targetId)
    }

    @Test fun teammatesAndSelfAreNotHitWithoutFriendlyFire() {
        // B (blue) is on my team (0).
        assertEquals("TEAMMATE", resolve(listOf(person(0.4f, 0.2f, 0.6f, 0.9f)), listOf(ShirtColor.BLUE), ff = false).reason)
        assertEquals("OWN_COLOR", resolve(listOf(person(0.4f, 0.2f, 0.6f, 0.9f)), listOf(ShirtColor.YELLOW)).reason)
    }

    @Test fun aimAtTheTopOfTheBoxIsAHeadshot() {
        val r = resolve(listOf(person(0.4f, 0.45f, 0.6f, 1.0f)), listOf(ShirtColor.GREEN), at = NormPoint(0.5f, 0.5f))
        assertEquals(4, r.targetId)
        assertTrue(r.headshot)
    }

    // --- colour reading -------------------------------------------------------------------

    private fun image(w: Int, h: Int, fill: (Int, Int) -> Int) = IntArray(w * h) { i -> fill(i % w, i / w) }

    @Test fun readsASolidShirtColour() {
        val cases = mapOf(
            0xD32F2F to ShirtColor.RED, 0x1565C0 to ShirtColor.BLUE, 0x2E7D32 to ShirtColor.GREEN,
            0xFBC02D to ShirtColor.YELLOW, 0x6A1B9A to ShirtColor.PURPLE, 0xF06292 to ShirtColor.PINK,
            0x00ACC1 to ShirtColor.CYAN, 0xFF8F00 to ShirtColor.ORANGE,
        )
        for ((rgb, want) in cases) {
            val px = image(40, 40) { _, _ -> rgb }
            assertEquals("rgb ${Integer.toHexString(rgb)}", want, ShirtColorClassifier.classify(40, 40, NormRect(0f, 0f, 1f, 1f), { x, y -> px[y * 40 + x] }))
        }
    }

    @Test fun greyWhiteBlackAndSkinAreNeverAPlayerColour() {
        for (rgb in listOf(0x808080, 0xF5F5F5, 0x111111, 0xC68E6E, 0xE0AC90, 0x8D5524)) {
            val px = image(30, 30) { _, _ -> rgb }
            assertNull("rgb ${Integer.toHexString(rgb)}", ShirtColorClassifier.classify(30, 30, NormRect(0f, 0f, 1f, 1f), { x, y -> px[y * 30 + x] }))
        }
    }

    @Test fun torsoColourWinsOverBackgroundAndHalfAndHalfIsUnclear() {
        // Person box spans the whole image; blue shirt in the torso area, grey wall elsewhere.
        val w = 60; val h = 100
        val box = NormRect(0f, 0f, 1f, 1f)
        val torso = ShirtColorClassifier.torsoRegion(box)
        val px = image(w, h) { x, y ->
            if (torso.contains(x / w.toFloat(), y / h.toFloat())) 0x1E63E9 else 0x9E9E9E
        }
        assertEquals(ShirtColor.BLUE, ShirtColorClassifier.classify(w, h, torso, { x, y -> px[y * w + x] }))
        val split = image(w, h) { x, _ -> if (x < w / 2) 0xD32F2F else 0x1565C0 }
        assertNull(ShirtColorClassifier.classify(w, h, NormRect(0f, 0f, 1f, 1f), { x, y -> split[y * w + x] }))
    }

    // --- colour assignment -----------------------------------------------------------------

    @Test fun everyPlayerGetsAUniqueColourAndRequestsAreHonouredWhenFree() {
        val a = ColorAssignments.assign(listOf(1, 2, 3), emptyMap())
        assertEquals(3, a.values.toSet().size)
        val b = ColorAssignments.assign(listOf(1, 2, 3), a, requested = mapOf(3 to ShirtColor.PINK))
        assertEquals(ShirtColor.PINK, b[3])
        // Taken colour request is refused; player keeps their colour.
        val c = ColorAssignments.assign(listOf(1, 2, 3), b, requested = mapOf(2 to b.getValue(1)))
        assertEquals(b[2], c[2])
        assertEquals(3, c.values.toSet().size)
        // 8 players, 8 colours.
        assertEquals(8, ColorAssignments.assign((1..8).toList(), emptyMap()).values.toSet().size)
    }

    @Test fun nextFreeSkipsColoursOthersWear() {
        assertEquals(ShirtColor.GREEN, ColorAssignments.nextFree(ShirtColor.RED, setOf(ShirtColor.BLUE)))
        assertEquals(ShirtColor.RED, ColorAssignments.nextFree(ShirtColor.ORANGE, emptySet()))
    }
}
