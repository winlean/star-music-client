package com.zxhhyj.music.feature.playlist.impl

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.zxhhyj.music.di.playlistCatalog
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.LibraryCatalogRepository
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.ui.model.UiState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistListViewModelTest {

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
        private val playlists: List<PlayListBean>,
    ) : LibraryCatalogRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        var retries: Int = 0

        override fun playlists(): List<PlayListBean> = playlists

        override fun retryLoad() {
            retries++
        }
    }

    @Test
    fun playlistEditsRefreshTheGridWithoutReloadingTheCatalog() = runTest(dispatcher) {
        val rows = mutableStateOf(emptyList<PlayListBean>())
        val load = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Loading)
        val repository = object : LibraryCatalogRepository {
            override val catalog = playlistCatalog(load) { rows.value }
            override fun playlists() = rows.value
            override fun retryLoad() = Unit
        }
        val viewModel = PlaylistListViewModel(repository)
        runCurrent()
        assertEquals<UiState<List<PlayListBean>>>(UiState.Loading, viewModel.uiState.value)
        load.value = CatalogLoadState.Ready
        runCurrent()
        val first = PlayListBean("first", "Summer", emptyList())
        val renamed = first.copy(name = "Jazz")
        for (updated in listOf(listOf(first), listOf(renamed), emptyList())) {
            Snapshot.withMutableSnapshot { rows.value = updated }
            runCurrent()
            assertEquals<UiState<List<PlayListBean>>>(UiState.Content(updated), viewModel.uiState.value)
        }
    }

    @Test
    fun retryLoadDelegatesToTheRepository() = runTest(dispatcher) {
        val repository = FakeRepository(emptyList())
        val viewModel = PlaylistListViewModel(repository)

        viewModel.retryLoad()

        assertEquals(1, repository.retries)
    }
}
