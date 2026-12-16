package com.zxhhyj.music.feature.playlist.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaReference
import com.zxhhyj.music.domain.library.PlaylistDetailContent
import com.zxhhyj.music.domain.library.PlaylistDetailRepository
import com.zxhhyj.music.domain.library.UnavailableReason
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.feature.playlist.api.PlaylistDetailOutput
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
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

/** 歌单详情 ViewModel：加载、播放、移除与返回意图都不依赖 Compose/导航。*/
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
        var playlistReads = 0
        var retries = 0

        override fun content(id: String): PlaylistDetailContent? =
            playList?.let { PlaylistDetailContent(it, references) }

        override fun playlist(id: String): PlayListBean? {
            playlistReads++
            return playList
        }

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
    fun uiStateMapsContentLoadingFailureAndMissingPlaylist() = runTest(dispatcher) {
        val key = albumSong.storageKey()
        val playList = PlayListBean("uuid-1", "Favorites", listOf(key))
        val repository = FakeRepository(playList, listOf(MediaReference.Available(key, albumSong)))
        val viewModel = PlaylistDetailViewModel("uuid-1", repository, RecordingPlayback())
        advanceUntilIdle()

        val content = (viewModel.uiState.value as UiState.Content).data
        assertEquals(playList, content?.playlist)
        assertEquals(listOf<MediaReference>(MediaReference.Available(key, albumSong)), content?.references)

        repository.catalog.value = CatalogLoadState.Loading
        advanceUntilIdle()
        assertEquals(UiState.Loading, viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Failed("boom")
        advanceUntilIdle()
        assertEquals(UiState.Error(ErrorKind.Storage, "boom"), viewModel.uiState.value)

        val missingRepository = FakeRepository(null, emptyList())
        val missing = PlaylistDetailViewModel("missing", missingRepository, RecordingPlayback())
        advanceUntilIdle()
        assertNull((missing.uiState.value as UiState.Content).data)
    }

    @Test
    fun playAllRemovesAndMenuOpenThePlayableQueue() = runTest(dispatcher) {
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

        viewModel.openMenu()
        assertEquals(PlaylistDetailOutput.OpenMenu(playList), viewModel.outputs.first())

        viewModel.retryLoad()
        assertEquals(1, repository.retries)
    }

    @Test
    fun unavailableEntriesAreSkippedAndBackIntentIsEmitted() = runTest(dispatcher) {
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

        viewModel.backToPlaylistList()
        assertEquals(PlaylistDetailOutput.BackToPlaylistList, viewModel.outputs.first())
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
