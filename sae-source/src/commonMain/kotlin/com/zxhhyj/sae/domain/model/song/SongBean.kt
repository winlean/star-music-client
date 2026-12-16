package com.zxhhyj.sae.domain.model.song

import kotlinx.serialization.Serializable

/**
 * 本地标签读取的兼容音轨记录；仅含数据，不依赖应用设置、UI 或平台 API。
 * SAE 来源将它归一成 MediaItem，应用仍可使用原字段/包名读取历史 JSON。
 * Legacy track metadata record. Its serialized shape stays unchanged; source adapters normalize it
 * to MediaItem. No application or platform dependencies.
 */
@Serializable
data class SongBean(
    val coverUrl: String?,
    val albumName: String?,
    val artistName: String?,
    val duration: Long?,
    val data: String,
    val dateModified: Long,
    val songName: String,
    val size: Long,
    val id: Long?,
    val bitrate: Int?,
    val samplingRate: Int?,
    val lyric: String?,
    val channels: Int,
    val encoder: String?,
    val genre: String?,
    val bitDepth: Int?,
    /** 媒体源 ID；旧数据缺失时按本地媒体处理。 */
    val sourceId: String? = null,
    /** 媒体 MIME 类型（云曲目来自曲库索引），用于下载时推导真实音频扩展名。 */
    val mimeType: String? = null,
)
