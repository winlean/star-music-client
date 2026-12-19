@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.io.files.Path
import platform.posix.O_RDONLY
import platform.posix.close as posixClose
import platform.posix.open as posixOpen

fun createOhosMediaDataSource(
    cacheDirectory: String,
    http: MediaHttpTransport,
    reopenLocal: suspend (String) -> String?,
): MediaDataSource {
    val files = FileMediaDataSource(
        http = http,
        cacheDirectory = Path(cacheDirectory),
        resolveLocalPath = { it.removePrefix("file://").removePrefix("file:") },
    )
    val leaseLock = Mutex()
    val localLeases = mutableMapOf<String, Int>()
    return object : MediaDataSource by files {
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
            return files.localize(source).also {
                if (source.uri.startsWith("http://") || source.uri.startsWith("https://")) onProgress(1f)
            }
        }

        override suspend fun releaseSource(source: PlaybackSource) {
            val originalUri = source.reopenUri ?: return
            leaseLock.withLock {
                localLeases.remove(originalUri)?.let { fd -> posixClose(fd) }
            }
        }
    }
}
