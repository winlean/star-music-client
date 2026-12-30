package com.zxhhyj.music.ui.screen.audio

import com.zxhhyj.sae.platform.audio.AudioSourceInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class AudioOutputFormatTest {

    @Test
    fun inputSummaryOmitsUnavailableFields() {
        assertEquals("FLAC · 24 bit · 96 kHz", sourceSummary(AudioSourceInfo("flac", 96_000, 24, 2)))
        assertEquals("AAC · 44.1 kHz", sourceSummary(AudioSourceInfo("aac", 44_100, null, 2)))
        assertEquals("", sourceSummary(AudioSourceInfo(null, null, null, null)))
    }

    @Test
    fun sampleRatesUseCompactKilohertz() {
        assertEquals("44.1 kHz", formatSampleRate(44_100))
        assertEquals("48 kHz", formatSampleRate(48_000))
        assertEquals("22.05 kHz", formatSampleRate(22_050))
        assertEquals("192 kHz", formatSampleRate(192_000))
        assertEquals("800 Hz", formatSampleRate(800))
    }
}
