package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PlaybackPageStateTest {
    @Test
    fun phoneStartsWithControlsAndWideDetailsStartWithLyrics() {
        val state = PlaybackPageState(initialWide = false)
        assertEquals(PlaybackTab.Player, state.compactTab)
        assertEquals(PlaybackTab.Lyric, state.detailTab)
    }

    @Test
    fun explicitWideInitialStateHasLyricsSelected() {
        val state = PlaybackPageState(initialWide = true)
        assertEquals(PlaybackTab.Lyric, state.compactTab)
        assertEquals(PlaybackTab.Lyric, state.detailTab)
    }

    @Test
    fun returningToControlsDoesNotEraseTheSelectedDetailsPane() {
        val state = PlaybackPageState(initialWide = false)
        state.select(PlaybackTab.Queue)
        assertEquals(PlaybackTab.Queue, state.compactTab)
        assertEquals(PlaybackTab.Queue, state.detailTab)
        state.select(PlaybackTab.Player)
        assertEquals(PlaybackTab.Player, state.compactTab)
        assertEquals(PlaybackTab.Queue, state.detailTab)
        state.select(PlaybackTab.Lyric)
        assertEquals(PlaybackTab.Lyric, state.compactTab)
        assertEquals(PlaybackTab.Lyric, state.detailTab)
    }

    @Test
    fun savedStateRestoresIndependentCompactAndDetailSelections() {
        val state = PlaybackPageState(initialWide = false)
        state.select(PlaybackTab.Queue)
        state.select(PlaybackTab.Player)
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = value is String
        }
        val saved = assertNotNull(with(PlaybackPageState.StateSaver) { scope.save(state) })
        assertEquals(listOf("Player", "Queue"), saved)
        val restored = assertNotNull(PlaybackPageState.StateSaver.restore(saved))
        assertEquals(PlaybackTab.Player, restored.compactTab)
        assertEquals(PlaybackTab.Queue, restored.detailTab)
    }

    @Test
    fun unknownOrMissingSavedTabsFallBackToUsableDefaults() {
        for (saved in listOf(emptyList(), listOf("Unknown", "Player"))) {
            val state = assertNotNull(PlaybackPageState.StateSaver.restore(saved))
            assertEquals(PlaybackTab.Player, state.compactTab)
            assertEquals(PlaybackTab.Lyric, state.detailTab)
        }
    }
}
