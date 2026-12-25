package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackDownloadException
import kotlinx.coroutines.test.runTest
import kotlinx.io.Sink
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RangeMediaStreamTest {
    @Test
    fun intervalSetMergesAdjacentOverlappingAndComputesNextCached() {
        val set = RangeIntervalSet()
        set.add(10, 20)
        set.add(30, 40)
        assertEquals(10L, set.availableFrom(10))
        assertEquals(5L, set.availableFrom(15))
        assertEquals(0L, set.availableFrom(20))
        assertEquals(30L, set.nextCachedStartAfter(20))
        assertNull(set.nextCachedStartAfter(30))

        // Fill gap between [10, 20) and [30, 40).
        set.add(20, 30)
        assertEquals(30L, set.availableFrom(10))
        assertEquals(30L, set.cachedBytes())
        assertFalse(set.isComplete(40))

        // Fill prefix and cover full [0, 40).
        set.add(0, 12)
        assertEquals(40L, set.cachedBytes())
        assertTrue(set.isComplete(40))
    }

    @Test
    fun parseContentRangeHandlesCaseInsensitivityAndRejectsWildcard() {
        assertEquals(
            ContentRange(0L, 262_143L, 1_000_000L),
            parseContentRange(mapOf("content-range" to listOf("BYTES 0-262143/1000000"))),
        )
        assertNull(parseContentRange(mapOf("Content-Range" to listOf("bytes 0-10/*"))))
        assertNull(parseContentRange(mapOf("Content-Range" to listOf("bytes 20-10/100"))))
        assertNull(parseContentRange(mapOf("Content-Range" to listOf("bytes 0-100/100"))))
        assertNull(parseContentRange(emptyMap()))
    }

    @Test
    fun partialStreamingSupportsOutOfOrderSeekCacheHitAndPromotesOnce() = runTest {
        val dir = Files.createTempDirectory("range-stream-test")
        try {
            val payload = ByteArray(1_200_000) { index -> (index * 31 % 251).toByte() }
            val requestedRanges = mutableListOf<String?>()
            val transport = RangeFakeTransport(payload, requestedRanges, supportRange = true)
            val dataSource = FileMediaDataSource(
                http = transport,
                cacheDirectory = Path(dir.toString()),
                resolveLocalPath = { it },
                rangeFileFactory = ::TestRangeCacheFile,
            )
            val source = PlaybackSource("https://example.test/track.flac", sourceId = "lib", itemKey = "1")
            val cachedPaths = mutableListOf<String>()
            val progress = mutableListOf<Float?>()

            val input = dataSource.openInput(
                source,
                onProgress = { progress += it },
                onCached = { path -> cachedPaths += path },
            )
            val streamInput = assertIs<MediaInput.Stream>(input)
            streamInput.use { opened ->
                val stream = opened.stream
                assertEquals(payload.size.toLong(), stream.size)
                assertTrue(stream.seekable)
                assertEquals(listOf<String?>("bytes=0-262143"), requestedRanges)
                // Temp .part file must not show up as a completed cache file.
                assertTrue(dataSource.listCachedFiles().isEmpty())

                // Out-of-order read from tail triggers a Range fetch.
                val tailBuf = ByteArray(4_096)
                val tailOffset = 1_100_000
                val tailRead = stream.readAt(tailOffset.toLong(), tailBuf, tailBuf.size)
                assertEquals(4_096, tailRead)
                assertContentEquals(payload.copyOfRange(tailOffset, tailOffset + tailRead), tailBuf)
                assertTrue(cachedPaths.isEmpty())

                // Sequential read over the entire file hits already-cached slices and promotes once.
                val assembled = ByteArray(payload.size)
                var pos = 0
                val chunk = ByteArray(64 * 1024)
                while (pos < payload.size) {
                    val n = stream.readAt(pos.toLong(), chunk, chunk.size)
                    assertTrue(n > 0)
                    chunk.copyInto(assembled, destinationOffset = pos, startIndex = 0, endIndex = n)
                    pos += n
                }
                assertEquals(0, stream.readAt(payload.size.toLong(), chunk, chunk.size))
                assertContentEquals(payload, assembled)
                assertEquals(1, cachedPaths.size)
                assertEquals(1f, progress.last())
                assertEquals(1, dataSource.listCachedFiles().size)
                val requestCountAfterPromote = requestedRanges.size

                // Re-opening hits promoted LocalFile with zero HTTP requests.
                val second = dataSource.openInput(source)
                val local = assertIs<MediaInput.LocalFile>(second)
                assertEquals(cachedPaths.single(), local.path)
                assertEquals(requestCountAfterPromote, requestedRanges.size)
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun serverReturning200FallsBackToSingleRequestLocalFile() = runTest {
        val dir = Files.createTempDirectory("range-200-test")
        try {
            val payload = ByteArray(400_000) { it.toByte() }
            val requestedRanges = mutableListOf<String?>()
            val transport = RangeFakeTransport(payload, requestedRanges, supportRange = false)
            val dataSource = FileMediaDataSource(
                http = transport,
                cacheDirectory = Path(dir.toString()),
                resolveLocalPath = { it },
                rangeFileFactory = ::TestRangeCacheFile,
            )
            val source = PlaybackSource("https://example.test/no-range.mp3")
            val input = dataSource.openInput(source)
            val local = assertIs<MediaInput.LocalFile>(input)
            assertEquals(1, requestedRanges.size)
            assertContentEquals(payload, java.io.File(local.path).readBytes())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun smallFile206CompletesInOneRequestAndReturnsLocalFile() = runTest {
        val dir = Files.createTempDirectory("range-small-test")
        try {
            val payload = ByteArray(100_000) { (it * 7).toByte() }
            val requestedRanges = mutableListOf<String?>()
            val transport = RangeFakeTransport(payload, requestedRanges, supportRange = true)
            val dataSource = FileMediaDataSource(
                http = transport,
                cacheDirectory = Path(dir.toString()),
                resolveLocalPath = { it },
                rangeFileFactory = ::TestRangeCacheFile,
            )
            val input = dataSource.openInput(PlaybackSource("https://example.test/small.ogg"))
            val local = assertIs<MediaInput.LocalFile>(input)
            assertEquals(1, requestedRanges.size)
            assertContentEquals(payload, java.io.File(local.path).readBytes())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun non2xxThrowsPlaybackDownloadExceptionAndCleansTempFile() = runTest {
        val dir = Files.createTempDirectory("range-403-test")
        try {
            val transport = object : MediaHttpTransport {
                override suspend fun execute(
                    request: MediaHttpRequest,
                    responseSink: Sink,
                    onProgress: (Float?) -> Unit,
                ): MediaHttpResponseInfo {
                    val body = "forbidden".encodeToByteArray()
                    responseSink.write(body)
                    return MediaHttpResponseInfo(status = 403, bytesReceived = body.size.toLong())
                }
            }
            val dataSource = FileMediaDataSource(
                http = transport,
                cacheDirectory = Path(dir.toString()),
                resolveLocalPath = { it },
                rangeFileFactory = ::TestRangeCacheFile,
            )
            val error = assertFailsWith<PlaybackDownloadException> {
                dataSource.openInput(PlaybackSource("https://example.test/expired.flac"))
            }
            assertEquals(403, error.httpStatus)
            assertTrue(SystemFileSystem.list(Path(dir.toString())).isEmpty())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun closingIncompleteStreamCleansUpPartFile() = runTest {
        val dir = Files.createTempDirectory("range-close-test")
        try {
            val payload = ByteArray(900_000) { it.toByte() }
            val transport = RangeFakeTransport(payload, mutableListOf(), supportRange = true)
            val dataSource = FileMediaDataSource(
                http = transport,
                cacheDirectory = Path(dir.toString()),
                resolveLocalPath = { it },
                rangeFileFactory = ::TestRangeCacheFile,
            )
            val input = dataSource.openInput(PlaybackSource("https://example.test/cancel.flac"))
            val streamInput = assertIs<MediaInput.Stream>(input)
            assertEquals(1, SystemFileSystem.list(Path(dir.toString())).size)
            streamInput.close()
            assertTrue(SystemFileSystem.list(Path(dir.toString())).isEmpty())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private class RangeFakeTransport(
        private val payload: ByteArray,
        private val requestedRanges: MutableList<String?>,
        private val supportRange: Boolean,
        private val maxChunkBytes: Int = Int.MAX_VALUE,
    ) : MediaHttpTransport {
        override suspend fun execute(
            request: MediaHttpRequest,
            responseSink: Sink,
            onProgress: (Float?) -> Unit,
        ): MediaHttpResponseInfo {
            val rangeHeader = request.headers.entries
                .firstOrNull { it.key.equals("Range", ignoreCase = true) }
                ?.value
            requestedRanges += rangeHeader
            if (!supportRange || rangeHeader == null) {
                responseSink.write(payload)
                return MediaHttpResponseInfo(
                    status = 200,
                    bytesReceived = payload.size.toLong(),
                    contentLength = payload.size.toLong(),
                )
            }
            val bounds = rangeHeader.removePrefix("bytes=").split('-')
            val start = bounds[0].toLong()
            val requestedEnd = bounds[1].toLong().coerceAtMost(payload.lastIndex.toLong())
            val actualEnd = minOf(requestedEnd, start + maxChunkBytes.toLong() - 1L)
                .coerceAtMost(payload.lastIndex.toLong()).toInt()
            val startInt = start.toInt()
            val count = actualEnd - startInt + 1
            responseSink.write(payload, startIndex = startInt, endIndex = startInt + count)
            return MediaHttpResponseInfo(
                status = 206,
                bytesReceived = count.toLong(),
                contentLength = count.toLong(),
                headers = mapOf("Content-Range" to listOf("bytes $startInt-$actualEnd/${payload.size}")),
            )
        }
    }

    private class TestRangeCacheFile(path: Path) : RangeCacheFile {
        private val file = RandomAccessFile(path.toString(), "rw")
        override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
            file.seek(offset)
            val read = file.read(buffer, 0, length)
            return if (read < 0) 0 else read
        }
        override fun writeAt(offset: Long, data: ByteArray, dataOffset: Int, length: Int) {
            file.seek(offset)
            file.write(data, dataOffset, length)
        }
        override fun flush() = file.fd.sync()
        override fun close() = file.close()
    }
}
