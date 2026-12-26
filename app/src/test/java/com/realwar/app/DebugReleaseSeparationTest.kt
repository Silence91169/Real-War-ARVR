package com.realwar.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The combat test range lives only in the debug source set (the release APK check runs in CI). */
class DebugReleaseSeparationTest {
    private fun module(): File = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }

    @Test fun combatRangeOnlyInDebugSourceSet() {
        val m = module()
        assertFalse(File(m, "src/main/AndroidManifest.xml").readText().contains("CombatRangeActivity"))
        val mainHits = File(m, "src/main").walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains("CombatRangeActivity") }.toList()
        assertTrue("main source references the debug range: $mainHits", mainHits.isEmpty())
        assertTrue(File(m, "src/debug/AndroidManifest.xml").readText().contains("CombatRangeActivity"))
    }

    @Test fun legacyLaserSoundIsGone() {
        val raw = File(module(), "src/main/res/raw")
        assertFalse(raw.listFiles()!!.any { it.nameWithoutExtension == "laser_shot" })
    }
}
