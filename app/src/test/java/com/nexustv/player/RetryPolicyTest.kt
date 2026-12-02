package com.nexustv.player

import com.nexustv.player.domain.PlaybackErrorKind
import com.nexustv.player.domain.RetryDecision
import com.nexustv.player.domain.RetryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {
    @Test fun temporaryErrorsRetryWithIncreasingDelayThenGiveUp() {
        val delays = (0 until RetryPolicy.MAX_ATTEMPTS).map {
            (RetryPolicy.decide(PlaybackErrorKind.TIMEOUT, it) as RetryDecision.Retry).delayMs
        }
        assertEquals(delays.sorted(), delays)
        assertEquals(RetryDecision.GiveUp, RetryPolicy.decide(PlaybackErrorKind.TIMEOUT, RetryPolicy.MAX_ATTEMPTS))
    }

    @Test fun permanentErrorsNeverRetry() {
        listOf(
            PlaybackErrorKind.UNAVAILABLE, PlaybackErrorKind.RESTRICTED, PlaybackErrorKind.UNSUPPORTED,
            PlaybackErrorKind.DECODER, PlaybackErrorKind.DRM
        ).forEach { assertEquals(RetryDecision.GiveUp, RetryPolicy.decide(it, 0)) }
    }

    @Test fun offlineWaitsForNetworkInsteadOfRetrying() =
        assertEquals(RetryDecision.WaitForNetwork, RetryPolicy.decide(PlaybackErrorKind.NO_NETWORK, 0))

    @Test fun unknownErrorsRetryOnlyOnce() {
        assertTrue(RetryPolicy.decide(PlaybackErrorKind.UNKNOWN, 0) is RetryDecision.Retry)
        assertEquals(RetryDecision.GiveUp, RetryPolicy.decide(PlaybackErrorKind.UNKNOWN, 1))
    }
}
