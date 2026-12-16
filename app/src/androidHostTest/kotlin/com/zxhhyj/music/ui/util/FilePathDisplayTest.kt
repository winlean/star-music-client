package com.zxhhyj.music.ui.util

import kotlin.test.Test
import kotlin.test.assertEquals

class FilePathDisplayTest {

    @Test
    fun decodesPercentEncodedChinesePath() {
        assertEquals(
            "https://dav.example.com/dav/music/封茗囧菌 - 悬溺.mp3",
            displayFilePath(
                "https://dav.example.com/dav/music/%E5%B0%81%E8%8C%97%E5%9B%A7%E8%8F%8C%20-%20%E6%82%AC%E6%BA%BA.mp3"
            ),
        )
    }

    @Test
    fun stripsQueryAndFragment() {
        assertEquals(
            "https://example.com/a/歌.mp3",
            displayFilePath("https://example.com/a/%E6%AD%8C.mp3?token=abc#part"),
        )
    }

    @Test
    fun keepsLocalPathUntouched() {
        assertEquals("/home/me/Music/歌.mp3", displayFilePath("/home/me/Music/歌.mp3"))
    }

    @Test
    fun toleratesBrokenEscapeSequences() {
        assertEquals("%ZZ", displayFilePath("%ZZ"))
        assertEquals("abc%", displayFilePath("abc%"))
        assertEquals("100%", displayFilePath("100%"))
    }
}
