package com.zxhhyj.music.data.library

import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.storageKey
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaylistEditorTest {

    @Test
    fun editsUsingAStaleHandleReadAndWriteOnceWithoutDuplicatingThePlaylist() {
        val first = song("a.flac")
        val second = song("b.flac")
        val stale = PlayListBean("mix", "Mix", emptyList())
        val other = PlayListBean("other", "Other", listOf("remote|missing.flac"))
        val store = FakeStore(listOf(stale, other))

        assertEquals(2, store.editor.addSongs(stale.uuid, listOf(first, second, first)))
        assertEquals(listOf(other, stale.copy(songDataList = listOf(first.storageKey(), second.storageKey()))), store.state)
        assertEquals(1, store.reads)
        assertEquals(1, store.writes)

        store.editor.rename(stale.uuid, "New name")
        assertEquals(1, store.editor.removeSongs(stale.uuid, listOf(first)))
        assertEquals(listOf(other, stale.copy(name = "New name", songDataList = listOf(second.storageKey()))), store.state)
        assertEquals(3, store.reads)
        assertEquals(3, store.writes)

        store.editor.remove(stale.uuid)
        assertEquals(0, store.editor.addSongs(stale.uuid, listOf(second)))
        store.editor.rename(stale.uuid, "Gone")
        assertEquals(listOf(other), store.state)
        assertEquals(6, store.reads)
        assertEquals(4, store.writes)
    }

    @Test
    fun oldLocalKeysAreEquivalentOnlyForSongEditsAndStoredDuplicatesAreKept() {
        val local = song("same.flac", LOCAL_MEDIA_SOURCE_ID)
        val remote = song("same.flac", "remote")
        val between = "offline|keep.flac"
        val playlist = PlayListBean("mix", "Mix", listOf(local.data, between, local.storageKey(), local.data))
        val store = FakeStore(listOf(playlist))

        assertEquals(0, store.editor.addSongs(playlist.uuid, listOf(local)))
        assertEquals(0, store.writes)
        assertEquals(1, store.editor.addSongs(playlist.uuid, listOf(remote)))
        assertEquals(playlist.songDataList + remote.storageKey(), store.state.single().songDataList)
        assertEquals(1, store.editor.removeSongs(playlist.uuid, listOf(local)))
        assertEquals(listOf(between, local.storageKey(), local.data, remote.storageKey()), store.state.single().songDataList)
        assertEquals(3, store.reads)
        assertEquals(2, store.writes)
    }

    @Test
    fun removesOnlyTheRequestedOccurrenceOfAnExactStoredKey() {
        val key = "lost.flac"
        val playlist = PlayListBean("mix", "Mix", listOf(key, "local|$key", key, "offline|keep.flac", key))
        val store = FakeStore(listOf(playlist))

        store.editor.removeReference(playlist.uuid, key, 1)
        assertEquals(listOf(key, "local|$key", "offline|keep.flac", key), store.state.single().songDataList)
        assertEquals(1, store.reads)
        assertEquals(1, store.writes)

        store.editor.removeReference(playlist.uuid, key, 2)
        store.editor.removeReference(playlist.uuid, key, -1)
        assertEquals(listOf(key, "local|$key", "offline|keep.flac", key), store.state.single().songDataList)
        assertEquals(1, store.writes)
    }

    @Test
    fun batchCreateAppendsAndGeneratedReplacementStaysInPlace() {
        val first = song("a.flac")
        val second = song("b.flac")
        val store = FakeStore(emptyList())
        val created = store.editor.create("Mix", listOf(first, second, first))
        assertEquals(listOf(first.storageKey(), second.storageKey()), created.songDataList)
        assertEquals(listOf(created), store.state)
        assertEquals(1, store.reads)
        assertEquals(1, store.writes)

        val other = store.editor.create("Other", emptyList())
        val updated = store.editor.saveGenerated("Mix", listOf(second))
        assertEquals(created.uuid, updated.uuid)
        assertEquals(listOf(updated, other), store.state)
        assertEquals(3, store.reads)
        assertEquals(3, store.writes)
    }

    private class FakeStore(initial: List<PlayListBean>) {
        var state = initial
            private set
        var reads = 0
            private set
        var writes = 0
            private set
        val editor = PlaylistEditor(
            read = { reads++; state },
            write = { writes++; state = it },
        )
    }

    private fun song(path: String, source: String? = null) = SongBean(
        coverUrl = null,
        albumName = null,
        artistName = null,
        duration = null,
        data = path,
        dateModified = 0L,
        songName = path,
        size = 0L,
        id = null,
        bitrate = null,
        samplingRate = null,
        lyric = null,
        channels = 2,
        encoder = null,
        genre = null,
        bitDepth = null,
        sourceId = source,
    )
}
