package com.realwar.app

import com.realwar.app.ar.ArGameRulesUi
import com.realwar.app.ar.ArGameSnapshot
import com.realwar.app.ar.ArPlayerUi
import com.realwar.app.ar.ArPickupUi
import com.realwar.app.data.Weapons
import com.realwar.core.net.ControlPacket
import com.realwar.core.net.WireCodec
import com.realwar.core.game.GamePhase
import com.realwar.core.telemetry.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArModelsTest {
    @Test fun compactGameStateRoundTripsThroughJsonForAllPlayers() {
        val snap = ArGameSnapshot(
            phase = GamePhase.PLAYING, elapsedMs = 42_500, remainingMs = 257_500,
            winnerTeam = null, winnerPlayerId = null, matchSequence = 2,
            rules = ArGameRulesUi(mode = "TEAM_DEATHMATCH", health = 100, damagePerHit = 34, fireCooldownMs = 450, respawnDelayMs = 3000, matchDurationMs = 300_000, killsToWin = 25, friendlyFire = false),
            teamScores = mapOf(0 to 7, 1 to 5),
            players = listOf(
                ArPlayerUi(1, "ARYAN", 0, true, true, 66, 4, 1, true, false),
                ArPlayerUi(2, "DEV", 1, false, false, 0, 2, 2, true, false),
                ArPlayerUi(3, "KAI", 0, false, true, 100, 3, 2, true, false),
                ArPlayerUi(4, "RO", 1, false, true, 32, 3, 3, true, false),
            ),
        )
        val json = MiniJson.stringify(snap.toCompactMap())
        // Must stay comfortably below the 4096-byte UDP receive buffer even for 8 players.
        assert(json.length < 1500) { "compact game_state too large: ${json.length}" }
        val parsed = ArGameSnapshot.fromCompactMap(MiniJson.parseObject(json), selfId = 2, hostId = 1)
        assertNotNull(parsed)
        parsed!!
        assertEquals(GamePhase.PLAYING, parsed.phase)
        assertEquals(42_500L, parsed.elapsedMs)
        assertEquals(257_500L, parsed.remainingMs)
        assertEquals(2, parsed.matchSequence)
        assertEquals(mapOf(0 to 7, 1 to 5), parsed.teamScores)
        assertEquals(450L, parsed.rules.fireCooldownMs)
        assertEquals(25, parsed.rules.killsToWin)
        assertEquals(4, parsed.players.size)
        val dev = parsed.players.first { it.id == 2 }
        assertEquals("DEV", dev.name)
        assertEquals(1, dev.team)
        assertEquals(false, dev.alive)
        assertEquals(0, dev.health)
        assertEquals(true, dev.isSelf)
        assertEquals(true, parsed.players.first { it.id == 1 }.isHost)
        assertEquals(false, parsed.players.first { it.id == 1 }.isSelf)
    }

    @Test fun compactGameStateCarriesPerPlayerLoadoutAndFallsBackForLegacyMaps() {
        val snap = ArGameSnapshot(
            phase = GamePhase.PLAYING, elapsedMs = 1_000, remainingMs = 299_000,
            winnerTeam = null, winnerPlayerId = null, matchSequence = 1,
            rules = ArGameRulesUi(mode = "TEAM_DEATHMATCH", damagePerHit = 34, fireCooldownMs = 450),
            teamScores = mapOf(0 to 0, 1 to 0),
            players = listOf(
                ArPlayerUi(1, "HOST", 0, true, true, 100, 0, 0, true, true, weaponId = 1, damagePerHit = 50, fireCooldownMs = 900),
                ArPlayerUi(2, "HORNET", 1, false, true, 100, 0, 0, false, false, weaponId = 2, damagePerHit = 22, fireCooldownMs = 280),
            ),
        )
        val json = MiniJson.stringify(snap.toCompactMap())
        assert(json.length < 1000) { "loadout compact map unexpectedly large: ${json.length}" }
        val parsed = ArGameSnapshot.fromCompactMap(MiniJson.parseObject(json), selfId = 2, hostId = 1)!!
        val host = parsed.players.first { it.id == 1 }
        val hornet = parsed.players.first { it.id == 2 }
        assertEquals(1, host.weaponId); assertEquals(50, host.damagePerHit); assertEquals(900L, host.fireCooldownMs)
        assertEquals(2, hornet.weaponId); assertEquals(22, hornet.damagePerHit); assertEquals(280L, hornet.fireCooldownMs)

        // Legacy game_state maps without the loadout keys fall back to the match-wide rules values.
        val legacy = MiniJson.parseObject(json).toMutableMap().also { m ->
            val players = (m["p"] as List<*>).map { raw ->
                (raw as Map<*, *>).entries.associate { it.key.toString() to it.value }.toMutableMap().also { pm ->
                    pm.remove("w"); pm.remove("dmg"); pm.remove("cd")
                }
            }
            m["p"] = players
        }
        val back = ArGameSnapshot.fromCompactMap(legacy, selfId = 2, hostId = 1)!!
        assertEquals(34, back.players.first { it.id == 1 }.damagePerHit)
        assertEquals(450L, back.players.first { it.id == 1 }.fireCooldownMs)
        assertEquals(0, back.players.first { it.id == 1 }.weaponId)
    }

    @Test fun weaponsIndexMatchesArmoryOrderAndFallsBackToMk17() {
        assertEquals(0, com.realwar.app.data.Weapons.indexOf("mk17"))
        assertEquals(1, com.realwar.app.data.Weapons.indexOf("raptor"))
        assertEquals(2, com.realwar.app.data.Weapons.indexOf("hornet"))
        assertEquals(0, com.realwar.app.data.Weapons.indexOf("unknown"))
        assertEquals("raptor", com.realwar.app.data.Weapons.byIndex(1).id)
        assertEquals("mk17", com.realwar.app.data.Weapons.byIndex(99).id)
    }

    @Test fun eightPlayerEndedSnapshotFitsUdpBuffer() {
        val players = (1..8).map { i -> ArPlayerUi(i, "OPERATOR$i", i % 2, i == 1, i != 3, (i * 13) % 101, i, i / 2, true, i == 1) }
        val snap = ArGameSnapshot(
            GamePhase.ENDED, 300_000, 0, 0, null, 1,
            ArGameRulesUi(), mapOf(0 to 25, 1 to 21), players,
        )
        val json = MiniJson.stringify(snap.toCompactMap())
        assert(json.length < 2000) { "8-player game_state too large: ${json.length}" }
        val back = ArGameSnapshot.fromCompactMap(MiniJson.parseObject(json), 1, 1)!!
        assertEquals(GamePhase.ENDED, back.phase)
        assertEquals(0, back.winnerTeam)
        assertEquals(8, back.players.size)
    }

    @Test fun compactGameStateCarriesAmmoAndReloadAndLegacyFallback() {
        val snap = ArGameSnapshot(
            GamePhase.PLAYING, 5_000, 295_000, null, null, 1,
            ArGameRulesUi(mode = "FREE_FOR_ALL", damagePerHit = 34, fireCooldownMs = 450),
            emptyMap(),
            listOf(
                ArPlayerUi(
                    1, "HOST", 0, true, true, 100, 0, 0, true, true,
                    weaponId = 1, damagePerHit = 50, fireCooldownMs = 900, reloadMs = 1800,
                    magSize = 8, ammoLeft = 0,
                    reloadStartHostNs = 1_000_000_000_000L, reloadEndHostNs = 1_001_800_000_000L,
                ),
                ArPlayerUi(
                    2, "MATE", 1, false, true, 100, 0, 0, true, false,
                    weaponId = 2, damagePerHit = 22, fireCooldownMs = 280, reloadMs = 1200,
                    magSize = 24, ammoLeft = 17,
                ),
            ),
        )
        val json = MiniJson.stringify(snap.toCompactMap())
        assertTrue("ammo keys must not bloat the compact map", json.length < 1000)
        val back = ArGameSnapshot.fromCompactMap(MiniJson.parseObject(json), selfId = 1, hostId = 1)!!
        val host = back.players.first { it.id == 1 }
        assertEquals(8, host.magSize)
        assertEquals(0, host.ammoLeft)
        assertEquals(1800L, host.reloadMs)
        assertEquals(1_000_000_000_000L, host.reloadStartHostNs)
        assertEquals(1_001_800_000_000L, host.reloadEndHostNs)
        val mate = back.players.first { it.id == 2 }
        assertEquals(24, mate.magSize)
        assertEquals(17, mate.ammoLeft)
        assertEquals(1200L, mate.reloadMs)
        assertEquals(0L, mate.reloadEndHostNs)
        assertEquals(0L, mate.reloadStartHostNs)

        // Legacy game_state maps without ammo keys decode as unlimited (magSize 0), never broken.
        val legacy = MiniJson.parseObject(json).toMutableMap().also { m ->
            m["p"] = (m["p"] as List<*>).map { raw ->
                (raw as Map<*, *>).entries.associate { it.key.toString() to it.value }.toMutableMap().also {
                    it.remove("mg"); it.remove("am"); it.remove("re")
                }
            }
        }
        val old = ArGameSnapshot.fromCompactMap(legacy, selfId = 1, hostId = 1)!!
        assertTrue(old.players.all { it.magSize == 0 && it.ammoLeft == 0 && it.reloadEndHostNs == 0L && it.reloadStartHostNs == 0L })
    }

    @Test fun worstCaseEightPlayerAmmoSnapshotFitsOneUdpControlPacket() {
        val farFuture = 1_797_617_999_000_000_000L
        val players = (1..8).map { i ->
            ArPlayerUi(
                i, "OPERATOR" + "X".repeat(8), i % 2, i == 1, true, 100, 24, 23, true, i == 1,
                weaponId = 1, damagePerHit = 50, fireCooldownMs = 900, reloadMs = 1800,
                magSize = 8, ammoLeft = 0, reloadStartHostNs = farFuture - 1_800_000_000L, reloadEndHostNs = farFuture,
                reserveAmmo = 999,
            )
        }
        val pickups = (1..4).map { ArPickupUi(it, it % 2, -12.34f, 18.76f, it % 2 == 0) }
        val snap = ArGameSnapshot(
            GamePhase.PLAYING, 300_000, 0, 0, null, 9, ArGameRulesUi(mode = "TEAM_DEATHMATCH", pickupsEnabled = true),
            mapOf(0 to 25, 1 to 21), players, pickups,
        )
        val wire = WireCodec.encode(ControlPacket(1, "game_state", mapOf("s" to snap.toCompactMap())))
        assertTrue("worst-case 8-player ammo game_state is ${wire.size} bytes (max ${WireCodec.MAX_PACKET_BYTES})", wire.size <= WireCodec.MAX_PACKET_BYTES)
        val decoded = WireCodec.decode(wire) as ControlPacket
        val sMap = (decoded.data["s"] as Map<*, *>).entries.associate { it.key.toString() to it.value }
        val back = ArGameSnapshot.fromCompactMap(sMap, selfId = 1, hostId = 1)!!
        assertEquals(8, back.players.size)
        assertTrue(back.players.all { it.magSize == 8 && it.ammoLeft == 0 && it.reloadStartHostNs == farFuture - 1_800_000_000L && it.reloadEndHostNs == farFuture })
    }

    @Test fun pickupsReserveAndEndOfMatchStatsRoundTrip() {
        val players = (1..8).map { i ->
            ArPlayerUi(
                i, "OPERATOR" + "X".repeat(8), i % 2, i == 1, true, 100, 24, 23, true, i == 1,
                weaponId = 2, magSize = 24, ammoLeft = 3, reserveAmmo = 48,
                shotsFired = 9999, shotsHit = 4321, damageDealt = 99999, damageTaken = 99999,
                medkitsUsed = 99, ammoPacksUsed = 99, bestStreak = 99, headshots = 999,
            )
        }
        val pickups = listOf(ArPickupUi(1, 0, -2.4f, 3.0f, true), ArPickupUi(2, 1, 2.4f, 3.0f, false))
        val live = ArGameSnapshot(GamePhase.PLAYING, 1, 2, null, null, 1, ArGameRulesUi(pickupsEnabled = true), emptyMap(), players, pickups)
        val liveBack = ArGameSnapshot.fromCompactMap(MiniJson.parseObject(MiniJson.stringify(live.toCompactMap())), 1, 1)!!
        val pkWire = WireCodec.encode(ControlPacket(1, "pickups", live.pickupsToWire()))
        val pkDecoded = WireCodec.decode(pkWire) as ControlPacket
        assertEquals(pickups, ArGameSnapshot.pickupsFromWire(pkDecoded.data))
        assertTrue(liveBack.rules.pickupsEnabled)
        assertTrue(liveBack.players.all { it.reserveAmmo == 48 && it.ammoLeft == 3 })

        val ended = live.copy(phase = GamePhase.ENDED)
        val wire = WireCodec.encode(ControlPacket(1, "game_state", mapOf("s" to ended.toCompactMap())))
        assertTrue("worst-case ENDED stats game_state is ${wire.size} bytes", wire.size <= WireCodec.MAX_PACKET_BYTES)
        val decoded = WireCodec.decode(wire) as ControlPacket
        val sMap = (decoded.data["s"] as Map<*, *>).entries.associate { it.key.toString() to it.value }
        val back = ArGameSnapshot.fromCompactMap(sMap, 1, 1)!!
        val p = back.players.first()
        assertEquals(99999, p.damageDealt)
        assertEquals(99, p.medkitsUsed)
        assertEquals(99, p.bestStreak)
        assertEquals(999, p.headshots)
        assertEquals(43, p.accuracyPct)
    }

    @Test fun weaponMetaCarriesGunMotionBaselines() {
        val mk = Weapons.byId("mk17")
        val raptor = Weapons.byId("raptor")
        val hornet = Weapons.byId("hornet")
        assertEquals(150L, mk.aimMs)
        assertEquals(200L, raptor.aimMs)
        assertEquals(110L, hornet.aimMs)
        // Every gun is hold-to-fire (keeps firing at its own rate while FIRE is held).
        assertTrue(Weapons.all.all { it.autoFire })
        // The default rifle fires like a full-auto M4: about 750 rounds per minute.
        assertEquals(80L, Weapons.byId("ar556").cooldownMs)
        assertEquals(1.00f, mk.recoilScale, 0.001f)
        assertEquals(1.20f, raptor.recoilScale, 0.001f)
        assertEquals(0.60f, hornet.recoilScale, 0.001f)
        assertEquals(0.22f, mk.adsZoomAdd, 0.001f)
        assertEquals(0.80f, raptor.adsZoomAdd, 0.001f)
        assertEquals(0.28f, hornet.adsZoomAdd, 0.001f)
    }
}
