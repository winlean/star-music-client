package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaLibrarySettingsRepository
import com.zxhhyj.music.domain.library.MediaLibrarySettingsState
import com.zxhhyj.music.domain.library.MediaLibrarySourceRow
import com.zxhhyj.sae.domain.model.media.ScanResult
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

class MediaLibrarySettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeRepository : MediaLibrarySettingsRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
        override val sources = MutableStateFlow<List<MediaLibrarySourceRow>>(emptyList())
        override val pageState = MutableStateFlow(MediaLibrarySettingsState())
        override val importingLocal = MutableStateFlow(false)
        override val excludeShortSongsEnabled: Boolean = false

        var scans: Int = 0
        var lastFullRescan: Boolean? = null
        var removes: Int = 0
        var excludeUpdates: Int = 0

        override suspend fun scan(sourceId: String, fullRescan: Boolean): ScanResult {
            scans++
            lastFullRescan = fullRescan
            return ScanResult.Busy
        }

        override suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) = Unit

        override suspend fun removeSource(sourceId: String) {
            removes++
        }

        override suspend fun setExcludeShortSongs(enabled: Boolean) {
            excludeUpdates++
        }

    }

    @Test
    fun actionsDelegateToTheRepository() = runTest(dispatcher) {
        val repository = FakeRepository()
        val viewModel = MediaLibrarySettingsViewModel(repository)

        viewModel.scanSource("source-1")
        assertEquals(false, repository.lastFullRescan)
        viewModel.scanSource("source-1", fullRescan = true)
        assertEquals(true, repository.lastFullRescan)
        viewModel.removeSource("source-1")
        viewModel.setExcludeShortSongs(true)

        assertEquals(2, repository.scans)
        assertEquals(1, repository.removes)
        assertEquals(1, repository.excludeUpdates)
    }
}
