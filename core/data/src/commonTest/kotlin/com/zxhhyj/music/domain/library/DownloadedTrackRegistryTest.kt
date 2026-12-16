package com.zxhhyj.music.domain.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DownloadedTrackRegistryTest {

    private fun entry(key: String, location: String = "/downloads/$key.mp3") =
        DownloadedTrack(cacheKey = key, location = location, size = 10L, songName = key)

    @Test
    fun `record keeps one entry per cache key`() {
        val list = emptyList<DownloadedTrack>()
            .withDownloadedTrack(entry("a", "/old"))
            .withDownloadedTrack(entry("a", "/new"))
            .withDownloadedTrack(entry("b"))

        assertEquals(2, list.size)
        assertEquals("/new", list.downloadedTrackOf("a")?.location)
        assertEquals("b", list.downloadedTrackOf("b")?.songName)
    }

    @Test
    fun `lookup returns null for unknown key`() {
        assertNull(emptyList<DownloadedTrack>().downloadedTrackOf("missing"))
    }

    @Test
    fun `remove returns entry and drops it`() {
        val list = listOf(entry("a"), entry("b"))
        val (next, removed) = list.withoutDownloadedTrack("a")

        assertEquals("a", removed?.cacheKey)
        assertEquals(1, next.size)
        assertNull(next.downloadedTrackOf("a"))
    }

    @Test
    fun `remove unknown key keeps list unchanged`() {
        val list = listOf(entry("a"))
        val (next, removed) = list.withoutDownloadedTrack("x")

        assertNull(removed)
        assertSame(list, next)
    }

    @Test
    fun `local copy removal drops registration only after file deletion succeeds`() {
        val list = listOf(entry("a", "/downloads/a.mp3"), entry("b", "/downloads/b.mp3"))
        val deleted = mutableListOf<String>()

        val (next, removed) = list.withoutLocalCopy("a") { location ->
            deleted += location
            true
        }

        assertEquals(listOf("/downloads/a.mp3"), deleted)
        assertEquals(true, removed)
        assertEquals(listOf("b"), next.map { it.cacheKey })
    }

    @Test
    fun `local copy removal failure keeps registration unchanged`() {
        val list = listOf(entry("a", "/downloads/a.mp3"))

        val (next, removed) = list.withoutLocalCopy("a") { false }

        assertEquals(false, removed)
        assertSame(list, next)
        assertEquals("/downloads/a.mp3", next.downloadedTrackOf("a")?.location)
    }

    @Test
    fun `missing local copy does not invoke file deletion`() {
        val list = listOf(entry("a"))
        var invoked = false

        val (next, removed) = list.withoutLocalCopy("missing") {
            invoked = true
            true
        }

        assertEquals(false, removed)
        assertEquals(false, invoked)
        assertSame(list, next)
    }

    @Test
    fun `cross account keys are isolated when removing local copies`() {
        val list = listOf(entry("source-a:track-1", "/downloads/a.mp3"), entry("source-b:track-1", "/downloads/b.mp3"))

        val (next, removed) = list.withoutLocalCopy("source-a:track-1") { true }

        assertEquals(true, removed)
        assertEquals(listOf("source-b:track-1"), next.map { it.cacheKey })
        assertEquals("/downloads/b.mp3", next.downloadedTrackOf("source-b:track-1")?.location)
    }

    @Test
    fun `visible downloads are scoped to the owning source`() {
        val list = listOf(
            DownloadedTrack(
                cacheKey = "source-a|track-1",
                location = "/downloads/a.mp3",
                songName = "A",
                sourceId = "source-a",
            ),
            DownloadedTrack(
                cacheKey = "source-b|track-1",
                location = "/downloads/b.mp3",
                songName = "B",
                sourceId = "source-b",
            ),
        )

        assertEquals(listOf("source-a|track-1"), list.filter { it.belongsTo("source-a") }.map { it.cacheKey })
        assertFalse(list.first().belongsTo("source-b"))
        assertFalse(list.first().belongsTo(""))
        assertEquals("source-b", list.last().sourceId)
    }

    @Test
    fun `local copy removal is authorized by actual identity not the song source`() {
        val sourceA = "source-a"
        val sourceB = "source-b"
        val trackA = DownloadedTrack(
            cacheKey = "source-a|track-1",
            location = "/downloads/a.mp3",
            songName = "A",
            sourceId = sourceA,
            itemKey = "track-1",
        )

        assertTrue(canRemoveLocalCopy(trackA, sourceA), "A 可以删除自己的下载")
        assertFalse(canRemoveLocalCopy(trackA, sourceB), "B 不能通过旧歌曲菜单删除 A 的文件")
        assertFalse(canRemoveLocalCopy(trackA, null), "退出后不能删除 A 的文件")
        assertFalse(canRemoveLocalCopy(trackA, " "), "空白身份不能删除")
        assertTrue(canRemoveLocalCopy(trackA, sourceA), "重新登录 A 后仍可正常删除")
        assertFalse(canRemoveLocalCopy(null, sourceA), "不存在的登记不能删除")
    }
}
