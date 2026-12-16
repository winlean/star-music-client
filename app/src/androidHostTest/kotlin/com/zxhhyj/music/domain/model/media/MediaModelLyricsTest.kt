package com.zxhhyj.music.domain.model.media

import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.toMediaItem

/** 内联歌词通过扩展往返，不改变来源或歌词引用。 / Inline lyrics round-trip through extras without changing sources or lyric references. */
class MediaModelLyricsTest {
    private val embeddedLyrics = "[00:01.20]第一行 \"quoted\" \\ path\r\n[00:03.40]Second line\n"

    @Test
    fun embeddedLyricsRoundTripPreservesSourceAndPath() {
        for (sourceId in listOf(null, "remote-fixture")) {
            val song = song(embeddedLyrics).copy(sourceId = sourceId)
            val item = song.toMediaItem(parentKey = "fixture/album")
            val expectedSourceId = sourceId ?: LOCAL_MEDIA_SOURCE_ID

            assertEquals(MediaItemRef(expectedSourceId, song.data), item.ref)
            assertEquals("fixture/album", item.parentKey)
            assertEquals(
                JsonObject(mapOf("starMusic.embeddedLyrics" to JsonPrimitive(embeddedLyrics))),
                Json.parseToJsonElement(requireNotNull(item.extraJson)),
            )
            assertNull(item.lyricKey)

            val withReference = item.copy(lyricKey = "fixture/lyrics.lrc")
            val restored = withReference.toSongBean()
            assertEquals(embeddedLyrics, restored.lyric)
            assertEquals(song.data, restored.data)
            assertEquals(expectedSourceId, restored.sourceId)
            assertEquals("fixture/lyrics.lrc", withReference.lyricKey)
        }
    }

    @Test
    fun nullAndBlankLyricsDoNotCreateExtras() {
        for (lyrics in listOf(null, "", " ", "\t\r\n")) {
            val item = song(lyrics).toMediaItem()
            assertNull(item.extraJson, "lyrics=$lyrics")
            assertNull(item.lyricKey)
            assertNull(item.toSongBean().lyric)
        }
    }

    @Test
    fun malformedLegacyAndUnrelatedProviderExtrasHaveNoLyrics() {
        val extras = listOf(
            null,
            "",
            "legacy provider text",
            "{broken",
            "[]",
            "\"legacy\"",
            "null",
            "42",
            "true",
            "{}",
            """{"provider":{"id":"remote","lyrics":"provider-owned value"}}""",
            """{"starMusic.embeddedLyrics":null}""",
            """{"starMusic.embeddedLyrics":42}""",
            """{"starMusic.embeddedLyrics":true}""",
            """{"starMusic.embeddedLyrics":[]}""",
            """{"starMusic.embeddedLyrics":{}}""",
        )
        val ref = MediaItemRef("remote-source", "fixture/song.wav")
        for (extraJson in extras) {
            val item = MediaItem(
                ref = ref,
                name = "Fixture song",
                lyricKey = "fixture/song.lrc",
                extraJson = extraJson,
            )
            val restored = item.toSongBean()
            assertNull(restored.lyric, "extraJson=$extraJson")
            assertEquals(ref.itemKey, restored.data)
            assertEquals(ref.sourceId, restored.sourceId)
        }
    }

    @Test
    fun jsonSerializationSupportsLegacyItemsAndEmbeddedLyrics() {
        val legacyJson = """{"ref":{"sourceId":"legacy-source","itemKey":"legacy/song.wav"},"name":"Legacy song","lyricKey":"legacy/song.lrc"}"""
        val legacy = Json.decodeFromString<MediaItem>(legacyJson)
        assertNull(legacy.extraJson)
        assertNull(legacy.toSongBean().lyric)
        assertEquals("legacy/song.lrc", legacy.lyricKey)
        assertEquals("legacy-source", legacy.toSongBean().sourceId)
        assertEquals("legacy/song.wav", legacy.toSongBean().data)
        assertEquals(legacy, Json.decodeFromString<MediaItem>(Json.encodeToString(legacy)))

        val current = song(embeddedLyrics).copy(sourceId = "remote-source").toMediaItem().copy(
            lyricKey = "fixture/song.lrc",
            extraJson = JsonObject(
                mapOf(
                    "provider" to JsonObject(mapOf("id" to JsonPrimitive("remote"))),
                    "starMusic.embeddedLyrics" to JsonPrimitive(embeddedLyrics),
                )
            ).toString(),
        )
        val decoded = Json.decodeFromString<MediaItem>(Json.encodeToString(current))
        assertEquals(current, decoded)
        assertEquals(embeddedLyrics, decoded.toSongBean().lyric)
        assertEquals("fixture/song.lrc", decoded.lyricKey)
        assertEquals(current.ref.sourceId, decoded.toSongBean().sourceId)
        assertEquals(current.ref.itemKey, decoded.toSongBean().data)
    }

    private fun song(lyrics: String?): SongBean = SongBean(
        coverUrl = null,
        albumName = "Fixture album",
        artistName = "Fixture artist",
        duration = 123L,
        data = "fixture/song.wav",
        dateModified = 456L,
        songName = "Fixture song",
        size = 789L,
        id = null,
        bitrate = 1_411,
        samplingRate = 44_100,
        lyric = lyrics,
        channels = 2,
        encoder = null,
        genre = "Fixture genre",
        bitDepth = 16,
    )
}
