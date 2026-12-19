package com.zxhhyj.music.ui.component

import androidx.compose.runtime.Composable
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.playback_error_decoder_unavailable
import com.zxhhyj.music.resources.playback_error_download_failed
import com.zxhhyj.music.resources.playback_error_local_file_unavailable
import com.zxhhyj.music.resources.playback_error_ticket_expired
import com.zxhhyj.music.resources.playback_error_unsupported_format
import com.zxhhyj.music.resources.playback_error_unknown
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * 播放错误码到界面文案的映射；新增 [PlaybackErrorCode] 时 UI 侧必须补映射。
 * Maps playback error codes to UI copy; every new [PlaybackErrorCode] must be mapped here.
 */
private fun playbackErrorResource(code: PlaybackErrorCode): StringResource = when (code) {
    PlaybackErrorCode.DECODER_UNAVAILABLE -> Res.string.playback_error_decoder_unavailable
    PlaybackErrorCode.UNSUPPORTED_FORMAT -> Res.string.playback_error_unsupported_format
    PlaybackErrorCode.DOWNLOAD_FAILED -> Res.string.playback_error_download_failed
    PlaybackErrorCode.LOCAL_FILE_UNAVAILABLE -> Res.string.playback_error_local_file_unavailable
    PlaybackErrorCode.TICKET_EXPIRED -> Res.string.playback_error_ticket_expired
    PlaybackErrorCode.UNKNOWN -> Res.string.playback_error_unknown
}

/**
 * Composable 场景的播放错误文案：按错误码映射资源，detail 非空时追加原始 detail。
 * Playback error copy for composable call sites: map the code to a resource and append the raw detail
 * when present.
 */
@Composable
fun playbackErrorText(error: PlaybackError): String =
    appendPlaybackErrorDetail(stringResource(playbackErrorResource(error.code)), error.detail)

/**
 * 协程 / Toast 场景的同一映射（[androidx.compose.runtime.LaunchedEffect] 内不能调用 [stringResource]）。
 * Same mapping for coroutine / toast call sites (a [LaunchedEffect] body cannot call [stringResource]).
 */
suspend fun playbackErrorToastText(error: PlaybackError): String =
    appendPlaybackErrorDetail(getString(playbackErrorResource(error.code)), error.detail)

private fun appendPlaybackErrorDetail(base: String, detail: String?): String =
    if (detail.isNullOrBlank()) base else "$base：$detail"
