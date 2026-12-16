package com.zxhhyj.music.feature.search.impl

import com.zxhhyj.music.feature.search.api.SearchOutput
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaSearchResults
import com.zxhhyj.music.domain.library.SearchRepository
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 搜索 ViewModel：查询派生、播放动作与导航意图都不依赖 Compose/导航。
*/
class SearchViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSearchRepository : SearchRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        var queries = mutableListOf<String>()
        var retries = 0

        override fun search(query: String): MediaSearchResults {
            queries += query
            return MediaSearchResults(emptyList(), emptyList(), emptyList())
        }

        override suspend fun searchRemote(query: String): List<SongBean> = emptyList()

        override fun retryLoad() {
            retries++
        }
    }

    private class RecordingPlayback : MediaPlaybackRepository {
        var played: Pair<List<SongBean>, Int>? = null

        override fun play(songs: List<SongBean>, index: Int) {
            played = songs to index
        }
    }

    @Test
    fun uiStateMapsCatalogLoadingAndFailure() = runTest(dispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = SearchViewModel(repository, RecordingPlayback())
        advanceUntilIdle()
        assertEquals(UiState.Content(MediaSearchResults(emptyList(), emptyList(), emptyList())), viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Loading
        advanceUntilIdle()
        assertEquals(UiState.Loading, viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Failed("boom")
        advanceUntilIdle()
        assertEquals(UiState.Error(ErrorKind.Storage, "boom"), viewModel.uiState.value)

        viewModel.retryLoad()
        assertEquals(1, repository.retries)
    }

    @Test
    fun queryChangesRetriggerSearch() = runTest(dispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = SearchViewModel(repository, RecordingPlayback())
        advanceUntilIdle()

        viewModel.onQueryChange("moon")
        advanceUntilIdle()

        assertEquals("moon", repository.queries.last())
    }

    @Test
    fun playbackAndNavigationIntentsAreForwarded() = runTest(dispatcher) {
        val playback = RecordingPlayback()
        val viewModel = SearchViewModel(FakeSearchRepository(), playback)
        val received = mutableListOf<SearchOutput>()
        val collector = launch { repeat(2) { received += viewModel.outputs.first() } }
        advanceUntilIdle()

        viewModel.play(emptyList(), 0)
        viewModel.openAlbum("album-a")
        viewModel.openArtist("artist-a")
        collector.join()

        assertEquals(emptyList<SongBean>() to 0, playback.played)
        assertEquals(
            listOf(SearchOutput.OpenAlbum("album-a"), SearchOutput.OpenArtist("artist-a")),
            received,
        )
    }
}
