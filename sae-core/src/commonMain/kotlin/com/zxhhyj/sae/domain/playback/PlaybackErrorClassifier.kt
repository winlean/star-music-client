package com.zxhhyj.sae.domain.playback

import com.zxhhyj.sae.domain.model.playback.PlaybackDownloadException
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode

/**
 * 平台播放器把底层失败映射为类型化错误。
 *
 * 只有「服务端明确拒绝（401/403/410）且票据有效期已过」才判定为 TICKET_EXPIRED，
 * 供播放引擎在确认过期后最多续票重试一次；其余失败不得触发续票重试。
 */
object PlaybackErrorClassifier {

    fun isTicketExpired(expiresAtEpochMs: Long?, nowMillis: Long): Boolean =
        expiresAtEpochMs != null && nowMillis >= expiresAtEpochMs

    fun fromPcmFailure(
        error: Throwable,
        expiresAtEpochMs: Long?,
        nowMillis: Long,
        decoderUnavailable: Boolean = false,
    ): PlaybackError {
        val detail = error.message
        if (decoderUnavailable) return PlaybackError(PlaybackErrorCode.DECODER_UNAVAILABLE, detail)
        val status = (error as? PlaybackDownloadException)?.httpStatus
        if (status != null) {
            val expired = isTicketExpired(expiresAtEpochMs, nowMillis)
            return when {
                status in setOf(401, 403, 410) && expired ->
                    PlaybackError(PlaybackErrorCode.TICKET_EXPIRED, "HTTP $status")
                else -> PlaybackError(PlaybackErrorCode.DOWNLOAD_FAILED, detail ?: "HTTP $status")
            }
        }
        if (error is kotlinx.io.IOException) return PlaybackError(PlaybackErrorCode.DOWNLOAD_FAILED, detail)
        return PlaybackError(PlaybackErrorCode.UNKNOWN, detail ?: "PCM audio playback failed")
    }

    fun fromBrowserMediaError(
        mediaErrorCode: Int?,
        detail: String?,
        expiresAtEpochMs: Long?,
        nowMillis: Long,
    ): PlaybackError {
        val expired = isTicketExpired(expiresAtEpochMs, nowMillis)
        return when {
            expired && mediaErrorCode == 4 ->
                PlaybackError(PlaybackErrorCode.TICKET_EXPIRED, detail?.ifBlank { null } ?: "HTTP 403")
            mediaErrorCode == 3 -> PlaybackError(PlaybackErrorCode.DECODER_UNAVAILABLE, detail)
            mediaErrorCode == 2 || mediaErrorCode == 4 ->
                PlaybackError(PlaybackErrorCode.DOWNLOAD_FAILED, detail?.ifBlank { null })
            else -> PlaybackError(PlaybackErrorCode.UNKNOWN, detail?.ifBlank { null })
        }
    }

    fun fromBrowserPlayError(
        detail: String?,
        expiresAtEpochMs: Long?,
        nowMillis: Long,
    ): PlaybackError {
        val expired = isTicketExpired(expiresAtEpochMs, nowMillis)
        return if (expired) PlaybackError(PlaybackErrorCode.TICKET_EXPIRED, detail)
        else PlaybackError(PlaybackErrorCode.UNKNOWN, detail)
    }
}
