package com.nexustv.player.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.nexustv.player.domain.model.AspectMode
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.domain.model.StreamStatus
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.findActivity
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.ChannelListItem
import com.nexustv.player.ui.components.ChannelLogo
import com.nexustv.player.ui.components.CircleIconButton
import com.nexustv.player.ui.components.GhostButton
import com.nexustv.player.ui.components.GradientButton
import com.nexustv.player.ui.components.InfoPill
import com.nexustv.player.ui.components.LiveBadge
import com.nexustv.player.ui.components.StatusDot
import com.nexustv.player.ui.components.statusText
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as android.app.Application
    val vm = nexusViewModel { c, s -> PlayerViewModel(app, c, s) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    val activity = remember(context) { context.findActivity() }
    val view = LocalView.current

    var fullscreen by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(ui.startFullscreen, player) {
        if (fullscreen == null && player != null) fullscreen = ui.startFullscreen
    }
    val isFullscreen = fullscreen == true

    var showTracks by remember { mutableStateOf(false) }
    var showStreams by remember { mutableStateOf(false) }

    // Orientation + system bars follow the fullscreen state.
    DisposableEffect(isFullscreen, activity) {
        val window = activity?.window
        if (activity != null && window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (isFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
                val lp = w.attributes
                lp.screenBrightness = -1f
                w.attributes = lp
            }
        }
    }

    // Keep the screen awake while video plays (if enabled in settings).
    DisposableEffect(ui.isPlaying, ui.keepScreenOn) {
        view.keepScreenOn = ui.isPlaying && ui.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    // Pause in background, resume at the live edge when returning.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> vm.onBackground()
                Lifecycle.Event.ON_START -> vm.onForeground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    BackHandler {
        if (isFullscreen) fullscreen = false else onBack()
    }

    Box(Modifier.fillMaxSize().background(if (isFullscreen) Color.Black else c.background)) {
        if (isFullscreen) {
            VideoSurface(
                ui = ui, player = player, vm = vm, fullscreen = true,
                onBack = { fullscreen = false }, onToggleFullscreen = { fullscreen = false },
                onTracks = { showTracks = true }, onStreams = { showStreams = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Color.Black).statusBarsPadding()) {
                    VideoSurface(
                        ui = ui, player = player, vm = vm, fullscreen = false,
                        onBack = onBack, onToggleFullscreen = { fullscreen = true },
                        onTracks = { showTracks = true }, onStreams = { showStreams = true },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                    )
                }
                PortraitDetails(ui, vm, onStreams = { showStreams = true }, onTracks = { showTracks = true }, onFullscreen = { fullscreen = true })
            }
        }
    }

    if (showTracks) TracksSheet(ui.tracks, vm, onDismiss = { showTracks = false })
    if (showStreams) StreamsSheet(ui, vm, onDismiss = { showStreams = false })
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(
    ui: PlayerUiState,
    player: androidx.media3.exoplayer.ExoPlayer?,
    vm: PlayerViewModel,
    fullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onTracks: () -> Unit,
    onStreams: () -> Unit,
    modifier: Modifier,
) {
    val c = NexusTheme.colors
    val context = LocalContext.current
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var gesture by remember { mutableStateOf<GestureIndicator?>(null) }
    var seekFlash by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(controlsVisible, interaction, ui.isPlaying) {
        if (controlsVisible && ui.isPlaying) {
            delay(3_500)
            controlsVisible = false
        }
    }
    LaunchedEffect(seekFlash) { if (seekFlash != null) { delay(700); seekFlash = null } }
    LaunchedEffect(gesture) { if (gesture != null) { delay(900); gesture = null } }

    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeLevel by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume) }
    var brightnessLevel by remember { mutableFloatStateOf(currentBrightness(context.findActivity())) }

    val resize = when (ui.aspect) {
        AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        AspectMode.FILL, AspectMode.RATIO_16_9, AspectMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }
    val forcedRatio = when (ui.aspect) {
        AspectMode.RATIO_16_9 -> 16f / 9f
        AspectMode.RATIO_4_3 -> 4f / 3f
        else -> null
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setKeepContentOnPlayerReset(true)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            update = { pv ->
                if (pv.player !== player) pv.player = player
                pv.resizeMode = resize
            },
            onRelease = { pv -> pv.player = null },
            modifier = if (forcedRatio != null) Modifier.aspectRatio(forcedRatio) else Modifier.fillMaxSize(),
        )

        // Gesture layer: tap toggles controls, double-tap seeks (when the stream allows it),
        // vertical swipes adjust brightness (left) and volume (right) in fullscreen.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(ui.isSeekable) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible; interaction++ },
                        onDoubleTap = { offset ->
                            val forward = offset.x > size.width / 2
                            seekFlash = if (vm.seekBy(if (forward) 10_000 else -10_000)) {
                                if (forward) "+10 s" else "−10 s"
                            } else "Live broadcast — seeking not available"
                        },
                    )
                }
                .pointerInput(fullscreen) {
                    if (!fullscreen) return@pointerInput
                    var leftSide = false
                    detectVerticalDragGestures(
                        onDragStart = { o -> leftSide = o.x < size.width / 2 },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            val delta = -dy / size.height * 1.3f
                            if (leftSide) {
                                brightnessLevel = (brightnessLevel + delta).coerceIn(0.02f, 1f)
                                context.findActivity()?.window?.let { w ->
                                    val lp = w.attributes
                                    lp.screenBrightness = brightnessLevel
                                    w.attributes = lp
                                }
                                gesture = GestureIndicator(Icons.Rounded.BrightnessMedium, brightnessLevel)
                            } else {
                                volumeLevel = (volumeLevel + delta).coerceIn(0f, 1f)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volumeLevel * maxVolume).roundToInt(), 0)
                                gesture = GestureIndicator(if (volumeLevel == 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, volumeLevel)
                            }
                        },
                    )
                }
        )

        // Loading / buffering
        if (ui.phase == PlaybackPhase.CONNECTING || ui.phase == PlaybackPhase.BUFFERING) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = c.accentStart, strokeWidth = 3.dp, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    if (ui.phase == PlaybackPhase.CONNECTING) "Connecting to stream${if (ui.streams.size > 1) " ${ui.streamIndex + 1}/${ui.streams.size}" else ""}…" else "Buffering…",
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        // Error / offline
        ui.error?.let { err ->
            if (ui.phase == PlaybackPhase.ERROR || ui.phase == PlaybackPhase.WAITING_FOR_NETWORK) {
                ErrorOverlay(err, offline = ui.phase == PlaybackPhase.WAITING_FOR_NETWORK, onRetry = vm::retry, onNext = vm::next, onStreams = onStreams, onBack = onBack)
            }
        }

        // Controls
        AnimatedVisibility(
            visible = controlsVisible && ui.phase != PlaybackPhase.ERROR && ui.phase != PlaybackPhase.WAITING_FOR_NETWORK,
            enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize(),
        ) {
            ControlsOverlay(
                ui = ui, vm = vm, fullscreen = fullscreen,
                onBack = onBack, onToggleFullscreen = onToggleFullscreen,
                onTracks = onTracks, onStreams = onStreams,
                onInteract = { interaction++ },
                player = player,
            )
        }

        // Transient feedback
        seekFlash?.let { CenterToast(it) }
        gesture?.let { g -> GestureHud(g) }
        ui.notice?.let { n ->
            Box(Modifier.fillMaxSize().padding(top = 56.dp), contentAlignment = Alignment.TopCenter) {
                InfoPill(n, color = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)))
            }
        }
    }
}

private data class GestureIndicator(val icon: ImageVector, val level: Float)

private fun currentBrightness(activity: Activity?): Float {
    val attr = activity?.window?.attributes?.screenBrightness ?: -1f
    if (attr >= 0f) return attr
    return runCatching {
        Settings.System.getInt(activity?.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
    }.getOrDefault(0.5f)
}

@Composable
private fun BoxScope.CenterToast(text: String) {
    Box(
        Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 10.dp)
    ) { Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall) }
}

@Composable
private fun BoxScope.GestureHud(g: GestureIndicator) {
    val c = NexusTheme.colors
    Row(
        Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(g.icon, null, tint = Color.White)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.width(120.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(g.level).height(5.dp).clip(RoundedCornerShape(50)).background(c.accentBrush))
        }
        Spacer(Modifier.width(10.dp))
        Text("${(g.level * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ControlsOverlay(
    ui: PlayerUiState,
    vm: PlayerViewModel,
    fullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onTracks: () -> Unit,
    onStreams: () -> Unit,
    onInteract: () -> Unit,
    player: androidx.media3.exoplayer.ExoPlayer?,
) {
    val c = NexusTheme.colors
    fun act(block: () -> Unit): () -> Unit = { onInteract(); block() }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))))
        Box(Modifier.fillMaxWidth().height(130.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))))

        // Top bar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp).then(if (fullscreen) Modifier.statusBarsPadding() else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", act(onBack), size = 38.dp, background = Color.Black.copy(alpha = 0.35f))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(ui.channel?.name ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val streamLine = buildString {
                    if (ui.streams.size > 1) append("Stream ${ui.streamIndex + 1}/${ui.streams.size}")
                    ui.currentStream?.sourceNames?.firstOrNull()?.let { if (isNotEmpty()) append(" · "); append(it) }
                    if (ui.videoHeight > 0) { if (isNotEmpty()) append(" · "); append("${ui.videoHeight}p") }
                }
                if (streamLine.isNotEmpty()) Text(streamLine, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            LiveBadge()
            Spacer(Modifier.width(8.dp))
            CircleIconButton(Icons.Rounded.Layers, "Streams", act(onStreams), size = 38.dp, background = Color.Black.copy(alpha = 0.35f))
            Spacer(Modifier.width(6.dp))
            CircleIconButton(Icons.Rounded.Tune, "Tracks and quality", act(onTracks), size = 38.dp, background = Color.Black.copy(alpha = 0.35f))
        }

        // Centre transport
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (fullscreen) 40.dp else 24.dp)) {
            CircleIconButton(Icons.Rounded.SkipPrevious, "Previous channel", act(vm::previous), size = 48.dp, background = Color.Black.copy(alpha = 0.35f), tint = Color.White)
            Box(
                Modifier.size(68.dp).clip(CircleShape).background(c.accentBrush).clickable(onClick = act(vm::togglePlay)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.isPlaying) "Pause" else "Play", Modifier.size(36.dp), tint = Color.Black)
            }
            CircleIconButton(Icons.Rounded.SkipNext, "Next channel", act(vm::next), size = 48.dp, background = Color.Black.copy(alpha = 0.35f), tint = Color.White)
        }

        // Bottom bar
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).then(if (fullscreen) Modifier.navigationBarsPadding() else Modifier)) {
            if (ui.isSeekable && player != null) SeekBar(player, vm, onInteract)
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(if (ui.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, if (ui.isMuted) "Unmute" else "Mute", act(vm::toggleMute), size = 38.dp, background = Color.Transparent, tint = Color.White)
                if (ui.isSeekable) {
                    Spacer(Modifier.width(6.dp))
                    Text("GO LIVE", color = c.live, style = MaterialTheme.typography.labelMedium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = act(vm::goLive)).padding(8.dp))
                }
                Spacer(Modifier.weight(1f))
                CircleIconButton(Icons.Rounded.AspectRatio, "Aspect ratio: ${ui.aspect.label}", act(vm::cycleAspect), size = 38.dp, background = Color.Transparent, tint = Color.White)
                CircleIconButton(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullscreen) "Exit fullscreen" else "Fullscreen", act(onToggleFullscreen), size = 38.dp, background = Color.Transparent, tint = Color.White)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SeekBar(player: androidx.media3.exoplayer.ExoPlayer, vm: PlayerViewModel, onInteract: () -> Unit) {
    val c = NexusTheme.colors
    var position by remember { mutableLongStateOf(player.currentPosition) }
    var duration by remember { mutableLongStateOf(player.duration.coerceAtLeast(1)) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            if (dragging == null) {
                position = player.currentPosition
                duration = player.duration.coerceAtLeast(1)
            }
            delay(500)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { dragging = it; onInteract() },
            onValueChangeFinished = { dragging?.let { vm.seekTo((it * duration).toLong()) }; dragging = null },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = c.accentStart, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text("−" + Format.mmss(duration - position), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ErrorOverlay(err: PlayerError, offline: Boolean, onRetry: () -> Unit, onNext: () -> Unit, onStreams: () -> Unit, onBack: () -> Unit) {
    val c = NexusTheme.colors
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.82f)), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.TopStart).padding(12.dp)) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, size = 38.dp, background = Color.White.copy(alpha = 0.1f))
        }
        Column(Modifier.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (offline) Icons.Rounded.CloudOff else Icons.Rounded.ErrorOutline, null, Modifier.size(36.dp), tint = if (offline) c.warning else c.error)
            Spacer(Modifier.height(8.dp))
            Text(err.title, color = Color.White, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(err.message, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradientButton("Retry", onRetry, icon = Icons.Rounded.Replay)
                if (!offline) GhostButton("Next channel", onNext, icon = Icons.Rounded.SkipNext)
            }
            if (!offline && err.triedStreams > 0) {
                Text(
                    "Choose a stream manually",
                    color = c.accentStart, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onStreams).padding(6.dp),
                )
            }
        }
    }
}

@Composable
private fun PortraitDetails(ui: PlayerUiState, vm: PlayerViewModel, onStreams: () -> Unit, onTracks: () -> Unit, onFullscreen: () -> Unit) {
    val c = NexusTheme.colors
    val channel = ui.channel
    val listState = rememberLazyListState()
    val currentIndex = ui.playlist.indexOfFirst { it.key == channel?.key }
    LaunchedEffect(currentIndex) { if (currentIndex >= 0) listState.animateScrollToItem((currentIndex + 1).coerceAtLeast(0)) }

    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChannelLogo(channel?.name ?: "", channel?.logo, Modifier.width(76.dp).aspectRatio(16f / 10f), corner = 12.dp, innerPadding = 8.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(channel?.name ?: "Loading…", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val meta = listOfNotNull(channel?.categories?.firstOrNull(), channel?.countries?.firstOrNull()?.let { Countries.name(it) }).joinToString(" · ")
                        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                }
                Spacer(Modifier.height(12.dp))
                val current = ui.currentStream
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(current?.status ?: StreamStatus.UNKNOWN)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (current != null) statusText(current.status, current.checkedAt) else "Preparing stream…",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    )
                }
                if (current != null) {
                    Text(
                        "Source: ${current.sourceNames.joinToString()}" + (if (ui.streams.size > 1) " · ${ui.streams.size} streams available" else ""),
                        style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                    )
                }
                ui.nowNext.firstOrNull()?.let { now ->
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surfaceRaised).padding(12.dp)) {
                        Text("NOW · ${Format.clock(now.start)}–${Format.clock(now.stop)}", style = MaterialTheme.typography.labelSmall, color = c.accentStart)
                        Text(now.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        ui.nowNext.getOrNull(1)?.let { next ->
                            Spacer(Modifier.height(4.dp))
                            Text("NEXT · ${Format.clock(next.start)}  ${next.title}", style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(
                        if (channel?.isFavorite == true) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (channel?.isFavorite == true) "In My List" else "My List",
                        vm::toggleFavorite, Modifier.weight(1f),
                        tint = if (channel?.isFavorite == true) c.live else null,
                    )
                    ActionTile(Icons.Rounded.Layers, "Streams", onStreams, Modifier.weight(1f))
                    ActionTile(Icons.Rounded.Tune, "Tracks", onTracks, Modifier.weight(1f))
                    ActionTile(Icons.Rounded.Fullscreen, "Full", onFullscreen, Modifier.weight(1f))
                }
            }
        }
        if (ui.playlist.size > 1) {
            item {
                Text(
                    "Up next", style = MaterialTheme.typography.titleLarge, color = c.textPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            itemsIndexed(ui.playlist, key = { _, ch -> ch.key }) { _, ch ->
                ChannelListItem(
                    ch,
                    onClick = { vm.playChannel(ch.key) },
                    onLongClick = { vm.playChannel(ch.key) },
                    highlighted = ch.key == channel?.key,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier, tint: Color? = null) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(c.surfaceRaised).border(1.dp, c.glassBorder, shape).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint ?: c.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 1)
    }
}
