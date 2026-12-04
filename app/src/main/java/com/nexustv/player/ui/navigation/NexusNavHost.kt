package com.nexustv.player.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexustv.player.data.settings.AppSettings
import com.nexustv.player.domain.model.StartupScreen
import com.nexustv.player.ui.channels.ChannelsScreen
import com.nexustv.player.ui.guide.GuideScreen
import com.nexustv.player.ui.home.HomeScreen
import com.nexustv.player.ui.mylist.MyListScreen
import com.nexustv.player.ui.player.PlayerScreen
import com.nexustv.player.ui.settings.SettingsScreen
import com.nexustv.player.ui.sources.SourcesScreen
import com.nexustv.player.ui.components.NexusMark
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val CHANNELS = "channels?category={category}&country={country}&search={search}"
    const val PLAYER = "player/{key}?ctx={ctx}"
    const val GUIDE = "guide"
    const val MYLIST = "mylist"
    const val SOURCES = "sources"
    const val SETTINGS = "settings"

    fun channels(category: String? = null, country: String? = null, search: Boolean = false): String {
        val params = buildList {
            if (category != null) add("category=" + Uri.encode(category))
            if (country != null) add("country=" + Uri.encode(country))
            if (search) add("search=true")
        }
        return if (params.isEmpty()) "channels" else "channels?" + params.joinToString("&")
    }

    fun player(key: String, ctx: String): String = "player/${Uri.encode(key)}?ctx=${Uri.encode(ctx)}"
}

private data class Tab(val route: String, val base: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.HOME, "home", "Home", Icons.Rounded.Home),
    Tab(Routes.channels(), "channels", "Live", Icons.Rounded.LiveTv),
    Tab(Routes.GUIDE, "guide", "Guide", Icons.Rounded.CalendarMonth),
    Tab(Routes.MYLIST, "mylist", "My List", Icons.Rounded.Favorite),
    Tab(Routes.SOURCES, "sources", "Sources", Icons.Rounded.Tune),
)

@Composable
fun NexusNavHost(initialSettings: AppSettings) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route.orEmpty()
    val showBar = !route.startsWith("player") && route.isNotEmpty()
    var introDone by rememberSaveable { mutableStateOf(false) }
    var startupHandled by rememberSaveable { mutableStateOf(false) }

    val start = when (initialSettings.startup) {
        StartupScreen.CHANNELS -> Routes.CHANNELS
        else -> Routes.HOME
    }

    val play: (String, String) -> Unit = { key, ctx -> nav.navigate(Routes.player(key, ctx)) { launchSingleTop = true } }

    LaunchedEffect(Unit) {
        if (!startupHandled) {
            startupHandled = true
            val last = initialSettings.lastWatchedKey
            if (initialSettings.startup == StartupScreen.LAST_CHANNEL && last != null) play(last, "recent")
        }
    }

    Box(Modifier.fillMaxSize().background(NexusTheme.colors.background)) {
        NavHost(
            navController = nav,
            startDestination = start,
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onPlay = play,
                    onBrowse = { cat, country -> nav.navigateTab(Routes.channels(cat, country)) },
                    onSearch = { nav.navigateTab(Routes.channels(search = true)) },
                    onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                    onSources = { nav.navigateTab(Routes.SOURCES) },
                    onMyList = { nav.navigateTab(Routes.MYLIST) },
                )
            }
            composable(
                Routes.CHANNELS,
                arguments = listOf(
                    navArgument("category") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("country") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("search") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                ChannelsScreen(focusSearch = entry.arguments?.getBoolean("search") == true, onPlay = play)
            }
            composable(
                Routes.PLAYER,
                arguments = listOf(
                    navArgument("key") { type = NavType.StringType },
                    navArgument("ctx") { type = NavType.StringType; defaultValue = "all" },
                ),
                enterTransition = { slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(220)) },
                popExitTransition = { slideOutVertically(tween(220)) { it / 6 } + fadeOut(tween(180)) },
            ) {
                PlayerScreen(onBack = { if (!nav.popBackStack()) nav.navigate(Routes.HOME) })
            }
            composable(Routes.GUIDE) { GuideScreen(onPlay = play) }
            composable(Routes.MYLIST) { MyListScreen(onPlay = play, onBrowse = { nav.navigateTab(Routes.channels()) }) }
            composable(Routes.SOURCES) { SourcesScreen() }
            composable(Routes.SETTINGS) { SettingsScreen(onSources = { nav.navigateTab(Routes.SOURCES) }) }
        }

        AnimatedVisibility(
            visible = showBar,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            GlassBottomBar(route) { tab -> nav.navigateTab(tab.route) }
        }

        if (!introDone) BrandIntro { introDone = true }
    }
}

private fun NavHostController.navigateTab(route: String) {
    // Filtered/search channel links always open fresh; plain tabs keep their scroll/filter state.
    val fresh = route.startsWith("channels?")
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = !fresh }
        launchSingleTop = !fresh
        restoreState = !fresh
    }
}

@Composable
private fun GlassBottomBar(route: String, onSelect: (Tab) -> Unit) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(66.dp)
            .clip(shape)
            .background(c.surfaceRaised.copy(alpha = 0.92f))
            .background(c.glassBrush)
            .border(1.dp, c.glassBorder, shape)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TABS.forEach { tab ->
            val selected = route.substringBefore('?').substringBefore('/') == tab.base
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(tab) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(width = 48.dp, height = 30.dp)
                        .clip(RoundedCornerShape(50))
                        .then(if (selected) Modifier.background(c.accentBrush) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(tab.icon, tab.label, Modifier.size(21.dp), tint = if (selected) Color.White else c.textMuted)
                }
                Spacer(Modifier.height(3.dp))
                Text(tab.label, style = MaterialTheme.typography.labelSmall, color = if (selected) c.textPrimary else c.textMuted)
            }
        }
    }
}

@Composable
private fun BrandIntro(onDone: () -> Unit) {
    val c = NexusTheme.colors
    val scale = remember { Animatable(0.7f) }
    val alpha = remember { Animatable(1f) }
    val textAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { scale.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        textAlpha.animateTo(1f, tween(500, delayMillis = 200))
        delay(450)
        alpha.animateTo(0f, tween(350))
        onDone()
    }
    Box(Modifier.fillMaxSize().alpha(alpha.value).background(c.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            NexusMark(96.dp, Modifier.scale(scale.value))
            Spacer(Modifier.height(18.dp))
            Text("NEXUS TV", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, modifier = Modifier.alpha(textAlpha.value))
            Text("Every Indian channel. One place.", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.alpha(textAlpha.value))
        }
    }
}
