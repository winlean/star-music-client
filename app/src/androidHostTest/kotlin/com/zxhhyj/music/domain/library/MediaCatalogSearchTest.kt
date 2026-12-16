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
    fun searchTrimsAndMatchesSongTitleArtistAndAlbumWithoutChangingCatalogOrder() {
        assertEquals(
            MediaSearchResults(
                songs = listOf(albumMatch, artistMatch, titleMatch).map(MediaItem::toSongBean),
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

    private fun item(title: String, artist: String?, album: String?) = MediaItem(
        ref = MediaItemRef(LocalMediaSource.id, "/music/$title.flac"),
        parentKey = "/music",
        name = "$title.flac",
        audio = AudioMetadata(title = title, artist = artist, album = album),
    )
}
