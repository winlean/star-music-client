package com.zxhhyj.music.domain.model.stats

import kotlinx.serialization.Serializable

/**
 * 一次播放记录：一首歌从开始播到切走/暂停超时算一条。
 * A playback record: one song from starting until switching away or pausing for too long.
 */
@Serializable
data class PlaybackRecord(
    val songKey: String,
    val songName: String,
    val artistName: String? = null,
    val albumName: String? = null,
    val coverUrl: String? = null,
    val sourceId: String? = null,
    val data: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val listenedMs: Long,
    val completed: Boolean = false,
)
