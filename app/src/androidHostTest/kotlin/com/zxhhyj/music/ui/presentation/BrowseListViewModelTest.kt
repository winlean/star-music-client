package com.zxhhyj.music.ui.presentation

import com.zxhhyj.music.domain.library.AlbumCatalogRepository
import com.zxhhyj.music.domain.library.ArtistCatalogRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.feature.browse.api.AlbumListOutput
import com.zxhhyj.music.feature.browse.impl.AlbumListViewModel
import com.zxhhyj.music.feature.browse.api.ArtistListOutput
import com.zxhhyj.music.feature.browse.impl.ArtistListViewModel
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

/** 专辑/歌手列表 ViewModel：状态派生、重试与意图事件都不依赖 Compose/导航。
*/
class BrowseListViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAlbumRepository(
        private val names: List<String>,
    ) : AlbumCatalogRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        var retries: Int = 0

        override fun names(): List<String> = names

        override fun retryLoad() {
            retries++
        }
    }

    private class FakeArtistRepository(
        private val names: List<String>,
    ) : ArtistCatalogRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        var retries: Int = 0

        override fun names(): List<String> = names

        override fun retryLoad() {
            retries++
        }
    }

    @Test
    fun albumUiStateMapsCatalogLoadingContentAndFailure() = runTest(dispatcher) {
        val repository = FakeAlbumRepository(listOf("album-a"))
        val viewModel = AlbumListViewModel(repository)
        advanceUntilIdle()
        assertEquals(UiState.Content(listOf("album-a")), viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Failed("boom")
        advanceUntilIdle()
        assertEquals(UiState.Error(ErrorKind.Storage, "boom"), viewModel.uiState.value)

        repository.catalog.value = CatalogLoadState.Loading
        advanceUntilIdle()
        assertEquals(UiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun albumIntentsAndRetryAreForwarded() = runTest(dispatcher) {
        val repository = FakeAlbumRepository(emptyList())
        val viewModel = AlbumListViewModel(repository)
        val received = mutableListOf<AlbumListOutput>()
        val collector = launch { repeat(2) { received += viewModel.outputs.first() } }
        advanceUntilIdle()

        viewModel.openSearch()
        viewModel.openAlbum("album-a")
        viewModel.retryLoad()
        collector.join()

        assertEquals(listOf(AlbumListOutput.OpenAlbumSearch, AlbumListOutput.OpenAlbum("album-a")), received)
        assertEquals(1, repository.retries)
    }

    @Test
    fun artistIntentsAndRetryAreForwarded() = runTest(dispatcher) {
        val repository = FakeArtistRepository(listOf("artist-a"))
        val viewModel = ArtistListViewModel(repository)
        advanceUntilIdle()
        assertEquals(UiState.Content(listOf("artist-a")), viewModel.uiState.value)

        val received = mutableListOf<ArtistListOutput>()
        val collector = launch { repeat(2) { received += viewModel.outputs.first() } }
        advanceUntilIdle()

        viewModel.openSearch()
        viewModel.openArtist("artist-a")
        viewModel.retryLoad()
        collector.join()

        assertEquals(listOf(ArtistListOutput.OpenArtistSearch, ArtistListOutput.OpenArtist("artist-a")), received)
        assertEquals(1, repository.retries)
    }
}
