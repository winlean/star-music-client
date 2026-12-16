package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.io.Sink
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidMediaDataSourceTest {
    @Test
    fun opensEscapedFileUriWithoutDownloading() = runBlocking {
        val root = Files.createTempDirectory("sae-source-android").toFile()
        try {
            val file = File(root, "带空格 a.flac")
            file.writeBytes(byteArrayOf(1, 2, 3))
            val http = object : MediaHttpTransport {
                override suspend fun execute(
                    request: MediaHttpRequest,
                    responseSink: Sink,
                    onProgress: (Float?) -> Unit,
                ): MediaHttpResponseInfo = error("Local playback cannot use HTTP")
            }
            val dataSource = createAndroidMediaDataSource(File(root, "playback"), http)
            val descriptor = PlaybackSource(file.toURI().toASCIIString())
            dataSource.open(descriptor, 1L).use { session ->
                assertEquals(file.canonicalFile, File(checkNotNull(session.localPath)).canonicalFile)
                assertContentEquals(byteArrayOf(2, 3), session.source.readByteArray())
            }
            assertTrue(dataSource.listCachedFiles().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
