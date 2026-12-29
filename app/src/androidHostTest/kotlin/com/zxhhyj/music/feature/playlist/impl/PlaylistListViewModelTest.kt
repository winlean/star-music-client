package com.zxhhyj.music.feature.playlist.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.LibraryCatalogRepository
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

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
    fun retryLoadDelegatesToTheRepository() = runTest(dispatcher) {
        val repository = FakeRepository(emptyList())
        val viewModel = PlaylistListViewModel(repository)

        viewModel.retryLoad()

        assertEquals(1, repository.retries)
    }
}
