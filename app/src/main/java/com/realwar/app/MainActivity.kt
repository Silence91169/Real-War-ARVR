package com.realwar.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.realwar.app.ui.components.RwBackdrop
import com.realwar.app.ui.screens.ArScreen
import com.realwar.app.ui.screens.ArSoloScreen
import com.realwar.app.ui.screens.ChooseModeScreen
import com.realwar.app.ui.screens.DeviceCheckScreen
import com.realwar.app.ui.screens.LightHomeShell
import com.realwar.app.ui.screens.ManualScreen
import com.realwar.app.ui.screens.NetworkLabScreen
import com.realwar.app.ui.screens.SettingsScreen
import com.realwar.app.ui.screens.SoloGameScreen
import com.realwar.app.ui.theme.RealWarTheme

private sealed interface Screen {
    data object Home : Screen
    data object ChooseMode : Screen
    data class Ar(val gameMode: String = "TEAM_DEATHMATCH", val preferHost: Boolean = true) : Screen
    data object Solo : Screen
    /** Classic offline arena fallback when ARCore / camera is unavailable. */
    data object SoloSim : Screen
    data object NetworkLab : Screen
    data object DeviceCheck : Screen
    data object Manual : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyImmersiveFullscreen()
        val graph = (application as RealWarApplication).graph
        setContent {
            RealWarTheme {
                RealWarNav(graph)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    private fun applyImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun RealWarNav(graph: AppGraph) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    fun goHome() { screen = Screen.Home }
    BackHandler(enabled = screen != Screen.Home && screen != Screen.Solo && screen != Screen.SoloSim && screen != Screen.ChooseMode && screen !is Screen.Ar) { goHome() }

    AnimatedContent(
        targetState = screen,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
        label = "screen",
        modifier = Modifier.fillMaxSize(),
    ) { target ->
        when (target) {
            Screen.Home -> LightHomeShell(
                graph = graph,
                onPlay = { graph.sound.uiTap(); screen = Screen.ChooseMode },
                onGuide = { graph.sound.uiTap(); screen = Screen.Manual },
                onSettings = { graph.sound.uiTap(); screen = Screen.Settings },
                onNetworkLab = { graph.sound.uiTap(); screen = Screen.NetworkLab },
                onDeviceCheck = { graph.sound.uiTap(); screen = Screen.DeviceCheck },
            )
            Screen.ChooseMode -> ChooseModeScreen(
                graph = graph,
                onSolo = { screen = Screen.Solo },
                onArHost = { mode -> screen = Screen.Ar(mode, preferHost = true) },
                onArJoin = { mode -> screen = Screen.Ar(mode, preferHost = false) },
                onBack = { screen = Screen.Home },
            )
            is Screen.Ar -> ArScreen(
                graph = graph,
                initialGameMode = target.gameMode,
                preferHost = target.preferHost,
                onExit = { screen = Screen.ChooseMode },
            )
            Screen.Solo -> ArSoloScreen(
                graph = graph,
                onExit = { screen = Screen.Home },
                onSimFallback = { screen = Screen.SoloSim },
            )
            Screen.SoloSim -> SoloGameScreen(graph, onExit = { screen = Screen.Home })
            Screen.NetworkLab -> RwBackdrop { NetworkLabScreen(graph, onBack = { goHome() }) }
            Screen.DeviceCheck -> RwBackdrop { DeviceCheckScreen(graph, onBack = { goHome() }) }
            Screen.Manual -> RwBackdrop { ManualScreen(graph, onBack = { screen = Screen.Home }) }
            Screen.Settings -> RwBackdrop { SettingsScreen(graph, onBack = { goHome() }) }
        }
    }
}
