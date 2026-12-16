package com.zxhhyj.music.feature.playlist.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.LibraryCatalogRepository
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.feature.playlist.api.PlaylistListOutput
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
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

/** 歌单列表 ViewModel：状态派生、重试与意图事件都不依赖 Compose 与导航。/ ViewModel: state derivation, retry, and intents need neither Compose nor navigation. */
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

    private val playlist = PlayListBean(uuid = "uuid-1", name = "playlist", songDataList = emptyList())

    @Test
    fun uiStateMapsCatalogLoadingContentAndFailure() = runTest(dispatcher) {
        val repository = FakeRepository(listOf(playlist))
        val viewModel = PlaylistListViewModel(repository)
        advanceUntilIdle()

        assertEquals(UiState.Content(listOf(playlist)), viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Failed("boom")
        advanceUntilIdle()
        assertEquals(UiState.Error(ErrorKind.Storage, "boom"), viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Loading
        advanceUntilIdle()
        assertEquals(UiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun retryLoadDelegatesToTheRepository() = runTest(dispatcher) {
        val repository = FakeRepository(emptyList())
        val viewModel = PlaylistListViewModel(repository)

        viewModel.retryLoad()

        assertEquals(1, repository.retries)
    }

    @Test
    fun routeIntentsEmitTypedOutputs() = runTest(dispatcher) {
        val viewModel = PlaylistListViewModel(FakeRepository(emptyList()))
        val received = mutableListOf<PlaylistListOutput>()
        val collector = launch {
            repeat(3) { received += viewModel.outputs.first() }
        }
        advanceUntilIdle()

        viewModel.createPlaylist()
        viewModel.openPlaylistMenu(playlist)
        viewModel.openPlaylist("uuid-1")
        collector.join()

        assertEquals(
            listOf(
                PlaylistListOutput.OpenCreatePlaylist,
                PlaylistListOutput.OpenPlaylistMenu(playlist),
                PlaylistListOutput.OpenPlaylistDetail("uuid-1"),
            ),
            received,
        )
    }
}
