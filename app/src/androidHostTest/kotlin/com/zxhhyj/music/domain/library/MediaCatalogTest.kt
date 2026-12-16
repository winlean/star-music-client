package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.music.domain.model.song.encodeSongKey
import com.zxhhyj.music.domain.settings.SongSortEnum
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MediaCatalogTest {
    private val remote = MediaSource("remote", "navidrome", "Remote")
    private val inactive = MediaSource("disabled", "navidrome", "Disabled", enabled = false)

    @Test
    fun browseFiltersDoNotRemoveSavedReferencesOrSourceContents() {
        val hidden = track(LocalMediaSource.id, "/music/song.flac", "Before tag edit")
        val edited = hidden.copy(audio = AudioMetadata(title = "After tag edit", durationMs = 100_000))
        val short = track(remote.id, "/music/song.flac", "Short remote", duration = 20_000)
        val disabled = track(inactive.id, "/music/song.flac", "Disabled")
        val catalog = MediaCatalog.build(
            sources = listOf(LocalMediaSource, remote, inactive),
            items = mapOf(LocalMediaSource.id to listOf(edited), remote.id to listOf(short), inactive.id to listOf(disabled)),
            hiddenSongs = listOf(hidden.toSongBean()),
            sort = SongSortEnum.SONG_NAME,
            descending = false,
            excludeShortSongs = true,
        )
        val legacyKey = edited.ref.itemKey
        val remoteKey = encodeSongKey(remote.id, short.ref.itemKey)
        val missingKey = encodeSongKey(remote.id, "missing")
        val goneKey = encodeSongKey("gone", "missing")
        val disabledKey = encodeSongKey(inactive.id, disabled.ref.itemKey)
        val keys = listOf(legacyKey, remoteKey, disabledKey, missingKey, legacyKey, goneKey)

        assertEquals(emptyList(), catalog.songs)
        assertEquals(listOf(edited.toSongBean()), catalog.hiddenSongs)
        assertEquals(listOf(short.toSongBean()), catalog.sourceSongs(remote.id))
        assertEquals(edited.toSongBean(), catalog.playableSong(edited.ref))
        assertNull(catalog.playableSong(disabled.ref))
        val references = catalog.references(keys)
        assertEquals(keys, references.map(MediaReference::key))
        assertEquals(UnavailableReason.SourceDisabled, assertIs<MediaReference.Unavailable>(references[2]).reason)
        assertEquals(UnavailableReason.ItemMissing, assertIs<MediaReference.Unavailable>(references[3]).reason)
        assertEquals(UnavailableReason.SourceMissing, assertIs<MediaReference.Unavailable>(references[5]).reason)
        assertEquals(listOf(edited, short, edited).map(MediaItem::toSongBean), catalog.resolveReferences(keys))
    }

    private fun track(sourceId: String, key: String, title: String, parent: String = "/music", duration: Long = 100_000) =
        MediaItem(MediaItemRef(sourceId, key), parentKey = parent, name = key, audio = AudioMetadata(title = title, durationMs = duration))
}
