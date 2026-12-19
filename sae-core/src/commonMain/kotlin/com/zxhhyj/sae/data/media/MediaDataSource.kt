package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.domain.model.media.PlaybackSource
import kotlinx.io.Source

/** The caller owns the opened source and must close the session. */
interface MediaReadSession : AutoCloseable {
    val source: Source
    val sizeBytes: Long?
    val localPath: String?
    val startOffset: Long
    override fun close()
}

interface MediaDataSource {
    suspend fun open(source: PlaybackSource, offset: Long = 0L): MediaReadSession
    suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit = {}): String
    /** 播放器不再使用该 source 时释放它可能持有的临时句柄；默认无操作。 */
    suspend fun releaseSource(source: PlaybackSource) {}
    fun listCachedFiles(): Map<String, String>

    /**
     * 删除某首歌的临时缓存（key 与 `playbackCacheKey(sourceId, itemKey)` 一致）。
     *
     * 只实现「本地有文件系统缓存」的平台需要覆盖；浏览器等无缓存目录的平台返回 false。
     */
    suspend fun deleteCached(cacheKey: String): Boolean = false
}
