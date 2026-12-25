package com.zxhhyj.music.feature.search.impl

import com.zxhhyj.music.feature.search.api.SearchOutput
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaSearchResults
import com.zxhhyj.music.domain.library.SearchRepository
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.CompletableDeferred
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
import kotlin.test.assertTrue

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
        var remoteQueries = mutableListOf<String>()
        var remoteResults: List<SongBean> = emptyList()
        var remoteFailure: Throwable? = null
        var remoteGate: CompletableDeferred<Unit>? = null
        var retries = 0

        override fun search(query: String): MediaSearchResults {
            queries += query
            return MediaSearchResults(emptyList(), emptyList(), emptyList())
        }

        override suspend fun searchRemote(query: String): List<SongBean> {
            remoteQueries += query
            remoteGate?.await()
            remoteFailure?.let { throw it }
            return remoteResults
        }

        override fun retryLoad() {
            retries++
        }
    }

    private class FakeSearchHistoryRepository : SearchHistoryRepository {
        var saved: List<String> = emptyList()
        var saves = 0

        override fun load(): List<String> = saved

        override fun save(queries: List<String>) {
            saved = queries
            saves++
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

    @Test
    fun remoteSearchPublishesLoadingSuccessAndFailure() = runTest(dispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = SearchViewModel(repository, RecordingPlayback())
        val song = SongBean(
            coverUrl = null, albumName = null, artistName = null, duration = null,
            data = "/music/remote.flac", dateModified = 0L, songName = "Remote",
            size = 0L, id = null, bitrate = null, samplingRate = null, lyric = null,
            channels = 0, encoder = null, genre = null, bitDepth = null,
        )
        repository.remoteResults = listOf(song)
        val collector = launch { viewModel.remoteSearch.collect { } }
        advanceUntilIdle()

        repository.remoteGate = CompletableDeferred()
        viewModel.onQueryChange("moon")
        advanceUntilIdle()

        assertEquals(listOf("moon"), repository.remoteQueries)
        assertEquals(RemoteSearchState.Loading("moon"), viewModel.remoteSearch.value)
        repository.remoteGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(RemoteSearchState.Success("moon", listOf(song)), viewModel.remoteSearch.value)

        repository.remoteFailure = IllegalStateException("offline")
        viewModel.onQueryChange("star")
        advanceUntilIdle()
        assertEquals(RemoteSearchState.Failed("star"), viewModel.remoteSearch.value)

        repository.remoteFailure = null
        repository.remoteResults = emptyList()
        viewModel.retryRemoteSearch()
        advanceUntilIdle()
        assertEquals(RemoteSearchState.Success("star", emptyList()), viewModel.remoteSearch.value)
        collector.cancel()
    }

    @Test
    fun recentQueriesArePersistedDedupedAndCapped() = runTest(dispatcher) {
        val history = FakeSearchHistoryRepository()
        val viewModel = SearchViewModel(FakeSearchRepository(), RecordingPlayback(), history)
        advanceUntilIdle()

        viewModel.recordSearchHistory("  moon  ")
        viewModel.recordSearchHistory("sun")
        viewModel.recordSearchHistory("MOON")
        assertEquals(listOf("MOON", "sun"), viewModel.recentQueries.value)
        assertEquals(listOf("MOON", "sun"), history.saved)

        viewModel.removeRecentQuery("sun")
        assertEquals(listOf("MOON"), viewModel.recentQueries.value)
        assertEquals(listOf("MOON"), history.saved)

        viewModel.clearRecentQueries()
        assertEquals(emptyList(), viewModel.recentQueries.value)
        assertEquals(emptyList(), history.saved)

        for (index in 1..10) viewModel.recordSearchHistory("query-$index")
        assertEquals(8, viewModel.recentQueries.value.size)
        assertEquals("query-10", viewModel.recentQueries.value.first())
        assertEquals(listOf("query-10", "query-9", "query-8", "query-7", "query-6", "query-5", "query-4", "query-3"), history.saved)
    }
}
