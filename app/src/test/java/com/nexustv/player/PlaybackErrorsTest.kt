package com.nexustv.player

import androidx.media3.common.PlaybackException
import com.nexustv.player.data.player.PlaybackErrors
import com.nexustv.player.domain.PlaybackErrorKind
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackErrorsTest {
    @Test fun classifiesNetworkAndTimeouts() {
        assertEquals(PlaybackErrorKind.NETWORK, PlaybackErrors.classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, null))
        assertEquals(PlaybackErrorKind.TIMEOUT, PlaybackErrors.classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, null))
    }

    @Test fun classifiesHttpStatuses() {
        val bad = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        assertEquals(PlaybackErrorKind.UNAVAILABLE, PlaybackErrors.classify(bad, 404))
        assertEquals(PlaybackErrorKind.RESTRICTED, PlaybackErrors.classify(bad, 403))
        assertEquals(PlaybackErrorKind.SERVER, PlaybackErrors.classify(bad, 503))
    }

    @Test fun classifiesFormatAndDecoderProblems() {
        assertEquals(PlaybackErrorKind.UNSUPPORTED, PlaybackErrors.classify(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, null))
        assertEquals(PlaybackErrorKind.DECODER, PlaybackErrors.classify(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, null))
        assertEquals(PlaybackErrorKind.DRM, PlaybackErrors.classify(6001, null))
    }

    @Test fun unknownCodesAreUnknown() =
        assertEquals(PlaybackErrorKind.UNKNOWN, PlaybackErrors.classify(1000, null))
}
