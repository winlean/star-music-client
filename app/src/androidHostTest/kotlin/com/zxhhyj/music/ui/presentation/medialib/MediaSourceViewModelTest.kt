package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.feature.medialibrary.api.MediaSourceOutput
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaCatalog
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaSourceContent
import com.zxhhyj.music.domain.library.MediaSourceRepository
import com.zxhhyj.music.domain.settings.SongSortEnum
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.ScanReport
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 媒体源 ViewModel：加载、扫描、播放与导航状态都不依赖 Compose/导航。*/
class MediaSourceViewModelTest {

    private class FakeRepository(
        initialCatalog: CatalogLoadState = CatalogLoadState.Ready,
    ) : MediaSourceRepository {
        val catalogState = MutableStateFlow(initialCatalog)
        override val catalog get() = catalogState
        override val states = MutableStateFlow<Map<String, MediaSourceState>>(emptyMap())
        override val importingLocal = MutableStateFlow(false)
        var snapshot: MediaCatalog = MediaCatalog.Empty
        var lastScanSourceId: String? = null
        var lastFullRescan: Boolean? = null
        var lastEnabled: Pair<String, Boolean>? = null
        var lastRemovedSourceId: String? = null

        override fun source(sourceId: String) = snapshot.source(sourceId)
        override fun songs(sourceId: String) = snapshot.sourceSongs(sourceId)

        override suspend fun scan(sourceId: String, fullRescan: Boolean): ScanResult {
            lastScanSourceId = sourceId
            lastFullRescan = fullRescan
            return ScanResult.Committed(ScanReport(sourceId, 1))
        }

        override suspend fun setEnabled(sourceId: String, enabled: Boolean) {
            lastEnabled = sourceId to enabled
        }

        override suspend fun removeSource(sourceId: String) {
            lastRemovedSourceId = sourceId
        }
    }

    private class RecordingPlayback : MediaPlaybackRepository {
        var played: List<SongBean>? = null
        var index: Int? = null

        override fun play(songs: List<SongBean>, index: Int) {
            played = songs
            this.index = index
        }
    }

    private val source = MediaSource(id = "source-1", providerType = "local", displayName = "Local")

    private fun item(key: String) = MediaItem(
        ref = MediaItemRef(sourceId = source.id, itemKey = key),
        name = key,
        kind = MediaItemKind.AUDIO,
    )

    private fun readyCatalog(items: Map<String, List<MediaItem>> = emptyMap()): MediaCatalog = MediaCatalog.build(
        sources = listOf(source),
        items = items,
        hiddenSongs = emptyList(),
        sort = SongSortEnum.SONG_NAME,
        descending = false,
        excludeShortSongs = false,
    )

    @Test
    fun loadingThenLoadedEmptySourceIsContent() = runBlocking {
        val repository = FakeRepository(CatalogLoadState.Loading)
        val viewModel = MediaSourceViewModel(source.id, repository, RecordingPlayback())

        assertEquals(UiState.Loading, viewModel.uiState.first())

        repository.snapshot = readyCatalog()
        repository.catalogState.value = CatalogLoadState.Ready

        val content = (viewModel.uiState.first() as UiState.Content).data
        assertTrue(content is MediaSourceContent.Available)
        val available = content as MediaSourceContent.Available
        assertEquals(source, available.source)
        assertTrue(available.songs.isEmpty())
        assertNull(available.state)
    }

    @Test
    fun catalogFailureIsNotMissingSource() = runBlocking {
        val repository = FakeRepository(CatalogLoadState.Failed("Catalog unavailable"))
        val viewModel = MediaSourceViewModel(source.id, repository, RecordingPlayback())

        val error = viewModel.uiState.first()
        assertEquals(ErrorKind.Storage, (error as UiState.Error).kind)
        assertEquals("Catalog unavailable", error.detail)
    }

    @Test
    fun missingSourceIsReportedAsMissingContent() = runBlocking {
        val repository = FakeRepository(CatalogLoadState.Ready)
        repository.snapshot = readyCatalog()
        val viewModel = MediaSourceViewModel("missing", repository, RecordingPlayback())

        val content = (viewModel.uiState.first() as UiState.Content).data
        assertEquals(MediaSourceContent.Missing, content)
    }

    @Test
    fun availableSourceCarriesSongsAndScanState() = runBlocking {
        val repository = FakeRepository(CatalogLoadState.Ready)
        repository.snapshot = readyCatalog(mapOf(source.id to listOf(item("track.flac"))))
        val viewModel = MediaSourceViewModel(source.id, repository, RecordingPlayback())

        val available = (viewModel.uiState.first() as UiState.Content).data as MediaSourceContent.Available
        assertEquals(1, available.songs.size)

        repository.states.value = mapOf(source.id to MediaSourceState(sourceId = source.id, status = "syncing"))
        val scanning = (viewModel.uiState.first() as UiState.Content).data as MediaSourceContent.Available
        assertEquals(mapOf(source.id to MediaSourceState(sourceId = source.id, status = "syncing")), repository.states.value)
        assertFalse(scanning.songs.isEmpty())
    }

    @Test
    fun playScanAndToggleAreForwarded() = runBlocking {
        val repository = FakeRepository(CatalogLoadState.Ready)
        repository.snapshot = readyCatalog(mapOf(source.id to listOf(item("track.flac"))))
        val playback = RecordingPlayback()
        val viewModel = MediaSourceViewModel(source.id, repository, playback)

        viewModel.play(availableSongs(repository), 0)
        assertEquals(availableSongs(repository), playback.played)
        assertEquals(0, playback.index)

        playback.played = null
        viewModel.play(emptyList(), 0)
        assertNull(playback.played)

        viewModel.scan()
        assertEquals(source.id, repository.lastScanSourceId)
        assertEquals(false, repository.lastFullRescan)

        viewModel.scan(fullRescan = true)
        assertEquals(true, repository.lastFullRescan)

        viewModel.setEnabled(false)
        assertEquals(source.id to false, repository.lastEnabled)

        viewModel.removeSource()
        assertEquals(source.id, repository.lastRemovedSourceId)

        viewModel.sourceMissing()
        assertEquals(MediaSourceOutput.SourceMissing, viewModel.outputs.first())
    }

    @Test
    fun cloudAccountActionIsForwarded() = runBlocking {
        val viewModel = MediaSourceViewModel(source.id, FakeRepository(CatalogLoadState.Ready), RecordingPlayback())

        viewModel.openAccount()

        assertEquals(MediaSourceOutput.OpenAccount, viewModel.outputs.first())
    }

    private fun availableSongs(repository: FakeRepository): List<SongBean> = repository.songs(source.id)
}
