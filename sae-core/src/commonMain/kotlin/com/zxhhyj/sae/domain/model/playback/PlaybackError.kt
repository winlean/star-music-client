package com.zxhhyj.sae.domain.model.playback

/**
 * 播放失败的类型化结果。
 *
 * 平台播放器只上报「失败类型 + 原始 detail（URI / 异常信息 / HTTP 状态码）」，不生成任何界面文案；
 * 具体显示哪个字符串由 UI 层根据 [PlaybackErrorCode] 决定（与 `AuthError` 同一模式）。
 * Typed playback failure. Platform players report the failure kind and the raw detail (URI / exception
 * message / HTTP status), but never produce UI copy; the UI maps [PlaybackErrorCode] to localized
 * strings.
 */
data class PlaybackError(
    val code: PlaybackErrorCode,
    val detail: String? = null,
)

/** 播放失败类型；新增类型时 UI 侧必须补映射。 / Playback failure kinds; the UI maps each one. */
enum class PlaybackErrorCode {
    /** 平台解码器缺失或无法解码该文件。 / The platform decoder is missing or cannot decode the file. */
    DECODER_UNAVAILABLE,

    /** 容器、扩展名或编码不在客户端可播放格式能力表内。 */
    UNSUPPORTED_FORMAT,

    /** 远程音频下载到本地缓存失败。 / Downloading remote audio into the local cache failed. */
    DOWNLOAD_FAILED,

    /** 本地文件已不存在或无法访问。 / The local file is missing or inaccessible. */
    LOCAL_FILE_UNAVAILABLE,

    /** 播放票据已过期且服务端拒绝访问（401/403/410，且票据有效期已过）。 */
    TICKET_EXPIRED,

    /** 无法归类的播放失败。 / Unclassified playback failures. */
    UNKNOWN,
}


/** 下载/取流被服务端以某个 HTTP 状态拒绝；供播放器做真实错误分类。 */
class PlaybackDownloadException(
    val httpStatus: Int,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
