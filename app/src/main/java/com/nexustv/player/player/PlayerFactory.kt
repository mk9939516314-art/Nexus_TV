package com.nexustv.player.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.nexustv.player.data.settings.AppSettings
import com.nexustv.player.domain.ErrorKind
import com.nexustv.player.domain.model.StreamInfo
import java.util.Locale

@OptIn(UnstableApi::class)
object PlayerFactory {

    const val DEFAULT_UA = "NexusTV/1.0 (Android) ExoPlayer"

    private val softwarePreferred = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val infos: List<MediaCodecInfo> = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        infos.sortedByDescending { it.softwareOnly }
    }

    fun create(context: Context, settings: AppSettings): ExoPlayer {
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        // Hardware decoding is the default; the setting only changes decoder preference order.
        if (settings.preferSoftwareDecoding) renderers.setMediaCodecSelector(softwarePreferred)

        val trackSelector = DefaultTrackSelector(context)
        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .setPreferredTextLanguage(settings.subtitleLanguage)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.subtitlesEnabled)
        )

        return ExoPlayer.Builder(context, renderers)
            .setTrackSelector(trackSelector)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun looksLikeHls(url: String): Boolean = url.lowercase(Locale.ROOT).substringBefore('?').let {
        it.endsWith(".m3u8") || it.endsWith(".m3u") || "m3u8" in it
    }

    fun mediaSource(context: Context, stream: StreamInfo, title: String?, forceHls: Boolean): MediaSource {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
        stream.referrer?.takeIf { it.isNotBlank() }?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }
        val dataSource = DefaultDataSource.Factory(context, http)

        val hls = forceHls || looksLikeHls(stream.url)
        val item = MediaItem.Builder()
            .setUri(stream.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .apply { if (hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .build()

        val loadPolicy = DefaultLoadErrorHandlingPolicy(3)
        return if (hls) {
            HlsMediaSource.Factory(dataSource)
                .setAllowChunklessPreparation(true)
                .setLoadErrorHandlingPolicy(loadPolicy)
                .createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(dataSource)
                .setLoadErrorHandlingPolicy(loadPolicy)
                .createMediaSource(item)
        }
    }
}

@OptIn(UnstableApi::class)
object PlaybackErrors {

    fun classify(error: PlaybackException): ErrorKind = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> ErrorKind.NETWORK
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT -> ErrorKind.TIMEOUT
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> ErrorKind.HTTP_REFUSED
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> ErrorKind.UNSUPPORTED_FORMAT
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> ErrorKind.DECODER
        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> ErrorKind.BEHIND_LIVE_WINDOW
        in 6000..6999 -> ErrorKind.DRM
        else -> ErrorKind.OTHER
    }

    fun message(error: PlaybackException): String {
        val http = findCause<HttpDataSource.InvalidResponseCodeException>(error)
        return when (classify(error)) {
            ErrorKind.NETWORK -> "Couldn't reach the stream server. Check your connection."
            ErrorKind.TIMEOUT -> "The stream took too long to respond."
            ErrorKind.HTTP_REFUSED -> when (http?.responseCode) {
                401, 403 -> "The broadcaster refused access (HTTP ${http.responseCode}). It may be geo-restricted to another region."
                404, 410 -> "This stream no longer exists at its address (HTTP ${http.responseCode})."
                null -> "The stream server refused the request."
                else -> "The stream server returned an error (HTTP ${http.responseCode})."
            }
            ErrorKind.UNSUPPORTED_FORMAT -> "This stream's format isn't supported."
            ErrorKind.DECODER -> "This device can't decode this stream's video or audio."
            ErrorKind.DRM -> "This stream is DRM-protected and can't be played here."
            ErrorKind.BEHIND_LIVE_WINDOW -> "Fell behind the live broadcast."
            ErrorKind.OTHER -> "Playback failed (${error.errorCodeName})."
        }
    }

    private inline fun <reified T : Throwable> findCause(t: Throwable): T? {
        var c: Throwable? = t
        var depth = 0
        while (c != null && depth < 8) {
            if (c is T) return c
            c = c.cause
            depth++
        }
        return null
    }
}
