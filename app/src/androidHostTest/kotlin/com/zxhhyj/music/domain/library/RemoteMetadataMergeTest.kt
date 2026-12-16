package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.data.media.metadata.EmbeddedMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.sae.domain.model.media.withEmbeddedLyrics
import com.zxhhyj.music.domain.model.media.preserveLocalMetadata

/** 远程文件缓存后标签回填的合并规则与显示切换。 / Merge rules and display switching for tag backfill after remote caching. */
class RemoteMetadataMergeTest {

    private fun item(
        audio: AudioMetadata? = null,
        artworkKey: String? = null,
        extraJson: String? = null,
    ): MediaItem = MediaItem(
        ref = MediaItemRef("remote-test", "https://host/Music/Track%2001.flac"),
        parentKey = "https://host/Music",
        name = "Track 01.flac",
        kind = MediaItemKind.AUDIO,
        sizeBytes = 1234L,
        artworkKey = artworkKey,
        audio = audio,
        extraJson = extraJson,
    )

    private val tags = EmbeddedMetadata(
        title = "Real Title",
        artist = "Real Artist",
        album = "Real Album",
        genre = "Post Rock",
        lyrics = "[00:00.00]第一句\n[00:01.00]第二句",
        durationMs = 215_000L,
        bitrateKbps = 320,
        sampleRateHz = 44_100,
        channels = 2,
        bitDepth = 16,
    )

    @Test
    fun fileSourceSwitchesFromFileNameToRealTags() {
        val original = item()
        // 缓存前：只有文件名，没有 audio。 / Before caching: file name only, no audio.
        assertEquals("Track 01.flac", original.toSongBean().songName)
        assertNull(original.toSongBean().artistName)

        val merged = original.mergeTagMetadata(tags)
        val song = merged.toSongBean()
        assertEquals("Real Title", song.songName)
        assertEquals("Real Artist", song.artistName)
        assertEquals("Real Album", song.albumName)
        assertEquals("Post Rock", song.genre)
        assertEquals(215, song.duration)
        assertEquals(320, song.bitrate)
        assertEquals(44_100, song.samplingRate)
        assertEquals(2, song.channels)
        assertEquals(16, song.bitDepth)
        assertEquals("[00:00.00]第一句\n[00:01.00]第二句", song.lyric)
        // 名称保持不变，仍可作为回退显示。 / The name stays as the fallback display.
        assertEquals("Track 01.flac", merged.name)
    }

    @Test
    fun serverMetadataWinsAndMissingFieldsAreFilled() {
        // 远端服务端已经给了标题/歌手/专辑，标签只补缺失字段。
        // Remote servers already provide title/artist/album; tags only fill the gaps.
        val serverItem = item(
            audio = AudioMetadata(
                title = "Server Title",
                artist = "Server Artist",
                album = "Server Album",
                durationMs = 200_000L,
            )
        )
        val merged = serverItem.mergeTagMetadata(tags)
        assertEquals("Server Title", merged.audio?.title)
        assertEquals("Server Artist", merged.audio?.artist)
        assertEquals("Server Album", merged.audio?.album)
        assertEquals(200_000L, merged.audio?.durationMs)
        // 服务端没给的字段由标签补上。 / Fields the server omitted come from tags.
        assertEquals("Post Rock", merged.audio?.genre)
        assertEquals(320, merged.audio?.bitrateKbps)
        assertEquals(44_100, merged.audio?.sampleRateHz)
    }

    @Test
    fun keepsExistingArtworkAndLyrics() {
        val existing = item(
            artworkKey = "artwork:keep-me",
            extraJson = null.withEmbeddedLyrics("[00:00.00]已有歌词"),
        )
        val merged = existing.mergeTagMetadata(tags, artworkKey = "file:/new/cover.jpg")
        assertEquals("artwork:keep-me", merged.artworkKey)
        assertEquals("[00:00.00]已有歌词", merged.toSongBean().lyric)
    }

    @Test
    fun fillsArtworkOnlyWhenMissing() {
        val merged = item().mergeTagMetadata(tags, artworkKey = "file:/new/cover.jpg")
        assertEquals("file:/new/cover.jpg", merged.artworkKey)
    }

    @Test
    fun emptyTagsLeaveItemUnchanged() {
        val original = item(audio = AudioMetadata(title = "Only Title"))
        assertEquals(original, original.mergeTagMetadata(EmbeddedMetadata()))
    }

    @Test
    fun replacesLegacyPlaceholderTitleWithRealTag() {
        // 旧版本把文件名写进 title，回填必须用真实标签覆盖它。 / Older versions stored the file name in title; the real tag must replace it.
        val legacy = item(audio = AudioMetadata(title = "Track 01.flac"))
        val merged = legacy.mergeTagMetadata(tags)
        assertEquals("Real Title", merged.audio?.title)
        assertEquals("Real Title", merged.toSongBean().songName)
    }

    @Test
    fun refreshDropsLegacyPlaceholderButKeepsRealMetadata() {
        // 刷新时上一次快照的占位标题被丢弃，真实回填值继续保留。
        // A placeholder title from the previous snapshot is dropped on refresh while backfilled values are kept.
        val placeholder = item(
            audio = AudioMetadata(title = "Track 01.flac"),
            artworkKey = "file:/cache/cover.jpg",
        )
        val refreshedWithoutPlaceholder = item().preserveLocalMetadata(placeholder)
        assertNull(refreshedWithoutPlaceholder.audio?.title)
        assertEquals("file:/cache/cover.jpg", refreshedWithoutPlaceholder.artworkKey)

        val real = item(audio = AudioMetadata(title = "Real Title", artist = "Real Artist"))
        val refreshedWithReal = item().preserveLocalMetadata(real)
        assertEquals("Real Title", refreshedWithReal.audio?.title)
        assertEquals("Real Artist", refreshedWithReal.audio?.artist)
    }
}
