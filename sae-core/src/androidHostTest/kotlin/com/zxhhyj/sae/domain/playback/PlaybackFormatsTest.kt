package com.zxhhyj.sae.domain.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackFormatsTest {
    @Test
    fun supportedFormatsMatchTheEnabledFfmpegSet() {
        assertEquals(
            setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "aiff", "aif", "mka"),
            PlaybackFormats.supportedSuffixes.toSet(),
        )
    }

    @Test
    fun unsupportedPickerFormatsAreRejected() {
        for (suffix in listOf("wma", "ape", "dsf", "dff", "alac", "midi")) {
            assertFalse(PlaybackFormats.supportsFileName("file://private/song.$suffix"), suffix)
        }
        assertFalse(PlaybackFormats.supportsMimeType("audio/midi"))
        assertFalse(PlaybackFormats.supportsMimeType("audio/x-ms-wma"))
    }

    @Test
    fun suffixAndMimeChecksAreNormalized() {
        assertTrue(PlaybackFormats.supportsFileName("/music/Song.FLAC"))
        assertTrue(PlaybackFormats.supportsFileName("file://private/song.mp3?download=1"))
        assertTrue(PlaybackFormats.supportsMimeType(" Audio/FLAC ; codecs=flac"))
        assertTrue(PlaybackFormats.supportsMimeType("audio/mp4"))
    }
}
