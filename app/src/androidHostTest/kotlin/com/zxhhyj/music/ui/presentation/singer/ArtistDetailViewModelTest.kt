package com.zxhhyj.music.feature.browse.impl

import com.zxhhyj.music.feature.browse.api.ArtistDetailOutput
import com.zxhhyj.music.domain.library.ArtistDetailAlbum
import com.zxhhyj.music.domain.library.ArtistDetailContent
import com.zxhhyj.music.domain.library.ArtistDetailRepository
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

/** 歌手详情 ViewModel：内容派生、播放与专辑跳转意图都不依赖 Compose/导航。
*/
class ArtistDetailViewModelTest {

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
        private val albumTracks: List<SongBean>,
    ) : ArtistDetailRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        override val sources = MutableStateFlow<List<MediaSource>>(emptyList())
        var retries: Int = 0

        override fun content(artistName: String): ArtistDetailContent =
            ArtistDetailContent(songs, listOf(ArtistDetailAlbum("album-a", null, albumTracks.size)))

        override fun songs(artistName: String): List<SongBean> = songs

        override fun albumSongs(albumName: String): List<SongBean> = albumTracks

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

    private val artistSong = song("/music/artist.flac")
    private val albumSong = song("/music/album.flac")

    @Test
    fun uiStateMapsContentLoadingAndFailure() = runTest(dispatcher) {
        val repository = FakeRepository(listOf(artistSong), listOf(albumSong))
        val viewModel = ArtistDetailViewModel("artist-a", repository, RecordingPlayback())
        advanceUntilIdle()

        assertEquals(
            UiState.Content(ArtistDetailContent(listOf(artistSong), listOf(ArtistDetailAlbum("album-a", null, 1)))),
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
    fun playbackAndAlbumNavigationAreForwarded() = runTest(dispatcher) {
        val playback = RecordingPlayback()
        val viewModel =
            ArtistDetailViewModel("artist-a", FakeRepository(listOf(artistSong), listOf(albumSong)), playback)
        advanceUntilIdle()

        viewModel.play(0)
        assertEquals(listOf(artistSong), playback.played)
        assertEquals(0, playback.index)

        viewModel.playAlbum("album-a")
        assertEquals(listOf(albumSong), playback.played)

        viewModel.openAlbum("album-a")
        assertEquals(ArtistDetailOutput.OpenAlbum("album-a"), viewModel.outputs.first())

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
