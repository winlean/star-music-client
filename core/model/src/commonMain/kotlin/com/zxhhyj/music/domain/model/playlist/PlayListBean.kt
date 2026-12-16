package com.zxhhyj.music.domain.model.playlist

import kotlinx.serialization.Serializable

/**
 * 播放列表。
 */
@Serializable
data class PlayListBean(
    val uuid: String,
    val name: String,
    val songDataList: List<String>
)
