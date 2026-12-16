package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackDownloadException
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlinx.io.Sink
import kotlinx.io.files.Path
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FileMediaDataSourceTest {
    private class FakeHttp(
        private val handler: suspend (MediaHttpRequest, Sink, (Float?) -> Unit) -> MediaHttpResponseInfo,
    ) : MediaHttpTransport {
        val requests = mutableListOf<MediaHttpRequest>()

        override suspend fun execute(
            request: MediaHttpRequest,
            responseSink: Sink,
            onProgress: (Float?) -> Unit,
        ): MediaHttpResponseInfo {
            requests += request
            return handler(request, responseSink, onProgress)
        }
    }

    private val remote = PlaybackSource(
        uri = "https://music.test/track.flac",
        headers = mapOf("Authorization" to "Basic test"),
        sourceId = "remote",
        itemKey = "track",
        cacheKey = "remote:track",
    )

    private fun dataSource(root: File, http: MediaHttpTransport) = FileMediaDataSource(
        http = http,
        cacheDirectory = Path(File(root, "playback").absolutePath),
        resolveLocalPath = { it },
    )

    private fun dataSourceAt(directory: File, http: MediaHttpTransport) = FileMediaDataSource(
        http = http,
        cacheDirectory = Path(directory.absolutePath),
        resolveLocalPath = { it },
    )

    private inline fun withTempDir(block: (File) -> Unit) {
        val root = Files.createTempDirectory("sae-source-tests").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun deletesTemporaryCacheByStableKey() = runBlocking {
        withTempDir { root ->
            val payload = ByteArray(32) { it.toByte() }
            val http = FakeHttp { _, sink, _ ->
                sink.write(payload)
                MediaHttpResponseInfo(200, payload.size.toLong(), payload.size.toLong())
            }
            val data = dataSource(root, http)
            val path = data.localize(remote)
            val key = playbackCacheKey(requireNotNull(remote.sourceId), requireNotNull(remote.itemKey))

            assertTrue(key in data.listCachedFiles(), "播放后应存在临时缓存")
            assertTrue(data.deleteCached(key), "删除缓存应成功")
            assertFalse(key in data.listCachedFiles())
            assertFalse(File(path).exists())
            assertFalse(data.deleteCached(key), "重复删除返回 false")
        }
    }

    @Test
    fun opensIndependentPositionedSources() = runBlocking {
        withTempDir { root ->
            val file = File(root, "track.flac")
            val bytes = byteArrayOf(1, 2, 3, 4, 5)
            file.writeBytes(bytes)
            val http = FakeHttp { _, _, _ -> error("Local file must not download") }
            val data = dataSource(root, http)
            val descriptor = PlaybackSource(file.absolutePath)
            data.open(descriptor, 2L).use { session ->
                assertEquals(file.canonicalPath, session.localPath)
                assertEquals(bytes.size.toLong(), session.sizeBytes)
                assertEquals(2L, session.startOffset)
                assertContentEquals(byteArrayOf(3, 4, 5), session.source.readByteArray())
            }
            data.open(descriptor).use { assertContentEquals(bytes, it.source.readByteArray()) }
            data.open(descriptor, bytes.size.toLong()).use { assertTrue(it.source.exhausted()) }
            assertFailsWith<IllegalArgumentException> { data.open(descriptor, -1L) }
            assertFailsWith<IllegalArgumentException> { data.open(descriptor, 6L) }
            assertTrue(http.requests.isEmpty())
            assertTrue(data.listCachedFiles().isEmpty())
        }
    }

    @Test
    fun localizesAndReusesCompleteRemoteFileWithStableKey() = runBlocking {
        withTempDir { root ->
            val bytes = byteArrayOf(7, 8, 9)
            val progress = mutableListOf<Float?>()
            val http = FakeHttp { _, sink, report ->
                report(0f)
                sink.write(bytes)
                report(1f)
                MediaHttpResponseInfo(200, bytes.size.toLong(), bytes.size.toLong())
            }
            val data = dataSource(root, http)
            val localized = data.localize(remote) { progress += it }
            assertEquals(playbackCacheFileName(remote), File(localized).name)
            assertContentEquals(bytes, File(localized).readBytes())
            assertEquals(listOf<Float?>(0f, 1f), progress)
            assertEquals(remote.headers, http.requests.single().headers)
            assertEquals(mapOf(playbackCacheKey("remote", "track") to localized), data.listCachedFiles())
            assertEquals(localized, data.localize(remote))
            data.open(remote, 1L).use { session ->
                assertContentEquals(byteArrayOf(8, 9), session.source.readByteArray())
                assertEquals(localized, session.localPath)
            }
            assertEquals(1, http.requests.size)
        }
    }

    @Test
    fun doesNotReuseLegacyAudioCacheAndExcludesIncompleteFiles() = runBlocking {
        withTempDir { root ->
            val oldDirectory = File(root, "playback").apply { mkdirs() }
            val legacy = File(oldDirectory, "remote:track".hashCode().toUInt().toString(16) + ".audio")
            val legacyBytes = byteArrayOf(1, 3, 5)
            legacy.writeBytes(legacyBytes)
            val cache = File(root, "playback-v1").apply { mkdirs() }
            val bytes = byteArrayOf(9, 8, 7)
            File(cache, "download-test.tmp").writeBytes(bytes)
            File(cache, "empty.flac").writeBytes(byteArrayOf())
            var requests = 0
            val data = dataSourceAt(cache, FakeHttp { _, sink, _ ->
                requests++
                sink.write(bytes)
                MediaHttpResponseInfo(200, bytes.size.toLong(), bytes.size.toLong())
            })
            val localized = data.localize(remote)
            assertEquals(1, requests, "新基线不能复用旧 .audio 缓存")
            assertTrue(legacy.exists(), "不物理删除旧缓存文件")
            assertContentEquals(legacyBytes, legacy.readBytes())
            assertEquals(playbackCacheFileName(remote), File(localized).name)
            assertContentEquals(bytes, File(localized).readBytes())
            assertEquals(mapOf(playbackCacheKey("remote", "track") to localized), data.listCachedFiles())
        }
    }

    @Test
    fun oldPlaybackCacheDirectoryIsNeverScannedOrReused() = runBlocking {
        withTempDir { root ->
            val oldDirectory = File(root, "playback").apply { mkdirs() }
            val oldBytes = byteArrayOf(1, 2, 3)
            val oldFile = File(oldDirectory, playbackCacheFileName(remote))
            oldFile.writeBytes(oldBytes)
            val newBytes = byteArrayOf(4, 5, 6)
            var requests = 0
            val newDirectory = File(root, "playback-v1")
            val data = dataSourceAt(newDirectory, FakeHttp { _, sink, _ ->
                requests++
                sink.write(newBytes)
                MediaHttpResponseInfo(200, newBytes.size.toLong(), newBytes.size.toLong())
            })

            val localized = data.localize(remote)

            assertEquals(1, requests, "旧播放目录不能被扫描或复用")
            assertTrue(localized.startsWith(newDirectory.absolutePath))
            assertContentEquals(newBytes, File(localized).readBytes())
            assertTrue(oldFile.exists(), "不物理删除旧缓存文件")
            assertContentEquals(oldBytes, oldFile.readBytes())
        }
    }

    @Test
    fun oldPlaybackCacheFilenameRuleIsNotReusedInNewDirectory() = runBlocking {
        withTempDir { root ->
            val oldName = (remote.cacheKey ?: remote.uri).hashCode().toUInt().toString(16) + ".flac"
            assertTrue(
                playbackCacheFileName(remote) != oldName,
                "缓存文件名规则必须带新的版本标识",
            )
            val directory = File(root, "playback-v1").apply { mkdirs() }
            val oldFile = File(directory, oldName)
            val oldBytes = byteArrayOf(1, 2, 3)
            oldFile.writeBytes(oldBytes)
            val newBytes = byteArrayOf(4, 5, 6)
            var requests = 0
            val data = dataSourceAt(directory, FakeHttp { _, sink, _ ->
                requests++
                sink.write(newBytes)
                MediaHttpResponseInfo(200, newBytes.size.toLong(), newBytes.size.toLong())
            })

            val localized = data.localize(remote)

            assertEquals(1, requests, "旧文件名规则缓存不能被复用")
            assertEquals(playbackCacheFileName(remote), File(localized).name)
            assertContentEquals(newBytes, File(localized).readBytes())
            assertContentEquals(oldBytes, oldFile.readBytes())
        }
    }

    @Test
    fun failuresAndCancellationNeverPublishPartialCacheFiles() = runBlocking {
        withTempDir { root ->
            val cache = File(root, "playback")
            val partial = byteArrayOf(7, 8)
            suspend fun failed(response: MediaHttpResponseInfo) {
                val data = dataSource(root, FakeHttp { _, sink, _ ->
                    sink.write(partial)
                    response
                })
                assertFailsWith<Exception> { data.localize(remote) }
                assertTrue(data.listCachedFiles().isEmpty())
                assertTrue(cache.listFiles().orEmpty().isEmpty())
            }
            failed(MediaHttpResponseInfo(401, 2L, 2L))
            failed(MediaHttpResponseInfo(206, 2L, 2L))
            failed(MediaHttpResponseInfo(200, 2L, 5L))
            failed(MediaHttpResponseInfo(200, 5L, null))
            val cancelled = dataSource(root, FakeHttp { _, sink, _ ->
                sink.write(partial)
                throw CancellationException("cancelled")
            })
            assertFailsWith<CancellationException> { cancelled.localize(remote) }
            assertTrue(cancelled.listCachedFiles().isEmpty())
            assertTrue(cache.listFiles().orEmpty().isEmpty())
        }
    }

    @Test
    fun collidingItemKeysAreCachedPlayedAndDeletedIndependently() = runBlocking {
        withTempDir { root ->
            val first = PlaybackSource(
                uri = "https://music.test/a.audio",
                sourceId = "remote",
                itemKey = "Aa",
                cacheKey = "remote:Aa",
            )
            val second = PlaybackSource(
                uri = "https://music.test/b.audio",
                sourceId = "remote",
                itemKey = "BB",
                cacheKey = "remote:BB",
            )
            assertTrue("remote:Aa".hashCode() == "remote:BB".hashCode(), "前置条件：旧 hashCode 确实碰撞")
            assertFalse(playbackCacheKey("remote", "Aa") == playbackCacheKey("remote", "BB"))
            assertFalse(playbackCacheFileName(first) == playbackCacheFileName(second))

            val payloads = mapOf(first.uri to byteArrayOf(1, 2, 3), second.uri to byteArrayOf(4, 5, 6))
            val http = FakeHttp { request, sink, _ ->
                val payload = payloads.getValue(request.url)
                sink.write(payload)
                MediaHttpResponseInfo(200, payload.size.toLong(), payload.size.toLong())
            }
            val data = dataSource(root, http)

            val firstPath = data.localize(first)
            val secondPath = data.localize(second)
            assertFalse(firstPath == secondPath)
            assertContentEquals(byteArrayOf(1, 2, 3), File(firstPath).readBytes())
            assertContentEquals(byteArrayOf(4, 5, 6), File(secondPath).readBytes())
            val firstKey = playbackCacheKey("remote", "Aa")
            val secondKey = playbackCacheKey("remote", "BB")
            assertEquals(setOf(firstKey, secondKey), data.listCachedFiles().keys)

            data.open(first).use { session ->
                assertEquals(firstPath, session.localPath)
                assertContentEquals(byteArrayOf(1, 2, 3), session.source.readByteArray())
            }
            data.open(second).use { session ->
                assertEquals(secondPath, session.localPath)
                assertContentEquals(byteArrayOf(4, 5, 6), session.source.readByteArray())
            }
            assertTrue(data.deleteCached(firstKey))
            assertFalse(File(firstPath).exists())
            assertTrue(File(secondPath).exists())
            assertTrue(http.requests.size == 2, "命中缓存后不应重新下载")

            assertFalse(data.deleteCached(firstKey))
            assertTrue(data.deleteCached(secondKey))
            assertFalse(File(secondPath).exists())
            assertTrue(data.listCachedFiles().isEmpty())
        }
    }

    @Test
    fun neutralHttpTextResponseDecodesAcrossChunkBoundaries() = runBlocking {
        val text = "音乐"
        val bytes = text.encodeToByteArray()
        val http = FakeHttp { _, sink, _ ->
            sink.write(bytes, 0, 1)
            sink.write(bytes, 1, bytes.size)
            MediaHttpResponseInfo(200, bytes.size.toLong())
        }
        assertEquals(text, http.request("GET", "https://music.test").body)
    }
}
