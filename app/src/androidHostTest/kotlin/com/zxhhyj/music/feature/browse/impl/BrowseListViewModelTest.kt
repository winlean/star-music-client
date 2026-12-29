package com.zxhhyj.music.feature.browse.impl

import com.zxhhyj.music.domain.library.AlbumCatalogRepository
import com.zxhhyj.music.domain.library.ArtistCatalogRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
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
    fun retryReloadsTheRequestedCatalog() = runTest(dispatcher) {
        val albums = FakeAlbumRepository(emptyList())
        val artists = FakeArtistRepository(emptyList())
        AlbumListViewModel(albums).retryLoad()
        ArtistListViewModel(artists).retryLoad()
        assertEquals(1, albums.retries)
        assertEquals(1, artists.retries)
    }
}
