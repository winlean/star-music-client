package com.zxhhyj.music.ui.screen.play

import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.media.PlaybackGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackLayoutTest {
    @Test
    fun artworkRespectsWidthAndMeasuredControlsEvenWithLongTitles() {
        assertEquals(368.dp, PlaybackGeometry.artworkSize(368.dp, 754.dp, 460.dp))
        assertEquals(494.43f, PlaybackGeometry.artworkSize(600.dp, 800.dp, 540.dp).value, 0.1f)
        assertEquals(196.dp, PlaybackGeometry.artworkSize(360.dp, 480.dp, 196.dp))
        assertEquals(0.dp, PlaybackGeometry.artworkSize(360.dp, 200.dp, (-12).dp))
    }

    @Test
    fun inlineLyricsYieldToCompactScreensAndLargerFonts() {
        assertTrue(PlaybackGeometry.hasRoomForLyrics(368.dp, 754.dp, 1f))
        assertFalse(PlaybackGeometry.hasRoomForLyrics(328.dp, 544.dp, 1f))
        assertFalse(PlaybackGeometry.hasRoomForLyrics(368.dp, 754.dp, 2f))
    }

    @Test
    fun activeLyricStaysCenteredForSingleAndTranslatedLines() {
        assertEquals(470, PlaybackGeometry.lyricTop(1000, 60))
        assertEquals(440, PlaybackGeometry.lyricTop(1000, 120))
        assertEquals(0, PlaybackGeometry.lyricTop(160, 190))
        assertEquals(0, PlaybackGeometry.lyricTop(0, 0))
    }
}
