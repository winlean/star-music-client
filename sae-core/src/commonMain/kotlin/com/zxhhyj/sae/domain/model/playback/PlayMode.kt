package com.zxhhyj.sae.domain.model.playback

import kotlinx.serialization.Serializable

/**
 * 播放模式（从 domain/playback 下沉到 model，使 data 层设置可以只依赖 model）。
 * Play mode, moved from domain/playback into the model so the data-layer settings only depend on model.
 */
@Serializable
enum class PlayMode {
    SINGLE_LOOP,
    LIST_LOOP,
    RANDOM,
}
