package com.zxhhyj.music.feature.browse.impl

import com.zxhhyj.music.domain.library.ArtistDetailAlbum
import com.zxhhyj.music.domain.library.ArtistDetailContent
import com.zxhhyj.music.domain.library.ArtistDetailRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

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
    fun playbackUsesTheRequestedTracks() = runTest(dispatcher) {
        val playback = RecordingPlayback()
        val repository = FakeRepository(listOf(artistSong), listOf(albumSong))
        val viewModel = ArtistDetailViewModel("artist-a", repository, playback)
        advanceUntilIdle()

        viewModel.play(0)
        assertEquals(listOf(artistSong), playback.played)
        assertEquals(0, playback.index)

        viewModel.playAlbum("album-a")
        assertEquals(listOf(albumSong), playback.played)

        viewModel.retryLoad()
        assertEquals(1, repository.retries)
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
