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

/**
 * 面向解码器的随机访问字节输入（阻塞语义，仅在解码/IO 线程调用）。
 * Blocking random-access byte input for decoders; call from decoder/IO threads only.
 */
interface MediaByteStream : AutoCloseable {
    /** 总字节长度；未知时返回 null。 */
    val size: Long?
    val seekable: Boolean get() = size != null

    /** 从 [offset] 读取最多 [length] 字节写入 [buffer]（从 0 开始）；EOF 返回 0 或 -1。 */
    fun readAt(offset: Long, buffer: ByteArray, length: Int): Int

    /** 异步中止进行中的网络读取；调用方随后仍需 [close] 释放文件句柄。 */
    fun cancel() {}

    override fun close() {}
}

/** 解码输入：完整本地文件，或支持按需 Range 回填并最终落盘缓存的随机访问流。 */
sealed interface MediaInput : AutoCloseable {
    data class LocalFile(val path: String) : MediaInput {
        override fun close() {}
    }

    data class Stream(
        val stream: MediaByteStream,
        val hint: String? = null,
    ) : MediaInput {
        override fun close() = stream.close()
    }
}

interface MediaDataSource {
    suspend fun open(source: PlaybackSource, offset: Long = 0L): MediaReadSession
    suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit = {}): String

    /**
     * 优先返回完整本地文件；支持 Range 的远程资源可返回 [MediaInput.Stream] 边下边播，
     * 全部区间下载完成后自动原子提交为正式缓存并回调 [onCached]。
     * Defaults to full [localize] for backward compatibility.
     */
    suspend fun openInput(
        source: PlaybackSource,
        onProgress: (Float?) -> Unit = {},
        onCached: (suspend (localPath: String) -> Unit)? = null,
    ): MediaInput = MediaInput.LocalFile(localize(source, onProgress))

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
