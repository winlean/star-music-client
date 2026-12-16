package com.zxhhyj.music.domain.stats

import com.zxhhyj.music.domain.model.stats.NamedStats
import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.music.domain.model.stats.SongStats
import com.zxhhyj.music.domain.model.stats.StatsSummary
import com.zxhhyj.music.platform.DateParts

/**
 * 某一天的听歌统计。 / Per-day listening stats.
 *
 * 仍依赖 [DateParts]（当前在 platform 包）。等 `DateParts` 按架构文档迁入
 * `domain/model/DateParts.kt` 后，本类应随其它统计模型移入
 * `domain/model/stats/StatsModels.kt`。
 * Still depends on [DateParts] (currently in platform). Once DateParts moves into
 * `domain/model/DateParts.kt` per the architecture doc, this class should join the other stats
 * models in `domain/model/stats/StatsModels.kt`.
 */
data class DailyStats(
    val date: DateParts,
    val listenedMs: Long,
    val plays: Int,
)

/**
 * 播放统计的纯函数：全部输入都是记录列表，便于测试，不依赖存储与界面。
 * Pure playback-statistics functions: everything takes the record list, so it stays testable and free
 * of storage or UI dependencies.
 */
object PlaybackStats {

    fun summary(records: List<PlaybackRecord>, today: DateParts): StatsSummary {
        val weekDates = previousDates(today, 7).toSet()
        var total = 0L
        var week = 0L
        var day = 0L
        records.forEach { record ->
            total += record.listenedMs
            if (record.date() in weekDates) week += record.listenedMs
            if (record.date() == today) day += record.listenedMs
        }
        return StatsSummary(
            totalPlays = records.size,
            totalListenedMs = total,
            weekListenedMs = week,
            todayListenedMs = day,
            uniqueSongs = records.map { it.songKey }.distinct().size,
            uniqueArtists = records.mapNotNull { it.artistName?.takeIf(String::isNotBlank) }.distinct().size,
        )
    }

    fun topSongs(records: List<PlaybackRecord>, limit: Int = 10): List<SongStats> =
        records.groupBy { it.songKey }
            .map { (key, group) ->
                val first = group.first()
                SongStats(
                    songKey = key,
                    songName = first.songName,
                    artistName = first.artistName,
                    coverUrl = first.coverUrl,
                    data = first.data,
                    sourceId = first.sourceId,
                    plays = group.size,
                    listenedMs = group.sumOf { it.listenedMs },
                )
            }
            .sortedWith(compareByDescending<SongStats> { it.plays }.thenByDescending { it.listenedMs })
            .take(limit)

    fun topArtists(records: List<PlaybackRecord>, limit: Int = 10): List<NamedStats> =
        topNamed(records, limit) { it.artistName }

    fun topAlbums(records: List<PlaybackRecord>, limit: Int = 10): List<NamedStats> =
        topNamed(records, limit) { it.albumName }

    private fun topNamed(
        records: List<PlaybackRecord>,
        limit: Int,
        nameOf: (PlaybackRecord) -> String?,
    ): List<NamedStats> = records
        .filter { !nameOf(it).isNullOrBlank() }
        .groupBy { nameOf(it)!! }
        .map { (name, group) ->
            NamedStats(
                name = name,
                coverUrl = group.first().coverUrl,
                plays = group.size,
                listenedMs = group.sumOf { it.listenedMs },
            )
        }
        .sortedWith(compareByDescending<NamedStats> { it.plays }.thenByDescending { it.listenedMs })
        .take(limit)

    fun recent(records: List<PlaybackRecord>, limit: Int = 12): List<PlaybackRecord> =
        records.take(limit)

    /**
     * 最近 [days] 天的每日统计，按时间从旧到新；缺数据的日期补 0。
     * Daily stats for the last [days] days, oldest first, with zero-filled gaps.
     */
    fun daily(records: List<PlaybackRecord>, today: DateParts, days: Int = 7): List<DailyStats> {
        val dates = previousDates(today, days)
        val grouped = records.groupBy { it.date() }
        return dates.map { date ->
            val sameDay = grouped[date].orEmpty()
            DailyStats(
                date = date,
                listenedMs = sameDay.sumOf { it.listenedMs },
                plays = sameDay.size,
            )
        }
    }

    /** 从 [today] 往前 [count] 天（含今天），从旧到新。 / [count] days ending today, oldest first. */
    fun previousDates(today: DateParts, count: Int): List<DateParts> {
        if (count <= 0) return emptyList()
        return (count - 1 downTo 0).map { minusDays(today, it) }
    }

    private fun minusDays(date: DateParts, days: Int): DateParts {
        var year = date.year
        var month = date.month
        var day = date.day
        repeat(days) {
            day -= 1
            if (day < 1) {
                month -= 1
                if (month < 1) {
                    month = 12
                    year -= 1
                }
                day = daysInMonth(year, month)
            }
        }
        return DateParts(year = year, month = month, day = day)
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 30
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

    private fun PlaybackRecord.date(): DateParts = DateParts(year = year, month = month, day = day)
}
