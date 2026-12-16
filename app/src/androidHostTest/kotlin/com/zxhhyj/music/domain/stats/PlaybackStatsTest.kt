package com.zxhhyj.music.domain.stats

import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.music.platform.DateParts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 播放统计纯函数测试：日期回退、总览、排行、每日聚合。
 * Pure playback-statistics tests: date rollback, summary, rankings and daily aggregation.
 */
class PlaybackStatsTest {

    private val today = DateParts(year = 2026, month = 1, day = 2)

    private fun record(
        key: String,
        name: String,
        artist: String? = "Artist",
        album: String? = "Album",
        date: DateParts = today,
        listenedMs: Long = 60_000,
        completed: Boolean = false,
    ) = PlaybackRecord(
        songKey = key,
        songName = name,
        artistName = artist,
        albumName = album,
        coverUrl = null,
        sourceId = "local",
        data = "/music/$name.flac",
        year = date.year,
        month = date.month,
        day = date.day,
        listenedMs = listenedMs,
        completed = completed,
    )

    @Test
    fun previousDates_walksBackAcrossMonthAndYear() {
        val dates = PlaybackStats.previousDates(today, 7)
        assertEquals(
            listOf(
                DateParts(2025, 12, 27),
                DateParts(2025, 12, 28),
                DateParts(2025, 12, 29),
                DateParts(2025, 12, 30),
                DateParts(2025, 12, 31),
                DateParts(2026, 1, 1),
                DateParts(2026, 1, 2),
            ),
            dates,
        )
    }

    @Test
    fun previousDates_handlesLeapFebruary() {
        val dates = PlaybackStats.previousDates(DateParts(2024, 3, 1), 3)
        assertEquals(
            listOf(DateParts(2024, 2, 28), DateParts(2024, 2, 29), DateParts(2024, 3, 1)),
            dates,
        )
    }

    @Test
    fun summary_splitsTodayWeekAndTotal() {
        val records = listOf(
            record("a", "A", date = today, listenedMs = 60_000),
            record("b", "B", date = DateParts(2026, 1, 1), listenedMs = 120_000),
            record("c", "C", date = DateParts(2025, 12, 20), listenedMs = 300_000),
        )
        val summary = PlaybackStats.summary(records, today)
        assertEquals(3, summary.totalPlays)
        assertEquals(480_000, summary.totalListenedMs)
        assertEquals(180_000, summary.weekListenedMs)
        assertEquals(60_000, summary.todayListenedMs)
        assertEquals(3, summary.uniqueSongs)
        assertEquals(1, summary.uniqueArtists)
    }

    @Test
    fun topSongs_ordersByPlaysThenListenedTime() {
        val records = listOf(
            record("a", "A", listenedMs = 10_000),
            record("a", "A", listenedMs = 10_000),
            record("b", "B", listenedMs = 200_000),
            record("c", "C", listenedMs = 50_000),
            record("c", "C", listenedMs = 50_000),
        )
        val top = PlaybackStats.topSongs(records)
        // a 与 c 都是 2 次，c 收听时长更长，所以排前面。 / a and c share 2 plays; c listened longer so it ranks first.
        assertEquals(listOf("c", "a", "b"), top.map { it.songKey })
        assertEquals(2, top.first().plays)
        assertEquals(100_000, top.first().listenedMs)
    }

    @Test
    fun topArtistsAndAlbums_ignoreBlankNames() {
        val records = listOf(
            record("a", "A", artist = "周杰伦", album = "叶惠美"),
            record("b", "B", artist = "周杰伦", album = "叶惠美"),
            record("c", "C", artist = null, album = " "),
        )
        val artists = PlaybackStats.topArtists(records)
        assertEquals(1, artists.size)
        assertEquals("周杰伦", artists.first().name)
        assertEquals(2, artists.first().plays)
        assertTrue(PlaybackStats.topAlbums(records).none { it.name.isBlank() })
    }

    @Test
    fun daily_fillsGapsOldestFirst() {
        val records = listOf(
            record("a", "A", date = today, listenedMs = 60_000),
            record("b", "B", date = DateParts(2025, 12, 30), listenedMs = 30_000),
        )
        val daily = PlaybackStats.daily(records, today, 7)
        assertEquals(7, daily.size)
        assertEquals(DateParts(2025, 12, 27), daily.first().date)
        assertEquals(today, daily.last().date)
        assertEquals(30_000, daily.first { it.date == DateParts(2025, 12, 30) }.listenedMs)
        assertEquals(0, daily.first().listenedMs)
        assertEquals(1, daily.last().plays)
    }
}
