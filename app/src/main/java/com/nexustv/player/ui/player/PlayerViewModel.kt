package com.nexustv.player.ui.player

import android.app.Application
import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nexustv.player.AppContainer
import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.data.settings.AppSettings
import com.nexustv.player.domain.ErrorKind
import com.nexustv.player.domain.PlaybackRecoveryPolicy
import com.nexustv.player.domain.RecoveryAction
import com.nexustv.player.domain.model.AspectMode
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.StreamInfo
import com.nexustv.player.player.PlaybackErrors
import com.nexustv.player.player.PlayerFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class PlaybackPhase { CONNECTING, BUFFERING, PLAYING, PAUSED, WAITING_FOR_NETWORK, ERROR }

data class PlayerError(val title: String, val message: String, val triedStreams: Int)

data class TrackOption(val label: String, val type: Int, val groupIndex: Int, val trackIndex: Int, val selected: Boolean)

data class TrackOptions(
    val video: List<TrackOption> = emptyList(),
    val audio: List<TrackOption> = emptyList(),
    val text: List<TrackOption> = emptyList(),
    val videoAuto: Boolean = true,
    val textOff: Boolean = true,
)

data class PlayerUiState(
    val channel: Channel? = null,
    val streams: List<StreamInfo> = emptyList(),
    val currentStream: StreamInfo? = null,
    val streamIndex: Int = 0,
    val phase: PlaybackPhase = PlaybackPhase.CONNECTING,
    val isPlaying: Boolean = false,
    val error: PlayerError? = null,
    val notice: String? = null,
    val isMuted: Boolean = false,
    val aspect: AspectMode = AspectMode.FIT,
    val isSeekable: Boolean = false,
    val videoHeight: Int = 0,
    val tracks: TrackOptions = TrackOptions(),
    val playlist: List<Channel> = emptyList(),
    val isOnline: Boolean = true,
    val keepScreenOn: Boolean = true,
    val startFullscreen: Boolean = false,
    val nowNext: List<ProgrammeEntity> = emptyList(),
)

@OptIn(UnstableApi::class)
class PlayerViewModel(
    private val app: Application,
    private val container: AppContainer,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val repo = container.channelRepository
    private val startKey: String = savedState.get<String>("key").orEmpty()
    private val context: String = savedState.get<String>("ctx") ?: "all"
    private val policy = PlaybackRecoveryPolicy()

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private var settings = AppSettings()
    private var streams: List<StreamInfo> = emptyList()
    private var streamIndex = 0
    private var retriesOnStream = 0
    private var triedForceHls = false
    private var forceHls = false
    private var requestId = 0L
    private var currentKey: String? = null
    private var watchdog: Job? = null
    private var loadJob: Job? = null
    private var observeJob: Job? = null
    private var noticeJob: Job? = null
    private var playingSince: Long? = null
    private var waitingForNetwork = false
    private var resumeOnForeground = false
    private var succeededUrl: String? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    val connecting = _ui.value.phase == PlaybackPhase.CONNECTING
                    if (!connecting) _ui.update { it.copy(phase = PlaybackPhase.BUFFERING) }
                    startWatchdog(if (connecting) CONNECT_TIMEOUT_MS else STALL_TIMEOUT_MS)
                }
                Player.STATE_READY -> {
                    watchdog?.cancel()
                    retriesOnStream = 0
                    val p = _player.value
                    _ui.update { it.copy(phase = if (p?.playWhenReady == true) PlaybackPhase.PLAYING else PlaybackPhase.PAUSED, error = null) }
                    markSuccess()
                }
                Player.STATE_ENDED -> handleError(ErrorKind.OTHER, "The live stream ended.")
                Player.STATE_IDLE -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _ui.update {
                it.copy(
                    isPlaying = isPlaying,
                    phase = if (isPlaying) PlaybackPhase.PLAYING
                    else if (it.phase == PlaybackPhase.PLAYING && _player.value?.playWhenReady == false) PlaybackPhase.PAUSED
                    else it.phase,
                )
            }
            if (isPlaying) {
                if (playingSince == null) playingSince = System.currentTimeMillis()
            } else {
                commitWatchTime()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            handleError(PlaybackErrors.classify(error), PlaybackErrors.message(error))
        }

        override fun onTracksChanged(tracks: Tracks) {
            _ui.update { it.copy(tracks = buildTrackOptions(tracks)) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _ui.update { it.copy(videoHeight = videoSize.height) }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val seekable = player.isCurrentMediaItemSeekable && player.duration != C.TIME_UNSET
            if (seekable != _ui.value.isSeekable) _ui.update { it.copy(isSeekable = seekable) }
        }
    }

    init {
        viewModelScope.launch {
            settings = container.settings.settings.first()
            val p = PlayerFactory.create(app, settings)
            p.addListener(listener)
            _player.value = p
            _ui.update {
                it.copy(aspect = settings.aspect, keepScreenOn = settings.keepScreenOn, startFullscreen = settings.autoFullscreen)
            }
            val playlist = buildPlaylist()
            _ui.update { it.copy(playlist = playlist) }
            openChannel(startKey)
        }
        viewModelScope.launch {
            container.isOnline.collect { online ->
                _ui.update { it.copy(isOnline = online) }
                if (online && waitingForNetwork) {
                    waitingForNetwork = false
                    showNotice("Back online — reconnecting")
                    retryCurrent()
                }
            }
        }
    }

    private suspend fun buildPlaylist(): List<Channel> {
        val channels = repo.visibleChannels.first()
        val list = when {
            context == "fav" -> channels.filter { it.isFavorite }.sortedBy { it.favoriteOrder }
            context == "recent" -> {
                val byKey = channels.associateBy { it.key }
                repo.history.first().mapNotNull { byKey[it.channelKey] }
            }
            context.startsWith("cat:") -> context.removePrefix("cat:").let { cat -> channels.filter { ch -> ch.categories.any { it == cat } } }
            context.startsWith("country:") -> context.removePrefix("country:").let { cty -> channels.filter { ch -> ch.countries.any { it == cty } } }
            else -> channels
        }
        if (list.none { it.key == startKey }) {
            val start = channels.firstOrNull { it.key == startKey }
            return if (start != null) listOf(start) + list else list
        }
        return list
    }

    // ------------------------------------------------------------------ channel / stream control

    fun playChannel(key: String) {
        if (key == currentKey && _ui.value.phase != PlaybackPhase.ERROR) return
        openChannel(key)
    }

    private fun openChannel(key: String) {
        commitWatchTime()
        loadJob?.cancel()
        watchdog?.cancel()
        observeJob?.cancel()
        val rid = ++requestId
        currentKey = key
        succeededUrl = null
        _player.value?.stop()
        _ui.update { it.copy(phase = PlaybackPhase.CONNECTING, error = null, streamIndex = 0, currentStream = null, tracks = TrackOptions(), videoHeight = 0, isSeekable = false, nowNext = emptyList()) }

        observeJob = viewModelScope.launch {
            launch { repo.observeChannel(key).collect { ch -> if (ch != null) _ui.update { it.copy(channel = ch) } } }
            launch { repo.observeStreams(key).collect { list -> _ui.update { it.copy(streams = list) } } }
            launch { container.epgRepository.observeNowNext(key).collect { p -> _ui.update { it.copy(nowNext = p) } } }
        }

        loadJob = viewModelScope.launch {
            val channel = repo.observeChannel(key).first()
            val list = repo.getStreams(key)
            if (rid != requestId) return@launch
            if (channel == null || list.isEmpty()) {
                _ui.update {
                    it.copy(
                        channel = channel ?: it.channel,
                        phase = PlaybackPhase.ERROR,
                        error = PlayerError("No stream available", "None of your enabled playlist sources provide a stream for this channel right now.", 0),
                    )
                }
                return@launch
            }
            streams = list
            streamIndex = 0
            resetStreamAttempts()
            _ui.update { it.copy(channel = channel, streams = list) }
            repo.recordWatchStart(key)
            playCurrentStream()
        }
    }

    private fun resetStreamAttempts() {
        retriesOnStream = 0
        triedForceHls = false
        forceHls = false
    }

    private fun playCurrentStream() {
        val p = _player.value ?: return
        val stream = streams.getOrNull(streamIndex) ?: return
        watchdog?.cancel()
        _ui.update { it.copy(phase = PlaybackPhase.CONNECTING, error = null, streamIndex = streamIndex, currentStream = stream) }
        val source = PlayerFactory.mediaSource(app, stream, _ui.value.channel?.name, forceHls)
        p.setMediaSource(source, true)
        p.prepare()
        p.playWhenReady = settings.autoPlay
        p.volume = if (_ui.value.isMuted) 0f else 1f
        startWatchdog(CONNECT_TIMEOUT_MS)
    }

    private fun startWatchdog(timeoutMs: Long) {
        watchdog?.cancel()
        val rid = requestId
        val idx = streamIndex
        watchdog = viewModelScope.launch {
            delay(timeoutMs)
            val p = _player.value
            if (rid == requestId && idx == streamIndex && p != null && p.playbackState == Player.STATE_BUFFERING && p.playWhenReady) {
                handleError(ErrorKind.TIMEOUT, "The stream took too long to respond.")
            }
        }
    }

    private fun handleError(kind: ErrorKind, message: String) {
        watchdog?.cancel()
        val stream = streams.getOrNull(streamIndex) ?: return
        val online = container.isOnline.value
        val action = policy.decide(kind, streamIndex, streams.size, retriesOnStream, triedForceHls, online)
        when (action) {
            is RecoveryAction.RetrySame -> {
                retriesOnStream++
                if (action.forceHls) { triedForceHls = true; forceHls = true }
                if (action.jumpToLive) {
                    _player.value?.let { it.seekToDefaultPosition(); it.prepare() }
                } else {
                    showNotice("Reconnecting…")
                    playCurrentStream()
                }
            }
            is RecoveryAction.NextStream -> {
                reportFailure(stream, kind, message, online)
                streamIndex = action.index
                resetStreamAttempts()
                showNotice("Trying backup stream ${action.index + 1} of ${streams.size}")
                playCurrentStream()
            }
            RecoveryAction.WaitForNetwork -> {
                waitingForNetwork = true
                _player.value?.stop()
                _ui.update {
                    it.copy(
                        phase = PlaybackPhase.WAITING_FOR_NETWORK,
                        error = PlayerError("You're offline", "Playback will resume automatically when your connection returns.", streamIndex + 1),
                    )
                }
            }
            RecoveryAction.GiveUp -> {
                reportFailure(stream, kind, message, online)
                _player.value?.stop()
                _ui.update {
                    it.copy(
                        phase = PlaybackPhase.ERROR,
                        error = PlayerError(
                            title = if (streams.size > 1) "All ${streams.size} streams failed" else "Stream unavailable",
                            message = message,
                            triedStreams = streams.size,
                        ),
                    )
                }
            }
        }
    }

    private fun reportFailure(stream: StreamInfo, kind: ErrorKind, message: String, online: Boolean) {
        if (!policy.shouldMarkBroken(kind, online)) return
        container.appScope.launch { repo.reportPlayback(stream.url, false, "Playback failed: $message") }
    }

    private fun markSuccess() {
        val url = streams.getOrNull(streamIndex)?.url ?: return
        if (succeededUrl == url) return
        succeededUrl = url
        container.appScope.launch { repo.reportPlayback(url, true, "Played successfully") }
    }

    fun retry() {
        val key = currentKey ?: return
        openChannel(key)
    }

    private fun retryCurrent() {
        if (streams.isEmpty()) { retry(); return }
        resetStreamAttempts()
        playCurrentStream()
    }

    fun switchStream(index: Int) {
        val target = _ui.value.streams.getOrNull(index) ?: return
        // The live list may be re-sorted by health; look the stream up by URL in the playback list.
        val idx = streams.indexOfFirst { it.url == target.url }
        if (idx < 0) {
            streams = _ui.value.streams
            streamIndex = index
        } else streamIndex = idx
        resetStreamAttempts()
        playCurrentStream()
    }

    fun next() = step(+1)
    fun previous() = step(-1)

    private fun step(delta: Int) {
        val list = _ui.value.playlist
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.key == currentKey }
        val target = list[((if (idx < 0) 0 else idx) + delta).mod(list.size)]
        openChannel(target.key)
    }

    fun togglePlay() {
        val p = _player.value ?: return
        when {
            _ui.value.phase == PlaybackPhase.ERROR || _ui.value.phase == PlaybackPhase.WAITING_FOR_NETWORK -> retry()
            p.playWhenReady -> { p.pause(); _ui.update { it.copy(phase = PlaybackPhase.PAUSED) } }
            else -> {
                // Resuming a live stream jumps back to the live edge.
                if (p.isCurrentMediaItemLive && !p.isCurrentMediaItemSeekable) p.seekToDefaultPosition()
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                p.play()
            }
        }
    }

    fun toggleMute() {
        val muted = !_ui.value.isMuted
        _player.value?.volume = if (muted) 0f else 1f
        _ui.update { it.copy(isMuted = muted) }
    }

    fun cycleAspect() {
        val next = _ui.value.aspect.next()
        _ui.update { it.copy(aspect = next) }
        showNotice("Aspect: ${next.label}")
    }

    fun seekBy(ms: Long): Boolean {
        val p = _player.value ?: return false
        if (!p.isCurrentMediaItemSeekable) return false
        val dur = p.duration
        val target = (p.currentPosition + ms).coerceAtLeast(0).let { if (dur != C.TIME_UNSET) it.coerceAtMost(dur) else it }
        p.seekTo(target)
        return true
    }

    fun seekTo(position: Long) { _player.value?.seekTo(position) }

    fun goLive() { _player.value?.seekToDefaultPosition() }

    fun toggleFavorite() {
        val key = currentKey ?: return
        viewModelScope.launch { repo.toggleFavorite(key) }
    }

    fun checkCurrentChannel() {
        val key = currentKey ?: return
        repo.startHealthCheck(listOf(key))
        showNotice("Checking streams…")
    }

    // ------------------------------------------------------------------ tracks

    fun selectTrack(option: TrackOption) {
        val p = _player.value ?: return
        val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(option.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun selectAutoVideo() {
        val p = _player.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
    }

    fun disableSubtitles() {
        val p = _player.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    private fun buildTrackOptions(tracks: Tracks): TrackOptions {
        val video = ArrayList<TrackOption>()
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        tracks.groups.forEachIndexed { gi, group ->
            for (ti in 0 until group.length) {
                if (!group.isTrackSupported(ti)) continue
                val f = group.getTrackFormat(ti)
                val selected = group.isTrackSelected(ti)
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        val label = buildString {
                            append(if (f.height > 0) "${f.height}p" else "Video ${ti + 1}")
                            if (f.bitrate > 0) append(" · ${f.bitrate / 1000} kbps")
                        }
                        video += TrackOption(label, C.TRACK_TYPE_VIDEO, gi, ti, selected)
                    }
                    C.TRACK_TYPE_AUDIO -> {
                        val lang = f.language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
                        val label = f.label ?: lang ?: "Audio ${audio.size + 1}"
                        val channels = if (f.channelCount > 0) " · ${if (f.channelCount >= 6) "5.1" else if (f.channelCount == 2) "Stereo" else "${f.channelCount} ch"}" else ""
                        audio += TrackOption(label + channels, C.TRACK_TYPE_AUDIO, gi, ti, selected)
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val lang = f.language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
                        text += TrackOption(f.label ?: lang ?: "Subtitles ${text.size + 1}", C.TRACK_TYPE_TEXT, gi, ti, selected)
                    }
                }
            }
        }
        val params = _player.value?.trackSelectionParameters
        val videoAuto = params?.overrides?.values?.none { it.type == C.TRACK_TYPE_VIDEO } ?: true
        val textOff = params?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) == true || text.none { it.selected }
        return TrackOptions(video.sortedByDescending { it.label.substringBefore('p').toIntOrNull() ?: 0 }, audio, text, videoAuto, textOff)
    }

    // ------------------------------------------------------------------ lifecycle

    fun onBackground() {
        val p = _player.value ?: return
        resumeOnForeground = p.playWhenReady && _ui.value.phase != PlaybackPhase.ERROR
        p.pause()
        commitWatchTime()
    }

    fun onForeground() {
        val p = _player.value ?: return
        if (!resumeOnForeground) return
        resumeOnForeground = false
        if (p.playbackState == Player.STATE_IDLE) {
            retryCurrent()
            return
        }
        if (p.isCurrentMediaItemLive) p.seekToDefaultPosition()
        p.play()
    }

    private fun showNotice(text: String) {
        noticeJob?.cancel()
        _ui.update { it.copy(notice = text) }
        noticeJob = viewModelScope.launch {
            delay(2_800)
            _ui.update { it.copy(notice = null) }
        }
    }

    private fun commitWatchTime() {
        val since = playingSince ?: return
        playingSince = null
        val key = currentKey ?: return
        val ms = System.currentTimeMillis() - since
        if (ms > 2_000) container.appScope.launch { repo.addWatchTime(key, ms) }
    }

    override fun onCleared() {
        commitWatchTime()
        watchdog?.cancel()
        _player.value?.let {
            it.removeListener(listener)
            it.release()
        }
        _player.value = null
        super.onCleared()
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 25_000L
        private const val STALL_TIMEOUT_MS = 20_000L
    }
}
