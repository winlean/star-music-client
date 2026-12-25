package com.zxhhyj.sae.platform

import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LocalMediaImportSupportTest {
    @Test
    fun resolveAudioSuffixSupportsExtensionsAndMimeAliases() {
        val noPlatformMime: (String) -> String? = { null }
        assertEquals("flac", resolveAudioSuffix("Album/Song.FLAC?v=1", "application/octet-stream", noPlatformMime))
        assertEquals("ogg", resolveAudioSuffix("track", "application/ogg", { "oga" }))
        assertEquals("ogg", resolveAudioSuffix("track", "audio/vorbis; codecs=vorbis", noPlatformMime))
        assertEquals("m4a", resolveAudioSuffix("track", "audio/mp4a-latm", noPlatformMime))
        assertEquals("mp3", resolveAudioSuffix("track", "audio/x-mpeg", noPlatformMime))
        assertEquals("aac", resolveAudioSuffix("track", "audio/vnd.dlna.adts", noPlatformMime))
        assertEquals("wav", resolveAudioSuffix("track", "audio/vnd.wave", noPlatformMime))
        assertNull(resolveAudioSuffix("video.mp4", "video/mp4", { "mp4" }))
        assertNull(resolveAudioSuffix("track.wma", "audio/x-ms-wma", { "wma" }))
        assertNull(resolveAudioSuffix("track", "audio/unknown", { "oga" }))
    }

    @Test
    fun isLikelyAudioFileNameFlagsKnownUnsupportedFormats() {
        assertTrue(isLikelyAudioFileName("clip.MP4"))
        assertTrue(isLikelyAudioFileName("song.wma"))
        assertTrue(isLikelyAudioFileName("lossless.ape"))
        assertTrue(isLikelyAudioFileName("book.m4b?token=1"))
        assertFalse(isLikelyAudioFileName("cover.jpg"))
        assertFalse(isLikelyAudioFileName("notes.txt"))
    }

    @Test
    fun resolveStorageDocumentPathHandlesPrimaryHomeSecondaryAndRawDownloads() {
        val root = File("/storage/emulated/0")
        assertEquals(
            File(root, "Music/StarTest"),
            resolveStorageDocumentPath("com.android.externalstorage.documents", "primary:Music/StarTest", root),
        )
        assertEquals(
            File(root, "Documents/Tracks"),
            resolveStorageDocumentPath("com.android.externalstorage.documents", "home:Tracks", root),
        )
        assertEquals(
            File("/storage/1234-5678/Music"),
            resolveStorageDocumentPath("com.android.externalstorage.documents", "1234-5678:Music", root),
        )
        assertEquals(
            File("/storage/emulated/0/Download/a.wav"),
            resolveStorageDocumentPath("com.android.providers.downloads.documents", "raw:/storage/emulated/0/Download/a.wav", root),
        )
        assertNull(resolveStorageDocumentPath("com.android.providers.downloads.documents", "msf:42", root))
        assertNull(resolveStorageDocumentPath("com.example.provider", "primary:Music", root))
    }

    @Test
    fun buildEmptyImportExceptionDistinguishesCauseUnsupportedAndEmpty() {
        val security = SecurityException("Permission denied")
        val withError = buildEmptyImportException(unsupportedCount = 1, lastError = security)
        assertSame(security, withError.cause)
        assertTrue(withError.message.orEmpty().contains("Permission denied"))

        val unsupported = buildEmptyImportException(unsupportedCount = 2, lastError = null)
        assertTrue(unsupported.message.orEmpty().contains("Unsupported audio format"))
        assertTrue(unsupported.message.orEmpty().contains("flac"))

        val empty: IOException = buildEmptyImportException(unsupportedCount = 0, lastError = null)
        assertEquals("The selected location contains no readable audio files", empty.message)
    }

    @Test
    fun mapConcurrentlyUsesSlidingWindowBoundsParallelismAndPreservesOrder() = runBlocking {
        withTimeout(5_000) {
            val active = AtomicInteger()
            val peak = AtomicInteger()
            val releaseSlow = CompletableDeferred<Unit>()
            val fastCompleted = AtomicInteger()
            val output = mapConcurrently(listOf(0, 1, 2, 3, 4), parallelism = 2) { value ->
                val running = active.incrementAndGet()
                peak.accumulateAndGet(running, ::maxOf)
                try {
                    if (value == 0) {
                        releaseSlow.await()
                    } else if (fastCompleted.incrementAndGet() == 4) {
                        // 必须能在首项仍阻塞时跑完其余所有项（非 chunked 屏障）。
                        releaseSlow.complete(Unit)
                    }
                    value * 10
                } finally {
                    active.decrementAndGet()
                }
            }
            assertEquals(listOf(0, 10, 20, 30, 40), output)
            assertEquals(2, peak.get())
        }
    }

    @Test
    fun resolveCoverExtensionUsesMimeThenMagicBytes() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val gif = "GIF89a".encodeToByteArray()
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".encodeToByteArray()
        assertEquals("png", resolveCoverExtension(jpeg, "image/png; charset=binary"))
        assertEquals("webp", resolveCoverExtension(jpeg, "IMAGE/WEBP"))
        assertEquals("gif", resolveCoverExtension(jpeg, "image/gif"))
        assertEquals("jpg", resolveCoverExtension(png, "image/jpeg"))
        assertEquals("png", resolveCoverExtension(png, null))
        assertEquals("jpg", resolveCoverExtension(jpeg, "application/octet-stream"))
        assertEquals("gif", resolveCoverExtension(gif, ""))
        assertEquals("webp", resolveCoverExtension(webp, null))
        assertEquals("jpg", resolveCoverExtension(byteArrayOf(1, 2, 3), null))
    }

    @Test
    fun canReuseAndroidSongChecksSizeTimestampMetadataAndCoverPresence() {
        val base = SongBean(
            coverUrl = "/cache/local_abc.png",
            albumName = "Album",
            artistName = "Artist",
            duration = 180L,
            data = "/storage/emulated/0/Music/song.flac",
            dateModified = 1_734_864_000_456L,
            songName = "Song",
            size = 42_000L,
            id = null,
            bitrate = 900,
            samplingRate = 48_000,
            lyric = null,
            channels = 2,
            encoder = null,
            genre = null,
            bitDepth = 24,
        )
        assertTrue(canReuseAndroidSong(base, 42_000L, 1_734_864_000L, modifiedInSeconds = true) { true })
        assertTrue(canReuseAndroidSong(base, 42_000L, 1_734_864_000_456L, modifiedInSeconds = false) { true })
        assertFalse(canReuseAndroidSong(base, 42_000L, 1_734_864_000L, modifiedInSeconds = false) { true })
        assertFalse(canReuseAndroidSong(base, 42_001L, 1_734_864_000L, modifiedInSeconds = true) { true })
        assertFalse(canReuseAndroidSong(base, 42_000L, 1_734_864_001L, modifiedInSeconds = true) { true })
        assertFalse(canReuseAndroidSong(base, 42_000L, 1_734_864_000L, modifiedInSeconds = true) { false })
        assertTrue(canReuseAndroidSong(base.copy(coverUrl = null), 42_000L, 1_734_864_000L, modifiedInSeconds = true) { false })
        assertFalse(
            canReuseAndroidSong(
                base.copy(duration = null, samplingRate = null, bitrate = null),
                42_000L,
                1_734_864_000L,
                modifiedInSeconds = true,
            ) { true },
        )
        assertFalse(canReuseAndroidSong(base, 0L, 1_734_864_000L, modifiedInSeconds = true) { true })
        assertFalse(canReuseAndroidSong(base, 42_000L, 0L, modifiedInSeconds = true) { true })
        assertFalse(canReuseAndroidSong(null, 42_000L, 1_734_864_000L, modifiedInSeconds = true) { true })
    }
}
