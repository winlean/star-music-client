package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.feature.medialibrary.api.MediaLibrarySettingsOutput
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaLibrarySettingsRepository
import com.zxhhyj.music.domain.library.MediaLibrarySettingsState
import com.zxhhyj.music.domain.library.MediaLibrarySourceRow
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.ScanResult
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

/** 媒体库设置 ViewModel：来源映射、动作与导航意图都不依赖 Compose/导航。 */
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
    fun sourcesStateMapsCatalogLoadingContentAndFailure() = runTest(dispatcher) {
        val repository = FakeRepository()
        val viewModel = MediaLibrarySettingsViewModel(repository)
        advanceUntilIdle()

        assertEquals(UiState.Content(emptyList<MediaLibrarySourceRow>()), viewModel.sourcesState.value)

        repository.catalog.value = CatalogLoadState.Failed("boom")
        advanceUntilIdle()
        assertEquals(UiState.Error(ErrorKind.Storage, "boom"), viewModel.sourcesState.value)

        repository.catalog.value = CatalogLoadState.Loading
        advanceUntilIdle()
        assertEquals(UiState.Loading, viewModel.sourcesState.value)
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

    @Test
    fun navigationIntentsEmitTypedOutputs() = runTest(dispatcher) {
        val viewModel = MediaLibrarySettingsViewModel(FakeRepository())
        val received = mutableListOf<MediaLibrarySettingsOutput>()
        val collector = launch { repeat(3) { received += viewModel.outputs.first() } }
        advanceUntilIdle()

        viewModel.openMediaSource("source-2")
        viewModel.openHiddenSongs()
        viewModel.requestLocalRefresh()
        collector.join()

        assertEquals(
            listOf(
                MediaLibrarySettingsOutput.OpenMediaSource("source-2"),
                MediaLibrarySettingsOutput.OpenHiddenSongs,
                MediaLibrarySettingsOutput.ShowRefreshLocalDialog,
            ),
            received,
        )
    }
}
