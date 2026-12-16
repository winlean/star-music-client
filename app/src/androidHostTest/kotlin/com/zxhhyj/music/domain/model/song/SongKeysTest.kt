package com.zxhhyj.music.domain.model.song

import com.zxhhyj.sae.domain.model.song.SongBean
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 歌曲存储键的编解码与解析测试。
 * Encoding/decoding tests for the unified song storage key.
 */
class SongKeysTest {

    private fun song(data: String, sourceId: String? = "local"): SongBean = SongBean(
        coverUrl = null,
        albumName = null,
        artistName = null,
        duration = 1L,
        data = data,
        dateModified = 0L,
        songName = data,
        size = 0L,
        id = null,
        bitrate = null,
        samplingRate = null,
        lyric = null,
        channels = 0,
        encoder = null,
        genre = null,
        bitDepth = null,
        sourceId = sourceId,
    )

    @Test
    fun encodeAndDecodeRoundTrip() {
        assertEquals("local|/music/a.flac", song("/music/a.flac").storageKey())
        assertEquals("remote-1|/music/a.flac", song("/music/a.flac", "remote-1").storageKey())
        assertEquals(
            "remote-1" to "/music/a.flac",
            decodeSongKey("remote-1|/music/a.flac"),
        )
    }

    @Test
    fun itemKeyMayContainSeparator() {
        val key = encodeSongKey("remote-1", "/music/a|b.flac")
        assertEquals("remote-1|/music/a|b.flac", key)
        assertEquals("remote-1" to "/music/a|b.flac", decodeSongKey(key))
    }

    @Test
    fun legacyKeyWithoutSourceDefaultsToLocal() {
        assertEquals("local" to "/music/a.flac", decodeSongKey("/music/a.flac"))
    }
}
