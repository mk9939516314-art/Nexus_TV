package com.nexustv.player

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.nexustv.player.data.settings.AppSettings
import com.nexustv.player.ui.navigation.NexusNavHost
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val initial = MutableStateFlow<AppSettings?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val container = (application as NexusApp).container
        // Keep the system splash until settings are read so the right theme and start screen are used.
        splash.setKeepOnScreenCondition { initial.value == null }
        lifecycleScope.launch { initial.value = container.settings.settings.first() }

        setContent {
            val first by initial.collectAsState()
            val start = first ?: return@setContent
            val live by container.settings.settings.collectAsState(initial = start)
            NexusTheme(live.theme) {
                NexusNavHost(initialSettings = start)
            }
        }
    }
}
