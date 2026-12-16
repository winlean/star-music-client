package com.zxhhyj.music.domain.stats

import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.music.platform.DateParts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaybackStatsVisibilityTest {

    private val cloudA = "star-music-cloud:https%3A%2F%2Fmusic.example.com:user-a"
    private val cloudB = "star-music-cloud:https%3A%2F%2Fmusic.example.com:user-b"
    private val localSource = "local"
    private val navidrome = "navidrome:server"

    private fun record(name: String, sourceId: String? = null, day: Int = 1) = PlaybackRecord(
        songKey = "$sourceId::$name",
        songName = name,
        artistName = "artist-$name",
        albumName = "album-$name",
        sourceId = sourceId,
        data = "data-$name",
        year = 2026,
        month = 12,
        day = day,
        listenedMs = 60_000L,
    )

    private fun sample() = listOf(
        record("cloud-a", cloudA, day = 1),
        record("cloud-b", cloudB, day = 2),
        record("local", localSource, day = 3),
        record("nav", navidrome, day = 4),
        record("legacy", null, day = 5),
    )

    @Test
    fun `current account sees own cloud history plus local and other sources`() {
        val visible = StatsController.visibleRecords(sample(), cloudA)
        assertEquals(setOf("cloud-a", "local", "nav", "legacy"), visible.map { it.songName }.toSet())
    }

    @Test
    fun `signed out hides all cloud history but keeps local and other sources`() {
        val visible = StatsController.visibleRecords(sample(), null)
        assertEquals(setOf("local", "nav", "legacy"), visible.map { it.songName }.toSet())
        assertTrue(visible.none { StatsController.isCloudSource(it.sourceId.orEmpty()) })
    }

    @Test
    fun `recent and rankings only count visible records`() {
        val visible = StatsController.visibleRecords(sample(), cloudA)
        val today = DateParts(2026, 12, 5)

        val recent = PlaybackStats.recent(visible, 12)
        assertEquals(setOf("cloud-a", "local", "nav", "legacy"), recent.map { it.songName }.toSet())

        val topSongs = PlaybackStats.topSongs(visible)
        assertEquals(setOf("cloud-a", "local", "nav", "legacy"), topSongs.map { it.songName }.toSet())

        val topArtists = PlaybackStats.topArtists(visible)
        assertEquals(
            setOf("artist-cloud-a", "artist-local", "artist-nav", "artist-legacy"),
            topArtists.map { it.name }.toSet(),
        )

        val summary = PlaybackStats.summary(visible, today)
        assertEquals(4, summary.totalPlays)
        assertEquals(4 * 60_000L, summary.totalListenedMs)
    }

    @Test
    fun `account switch swaps cloud history only`() {
        val visibleB = StatsController.visibleRecords(sample(), cloudB)
        assertEquals(setOf("cloud-b", "local", "nav", "legacy"), visibleB.map { it.songName }.toSet())
    }
}
