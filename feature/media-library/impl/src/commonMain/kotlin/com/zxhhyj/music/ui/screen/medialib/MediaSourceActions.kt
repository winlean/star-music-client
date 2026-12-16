package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.music.domain.library.MediaLibraryController

import androidx.compose.runtime.Composable
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ScanError
import com.zxhhyj.sae.domain.model.media.ScanRejection
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.music.resources.source_refresh_done
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.local_media_libs
import com.zxhhyj.music.resources.playback_error_local_file_unavailable
import com.zxhhyj.music.resources.source_error_invalid_config
import com.zxhhyj.music.resources.source_error_io
import com.zxhhyj.music.resources.source_error_network
import com.zxhhyj.music.resources.source_error_not_found
import com.zxhhyj.music.resources.source_error_rate_limited
import com.zxhhyj.music.resources.source_error_unauthorized
import com.zxhhyj.music.resources.source_error_unknown
import com.zxhhyj.music.resources.source_error_unsupported
import com.zxhhyj.music.resources.source_provider_local
import com.zxhhyj.music.resources.source_provider_navidrome
import com.zxhhyj.music.resources.star_music_cloud
import com.zxhhyj.music.resources.source_status_disabled
import com.zxhhyj.music.resources.source_status_not_synced
import com.zxhhyj.music.resources.source_status_ready
import com.zxhhyj.music.resources.source_status_syncing
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Provider 错误码到界面文案资源的映射；新增 [ProviderErrorCode] 时 UI 侧必须补映射。
 * Maps provider error codes to UI copy; every new [ProviderErrorCode] must be mapped here.
 */
private fun providerErrorResource(code: ProviderErrorCode): StringResource = when (code) {
    ProviderErrorCode.UNAUTHORIZED -> Res.string.source_error_unauthorized
    ProviderErrorCode.NOT_FOUND -> Res.string.source_error_not_found
    ProviderErrorCode.LOCAL_FILE_UNAVAILABLE -> Res.string.playback_error_local_file_unavailable
    ProviderErrorCode.NETWORK -> Res.string.source_error_network
    ProviderErrorCode.RATE_LIMITED -> Res.string.source_error_rate_limited
    ProviderErrorCode.UNSUPPORTED -> Res.string.source_error_unsupported
    ProviderErrorCode.INVALID_CONFIG -> Res.string.source_error_invalid_config
    ProviderErrorCode.IO -> Res.string.source_error_io
    ProviderErrorCode.UNKNOWN -> Res.string.source_error_unknown
}

/** 来源错误文案：按错误码映射资源，detail 非空时追加原始详情。/ Source error copy: map the code and append the raw detail when present. */
@Composable
fun providerErrorText(error: ProviderError): String =
    appendProviderErrorDetail(stringResource(providerErrorResource(error.code)), error.message)

/**
 * 协程 / Toast 场景下的同一套映射。
 * Same mapping for coroutine / toast call sites (a [LaunchedEffect] body cannot call [stringResource]).
 */
suspend fun providerErrorToastText(error: ProviderError): String =
    appendProviderErrorDetail(getString(providerErrorResource(error.code)), error.message)

/** 持久化的错误码名称反解成类型；未知或旧值按 UNKNOWN 处理。/ Resolve a persisted code name; unknown or legacy values fall back to UNKNOWN. */
private fun providerErrorCodeOf(name: String?): ProviderErrorCode = when (name) {
    "INDEX_WRITE" -> ProviderErrorCode.IO
    else -> ProviderErrorCode.entries.firstOrNull { it.name == name } ?: ProviderErrorCode.UNKNOWN
}

private fun appendProviderErrorDetail(base: String, detail: String?): String =
    if (detail.isNullOrBlank()) base else "${base}: ${detail}"

/** 仅把当次操作的失败映射为一次性提示。/ Maps only this operation's failure to one-time feedback. */
suspend fun scanFailureText(result: ScanResult): String? = when (result) {
    is ScanResult.Committed, ScanResult.Busy -> null
    is ScanResult.Failed -> when (val error = result.error) {
        is ScanError.Provider -> providerErrorToastText(error.error)
        is ScanError.IndexWrite -> getString(Res.string.source_error_io)
    }
    is ScanResult.Rejected -> getString(when (result.reason) {
        ScanRejection.SOURCE_NOT_FOUND -> Res.string.source_error_not_found
        ScanRejection.SOURCE_DISABLED -> Res.string.source_status_disabled
        ScanRejection.PROVIDER_UNAVAILABLE -> Res.string.source_error_unsupported
        ScanRejection.SOURCE_CHANGED, ScanRejection.NO_ITEMS, ScanRejection.INVALID_ITEMS ->
            Res.string.source_error_invalid_config
    })
}

suspend fun postScanFeedback(result: ScanResult) {
    val message = if (result is ScanResult.Committed) getString(Res.string.source_refresh_done)
        else scanFailureText(result)
    message?.let(ComposeToast::postToast)
}

/** 保存来源失败只提示本次操作，不替换已加载目录。/ A failed source write reports only that action without replacing the loaded catalog. */
suspend fun runSourceChange(change: suspend () -> Unit): Boolean = try {
    change()
    true
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    ComposeToast.postToast(getString(Res.string.source_error_io))
    false
}

/** 内置本地来源的展示名；只在用户未改名时本地化。/ Display name of the built-in local source, localized unless the user renamed it. */
fun localLibraryNameResource(): StringResource = Res.string.local_media_libs


/** 仅本地化内置来源的默认名称，保留用户自定义名称。
*/
@Composable
fun sourceDisplayName(source: MediaSource): String = when {
    source.providerType == MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD ->
        stringResource(Res.string.star_music_cloud).ifBlank { source.displayName }
    source.id == LOCAL_MEDIA_SOURCE_ID && source.displayName == LocalMediaSource.displayName -> stringResource(localLibraryNameResource())
    else -> source.displayName
}

/** 来源类型只影响展示，不改变页面与操作规则。/ Provider type affects presentation only, not source behavior. */
@Composable
fun sourceProviderLabel(source: MediaSource): String = when (source.providerType) {
    MediaLibraryController.PROVIDER_LOCAL -> stringResource(localProviderNameResource())
    MediaLibraryController.PROVIDER_NAVIDROME -> stringResource(Res.string.source_provider_navidrome)
    MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD ->
        stringResource(Res.string.star_music_cloud).ifBlank { "Star Music Cloud" }
    else -> source.providerType.uppercase()
}

/** 所有来源共用同一套状态文案。/ Shared status text for every media source. */
@Composable
fun sourceStatusText(source: MediaSource, state: MediaSourceState?): String {
    if (!source.enabled) return stringResource(Res.string.source_status_disabled)
    return when (state?.status) {
        MediaLibraryController.STATUS_SYNCING -> stringResource(Res.string.source_status_syncing)
        MediaLibraryController.STATUS_READY -> stringResource(Res.string.source_status_ready)
        MediaLibraryController.STATUS_ERROR -> providerErrorText(
            ProviderError(
                code = providerErrorCodeOf(state.errorCode),
                message = state.errorMessage.orEmpty(),
            )
        )

        else -> stringResource(Res.string.source_status_not_synced)
    }
}
