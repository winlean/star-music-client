package com.zxhhyj.music.ui.feature

import com.zxhhyj.starmusic.cloud.CloudHttpException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CloudUploadSupportTest {

    @Test
    fun quotaAndServerCapacityFailuresAreDistinctFromAnUnconfirmedUpload() {
        assertEquals(CloudUploadPhase.QuotaExceeded, uploadFailurePhase(false, CloudHttpException(402, "")))
        assertEquals(CloudUploadPhase.StorageFull, uploadFailurePhase(false, CloudHttpException(507, "")))
        assertEquals(CloudUploadPhase.Busy, uploadFailurePhase(false, CloudHttpException(429, "")))
        assertEquals(CloudUploadPhase.Busy, uploadFailurePhase(false, CloudHttpException(503, "")))
        assertEquals(CloudUploadPhase.Failed, uploadFailurePhase(false, CloudHttpException(500, "")))
        assertEquals(CloudUploadPhase.Failed, uploadFailurePhase(false, IllegalStateException()))
        assertEquals(CloudUploadPhase.RefreshFailed, uploadFailurePhase(true, CloudHttpException(402, "")))
    }

    @Test
    fun audioContentTypeMapsSupportedSuffixesOnly() {
        assertEquals("audio/mpeg", audioContentTypeOf("track.MP3"))
        assertEquals("audio/flac", audioContentTypeOf("song.flac"))
        assertEquals("audio/mp4", audioContentTypeOf("song.m4a"))
        assertEquals("video/mp4", audioContentTypeOf("song.mp4"))
        assertEquals("audio/wav", audioContentTypeOf("song.wave"))
        assertNull(audioContentTypeOf("notes.txt"))
        assertNull(audioContentTypeOf("song.wma"))
    }

    @Test
    fun encodeFileNameMatchesUriComponentSemantics() {
        assertEquals("hello%20world.mp3", encodeCloudUploadFileName("hello world.mp3"))
        assertEquals("%E6%B5%8B%E8%AF%95.flac", encodeCloudUploadFileName("测试.flac"))
        assertEquals("a-b_c.d~e!*'().m4a", encodeCloudUploadFileName("a-b_c.d~e!*'().m4a"))
    }

    @Test
    fun uploadDestinationValidationEnforcesOriginAndSchemeRules() {
        val server = "https://music.example.com"
        assertTrue(isSafeCloudUploadDestination(server, "https://music.example.com/api/v1/uploads", legacy = true))
        assertFalse(isSafeCloudUploadDestination(server, "https://cdn.example.com/upload", legacy = true))
        assertTrue(isSafeCloudUploadDestination(server, "https://cdn.example.com/upload", legacy = false))
        assertFalse(isSafeCloudUploadDestination(server, "http://cdn.example.com/upload", legacy = false))
        assertFalse(isSafeCloudUploadDestination(server, "https://music.example.com/api/v1/uploads?token=1", legacy = true))
        assertFalse(isSafeCloudUploadDestination(server, "https://music.example.com/api/v1/uploads#frag", legacy = true))
        assertFalse(isSafeCloudUploadDestination(server, "https://user:pass@music.example.com/api/v1/uploads", legacy = true))
    }
}
