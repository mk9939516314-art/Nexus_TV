package com.nexustv.player.tv.ui

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.nexustv.player.tv.AspectFit
import com.nexustv.player.tv.Panel
import com.nexustv.player.tv.Screen
import com.nexustv.player.tv.TvViewModel
import com.nexustv.player.tv.UiStyle

/** Design canvas: every screen is laid out on 960×540 and scaled to the TV, from 15" to 85". */
private const val DESIGN_W = 960f

@Composable
fun TvRoot(vm: TvViewModel) {
    val st by vm.ui.collectAsState()
    val sig by vm.tuner.state.collectAsState()
    val player by vm.tuner.player.collectAsState()

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val scale = constraints.maxWidth / DESIGN_W
        CompositionLocalProvider(
            LocalDensity provides Density(scale, 1f),
            LocalReducedMotion provides st.settings.reducedMotion,
            LocalUiStyle provides st.settings.style,
        ) {
            SideEffect { LocalReducedMotionValue.reduced = st.settings.reducedMotion }
            Box(Modifier.fillMaxSize()) {
                val mini = st.screen == Screen.LIVE && st.panel in MINI_PANELS
                val fullscreenBg = st.screen == Screen.LIVE && st.panel in MINI_PANELS
                if (fullscreenBg) AuroraBackground(intensity = if (st.settings.style == UiStyle.AURORA) 1f else 0.75f)

                // Video plane
                if (st.screen == Screen.LIVE) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val fullW = maxWidth
                        val fullH = maxHeight
                        val d = if (st.settings.reducedMotion) 0 else 320
                        val x by animateDpAsState(if (mini) fullW - MINI_W - 24.dp else 0.dp, tween(d), label = "vx")
                        val y by animateDpAsState(if (mini) 22.dp else 0.dp, tween(d), label = "vy")
                        val w by animateDpAsState(if (mini) MINI_W else fullW, tween(d), label = "vw")
                        val h by animateDpAsState(if (mini) MINI_H else fullH, tween(d), label = "vh")
                        Box(Modifier.offset(x, y).size(w, h).background(Color.Black)) {
                            VideoSurface(player, st.settings.aspect)
                            SignalStatus(st, sig)
                        }
                        if (mini) MiniBezel(Modifier.offset(x, y))
                    }
                }

                Crossfade(st.screen, label = "screen") { screen ->
                    when (screen) {
                        Screen.BOOT -> BootScreen()
                        Screen.SCAN -> ScanScreen(st)
                        Screen.LIVE -> Box(Modifier.fillMaxSize()) {
                            LiveOverlays(st, sig)
                            AnimatedVisibility(st.panel == Panel.LIST, enter = slideInHorizontally { -it / 3 } + fadeIn(), exit = slideOutHorizontally { -it / 3 } + fadeOut()) {
                                Box(Modifier.fillMaxSize()) { FullDim(0.5f); ChannelListPanel(st) }
                            }
                            AnimatedVisibility(st.panel == Panel.OPTIONS, enter = slideInHorizontally { it / 3 } + fadeIn(), exit = slideOutHorizontally { it / 3 } + fadeOut()) {
                                Box(Modifier.fillMaxSize()) { OptionsPanel(st) }
                            }
                            AnimatedVisibility(st.panel == Panel.MENU, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.fillMaxSize()) { MenuPanel(st) } }
                            AnimatedVisibility(st.panel == Panel.GUIDE, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.fillMaxSize()) { GuidePanel(st) } }
                            AnimatedVisibility(st.panel == Panel.SEARCH, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.fillMaxSize()) { SearchPanel(st) } }
                            AnimatedVisibility(st.panel == Panel.SETTINGS, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.fillMaxSize()) { SettingsPanel(st) } }
                            AnimatedVisibility(st.panel == Panel.SIGNAL, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.fillMaxSize()) { SignalPanel(st, sig) } }
                            if (st.panel == Panel.EXIT) Box(Modifier.fillMaxSize()) { ExitDialog(st) }
                            if (st.panel == Panel.PIN) Box(Modifier.fillMaxSize()) { PinDialog(st) }
                            if (st.panel == Panel.STANDBY) Box(Modifier.fillMaxSize()) { Standby(st) }
                        }
                    }
                }
                Toast(st)
                ReminderPopup(st)
            }
        }
    }
}

private val MINI_PANELS = setOf(Panel.MENU, Panel.GUIDE, Panel.SEARCH, Panel.SETTINGS, Panel.SIGNAL)

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: androidx.media3.exoplayer.ExoPlayer?, aspect: AspectFit) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(false)
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
        },
        update = { v ->
            if (v.player !== player) v.player = player
            v.resizeMode = when (aspect) {
                AspectFit.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                AspectFit.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                AspectFit.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Suppress("unused")
private val unusedAlign = Alignment.Center
