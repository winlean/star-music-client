package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.data.media.MediaReadSession
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackDownloadException
import com.zxhhyj.sae.util.StableHash
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.random.Random

class FileMediaDataSource(
    private val http: MediaHttpTransport,
    private val cacheDirectory: Path,
    private val resolveLocalPath: (String) -> String,
    private val cacheFileName: (PlaybackSource) -> String = ::playbackCacheFileName,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val rangeFileFactory: ((Path) -> RangeCacheFile)? = null,
) : MediaDataSource {
    private val publicationLock = Mutex()

    override suspend fun open(source: PlaybackSource, offset: Long): MediaReadSession {
        require(offset >= 0L) { "Negative media offset: $offset" }
        val path = localize(source)
        var opened: Source? = null
        try {
            return withContext(dispatcher) {
                val file = Path(path)
                val size = fileSize(file)
                    ?: throw IOException("Media file is not available: $path")
                require(offset <= size) { "Media offset $offset exceeds file size $size" }
                val input = SystemFileSystem.source(file).buffered()
                opened = input
                var remaining = offset
                while (remaining > 0L) {
                    currentCoroutineContext().ensureActive()
                    val step = minOf(remaining, 64 * 1024L)
                    input.skip(step)
                    remaining -= step
                }
                currentCoroutineContext().ensureActive()
                FileReadSession(input, size, path, offset)
            }
        } catch (error: Throwable) {
            try {
                opened?.close()
            } catch (closeError: Throwable) {
                error.addSuppressed(closeError)
            }
            throw error
        }
    }

    override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String =
        withContext(dispatcher) {
            if (source.uri.startsWith("http://") || source.uri.startsWith("https://")) {
                cacheRemote(source, onProgress)
            } else {
                val file = Path(resolveLocalPath(source.uri))
                if (fileSize(file) == null) throw IOException("Media file is not available: $file")
                SystemFileSystem.resolve(file).toString()
            }
        }

    override suspend fun openInput(
        source: PlaybackSource,
        onProgress: (Float?) -> Unit,
        onCached: (suspend (localPath: String) -> Unit)?,
    ): MediaInput {
        val factory = rangeFileFactory
        val isRemote = source.uri.startsWith("http://") || source.uri.startsWith("https://")
        if (factory == null || !isRemote) {
            return MediaInput.LocalFile(localize(source, onProgress))
        }
        return withContext(dispatcher) {
            val fileName = cacheFileName(source)
            openRemoteWithRange(
                http = http,
                source = source,
                cacheDirectory = cacheDirectory,
                target = Path(cacheDirectory, fileName),
                hint = fileName,
                publicationLock = publicationLock,
                rangeFileFactory = factory,
                onProgress = onProgress,
                onCached = onCached,
                isCompleteFile = ::isComplete,
            )
        }
    }

    override suspend fun deleteCached(cacheKey: String): Boolean = withContext(dispatcher) {
        val path = listCachedFiles()[cacheKey] ?: return@withContext false
        runCatching { SystemFileSystem.delete(Path(path), mustExist = false) }.isSuccess
    }

    override fun listCachedFiles(): Map<String, String> {
        if (SystemFileSystem.metadataOrNull(cacheDirectory)?.isDirectory != true) return emptyMap()
        return SystemFileSystem.list(cacheDirectory)
            .filter { file -> !file.name.endsWith(".tmp") && !file.name.endsWith(".part") && isComplete(file) }
            .associate { file -> file.name.substringBeforeLast('.') to file.toString() }
    }

    private suspend fun cacheRemote(source: PlaybackSource, onProgress: (Float?) -> Unit): String {
        SystemFileSystem.createDirectories(cacheDirectory)
        val target = Path(cacheDirectory, cacheFileName(source))
        val alreadyCached = publicationLock.withLock {
            isComplete(target)
        }
        if (alreadyCached) return target.toString()

        val temporary = Path(cacheDirectory, "download-${Random.nextLong().toULong().toString(16)}.tmp")
        try {
            val response = SystemFileSystem.sink(temporary).buffered().use { sink ->
                http.execute(
                    MediaHttpRequest("GET", source.uri, source.headers, readTimeoutMs = 30_000L),
                    sink,
                    onProgress,
                )
            }
            currentCoroutineContext().ensureActive()
            if (response.status !in 200..299 || response.status == 206) {
                throw PlaybackDownloadException(response.status, "HTTP ${response.status} while downloading complete audio")
            }
            val written = fileSize(temporary) ?: 0L
            if (written <= 0L || written != response.bytesReceived ||
                (response.contentLength != null && response.contentLength != written)
            ) {
                throw IOException("Incomplete audio download")
            }
            publicationLock.withLock {
                currentCoroutineContext().ensureActive()
                if (!isComplete(target)) SystemFileSystem.atomicMove(temporary, target)
            }
            return target.toString()
        } finally {
            runCatching { SystemFileSystem.delete(temporary, mustExist = false) }
        }
    }

    private fun fileSize(file: Path): Long? = SystemFileSystem.metadataOrNull(file)
        ?.takeIf { it.isRegularFile }?.size

    private fun isComplete(file: Path): Boolean = (fileSize(file) ?: 0L) > 0L
}

private class FileReadSession(
    override val source: Source,
    override val sizeBytes: Long,
    override val localPath: String,
    override val startOffset: Long,
) : MediaReadSession {
    override fun close() = source.close()
}

private fun playbackCacheHash(source: PlaybackSource): String =
    StableHash.sha256Hex("$PLAYBACK_CACHE_FILE_VERSION:${source.cacheKey ?: source.uri}")

fun playbackCacheFileName(source: PlaybackSource): String {
    val extension = source.uri.substringBefore('?').substringAfterLast('.', "audio")
        .lowercase().filter { it.isLetterOrDigit() }.take(5).ifBlank { "audio" }
    return "${playbackCacheHash(source)}.$extension"
}
