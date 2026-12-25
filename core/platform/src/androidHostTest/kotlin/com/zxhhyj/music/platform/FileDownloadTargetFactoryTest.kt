package com.zxhhyj.music.platform

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class FileDownloadTargetFactoryTest {

    private fun tempDir(): File = Files.createTempDirectory("downloads-test").toFile()

    private fun finish(target: DownloadTarget, success: Boolean) = runBlocking { target.finish(success) }

    @Test
    fun `commit writes final atomically and removes temporary file`() = runBlocking {
        val root = tempDir()
        val factory = FileDownloadTargetFactory { root }
        val target = factory.open("song-abc.mp3", 4)
        target.sink.write(byteArrayOf(1, 2, 3, 4))
        target.finish(true)

        val finalFile = File(target.location)
        assertTrue(finalFile.exists())
        assertEquals(4L, finalFile.length())
        assertEquals(listOf("song-abc.mp3"), root.list()?.toList())
    }

    @Test
    fun `failed download removes only temporary file and keeps existing final`() = runBlocking {
        val root = tempDir()
        val existing = File(root, "song-abc.mp3").apply { writeText("old") }
        val factory = FileDownloadTargetFactory { root }
        val target = factory.open("song-abc.mp3", 4)
        target.sink.write(byteArrayOf(1, 2))
        target.finish(false)

        assertEquals("old", existing.readText())
        assertEquals(listOf("song-abc.mp3"), root.list()?.toList())
    }

    @Test
    fun `size mismatch rejects commit and preserves existing final`() = runBlocking {
        val root = tempDir()
        val existing = File(root, "song-abc.mp3").apply { writeText("old") }
        val factory = FileDownloadTargetFactory { root }
        val target = factory.open("song-abc.mp3", 4)
        target.sink.write(byteArrayOf(1, 2))

        assertFailsWith<DownloadIntegrityException> { target.finish(true) }
        assertEquals("old", existing.readText())
        assertEquals(listOf("song-abc.mp3"), root.list()?.toList())
    }

    @Test
    fun `different unique names do not overwrite each other`() = runBlocking {
        val root = tempDir()
        val factory = FileDownloadTargetFactory { root }
        val first = factory.open("same-a.mp3", 1)
        first.sink.write(byteArrayOf(1))
        first.finish(true)
        val second = factory.open("same-b.mp3", 1)
        second.sink.write(byteArrayOf(2))
        second.finish(true)

        assertEquals(2, root.list()?.size)
        assertEquals(1L, File(first.location).length())
        assertEquals(1L, File(second.location).length())
    }

    @Test
    fun `long chinese temporary and final names stay within utf8 byte limit`() = runBlocking {
        val root = tempDir()
        val factory = FileDownloadTargetFactory { root }
        val longName = "超长中文歌曲名".repeat(40) + ".mp3"
        val target = factory.open(longName, 1)
        val tempName = root.list()?.single() ?: error("temporary file missing")
        assertTrue(tempName.encodeToByteArray().size <= MAX_FILE_NAME_BYTES)
        assertTrue(tempName.endsWith(".part"))
        target.sink.write(byteArrayOf(1))
        target.finish(true)

        val finalName = File(target.location).name
        assertTrue(finalName.encodeToByteArray().size <= MAX_FILE_NAME_BYTES)
        assertTrue(File(target.location).exists())
        assertEquals(listOf(finalName), root.list()?.toList())
    }

    @Test
    fun `suggestedExportFileName keeps extension and sanitizes separators`() {
        assertEquals(
            "干物女(WeiWei).mp3",
            suggestedExportFileName("干物女(WeiWei)", "/data/storage/el2/base/files/downloads-v1/abc.MP3"),
        )
        assertEquals(
            "a_b_c.flac",
            suggestedExportFileName("a/b:c", "/tmp/track.flac"),
        )
        assertEquals(
            "audio.wav",
            suggestedExportFileName("   ", "/tmp/track.wav"),
        )
    }
}
