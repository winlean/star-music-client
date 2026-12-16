package com.zxhhyj.sae.data.media.metadata

import com.zxhhyj.taglib.TagLibMetadata
import com.zxhhyj.taglib.TagLibWriteResult
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class TagLibMetadataAdapterTest {
    @Test
    fun preservesEveryMetadataFieldAndOriginalArtwork() {
        val cover = byteArrayOf(1, 2, 3)
        val raw = TagLibMetadata(
            title = "Title",
            artist = "Artist",
            album = "Album",
            genre = "Genre",
            lyrics = "[00:02.00]歌词",
            encoder = "Encoder",
            durationMs = 1234L,
            bitrateKbps = 320,
            sampleRateHz = 48_000,
            channels = 2,
            bitDepth = 24,
            coverBytes = cover,
            coverMimeType = "image/png",
        )
        val metadata = raw.toEmbeddedMetadata()
        assertEquals(
            EmbeddedMetadata(
                title = "Title",
                artist = "Artist",
                album = "Album",
                genre = "Genre",
                lyrics = "[00:02.00]歌词",
                encoder = "Encoder",
                durationMs = 1234L,
                bitrateKbps = 320,
                sampleRateHz = 48_000,
                channels = 2,
                bitDepth = 24,
                coverMimeType = "image/png",
            ),
            metadata.copy(coverBytes = null),
        )
        assertContentEquals(cover, metadata.coverBytes)
        assertEquals(EmbeddedMetadata(), TagLibMetadata().toEmbeddedMetadata())
    }

    @Test
    fun preservesInputAndPatchSemantics() {
        val bytes = byteArrayOf(4, 5)
        val input = MetadataInput(fileName = "track.flac", bytes = bytes, path = "/music/track.flac").toTagLibInput()
        assertEquals("track.flac", input.fileName)
        assertEquals("/music/track.flac", input.path)
        assertContentEquals(bytes, input.bytes)

        val cover = byteArrayOf(1)
        val patch = MetadataPatch(title = "", lyrics = " ", coverBytes = cover, coverMimeType = "image/png").toTagLibPatch()
        assertEquals("", patch.title)
        assertEquals(" ", patch.lyrics)
        assertNull(patch.artist)
        assertContentEquals(cover, patch.coverBytes)
        assertEquals("image/png", patch.coverMimeType)
    }

    @Test
    fun preservesWriteResultsAndUpdatedFileBytes() {
        val updated = byteArrayOf(8, 9)
        val success = assertIs<MetadataWriteResult.Success>(
            TagLibWriteResult.Success(TagLibMetadata(title = "Saved"), updated).toMetadataWriteResult(),
        )
        assertEquals("Saved", success.metadata.title)
        assertContentEquals(updated, success.bytes)
        assertEquals(
            MetadataWriteResult.UnsupportedFormat("Unsupported"),
            TagLibWriteResult.UnsupportedFormat("Unsupported").toMetadataWriteResult(),
        )
        assertEquals(MetadataWriteResult.Unavailable, TagLibWriteResult.Unavailable.toMetadataWriteResult())
        assertEquals(MetadataWriteResult.Failure("Failed"), TagLibWriteResult.Failure("Failed").toMetadataWriteResult())
    }
}
