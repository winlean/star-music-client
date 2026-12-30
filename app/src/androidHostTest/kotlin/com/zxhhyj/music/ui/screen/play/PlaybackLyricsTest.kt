package com.zxhhyj.music.ui.screen.play

import com.zxhhyj.music.domain.model.song.nothingSong
import com.zxhhyj.music.domain.playback.lyrics.LyricsDocument
import com.zxhhyj.music.domain.playback.lyrics.TimedLyricLine
import com.zxhhyj.music.ui.media.displayLine
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlaybackLyricsTest {
    @Test
    fun embeddedTextSkipsProvider() = runBlocking {
        var calls = 0
        val result = loadPlaybackLyrics(nothingSong.copy(lyric = "[00:01.00]A")) {
            calls++
            null
        }
        assertEquals(0, calls)
        assertEquals(LyricsDocument.Timed(listOf(TimedLyricLine(1000, "A"))), result)
    }

    @Test
    fun blankEmbeddedTextFallsBackToProviderAndPreservesPlainText() = runBlocking {
        val song = nothingSong.copy(sourceId = "test", data = "1", lyric = "  ")
        var calls = 0
        val result = loadPlaybackLyrics(song) {
            calls++
            assertEquals(song.playbackKey, it.playbackKey)
            "A\nB"
        }
        assertEquals(1, calls)
        assertEquals(LyricsDocument.Plain(listOf("A", "B")), result)
    }

    @Test
    fun unavailableLyricsDoNotInterruptPlaybackOrSwallowCancellation() {
        runBlocking {
            assertEquals(LyricsDocument.Empty, loadPlaybackLyrics(nothingSong) { null })
            assertEquals(LyricsDocument.Empty, loadPlaybackLyrics(nothingSong) { error("offline") })
            assertFailsWith<CancellationException> {
                loadPlaybackLyrics(nothingSong) { throw CancellationException("track changed") }
            }
        }
    }

    @Test
    fun adjacentLineCanAnimateEarlyButPausingAndSeekingUseActualTime() {
        val document = LyricsDocument.Timed(List(90) { TimedLyricLine(it * 1000L, it.toString()) })
        assertEquals(0, document.displayLine(-30, paused = false))
        assertEquals(0, document.displayLine(899, paused = false))
        assertEquals(1, document.displayLine(900, paused = false))
        assertEquals(0, document.displayLine(999, paused = true))
        assertEquals(73, document.displayLine(73_000, paused = true))
        assertEquals(89, document.displayLine(Int.MAX_VALUE, paused = false))
    }
}
