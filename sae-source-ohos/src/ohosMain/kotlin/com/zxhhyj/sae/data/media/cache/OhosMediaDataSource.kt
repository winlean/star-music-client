@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.io.files.Path
import platform.posix.EINTR
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_RDWR
import platform.posix.S_IRGRP
import platform.posix.S_IROTH
import platform.posix.S_IRUSR
import platform.posix.S_IWUSR
import platform.posix.close as posixClose
import platform.posix.errno
import platform.posix.fsync as posixFsync
import platform.posix.open as posixOpen
import platform.posix.pread as posixPread
import platform.posix.pwrite as posixPwrite
import platform.posix.strerror
import kotlin.concurrent.Volatile

fun createOhosMediaDataSource(
    cacheDirectory: String,
    http: MediaHttpTransport,
    reopenLocal: suspend (String) -> String?,
): MediaDataSource {
    val files = FileMediaDataSource(
        http = http,
        cacheDirectory = Path(cacheDirectory),
        resolveLocalPath = { it.removePrefix("file://").removePrefix("file:") },
        rangeFileFactory = { path -> OhosRangeCacheFile(path) },
    )
    val leaseLock = Mutex()
    val localLeases = mutableMapOf<String, Int>()
    return object : MediaDataSource by files {
        override suspend fun openInput(
            source: PlaybackSource,
            onProgress: (Float?) -> Unit,
            onCached: (suspend (localPath: String) -> Unit)?,
        ): MediaInput {
            val originalUri = source.reopenUri
            if (originalUri != null || source.uri.startsWith("/proc/")) {
                return MediaInput.LocalFile(localize(source, onProgress))
            }
            return files.openInput(source, onProgress, onCached)
        }

        override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String {
            // ArkTS 的 /proc 路径会随租约关闭；拿到路径后立刻 open 一份归 Kotlin 所有的 fd，
            // 整个播放源生命周期都用它。切歌/失败时由播放器调用 releaseSource 关闭。
            val originalUri = source.reopenUri
            if (originalUri != null || source.uri.startsWith("/proc/")) {
                if (originalUri == null) {
                    throw IOException("Local media source has no reopen URI: ${source.uri}")
                }
                return leaseLock.withLock {
                    val existing = localLeases[originalUri]
                    if (existing != null) return@withLock "/proc/self/fd/$existing"

                    currentCoroutineContext().ensureActive()
                    val path = reopenLocal(originalUri)
                        ?: throw IOException("Local media is no longer available: $originalUri")
                    currentCoroutineContext().ensureActive()
                    val fd = posixOpen(path, O_RDONLY)
                    if (fd < 0) throw IOException("Unable to retain local media: $originalUri")
                    try {
                        localLeases[originalUri] = fd
                    } catch (error: Throwable) {
                        posixClose(fd)
                        throw error
                    }
                    "/proc/self/fd/$fd"
                }
            }
            return files.localize(source, onProgress)
        }

        override suspend fun releaseSource(source: PlaybackSource) {
            val originalUri = source.reopenUri ?: return
            leaseLock.withLock {
                localLeases.remove(originalUri)?.let { fd -> posixClose(fd) }
            }
        }
    }
}

private class OhosRangeCacheFile(path: Path) : RangeCacheFile {
    private val fd: Int = posixOpen(
        path.toString(),
        O_RDWR or O_CREAT,
        (S_IRUSR or S_IWUSR or S_IRGRP or S_IROTH).toInt(),
    ).also { opened ->
        if (opened < 0) {
            val detail = strerror(errno)?.toKString() ?: "errno=$errno"
            throw IOException("Unable to open range cache file $path: $detail")
        }
    }

    @Volatile
    private var closed = false

    override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
        if (length <= 0 || buffer.isEmpty()) return 0
        return buffer.usePinned { pinned ->
            while (true) {
                val read = posixPread(fd, pinned.addressOf(0), length.convert(), offset.convert()).toLong()
                if (read >= 0L) return@usePinned read.toInt()
                if (errno == EINTR) continue
                val detail = strerror(errno)?.toKString() ?: "errno=$errno"
                throw IOException("pread failed at offset $offset: $detail")
            }
            @Suppress("UNREACHABLE_CODE")
            0
        }
    }

    override fun writeAt(offset: Long, data: ByteArray, dataOffset: Int, length: Int) {
        if (length <= 0 || data.isEmpty()) return
        var writtenTotal = 0
        data.usePinned { pinned ->
            while (writtenTotal < length) {
                val written = posixPwrite(
                    fd,
                    pinned.addressOf(dataOffset + writtenTotal),
                    (length - writtenTotal).convert(),
                    (offset + writtenTotal).convert(),
                ).toLong()
                if (written > 0L) {
                    writtenTotal += written.toInt()
                    continue
                }
                if (written < 0L && errno == EINTR) continue
                val detail = strerror(errno)?.toKString() ?: "errno=$errno"
                throw IOException("pwrite failed at offset ${offset + writtenTotal}: $detail")
            }
        }
    }

    override fun flush() {
        if (closed) return
        while (true) {
            val rc = posixFsync(fd)
            if (rc == 0 || errno != EINTR) break
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        posixClose(fd)
    }
}
