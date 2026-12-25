package com.zxhhyj.music.data.media.cache

import com.zxhhyj.music.platform.MAX_FILE_NAME_BYTES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CoverFileCacheTest {

    @Test
    fun sanitizesAndSeparatesIdentities() {
        val first = coverCacheFileName("a/b:c*d?.flac", "local", "item-1")
        val second = coverCacheFileName("a/b:c*d?.flac", "local", "item-2")
        assertTrue(first.startsWith("v3_a_b_c_d__"))
        assertTrue(first.endsWith(".jpg"))
        assertNotEquals(first, second)
        assertEquals(first, coverCacheFileName("a/b:c*d?.mp3", "local", "item-1"))
    }

    @Test
    fun handlesBlankAndLongUtf8FileNames() {
        val blank = coverCacheFileName("", "cloud", "k")
        assertTrue(blank.startsWith("v3_cover_"))
        assertTrue(blank.endsWith(".jpg"))

        val longUtf8 = "歌曲🎵".repeat(120) + ".flac"
        val result = coverCacheFileName(longUtf8, "cloud", "k")
        assertTrue(result.encodeToByteArray().size <= MAX_FILE_NAME_BYTES)
        assertTrue(result.endsWith(".jpg"))
    }
}
