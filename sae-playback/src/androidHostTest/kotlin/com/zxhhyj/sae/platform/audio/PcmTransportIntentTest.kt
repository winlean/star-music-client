package com.zxhhyj.sae.platform.audio

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PcmTransportIntentTest {
    @Test
    fun seekCompletionReadsTheLatestPlayPauseIntent() {
        val intent = PcmTransportIntent()
        val pausedSeek = intent.beginLoad()
        assertTrue(intent.finishLoad(pausedSeek))
        assertFalse(intent.playing)

        val nextSeek = intent.beginLoad()
        intent.setPlaying(true)
        assertTrue(intent.finishLoad(nextSeek))
        assertTrue(intent.playing)

        val playingSeek = intent.beginLoad()
        intent.setPlaying(false)
        assertTrue(intent.finishLoad(playingSeek))
        assertFalse(intent.playing)
    }

    @Test
    fun staleLoadCannotFinishOrCancelTheCurrentRequest() {
        val intent = PcmTransportIntent()
        intent.setPlaying(true)
        val first = intent.beginLoad()
        val latest = intent.beginLoad()
        assertFalse(intent.finishLoad(first))
        assertTrue(intent.isLoading)
        assertTrue(intent.finishLoad(latest))
        assertFalse(intent.isLoading)
        assertTrue(intent.playing)

        val cancelled = intent.beginLoad()
        intent.stop()
        assertFalse(intent.finishLoad(cancelled))
        assertFalse(intent.isLoading)
        assertFalse(intent.playing)
    }
}
