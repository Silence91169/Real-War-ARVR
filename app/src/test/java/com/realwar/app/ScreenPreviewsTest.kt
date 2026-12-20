package com.realwar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.realwar.app.ar.ArFoundRoom
import com.realwar.app.ar.ArLinkMode
import com.realwar.app.ar.ArPlayerUi
import com.realwar.app.ar.ArUiState
import com.realwar.app.ui.screens.ArAlignPrompt
import com.realwar.app.ui.screens.ArColorBanner
import com.realwar.core.vision.ShirtColor
import com.realwar.app.ui.screens.ArLobbyHud
import com.realwar.app.ui.screens.LightHomeShell
import com.realwar.app.ui.screens.ProfileSheet
import com.realwar.app.ui.screens.ArSetupGuide
import com.realwar.app.ui.screens.ChooseModeScreen
import com.realwar.app.ui.screens.HostSetupScreen
import com.realwar.app.ui.screens.JoinSetupScreen
import com.realwar.app.ar.ArRoomSession
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders key screens to PNG on the JVM (Robolectric native graphics) so UI changes can be
 * reviewed without a phone. Output: app/build/previews/. The AR camera feed is replaced by a
 * plain dark backdrop.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w792dp-h360dp-land-xhdpi")
class ScreenPreviewsTest {
    @get:Rule val compose = createComposeRule()

    init {
        // Always write the PNGs (no Roborazzi Gradle plugin in this project).
        System.setProperty("roborazzi.test.record", "true")
    }

    private val graph by lazy { AppGraph(ApplicationProvider.getApplicationContext()) }
    private fun out(name: String) = "build/previews/$name.png"

    @Composable
    private fun CameraStandIn(content: @Composable () -> Unit) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF6B6F73), Color(0xFF8D8A84), Color(0xFF5A5650))),
            ),
        ) { content() }
    }

    private fun player(id: Int, name: String, team: Int, host: Boolean, ready: Boolean, self: Boolean) =
        ArPlayerUi(id, name, team, host, alive = true, health = 100, kills = 0, deaths = 0, linked = ready, isSelf = self)

    private fun lobby(name: String, state: ArUiState, link: ArLinkMode, ffa: Boolean = true) {
        compose.setContent {
            CameraStandIn {
                ArLobbyHud(
                    graph, null, state, if (ffa) "FREE_FOR_ALL" else "TEAM_DEATHMATCH", ffa,
                    selectedLink = link, onSelectLink = {}, hostAddress = "", onHostAddress = {},
                    portText = "47800", onPortText = {}, permNote = null,
                    onStartUdp = {}, onStartNearby = {}, onExit = {},
                )
            }
        }
        compose.onRoot().captureRoboImage(out(name))
    }

    @Test fun chooseMode() {
        graph.settings.arGuideSeen = true
        graph.settings.safetyAccepted = true
        compose.setContent { ChooseModeScreen(graph, onSolo = {}, onArHost = {}, onArJoin = {}, onBack = {}) }
        compose.onRoot().captureRoboImage(out("01_choose_mode"))
    }

    @Test fun howToPlayGuide() {
        graph.settings.posterA4 = false
        compose.setContent { CameraStandIn { ArSetupGuide(graph, onClose = {}) } }
        compose.onRoot().captureRoboImage(out("02_guide_step1_how_hits_work"))
        for (i in 2..5) {
            compose.onNodeWithText("Next", ignoreCase = true).performClick()
            compose.waitForIdle()
            val n = listOf("", "", "what_to_wear", "host_join", "play", "medkits_optional")[i]
            compose.onRoot().captureRoboImage(out("02_guide_step${i}_$n"))
        }
    }

    @Test fun lobbyHostTab() = lobby(
        "03_lobby_host_game",
        ArUiState(phase = "ACTIVE", tracking = "TRACKING", calibrated = true),
        ArLinkMode.UDP_HOST,
    )

    @Test fun lobbyJoinTabWithFoundRoom() = lobby(
        "04_lobby_join_game",
        ArUiState(
            phase = "ACTIVE", tracking = "TRACKING", calibrated = true,
            foundRooms = listOf(ArFoundRoom("ACE", "10.7.18.68", "018 068", 1, 8, "LOBBY")),
        ),
        ArLinkMode.UDP_CLIENT,
    )

    @Test fun roomOpenPlayerList() = lobby(
        "05_room_players_ffa",
        ArUiState(
            phase = "ACTIVE", tracking = "TRACKING", calibrated = true, roomActive = true, isHost = true,
            roomSynced = true, roomCode = "018 068", linkedPeers = 0,
            roomPlayers = listOf(
                player(1, "OPERATOR", 0, host = true, ready = true, self = true),
                player(100, "OPERATOR", 1, host = false, ready = false, self = false),
            ),
        ),
        ArLinkMode.UDP_HOST,
    )

    @Test fun roomReadyTeams() = lobby(
        "06_room_players_teams_ready",
        ArUiState(
            phase = "ACTIVE", tracking = "TRACKING", calibrated = true, roomActive = true, isHost = true,
            roomSynced = true, roomCode = "018 068", linkedPeers = 2,
            roomPlayers = listOf(
                player(1, "ACE", 0, host = true, ready = true, self = true),
                player(57, "RAVEN", 1, host = false, ready = true, self = false),
                player(120, "OPERATOR", 0, host = false, ready = true, self = false),
            ),
        ),
        ArLinkMode.UDP_HOST, ffa = false,
    )

    @Test fun alignPrompt() {
        compose.setContent { CameraStandIn { Box(Modifier.fillMaxSize()) { ArAlignPrompt(ArUiState(phase = "ACTIVE", tracking = "TRACKING"), {}, {}) } } }
        compose.onRoot().captureRoboImage(out("00_align_here_no_print"))
    }

    @Test fun homeWithProfileChip() {
        graph.settings.callsign = "ACE"
        graph.settings.region = "North India"
        graph.settings.careerKills = 42
        compose.setContent { LightHomeShell(graph, onPlay = {}, onGuide = {}, onSettings = {}, onNetworkLab = {}, onDeviceCheck = {}) }
        compose.onRoot().captureRoboImage(out("07_home_profile_chip"))
    }

    @Test fun profileSheet() {
        graph.settings.callsign = "ACE"
        graph.settings.region = "North India"
        graph.settings.careerKills = 42
        graph.settings.careerMatches = 9
        graph.settings.careerWins = 3
        compose.setContent { ProfileSheet(graph, onClose = {}) }
        compose.onRoot().captureRoboImage(out("08_profile"))
    }

    @Test fun colorModeRoom() {
        val state = ArUiState(
            phase = "ACTIVE", tracking = "TRACKING", calibrated = false, roomActive = true, isHost = true,
            roomSynced = true, roomCode = "018 068", linkedPeers = 0, localId = 1, colorMode = true,
            playerColors = mapOf(1 to ShirtColor.RED, 57 to ShirtColor.BLUE, 120 to ShirtColor.GREEN, 140 to ShirtColor.YELLOW),
            roomPlayers = listOf(
                player(1, "ACE", 0, host = true, ready = false, self = true),
                player(57, "RAVEN", 1, host = false, ready = false, self = false),
                player(120, "OPERATOR", 0, host = false, ready = false, self = false),
                player(140, "NOVA", 1, host = false, ready = false, self = false),
            ),
        )
        compose.setContent {
            CameraStandIn {
                Box(Modifier.fillMaxSize()) { ArColorBanner(state) }
                ArLobbyHud(
                    graph, null, state, "FREE_FOR_ALL", true,
                    selectedLink = ArLinkMode.UDP_HOST, onSelectLink = {}, hostAddress = "", onHostAddress = {},
                    portText = "47800", onPortText = {}, permNote = null,
                    onStartUdp = {}, onStartNearby = {}, onExit = {},
                )
            }
        }
        compose.onRoot().captureRoboImage(out("09_color_hits_room"))
    }

    @Test fun hostSetupScreen() {
        val session = ArRoomSession(ApplicationProvider.getApplicationContext(), graph)
        compose.setContent { HostSetupScreen(graph, "FREE_FOR_ALL", session, onCreated = {}, onBack = {}) }
        compose.onRoot().captureRoboImage(out("10_host_setup"))
    }

    @Test fun joinSetupScreen() {
        val session = ArRoomSession(ApplicationProvider.getApplicationContext(), graph)
        compose.setContent { JoinSetupScreen(graph, "FREE_FOR_ALL", session, onJoined = {}, onBack = {}) }
        compose.onRoot().captureRoboImage(out("11_join_setup"))
    }
}
