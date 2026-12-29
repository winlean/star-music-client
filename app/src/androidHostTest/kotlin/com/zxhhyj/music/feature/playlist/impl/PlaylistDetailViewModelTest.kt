package com.zxhhyj.music.feature.playlist.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaReference
import com.zxhhyj.music.domain.library.PlaylistDetailContent
import com.zxhhyj.music.domain.library.PlaylistDetailRepository
import com.zxhhyj.music.domain.library.UnavailableReason
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeRepository(
        private val playList: PlayListBean?,
        private val references: List<MediaReference>,
    ) : PlaylistDetailRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        val removed = mutableListOf<Pair<String, Int>>()
        var retries = 0

        override fun content(id: String): PlaylistDetailContent? =
            playList?.let { PlaylistDetailContent(it, references) }

        override fun playlist(id: String): PlayListBean? = playList

        override fun references(playList: PlayListBean): List<MediaReference> = references

        override fun removeReference(playList: PlayListBean, key: String, occurrence: Int) {
            removed += key to occurrence
        }

        override fun retryLoad() {
            retries++
        }
    }

    private class RecordingPlayback : MediaPlaybackRepository {
        var played: List<SongBean>? = null
        var index: Int? = null

        override fun play(songs: List<SongBean>, index: Int) {
            played = songs
            this.index = index
        }
    }

    private val albumSong = song("/music/album.flac")
    private val artistSong = song("/music/artist.flac")

    @Test
    fun playAllAndRemoveUseTheExpectedReference() = runTest(dispatcher) {
        val key = albumSong.storageKey()
        val playList = PlayListBean("uuid-1", "Favorites", listOf(key))
        val repository = FakeRepository(playList, listOf(MediaReference.Available(key, albumSong)))
        val playback = RecordingPlayback()
        val viewModel = PlaylistDetailViewModel("uuid-1", repository, playback)
        advanceUntilIdle()

        viewModel.playAll()
        assertEquals(listOf(albumSong), playback.played)
        assertEquals(0, playback.index)

        viewModel.play(0, key)
        assertEquals(0, playback.index)

        viewModel.removeReference(0, key)
        assertEquals(listOf(key to 0), repository.removed)

        viewModel.retryLoad()
        assertEquals(1, repository.retries)
    }

    @Test
    fun unavailableEntriesAreSkipped() = runTest(dispatcher) {
        val first = MediaReference.Available(albumSong.data, albumSong)
        val second = MediaReference.Available(artistSong.storageKey(), artistSong)
        val disabled = MediaReference.Unavailable("disabled|track.flac", UnavailableReason.SourceDisabled)
        val references = listOf(disabled, first, second, first)
        val playList = PlayListBean("uuid-2", "Mixed", references.map { it.key })
        val playback = RecordingPlayback()
        val viewModel = PlaylistDetailViewModel("uuid-2", FakeRepository(playList, references), playback)
        advanceUntilIdle()

        val expectedQueue = listOf(albumSong, artistSong, albumSong)
        viewModel.play(0, disabled.key)
        assertNull(playback.played)

        viewModel.play(1, first.key)
        assertEquals(expectedQueue, playback.played)
        assertEquals(0, playback.index)
    }

    private companion object {
        fun song(path: String) = SongBean(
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
        )
    }
}
