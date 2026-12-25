package com.zxhhyj.music.ui.screen.audio

import kotlin.test.Test
import kotlin.test.assertEquals

class AudioOutputFormatTest {

    @Test
    fun sampleRatesUseCompactKilohertz() {
        assertEquals("44.1 kHz", formatSampleRate(44_100))
        assertEquals("48 kHz", formatSampleRate(48_000))
        assertEquals("22.05 kHz", formatSampleRate(22_050))
        assertEquals("192 kHz", formatSampleRate(192_000))
        assertEquals("800 Hz", formatSampleRate(800))
    }
}
