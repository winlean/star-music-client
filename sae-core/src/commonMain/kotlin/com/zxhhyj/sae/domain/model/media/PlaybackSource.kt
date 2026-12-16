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
)
