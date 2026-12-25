package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaByteStream
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackDownloadException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.concurrent.Volatile
import kotlin.random.Random

private const val INITIAL_PROBE_BYTES = 256L * 1024L
private const val STREAM_CHUNK_BYTES = 512L * 1024L
private const val SINK_BUFFER_BYTES = 64 * 1024
private const val STREAM_READ_TIMEOUT_MS = 30_000L

/** Random-access backing file used by [RangeMediaStream] for sparse HTTP 206 caching. */
interface RangeCacheFile : AutoCloseable {
    /** Reads up to [length] bytes from [offset] into [buffer] starting at index 0; returns 0 on EOF. */
    fun readAt(offset: Long, buffer: ByteArray, length: Int): Int

    /** Writes [length] bytes from [data] starting at [dataOffset] into [offset]. */
    fun writeAt(offset: Long, data: ByteArray, dataOffset: Int, length: Int)

    /** Flushes pending writes to stable storage before atomic promotion. */
    fun flush()

    override fun close()
}

internal expect fun <T> runRangeBlocking(block: suspend CoroutineScope.() -> T): T

internal data class ContentRange(
    val start: Long,
    val endInclusive: Long,
    val totalBytes: Long,
) {
    val length: Long get() = endInclusive - start + 1L
}

internal fun parseContentRange(headers: Map<String, List<String>>): ContentRange? {
    val raw = headers.entries
        .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
        ?.value
        ?.firstOrNull()
        ?.trim()
        ?: return null
    if (!raw.startsWith("bytes ", ignoreCase = true)) return null
    val spec = raw.substring(6).trim()
    val slashIndex = spec.indexOf('/')
    if (slashIndex <= 0) return null
    val rangePart = spec.substring(0, slashIndex).trim()
    val totalPart = spec.substring(slashIndex + 1).trim()
    if (totalPart == "*") return null
    val totalBytes = totalPart.toLongOrNull()?.takeIf { it > 0L } ?: return null
    val dashIndex = rangePart.indexOf('-')
    if (dashIndex <= 0) return null
    val start = rangePart.substring(0, dashIndex).trim().toLongOrNull() ?: return null
    val endInclusive = rangePart.substring(dashIndex + 1).trim().toLongOrNull() ?: return null
    if (start < 0L || endInclusive < start || endInclusive >= totalBytes) return null
    return ContentRange(start = start, endInclusive = endInclusive, totalBytes = totalBytes)
}

/** Tracks sorted, merged, non-overlapping `[start, endExclusive)` byte intervals. */
internal class RangeIntervalSet {
    private data class Interval(var start: Long, var end: Long)

    private val intervals = mutableListOf<Interval>()

    fun add(start: Long, endExclusive: Long) {
        if (endExclusive <= start) return
        var insertAt = 0
        while (insertAt < intervals.size && intervals[insertAt].end < start) {
            insertAt++
        }
        var mergedStart = start
        var mergedEnd = endExclusive
        var removeEnd = insertAt
        while (removeEnd < intervals.size && intervals[removeEnd].start <= mergedEnd) {
            mergedStart = minOf(mergedStart, intervals[removeEnd].start)
            mergedEnd = maxOf(mergedEnd, intervals[removeEnd].end)
            removeEnd++
        }
        if (insertAt == removeEnd) {
            intervals.add(insertAt, Interval(mergedStart, mergedEnd))
        } else {
            intervals[insertAt].start = mergedStart
            intervals[insertAt].end = mergedEnd
            if (removeEnd > insertAt + 1) {
                intervals.subList(insertAt + 1, removeEnd).clear()
            }
        }
    }

    fun availableFrom(offset: Long): Long {
        if (offset < 0L) return 0L
        for (interval in intervals) {
            if (offset < interval.start) return 0L
            if (offset < interval.end) return interval.end - offset
        }
        return 0L
    }

    fun nextCachedStartAfter(offset: Long): Long? {
        for (interval in intervals) {
            if (interval.start > offset) return interval.start
        }
        return null
    }

    fun cachedBytes(): Long {
        var total = 0L
        for (interval in intervals) {
            total += interval.end - interval.start
        }
        return total
    }

    fun isComplete(totalBytes: Long): Boolean =
        totalBytes > 0L &&
            intervals.size == 1 &&
            intervals[0].start == 0L &&
            intervals[0].end >= totalBytes
}

internal suspend fun openRemoteWithRange(
    http: MediaHttpTransport,
    source: PlaybackSource,
    cacheDirectory: Path,
    target: Path,
    hint: String,
    publicationLock: Mutex,
    rangeFileFactory: (Path) -> RangeCacheFile,
    onProgress: (Float?) -> Unit,
    onCached: (suspend (localPath: String) -> Unit)?,
    isCompleteFile: (Path) -> Boolean,
): MediaInput {
    SystemFileSystem.createDirectories(cacheDirectory)
    val alreadyCached = publicationLock.withLock { isCompleteFile(target) }
    if (alreadyCached) return MediaInput.LocalFile(target.toString())

    val tempPath = Path(cacheDirectory, "stream-${Random.nextLong().toULong().toString(16)}.part")
    val cacheFile = rangeFileFactory(tempPath)
    var fileClosed = false
    var movedToTarget = false
    var handedOff = false
    try {
        onProgress(null)
        val probeHeaders = source.headers.filterKeys { !it.equals("Range", ignoreCase = true) } +
            ("Range" to "bytes=0-${INITIAL_PROBE_BYTES - 1L}")
        val rawSink = RangeFileRawSink(cacheFile, position = 0L)
        val bufferedSink = rawSink.buffered()
        val response = http.execute(
            MediaHttpRequest("GET", source.uri, probeHeaders, readTimeoutMs = STREAM_READ_TIMEOUT_MS),
            bufferedSink,
        )
        bufferedSink.flush()
        currentCoroutineContext().ensureActive()

        if (response.status !in 200..299) {
            throw PlaybackDownloadException(response.status, "HTTP ${response.status} while streaming audio")
        }

        if (response.status == 206) {
            val contentRange = parseContentRange(response.headers)
                ?: throw IOException("Invalid Content-Range header for initial range request")
            if (contentRange.start != 0L || contentRange.totalBytes <= 0L) {
                throw IOException("Unexpected initial Content-Range: $contentRange")
            }
            if (rawSink.bytesWritten != response.bytesReceived || response.bytesReceived != contentRange.length) {
                throw IOException(
                    "Incomplete initial range response: received ${response.bytesReceived}, expected ${contentRange.length}",
                )
            }
            val intervals = RangeIntervalSet()
            intervals.add(0L, response.bytesReceived)
            if (intervals.isComplete(contentRange.totalBytes)) {
                cacheFile.flush()
                cacheFile.close()
                fileClosed = true
                publicationLock.withLock {
                    currentCoroutineContext().ensureActive()
                    if (!isCompleteFile(target)) {
                        SystemFileSystem.atomicMove(tempPath, target)
                        movedToTarget = true
                    }
                }
                onProgress(1f)
                return MediaInput.LocalFile(target.toString())
            }
            onProgress((intervals.cachedBytes().toDouble() / contentRange.totalBytes).toFloat().coerceIn(0f, 1f))
            val stream = RangeMediaStream(
                http = http,
                source = source,
                tempPath = tempPath,
                targetPath = target,
                totalBytes = contentRange.totalBytes,
                cacheFile = cacheFile,
                intervals = intervals,
                publicationLock = publicationLock,
                onProgress = onProgress,
                onCached = onCached,
                isCompleteFile = isCompleteFile,
            )
            handedOff = true
            return MediaInput.Stream(stream, hint = hint)
        }

        val written = rawSink.bytesWritten
        if (written <= 0L || written != response.bytesReceived ||
            (response.contentLength != null && response.contentLength != written)
        ) {
            throw IOException("Incomplete audio download")
        }
        cacheFile.flush()
        cacheFile.close()
        fileClosed = true
        publicationLock.withLock {
            currentCoroutineContext().ensureActive()
            if (!isCompleteFile(target)) {
                SystemFileSystem.atomicMove(tempPath, target)
                movedToTarget = true
            }
        }
        onProgress(1f)
        return MediaInput.LocalFile(target.toString())
    } finally {
        if (!handedOff) {
            try {
                if (!fileClosed) cacheFile.close()
            } finally {
                if (!movedToTarget) {
                    runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
                }
            }
        }
    }
}

/**
 * Pull-based [MediaByteStream] backed by a sparse `.part` file that fills missing ranges via HTTP 206.
 * Once every byte in `[0, totalBytes)` is cached, the `.part` file is atomically promoted to [targetPath]
 * and [onCached] is invoked once. Reading remains confined to a single caller thread (like AVDataSource);
 * [cancel] may be invoked from any thread to abort an in-flight chunk download immediately.
 */
internal class RangeMediaStream(
    private val http: MediaHttpTransport,
    private val source: PlaybackSource,
    private val tempPath: Path,
    private val targetPath: Path,
    private val totalBytes: Long,
    private val cacheFile: RangeCacheFile,
    private val intervals: RangeIntervalSet,
    private val publicationLock: Mutex,
    private val onProgress: (Float?) -> Unit,
    private val onCached: (suspend (localPath: String) -> Unit)?,
    private val isCompleteFile: (Path) -> Boolean,
    private val chunkBytes: Long = STREAM_CHUNK_BYTES,
) : MediaByteStream {
    override val size: Long = totalBytes
    override val seekable: Boolean = true

    @Volatile
    private var cancelled = false

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var closed = false

    private var promoted = false
    private var movedToTarget = false

    override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
        if (cancelled || closed) throw CancellationException("Media stream cancelled")
        require(offset >= 0L) { "Negative stream offset: $offset" }
        require(length >= 0 && length <= buffer.size) { "Invalid read length: $length" }
        if (length == 0 || offset >= totalBytes) return 0

        var available = intervals.availableFrom(offset)
        if (available == 0L) {
            val nextCached = intervals.nextCachedStartAfter(offset)
            val desiredEnd = minOf(totalBytes, offset + chunkBytes)
            val fetchEndExclusive = if (nextCached != null) minOf(desiredEnd, nextCached) else desiredEnd
            fetchRange(offset, fetchEndExclusive)
            available = intervals.availableFrom(offset)
            if (available == 0L) {
                throw IOException("Range fetch returned no bytes at offset $offset")
            }
        }
        val toRead = minOf(length.toLong(), available, totalBytes - offset).toInt()
        val read = cacheFile.readAt(offset, buffer, toRead)
        if (read <= 0) {
            throw IOException("Unexpected EOF reading range cache at offset $offset")
        }
        return read
    }

    private fun fetchRange(start: Long, endExclusive: Long) {
        if (cancelled || closed) throw CancellationException("Media stream cancelled")
        val endInclusive = endExclusive - 1L
        runRangeBlocking {
            val job = coroutineContext[Job]
            activeJob = job
            try {
                if (cancelled || closed) throw CancellationException("Media stream cancelled")
                val headers = source.headers.filterKeys { !it.equals("Range", ignoreCase = true) } +
                    ("Range" to "bytes=$start-$endInclusive")
                val rawSink = RangeFileRawSink(cacheFile, position = start)
                val bufferedSink = rawSink.buffered()
                val response = http.execute(
                    MediaHttpRequest("GET", source.uri, headers, readTimeoutMs = STREAM_READ_TIMEOUT_MS),
                    bufferedSink,
                )
                bufferedSink.flush()
                coroutineContext.ensureActive()

                if (response.status == 200) {
                    if (start != 0L) {
                        throw IOException("Server returned HTTP 200 instead of 206 for Range request at $start")
                    }
                    if (rawSink.bytesWritten != response.bytesReceived || response.bytesReceived != totalBytes) {
                        throw IOException("Incomplete HTTP 200 response while streaming audio")
                    }
                    intervals.add(0L, response.bytesReceived)
                } else if (response.status == 206) {
                    val contentRange = parseContentRange(response.headers)
                        ?: throw IOException("Invalid Content-Range header for Range request at $start")
                    if (contentRange.start != start || contentRange.totalBytes != totalBytes) {
                        throw IOException(
                            "Unexpected Content-Range $contentRange for requested start $start (expected total $totalBytes)",
                        )
                    }
                    if (rawSink.bytesWritten != response.bytesReceived || response.bytesReceived != contentRange.length) {
                        throw IOException(
                            "Incomplete Range response: received ${response.bytesReceived}, expected ${contentRange.length}",
                        )
                    }
                    intervals.add(contentRange.start, contentRange.start + response.bytesReceived)
                } else {
                    throw PlaybackDownloadException(response.status, "HTTP ${response.status} while streaming audio")
                }

                if (intervals.isComplete(totalBytes) && !promoted) {
                    promoteAndNotify()
                } else {
                    onProgress((intervals.cachedBytes().toDouble() / totalBytes).toFloat().coerceIn(0f, 1f))
                }
            } finally {
                if (activeJob === job) activeJob = null
            }
        }
    }

    private suspend fun promoteAndNotify() {
        cacheFile.flush()
        publicationLock.withLock {
            currentCoroutineContext().ensureActive()
            if (!isCompleteFile(targetPath)) {
                SystemFileSystem.atomicMove(tempPath, targetPath)
                movedToTarget = true
            }
            promoted = true
        }
        onProgress(1f)
        try {
            onCached?.invoke(targetPath.toString())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            // Metadata refresh failure must not abort active audio playback after successful promotion.
        }
    }

    override fun cancel() {
        cancelled = true
        activeJob?.cancel()
    }

    override fun close() {
        cancelled = true
        activeJob?.cancel()
        if (closed) return
        closed = true
        try {
            cacheFile.close()
        } finally {
            if (!movedToTarget) {
                runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
            }
        }
    }
}

private class RangeFileRawSink(
    private val file: RangeCacheFile,
    private var position: Long,
) : RawSink {
    private val scratch = ByteArray(SINK_BUFFER_BYTES)
    var bytesWritten: Long = 0L
        private set

    override fun write(source: Buffer, byteCount: Long) {
        var remaining = byteCount
        while (remaining > 0L) {
            val want = minOf(remaining, scratch.size.toLong()).toInt()
            val read = source.readAtMostTo(scratch, 0, want)
            if (read <= 0) break
            file.writeAt(position, scratch, 0, read)
            position += read
            bytesWritten += read
            remaining -= read
        }
    }

    override fun flush() {
        // Explicit fsync happens once before atomic promotion, not on every chunk buffer flush.
    }

    override fun close() {
        // File lifetime is owned by RangeMediaStream / openRemoteWithRange.
    }
}
