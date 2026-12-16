package com.zxhhyj.music.domain.library

import com.zxhhyj.music.platform.DownloadTarget
import com.zxhhyj.music.platform.DownloadTargetFactory
import com.zxhhyj.music.platform.InsufficientSpaceException
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.starmusic.cloud.CloudHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * 显式下载的编排：授权地址 → 目标打开 → 字节传输 → 成功保留 / 失败清理。
 *
 * 与缓存分开：失败和取消都必须删掉半成品；空间不足在打开阶段就失败。
 */
class CloudTrackDownloaderTest {

    private class FakeTransport(
        private val handler: suspend (MediaHttpRequest, Sink) -> MediaHttpResponseInfo,
    ) : MediaHttpTransport {
        val requests = mutableListOf<MediaHttpRequest>()

        override suspend fun execute(
            request: MediaHttpRequest,
            responseSink: Sink,
            onProgress: (Float?) -> Unit,
        ): MediaHttpResponseInfo {
            requests += request
            return handler(request, responseSink)
        }
    }

    private class FakeTarget : DownloadTarget {
        val buffer = Buffer()
        var finished: Boolean? = null

        override val location: String = "/downloads/song.mp3"
        override val sink: Sink = buffer

        override suspend fun finish(success: Boolean) {
            finished = success
        }
    }

    private class FakeFactory(
        private val target: FakeTarget? = FakeTarget(),
        private val openError: Exception? = null,
    ) : DownloadTargetFactory {
        var opened = 0
        val names = mutableListOf<String>()

        override suspend fun open(fileName: String, expectedBytes: Long): DownloadTarget? {
            opened++
            names += fileName
            openError?.let { throw it }
            return target
        }
    }

    private val payload = byteArrayOf(1, 2, 3, 4)

    @Test
    fun `downloads authorized url into the target and reports the location`() = runBlocking {
        val target = FakeTarget()
        val factory = FakeFactory(target)
        val transport = FakeTransport { _, sink ->
            sink.write(payload)
            MediaHttpResponseInfo(200, payload.size.toLong(), payload.size.toLong())
        }
        val downloader = CloudTrackDownloader(transport, factory) { "https://api.test/api/v1/stream?ticket=dl" }

        val result = downloader.download("track-1", "src", "song", "audio/mpeg", payload.size.toLong())

        assertEquals(TrackDownloadResult.Saved("/downloads/song.mp3"), result)
        assertEquals(true, target.finished)
        assertEquals("GET", transport.requests.single().method)
        assertEquals("https://api.test/api/v1/stream?ticket=dl", transport.requests.single().url)
        assertContentEquals(payload, target.buffer.readByteArray())
    }

    @Test
    fun `denied download fails and cleans the target`() = runBlocking {
        val target = FakeTarget()
        val transport = FakeTransport { _, _ -> MediaHttpResponseInfo(403, 0) }
        val downloader = CloudTrackDownloader(transport, FakeFactory(target)) { "https://api.test/stream?ticket=x" }

        val result = downloader.download("track-1", "src", "song", "audio/mpeg", 4)

        assertEquals(TrackDownloadResult.Failed(DownloadErrorCode.DENIED, "HTTP 403"), result)
        assertEquals(false, target.finished)
    }

    @Test
    fun `authorization failure is classified before opening a file`() = runBlocking {
        val factory = FakeFactory()
        val downloader = CloudTrackDownloader(FakeTransport { _, _ -> error("no transport") }, factory) {
            throw CloudHttpException(404, "not found")
        }

        val failure = assertIs<TrackDownloadResult.Failed>(downloader.download("track-1", "src", "song", "audio/mpeg", 4))
        assertEquals(DownloadErrorCode.NOT_FOUND, failure.code)
        assertEquals(0, factory.opened, "授权失败时不应创建文件")
    }

    @Test
    fun `insufficient space is reported without writing`() = runBlocking {
        val factory = FakeFactory(openError = InsufficientSpaceException("need 4, usable 0"))
        val downloader = CloudTrackDownloader(FakeTransport { _, _ -> error("no transport") }, factory) {
            "https://api.test/stream?ticket=x"
        }

        val result = assertIs<TrackDownloadResult.Failed>(downloader.download("track-1", "src", "song", "audio/mpeg", 4))
        assertEquals(DownloadErrorCode.INSUFFICIENT_SPACE, result.code)
    }

    @Test
    fun `cancellation cleans the partial file and propagates`() = runBlocking {
        val target = FakeTarget()
        val transport = FakeTransport { _, _ -> throw CancellationException("user cancelled") }
        val downloader = CloudTrackDownloader(transport, FakeFactory(target)) { "https://api.test/stream?ticket=x" }

        assertFailsWith<CancellationException> { downloader.download("track-1", "src", "song", "audio/mpeg", 4) }
        assertEquals(false, target.finished, "取消必须清理半成品")
    }

    @Test
    fun `unsupported platform reports Unsupported`() = runBlocking {
        val downloader = CloudTrackDownloader(FakeTransport { _, _ -> error("no transport") }, null) {
            "https://api.test/stream?ticket=x"
        }
        assertTrue(downloader.download("track-1", "src", "song", "audio/mpeg", 4) is TrackDownloadResult.Unsupported)
    }

    @Test
    fun `same song name from different tracks or accounts never collides`() = runBlocking {
        val factory = FakeFactory()
        val transport = FakeTransport { _, sink ->
            sink.write(payload)
            MediaHttpResponseInfo(200, payload.size.toLong(), payload.size.toLong())
        }
        val downloader = CloudTrackDownloader(transport, factory) { "https://api.test/stream?ticket=x" }

        downloader.download("track-1", "star-music-cloud:srv:user-a", "同名歌曲", "audio/mpeg", 4)
        downloader.download("track-2", "star-music-cloud:srv:user-a", "同名歌曲", "audio/mpeg", 4)
        downloader.download("track-1", "star-music-cloud:srv:user-b", "同名歌曲", "audio/mpeg", 4)

        assertEquals(3, factory.names.size)
        assertEquals(3, factory.names.toSet().size, "来源或曲目不同必须得到不同文件名")
        assertTrue(factory.names.all { it.startsWith("同名歌曲-") })
    }

    @Test
    fun `extension follows real audio mime`() = runBlocking {
        val factory = FakeFactory()
        val transport = FakeTransport { _, sink ->
            sink.write(payload)
            MediaHttpResponseInfo(200, payload.size.toLong(), payload.size.toLong())
        }
        val downloader = CloudTrackDownloader(transport, factory) { "https://api.test/stream?ticket=x" }
        val cases = mapOf(
            "audio/mpeg" to "mp3",
            "audio/flac" to "flac",
            "audio/mp4; codecs=mp4a.40.2" to "m4a",
            "audio/ogg" to "ogg",
            "audio/aac" to "aac",
            "audio/wav" to "wav",
            "audio/opus" to "opus",
        )
        for ((mime, ext) in cases) {
            factory.names.clear()
            val result = downloader.download("t-$ext", "src", "song", mime, 4)
            assertTrue(result is TrackDownloadResult.Saved, "mime=$mime")
            assertTrue(factory.names.single().endsWith(".$ext"), "mime=$mime -> ${factory.names.single()}")
        }
        assertEquals("audio", DownloadFileNames.extensionForMime("application/octet-stream"))
    }

    @Test
    fun `long chinese names stay within utf8 byte limit and keep extension`() {
        val name = DownloadFileNames.uniqueFileName(
            displayName = "超长中文歌曲名".repeat(30),
            sourceId = "src",
            trackId = "track-1",
            mimeType = "audio/flac",
        )

        assertTrue(name.encodeToByteArray().size <= 255)
        assertTrue(name.endsWith(".flac"))
        assertTrue(name.startsWith("超长中文歌曲名"))
    }

    @Test
    fun `incomplete response fails without committing`() = runBlocking {
        val target = FakeTarget()
        val transport = FakeTransport { _, sink ->
            sink.write(byteArrayOf(1, 2))
            MediaHttpResponseInfo(200, 2, 4)
        }
        val downloader = CloudTrackDownloader(transport, FakeFactory(target)) { "https://api.test/stream?ticket=x" }

        val result = assertIs<TrackDownloadResult.Failed>(
            downloader.download("track-1", "src", "song", "audio/mpeg", 4),
        )
        assertEquals(DownloadErrorCode.INVALID_RESPONSE, result.code)
        assertEquals(false, target.finished)
    }

    @Test
    fun `size mismatch against expected bytes fails without committing`() = runBlocking {
        val target = FakeTarget()
        val transport = FakeTransport { _, sink ->
            sink.write(byteArrayOf(1, 2, 3))
            MediaHttpResponseInfo(200, 3, 3)
        }
        val downloader = CloudTrackDownloader(transport, FakeFactory(target)) { "https://api.test/stream?ticket=x" }

        val result = assertIs<TrackDownloadResult.Failed>(
            downloader.download("track-1", "src", "song", "audio/mpeg", 4),
        )
        assertEquals(DownloadErrorCode.INVALID_RESPONSE, result.code)
        assertEquals(false, target.finished)
    }

    @Test
    fun `commit failure is reported and temp discarded`() = runBlocking {
        val target = object : DownloadTarget {
            val buffer = Buffer()
            var finished: Boolean? = null
            override val location = "/downloads/song.mp3"
            override val sink: Sink = buffer
            override suspend fun finish(success: Boolean) {
                finished = success
                if (success) throw com.zxhhyj.music.platform.DownloadIntegrityException("checksum failed")
            }
        }
        val transport = FakeTransport { _, sink ->
            sink.write(payload)
            MediaHttpResponseInfo(200, 4, 4)
        }
        val factory = object : DownloadTargetFactory {
            override suspend fun open(fileName: String, expectedBytes: Long): DownloadTarget = target
        }
        val downloader = CloudTrackDownloader(transport, factory) { "https://api.test/stream?ticket=x" }

        val result = assertIs<TrackDownloadResult.Failed>(
            downloader.download("track-1", "src", "song", "audio/mpeg", 4),
        )
        assertEquals(DownloadErrorCode.INVALID_RESPONSE, result.code)
        assertEquals(false, target.finished, "提交失败后必须再走失败清理")
    }
}
