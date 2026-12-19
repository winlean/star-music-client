package com.zxhhyj.sae.domain.model.media

import kotlinx.serialization.Serializable

/** provider 解析出的播放地址。 / Playback source resolved by a provider. */
@Serializable
data class PlaybackSource(
    val uri: String,
    val headers: Map<String, String> = emptyMap(),
    val sourceId: String? = null,
    val itemKey: String? = null,
    val mimeType: String? = null,
    val expiresAtEpochMs: Long? = null,
    val cacheKey: String? = null,
    /**
     * 当 [uri] 只是临时打开句柄（例如鸿蒙 `/proc/self/fd/<fd>`）时，保留可重新解析的原始
     * 本地条目 URI；句柄释放或过期后用它换取新的句柄。普通播放地址无需填写。
     */
    val reopenUri: String? = null,
)
