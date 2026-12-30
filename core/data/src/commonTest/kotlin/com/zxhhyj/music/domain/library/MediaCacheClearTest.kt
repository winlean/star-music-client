package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.MediaReadSession
import com.zxhhyj.sae.domain.model.media.DownloadState
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 「清除临时缓存」只删本机缓存副本：不碰云端文件，也不冒充用户下载。
 */
class MediaCacheClearTest {

    private class FakeDataSource(initial: Map<String, String>) : MediaDataSource {
        val files = initial.toMutableMap()

        override suspend fun open(source: PlaybackSource, offset: Long): MediaReadSession =
            error("not needed")

        override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String =
            error("not needed")

        override fun listCachedFiles(): Map<String, String> = files.toMap()

        override suspend fun deleteCached(cacheKey: String): Boolean = files.remove(cacheKey) != null
    }

    @Test
    fun playbackProgressAdvancesAndIsRemovedOnSkip() {
        val initial = mapOf<String, DownloadState>("other" to DownloadState.Cached)
        val started = initial.withPlaybackProgress("track", DownloadState.Streaming(0.0625f))
        val updated = started.withPlaybackProgress("track", DownloadState.Streaming(0.1875f))
        assertEquals(DownloadState.Streaming(0.1875f), updated["track"])
        assertEquals(initial, updated.withPlaybackProgress("track", null))
    }

    @Test
    fun playbackUpdatesNeverReplaceCompletedCacheOrEditProgress() {
        for (state in listOf(DownloadState.Cached, DownloadState.Downloading(0.3f))) {
            val other = mapOf<String, DownloadState>("track" to state)
            assertEquals(other, other.withPlaybackProgress("track", DownloadState.Streaming(0.0625f)))
            assertEquals(other, other.withPlaybackProgress("track", null))
        }
    }

    @Test
    fun `clears every cached file and reports the count`() = runBlocking {
        val data = FakeDataSource(mapOf("a" to "/cache/a.mp3", "b" to "/cache/b.mp3"))
        assertEquals(2, clearPlaybackCache(data))
        assertEquals(emptyMap(), data.files)
        assertEquals(0, clearPlaybackCache(data), "重复清理不应报错")
    }

    @Test
    fun `empty cache clears nothing`() = runBlocking {
        assertEquals(0, clearPlaybackCache(FakeDataSource(emptyMap())))
    }
}
