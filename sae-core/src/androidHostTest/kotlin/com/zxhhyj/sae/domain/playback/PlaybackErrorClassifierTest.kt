package com.zxhhyj.sae.domain.playback

import com.zxhhyj.sae.domain.model.playback.PlaybackDownloadException
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackErrorClassifierTest {
    private val expires = 1_800_000_060_000L
    private val expiredNow = 1_800_000_120_000L

    @Test
    fun `expired ticket rejected by server is ticket expired`() {
        val error = PlaybackErrorClassifier.fromPcmFailure(
            PlaybackDownloadException(403, "HTTP 403 while downloading complete audio"),
            expiresAtEpochMs = expires,
            nowMillis = expiredNow,
        )
        assertEquals(PlaybackErrorCode.TICKET_EXPIRED, error.code)
        assertEquals("HTTP 403", error.detail)
    }

    @Test
    fun `server rejection before expiry is not ticket expired`() {
        val error = PlaybackErrorClassifier.fromPcmFailure(
            PlaybackDownloadException(403, "HTTP 403 while downloading complete audio"),
            expiresAtEpochMs = expires,
            nowMillis = expires - 60_000,
        )
        assertEquals(PlaybackErrorCode.DOWNLOAD_FAILED, error.code)
    }

    @Test
    fun `server 401 and 410 follow the same confirmed expiry rule`() {
        for (status in listOf(401, 410)) {
            assertEquals(
                PlaybackErrorCode.TICKET_EXPIRED,
                PlaybackErrorClassifier.fromPcmFailure(
                    PlaybackDownloadException(status, "HTTP $status"),
                    expiresAtEpochMs = expires,
                    nowMillis = expiredNow,
                ).code,
            )
        }
    }

    @Test
    fun `network and decoder failures are classified`() {
        assertEquals(
            PlaybackErrorCode.DOWNLOAD_FAILED,
            PlaybackErrorClassifier.fromPcmFailure(
                kotlinx.io.IOException("Incomplete audio download"),
                expiresAtEpochMs = expires,
                nowMillis = expiredNow,
            ).code,
        )
        assertEquals(
            PlaybackErrorCode.DECODER_UNAVAILABLE,
            PlaybackErrorClassifier.fromPcmFailure(
                IllegalStateException("no decoder"),
                expiresAtEpochMs = expires,
                nowMillis = expiredNow,
                decoderUnavailable = true,
            ).code,
        )
    }

    @Test
    fun `browser media errors map by code and expiry`() {
        assertEquals(
            PlaybackErrorCode.TICKET_EXPIRED,
            PlaybackErrorClassifier.fromBrowserMediaError(4, "MEDIA_ERR_SRC_NOT_SUPPORTED", expires, expiredNow).code,
        )
        assertEquals(
            PlaybackErrorCode.DOWNLOAD_FAILED,
            PlaybackErrorClassifier.fromBrowserMediaError(4, "MEDIA_ERR_SRC_NOT_SUPPORTED", expires, expires - 60_000).code,
        )
        assertEquals(
            PlaybackErrorCode.DECODER_UNAVAILABLE,
            PlaybackErrorClassifier.fromBrowserMediaError(3, "MEDIA_ERR_DECODE", expires, expiredNow).code,
        )
        assertEquals(
            PlaybackErrorCode.DOWNLOAD_FAILED,
            PlaybackErrorClassifier.fromBrowserMediaError(2, "MEDIA_ERR_NETWORK", expires, expiredNow).code,
        )
        assertEquals(
            PlaybackErrorCode.UNKNOWN,
            PlaybackErrorClassifier.fromBrowserMediaError(1, "MEDIA_ERR_ABORTED", expires, expiredNow).code,
        )
    }

    @Test
    fun `browser play error never maps to ticket expired`() {
        assertEquals(
            PlaybackErrorCode.UNKNOWN,
            PlaybackErrorClassifier.fromBrowserPlayError("NotAllowedError", expires, expiredNow).code,
        )
    }
}
