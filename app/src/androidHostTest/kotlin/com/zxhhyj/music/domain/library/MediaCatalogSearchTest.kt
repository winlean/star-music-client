package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.music.domain.settings.SongSortEnum
import kotlin.test.Test
import kotlin.test.assertEquals

class MediaCatalogSearchTest {
    private val titleMatch = item("Alpha LIGHT", artist = "Aster", album = "Harvest")
    private val artistMatch = item("Beta", artist = "Light Years", album = "Orbit")
    private val albumMatch = item("Delta", artist = "Aster", album = "Light Years")
    private val untagged = item("Echo", artist = null, album = null)
    private val blankTags = item("Foxtrot", artist = "", album = "")

    private val catalog = MediaCatalog.build(
        sources = listOf(LocalMediaSource),
        items = mapOf(LocalMediaSource.id to listOf(blankTags, albumMatch, titleMatch, untagged, artistMatch)),
        hiddenSongs = emptyList(),
        sort = SongSortEnum.SONG_NAME,
        descending = true,
        excludeShortSongs = false,
    )

    @Test
    fun searchTrimsAndSortsMatchesByRelevance() {
        assertEquals(
            MediaSearchResults(
                songs = listOf(titleMatch, artistMatch, albumMatch).map(MediaItem::toSongBean),
                albums = listOf("Light Years"),
                artists = listOf("Light Years"),
            ),
            catalog.search("  lIgHt  "),
        )
    }

    @Test
    fun blankQueryKeepsAllSongsAndDropsOnlyNullNames() {
        assertEquals(
            MediaSearchResults(
                songs = listOf(blankTags, untagged, albumMatch, artistMatch, titleMatch).map(MediaItem::toSongBean),
                albums = listOf("", "Light Years", "Orbit", "Harvest"),
                artists = listOf("", "Aster", "Light Years"),
            ),
            catalog.search(" \t "),
        )
    }

    @Test
    fun searchRanksTitleThenArtistThenAlbum() {
        val relevanceCatalog = MediaCatalog.build(
            sources = listOf(LocalMediaSource),
            items = mapOf(
                LocalMediaSource.id to listOf(
                    item("Other", artist = "Light", album = "Elsewhere"),
                    item("Moonlight", artist = "Gamma", album = "Three"),
                    item("Light Years", artist = "Beta", album = "Two"),
                    item("Light", artist = "Alpha", album = "One"),
                ),
            ),
            hiddenSongs = emptyList(),
            sort = SongSortEnum.SONG_NAME,
            descending = false,
            excludeShortSongs = false,
        )

        assertEquals(
            listOf("Light", "Light Years", "Moonlight", "Other"),
            relevanceCatalog.search("light").songs.map { it.songName },
        )
    }

    @Test
    fun searchRequiresEveryKeywordAcrossTitleArtistAndAlbum() {
        val relevanceCatalog = MediaCatalog.build(
            sources = listOf(LocalMediaSource),
            items = mapOf(
                LocalMediaSource.id to listOf(
                    item("Moonlight", artist = "Gamma", album = "Three"),
                    item("Light Years", artist = "Beta", album = "Two"),
                ),
            ),
            hiddenSongs = emptyList(),
            sort = SongSortEnum.SONG_NAME,
            descending = false,
            excludeShortSongs = false,
        )

        assertEquals(
            listOf("Moonlight"),
            relevanceCatalog.search("gamma  moon").songs.map { it.songName },
        )
        assertEquals(
            listOf("Light Years"),
            relevanceCatalog.search("light beta").songs.map { it.songName },
        )
        assertEquals(emptyList(), relevanceCatalog.search("light alpha").songs)
    }

    @Test
    fun searchMatchesFullPinyinAndPinyinInitials() {
        val pinyinCatalog = MediaCatalog.build(
            sources = listOf(LocalMediaSource),
            items = mapOf(
                LocalMediaSource.id to listOf(item("晴天", artist = "周杰伦", album = "叶惠美")),
            ),
            hiddenSongs = emptyList(),
            sort = SongSortEnum.SONG_NAME,
            descending = false,
            excludeShortSongs = false,
        )

        assertEquals(listOf("晴天"), pinyinCatalog.search("qingtian").songs.map { it.songName })
        assertEquals(listOf("晴天"), pinyinCatalog.search("qt").songs.map { it.songName })
        assertEquals(listOf("晴天"), pinyinCatalog.search("zhoujielun").songs.map { it.songName })
        assertEquals(listOf("晴天"), pinyinCatalog.search("yhm").songs.map { it.songName })
        assertEquals(emptyList(), pinyinCatalog.search("znm").songs)
    }

    private fun item(title: String, artist: String?, album: String?) = MediaItem(
        ref = MediaItemRef(LocalMediaSource.id, "/music/$title.flac"),
        parentKey = "/music",
        name = "$title.flac",
        audio = AudioMetadata(title = title, artist = artist, album = album),
    )
}
