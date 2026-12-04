package com.nexustv.player.domain

enum class ErrorKind { NETWORK, TIMEOUT, HTTP_REFUSED, UNSUPPORTED_FORMAT, DECODER, DRM, BEHIND_LIVE_WINDOW, OTHER }

sealed interface RecoveryAction {
    /** Re-prepare the same stream (optionally forcing the HLS parser). */
    data class RetrySame(val forceHls: Boolean = false, val jumpToLive: Boolean = false) : RecoveryAction
    data class NextStream(val index: Int) : RecoveryAction
    data object WaitForNetwork : RecoveryAction
    data object GiveUp : RecoveryAction
}

/**
 * Decides what to do after a playback error. Retries are bounded per stream and the policy
 * always moves forward (same stream → backup streams → give up), so it can never loop forever.
 */
class PlaybackRecoveryPolicy(private val maxRetriesPerStream: Int = 1) {

    fun decide(
        kind: ErrorKind,
        streamIndex: Int,
        streamCount: Int,
        retriesOnStream: Int,
        triedForceHls: Boolean,
        online: Boolean,
    ): RecoveryAction {
        if (!online && (kind == ErrorKind.NETWORK || kind == ErrorKind.TIMEOUT)) return RecoveryAction.WaitForNetwork

        val canRetry = retriesOnStream < maxRetriesPerStream
        when (kind) {
            ErrorKind.BEHIND_LIVE_WINDOW -> if (canRetry) return RecoveryAction.RetrySame(jumpToLive = true)
            ErrorKind.UNSUPPORTED_FORMAT -> if (!triedForceHls) return RecoveryAction.RetrySame(forceHls = true)
            ErrorKind.NETWORK, ErrorKind.TIMEOUT -> if (canRetry) return RecoveryAction.RetrySame()
            ErrorKind.HTTP_REFUSED, ErrorKind.DECODER, ErrorKind.DRM, ErrorKind.OTHER -> Unit
        }
        val next = streamIndex + 1
        return if (next < streamCount) RecoveryAction.NextStream(next) else RecoveryAction.GiveUp
    }

    /** Whether a failure of this kind says something about the stream itself (vs. the viewer's connection). */
    fun shouldMarkBroken(kind: ErrorKind, online: Boolean): Boolean = when (kind) {
        ErrorKind.NETWORK -> false
        ErrorKind.TIMEOUT -> online
        else -> true
    }
}
