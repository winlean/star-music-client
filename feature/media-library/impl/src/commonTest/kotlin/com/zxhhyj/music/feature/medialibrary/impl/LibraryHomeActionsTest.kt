package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaLibraryRepository
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.model.song.nothingSong
import com.zxhhyj.music.feature.medialibrary.api.MediaLibraryOutput
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.selection.SelectionManager
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryHomeActionsTest {
    private val dispatcher = StandardTestDispatcher()
    private val songs = listOf(
        nothingSong.copy(data = "same", sourceId = "local"),
        nothingSong.copy(data = "same", sourceId = "cloud"),
    )
    private val played = mutableListOf<Pair<List<SongBean>, Int>>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val loadState = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)

    private fun model(tracks: List<SongBean> = songs) = MediaLibraryViewModel(
        repository = object : MediaLibraryRepository {
            override val catalog = loadState
            override val currentState get() = loadState.value
            override fun songs() = tracks
            override fun hideSongs(songs: Collection<SongBean>) = error("unexpected hide")
            override fun retryLoad() = error("unexpected retry")
        },
        playback = object : MediaPlaybackRepository {
            override fun play(songs: List<SongBean>, index: Int) { played += songs to index }
        },
        selection = SelectionManager(),
    )

    @Test
    fun readyCatalogRendersBeforeTheFirstFlowCollection() = runTest(dispatcher) {
        val viewModel = model()
        assertEquals<UiState<*>>(UiState.Content(songs), viewModel.uiState.value)
        runCurrent()
        assertEquals<UiState<*>>(UiState.Content(songs), viewModel.uiState.value)
    }

    @Test
    fun coldStartWaitsForTheIndexBeforeShowingSongs() = runTest(dispatcher) {
        loadState.value = CatalogLoadState.Loading
        val viewModel = model()
        runCurrent()
        assertEquals<UiState<*>>(UiState.Loading, viewModel.uiState.value)
        loadState.value = CatalogLoadState.Ready
        runCurrent()
        assertEquals<UiState<*>>(UiState.Content(songs), viewModel.uiState.value)
    }

    @Test
    fun onlyASuccessfulReadCanShowAnEmptyLibrary() = runTest(dispatcher) {
        loadState.value = CatalogLoadState.Failed("read")
        val viewModel = model(emptyList())
        assertEquals<UiState<*>>(UiState.Error(ErrorKind.Storage, "read"), viewModel.uiState.value)
        loadState.value = CatalogLoadState.Loading
        runCurrent()
        assertEquals<UiState<*>>(UiState.Loading, viewModel.uiState.value)
        loadState.value = CatalogLoadState.Ready
        runCurrent()
        assertEquals<UiState<*>>(UiState.Content(emptyList<SongBean>()), viewModel.uiState.value)
    }

    @Test
    fun songActionsKeepTheFullQueueAndSelectBySource() = runTest(dispatcher) {
        val model = model()
        model.songClick(1)
        assertEquals(listOf(songs to 1), played)
        model.songLongClick(0)
        assertEquals(listOf(songs.first()), model.selectedSongs())
        model.songClick(1)
        assertEquals(songs, model.selectedSongs())
        assertEquals(1, played.size)
    }

    @Test
    fun shortcutAndGridActionsRemainDistinct() = runTest(dispatcher) {
        val model = model()
        model.openHomeLayout()
        model.openAlbums()
        model.openAlbum("A")
        model.openSingers()
        model.openArtist("B")
        model.openPlaylists()
        model.openLibrarySettings()
        val expected = listOf(
            MediaLibraryOutput.OpenHomeLayout,
            MediaLibraryOutput.OpenAlbums,
            MediaLibraryOutput.OpenAlbum("A"),
            MediaLibraryOutput.OpenSingers,
            MediaLibraryOutput.OpenArtist("B"),
            MediaLibraryOutput.OpenPlaylists,
            MediaLibraryOutput.OpenLibrarySettings,
        )
        assertEquals(expected, List(expected.size) { model.outputs.first() })
    }
}
