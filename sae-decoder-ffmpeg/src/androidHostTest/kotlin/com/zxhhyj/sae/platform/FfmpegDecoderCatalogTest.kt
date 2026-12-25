package com.zxhhyj.sae.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FfmpegDecoderCatalogTest {

    @Test
    fun nativeVersionTagPrefixIsDropped() {
        assertEquals("9.1", FfmpegDecoderCatalog.displayVersion("n9.1"))
        assertEquals("9.1", FfmpegDecoderCatalog.displayVersion("9.1"))
        assertEquals("nightly", FfmpegDecoderCatalog.displayVersion("nightly"))
    }

    @Test
    fun catalogCoversTheNativeBuildCodecs() {
        for (codec in listOf("FLAC", "ALAC", "MP3", "AAC", "Vorbis", "Opus")) {
            assertTrue(codec in FfmpegDecoderCatalog.codecs, codec)
        }
    }
}
