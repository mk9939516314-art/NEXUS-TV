package com.nexustv.player.domain

enum class PlaybackErrorKind(val temporary: Boolean, val title: String, val message: String) {
    NO_NETWORK(true, "No internet connection", "Check your connection. Playback resumes automatically when you're back online."),
    TIMEOUT(true, "Stream timed out", "The stream took too long to respond."),
    NETWORK(true, "Connection problem", "The connection to the stream was interrupted."),
    SERVER(true, "Server error", "The stream's server reported an error."),
    UNAVAILABLE(false, "Stream unavailable", "This stream appears to be offline or has been removed."),
    RESTRICTED(false, "Access restricted", "The broadcaster doesn't allow this stream to be played here. NEXUS TV never bypasses restrictions."),
    UNSUPPORTED(false, "Unsupported stream", "This stream's format can't be played."),
    DECODER(false, "Can't decode this stream", "Your device couldn't decode this stream. Try changing the hardware decoding option in Settings."),
    DRM(false, "Protected content", "This stream uses DRM, which NEXUS TV doesn't support."),
    UNKNOWN(true, "Playback error", "Something went wrong while playing this channel.")
}

sealed interface RetryDecision {
    data class Retry(val delayMs: Long) : RetryDecision
    data object WaitForNetwork : RetryDecision
    data object GiveUp : RetryDecision
}

/** Bounded retry policy: no endless retry loops. */
object RetryPolicy {
    const val MAX_ATTEMPTS = 3
    private val DELAYS = longArrayOf(1_500, 3_000, 6_000)

    fun maxAttempts(kind: PlaybackErrorKind) = if (kind == PlaybackErrorKind.UNKNOWN) 1 else MAX_ATTEMPTS

    fun decide(kind: PlaybackErrorKind, attemptsSoFar: Int): RetryDecision = when {
        kind == PlaybackErrorKind.NO_NETWORK -> RetryDecision.WaitForNetwork
        !kind.temporary -> RetryDecision.GiveUp
        attemptsSoFar >= maxAttempts(kind) -> RetryDecision.GiveUp
        else -> RetryDecision.Retry(DELAYS[attemptsSoFar.coerceIn(0, DELAYS.lastIndex)])
    }
}
