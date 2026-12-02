package com.nexustv.player.data.player

import androidx.media3.common.PlaybackException
import com.nexustv.player.domain.PlaybackErrorKind

object PlaybackErrors {
    fun classify(errorCode: Int, httpStatus: Int?): PlaybackErrorKind = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT -> PlaybackErrorKind.TIMEOUT
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> PlaybackErrorKind.NETWORK
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> when (httpStatus) {
            401, 403, 451 -> PlaybackErrorKind.RESTRICTED
            404, 410 -> PlaybackErrorKind.UNAVAILABLE
            in 500..599 -> PlaybackErrorKind.SERVER
            null -> PlaybackErrorKind.NETWORK
            else -> PlaybackErrorKind.UNAVAILABLE
        }
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlaybackErrorKind.UNAVAILABLE
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> PlaybackErrorKind.UNSUPPORTED
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> PlaybackErrorKind.DECODER
        in 6000..6999 -> PlaybackErrorKind.DRM
        else -> PlaybackErrorKind.UNKNOWN
    }
}
