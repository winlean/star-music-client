package com.zxhhyj.music.domain.model.stats

/** 总览统计。 / Summary stats. */
data class StatsSummary(
    val totalPlays: Int,
    val totalListenedMs: Long,
    val weekListenedMs: Long,
    val todayListenedMs: Long,
    val uniqueSongs: Int,
    val uniqueArtists: Int,
)

/** 单曲排行项。 / One ranked song. */
data class SongStats(
    val songKey: String,
    val songName: String,
    val artistName: String?,
    val coverUrl: String?,
    val data: String,
    val sourceId: String?,
    val plays: Int,
    val listenedMs: Long,
)

/** 歌手/专辑排行项。 / One ranked artist or album. */
data class NamedStats(
    val name: String,
    val coverUrl: String?,
    val plays: Int,
    val listenedMs: Long,
)
