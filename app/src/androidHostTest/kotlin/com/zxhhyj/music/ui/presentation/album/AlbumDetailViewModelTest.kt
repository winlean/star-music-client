package com.zxhhyj.music.feature.browse.impl

import com.zxhhyj.music.feature.browse.api.AlbumDetailOutput
import com.zxhhyj.music.domain.library.AlbumDetailArtist
import com.zxhhyj.music.domain.library.AlbumDetailContent
import com.zxhhyj.music.domain.library.AlbumDetailRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.media.MediaSource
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

/** 专辑详情 ViewModel：内容派生、播放与歌手跳转意图都不依赖 Compose/导航。
*/
class AlbumDetailViewModelTest {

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
        private val songs: List<SongBean>,
        private val artistTracks: List<SongBean>,
    ) : AlbumDetailRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        override val sources = MutableStateFlow<List<MediaSource>>(emptyList())
        var retries: Int = 0

        override fun content(albumName: String): AlbumDetailContent =
            AlbumDetailContent(songs, listOf(AlbumDetailArtist("artist-a", null, artistTracks.size)))

        override fun songs(albumName: String): List<SongBean> = songs

        override fun artistSongs(artistName: String): List<SongBean> = artistTracks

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
    fun uiStateMapsContentLoadingAndFailure() = runTest(dispatcher) {
        val repository = FakeRepository(listOf(albumSong), listOf(artistSong))
        val viewModel = AlbumDetailViewModel("album-a", repository, RecordingPlayback())
        advanceUntilIdle()

        assertEquals(
            UiState.Content(AlbumDetailContent(listOf(albumSong), listOf(AlbumDetailArtist("artist-a", null, 1)))),
            viewModel.uiState.value,
        )

        repository.catalog.value = CatalogLoadState.Loading
        advanceUntilIdle()
        assertEquals(UiState.Loading, viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Failed("boom")
        advanceUntilIdle()
        assertEquals(UiState.Error(ErrorKind.Storage, "boom"), viewModel.uiState.value)
    }

    @Test
    fun playbackAndArtistNavigationAreForwarded() = runTest(dispatcher) {
        val playback = RecordingPlayback()
        val viewModel = AlbumDetailViewModel("album-a", FakeRepository(listOf(albumSong), listOf(artistSong)), playback)
        advanceUntilIdle()

        viewModel.play(0)
        assertEquals(listOf(albumSong), playback.played)
        assertEquals(0, playback.index)

        viewModel.playArtist("artist-a")
        assertEquals(listOf(artistSong), playback.played)

        viewModel.openArtist("artist-a")
        assertEquals(AlbumDetailOutput.OpenArtist("artist-a"), viewModel.outputs.first())

        viewModel.retryLoad()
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
