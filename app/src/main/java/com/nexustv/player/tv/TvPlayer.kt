package com.nexustv.player.tv

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nexustv.player.data.repo.ChannelRepository
import com.nexustv.player.data.settings.AppSettings
import com.nexustv.player.domain.ErrorKind
import com.nexustv.player.domain.PlaybackRecoveryPolicy
import com.nexustv.player.domain.RecoveryAction
import com.nexustv.player.domain.model.StreamInfo
import com.nexustv.player.domain.model.StreamStatus
import com.nexustv.player.lineup.TvChannel
import com.nexustv.player.player.PlaybackErrors
import com.nexustv.player.player.PlayerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class SignalPhase { IDLE, TUNING, BUFFERING, PLAYING, NO_SIGNAL, NO_NETWORK }

data class AudioOption(val label: String, val groupIndex: Int, val trackIndex: Int, val selected: Boolean)

/** What the set-top box knows about the current service. No addresses are ever exposed. */
data class SignalState(
    val channelId: String? = null,
    val language: String? = null,
    val phase: SignalPhase = SignalPhase.IDLE,
    val errorCode: String? = null,
    val errorText: String? = null,
    val transponder: Int = 0,
    val transponderCount: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val bitrate: Int = 0,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val frameRate: Float = 0f,
    val bufferedMs: Long = 0,
    val latencyMs: Long? = null,
    val audioOptions: List<AudioOption> = emptyList(),
)

/**
 * Tunes channels like a receiver: every channel has one or more "transponders" (the stream
 * candidates behind it). The tuner locks onto the first that plays and silently falls back to
 * the next one on any failure or stall.
 */
@OptIn(UnstableApi::class)
class TvPlayer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repo: ChannelRepository,
    private val isOnline: StateFlow<Boolean>,
) {
    private val _state = MutableStateFlow(SignalState())
    val state: StateFlow<SignalState> = _state.asStateFlow()

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val policy = PlaybackRecoveryPolicy(maxRetriesPerStream = 1)
    private var streams: List<StreamInfo> = emptyList()
    private var index = 0
    private var retries = 0
    private var forceHls = false
    private var triedForceHls = false
    private var request = 0
    private var watchdog: Job? = null
    private var successJob: Job? = null
    private var networkJob: Job? = null
    private var statsJob: Job? = null
    private var preferredAudio: String = "hi"
    private var softwareDecoder = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    val tuning = _state.value.phase == SignalPhase.TUNING
                    if (!tuning) _state.update { it.copy(phase = SignalPhase.BUFFERING) }
                    startWatchdog(if (tuning) CONNECT_TIMEOUT_MS else STALL_TIMEOUT_MS)
                }
                Player.STATE_READY -> {
                    watchdog?.cancel()
                    _state.update { it.copy(phase = SignalPhase.PLAYING, errorCode = null, errorText = null) }
                    scheduleSuccess()
                }
                Player.STATE_ENDED -> handleError(ErrorKind.OTHER, "ended")
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            handleError(PlaybackErrors.classify(error), error.errorCodeName)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _state.update { it.copy(width = videoSize.width, height = videoSize.height) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            _state.update { it.copy(audioOptions = audioOptions(tracks)) }
        }
    }

    fun attach(settings: AppSettings, software: Boolean) {
        if (_player.value != null && software == softwareDecoder) return
        release()
        softwareDecoder = software
        val p = PlayerFactory.create(context, settings.copy(preferSoftwareDecoding = software))
        p.addListener(listener)
        p.playWhenReady = true
        applyAudioPreference(p)
        _player.value = p
        startStats()
    }

    fun tune(channel: TvChannel, language: String) {
        val rid = ++request
        watchdog?.cancel(); successJob?.cancel(); networkJob?.cancel()
        val feed = channel.feed(language)
        preferredAudio = isoFor(feed.language)
        _player.value?.let { applyAudioPreference(it); it.stop(); it.clearMediaItems() }
        _state.value = SignalState(channelId = channel.id, language = feed.language, phase = SignalPhase.TUNING)
        scope.launch {
            val list = feed.channelKeys.flatMap { runCatching { repo.getStreams(it) }.getOrDefault(emptyList()) }
                .distinctBy { it.url }
                .filter { it.status != StreamStatus.BROKEN || feed.channelKeys.size == 1 }
                .sortedWith(compareBy<StreamInfo> { if (it.status == StreamStatus.WORKING) 0 else 1 }.thenBy { it.latencyMs ?: Long.MAX_VALUE })
            if (rid != request) return@launch
            streams = list
            index = 0; retries = 0; forceHls = false; triedForceHls = false
            _state.update { it.copy(transponderCount = list.size, transponder = 1) }
            if (list.isEmpty()) noSignal("E-101", "No service on this channel") else playCurrent()
        }
    }

    /** Switches to a specific transponder (1-based), e.g. from the signal screen. */
    fun selectTransponder(n: Int) {
        if (n - 1 !in streams.indices) return
        index = n - 1; retries = 0; forceHls = false; triedForceHls = false
        _state.update { it.copy(phase = SignalPhase.TUNING, transponder = n) }
        playCurrent()
    }

    fun retune() {
        if (streams.isEmpty()) return
        index = 0; retries = 0; forceHls = false; triedForceHls = false
        _state.update { it.copy(phase = SignalPhase.TUNING, transponder = 1, errorCode = null) }
        playCurrent()
    }

    fun selectAudio(option: AudioOption) {
        val p = _player.value ?: return
        val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun stop() {
        request++
        watchdog?.cancel(); successJob?.cancel(); networkJob?.cancel()
        _player.value?.stop()
        _state.value = SignalState()
    }

    fun pause() { _player.value?.pause() }
    fun resume() { _player.value?.let { if (it.playbackState == Player.STATE_IDLE) retune() else it.play() } }

    fun release() {
        statsJob?.cancel()
        watchdog?.cancel(); successJob?.cancel(); networkJob?.cancel()
        _player.value?.let { it.removeListener(listener); it.release() }
        _player.value = null
    }

    private fun playCurrent() {
        val p = _player.value ?: return
        val s = streams.getOrNull(index) ?: return
        watchdog?.cancel(); successJob?.cancel()
        _state.update { it.copy(phase = SignalPhase.TUNING, transponder = index + 1, latencyMs = s.latencyMs) }
        p.setMediaSource(PlayerFactory.mediaSource(context, s, null, forceHls))
        p.prepare()
        p.play()
        startWatchdog(CONNECT_TIMEOUT_MS)
    }

    private fun startWatchdog(timeout: Long) {
        watchdog?.cancel()
        val rid = request
        val idx = index
        watchdog = scope.launch {
            delay(timeout)
            val p = _player.value
            if (rid == request && idx == index && p != null && p.playbackState == Player.STATE_BUFFERING) {
                handleError(ErrorKind.TIMEOUT, "stall")
            }
        }
    }

    private fun scheduleSuccess() {
        successJob?.cancel()
        val s = streams.getOrNull(index) ?: return
        val rid = request
        successJob = scope.launch {
            delay(5_000)
            if (rid == request && _player.value?.isPlaying == true) {
                runCatching { repo.reportPlayback(s.url, true, "ok") }
            }
        }
    }

    private fun handleError(kind: ErrorKind, message: String) {
        watchdog?.cancel(); successJob?.cancel()
        val online = isOnline.value
        val s = streams.getOrNull(index)
        if (s != null && policy.shouldMarkBroken(kind, online)) {
            scope.launch { runCatching { repo.reportPlayback(s.url, false, message) } }
        }
        when (val a = policy.decide(kind, index, streams.size, retries, triedForceHls, online)) {
            is RecoveryAction.RetrySame -> {
                retries++
                if (a.forceHls) { forceHls = true; triedForceHls = true }
                if (a.jumpToLive) _player.value?.seekToDefaultPosition()
                playCurrent()
            }
            is RecoveryAction.NextStream -> {
                index = a.index; retries = 0; forceHls = false; triedForceHls = false
                playCurrent()
            }
            RecoveryAction.WaitForNetwork -> {
                _state.update { it.copy(phase = SignalPhase.NO_NETWORK, errorCode = "E-301", errorText = "No network. Check your internet connection.") }
                networkJob?.cancel()
                val rid = request
                networkJob = scope.launch {
                    isOnline.first { it }
                    if (rid == request) { retries = 0; playCurrent() }
                }
            }
            RecoveryAction.GiveUp -> {
                val code = when (kind) {
                    ErrorKind.HTTP_REFUSED -> "E-102"
                    ErrorKind.DECODER, ErrorKind.UNSUPPORTED_FORMAT -> "E-201"
                    ErrorKind.DRM -> "E-202"
                    ErrorKind.TIMEOUT, ErrorKind.NETWORK -> "E-103"
                    else -> "E-104"
                }
                noSignal(code, "No signal on this channel. Please try again later.")
            }
        }
    }

    private fun noSignal(code: String, text: String) {
        _player.value?.stop()
        _state.update { it.copy(phase = SignalPhase.NO_SIGNAL, errorCode = code, errorText = text) }
    }

    private fun startStats() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (true) {
                delay(1_000)
                val p = _player.value ?: continue
                val v = p.videoFormat
                val a = p.audioFormat
                _state.update {
                    it.copy(
                        bitrate = v?.bitrate?.takeIf { b -> b > 0 } ?: v?.averageBitrate?.takeIf { b -> b > 0 } ?: 0,
                        videoCodec = v?.sampleMimeType?.substringAfter('/'),
                        audioCodec = a?.sampleMimeType?.substringAfter('/'),
                        frameRate = v?.frameRate?.takeIf { f -> f > 0 } ?: 0f,
                        bufferedMs = (p.bufferedPosition - p.currentPosition).coerceAtLeast(0),
                    )
                }
            }
        }
    }

    private fun applyAudioPreference(p: ExoPlayer) {
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setPreferredAudioLanguage(preferredAudio)
            .build()
    }

    private fun audioOptions(tracks: Tracks): List<AudioOption> {
        val out = ArrayList<AudioOption>()
        tracks.groups.forEachIndexed { gi, g ->
            if (g.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            for (ti in 0 until g.length) {
                if (!g.isTrackSupported(ti)) continue
                val f = g.getTrackFormat(ti)
                val lang = f.language?.let { languageName(it) }
                val label = f.label?.takeIf { it.isNotBlank() } ?: lang ?: "Audio ${out.size + 1}"
                out += AudioOption(label, gi, ti, g.isTrackSelected(ti))
            }
        }
        return out.distinctBy { it.label }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000L
        private const val STALL_TIMEOUT_MS = 18_000L

        private val ISO = mapOf(
            "Hindi" to "hi", "English" to "en", "Tamil" to "ta", "Telugu" to "te", "Kannada" to "kn",
            "Malayalam" to "ml", "Bengali" to "bn", "Marathi" to "mr", "Gujarati" to "gu", "Punjabi" to "pa",
            "Odia" to "or", "Assamese" to "as", "Urdu" to "ur", "Bhojpuri" to "bho",
        )

        fun isoFor(language: String): String = ISO[language] ?: "hi"

        fun languageName(code: String): String {
            val c = code.lowercase(Locale.ROOT).substringBefore('-')
            ISO.entries.firstOrNull { it.value == c }?.let { return it.key }
            @Suppress("DEPRECATION")
            return Locale(c).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
        }
    }
}
