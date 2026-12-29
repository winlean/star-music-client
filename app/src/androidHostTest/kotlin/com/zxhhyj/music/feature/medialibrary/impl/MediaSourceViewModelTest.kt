package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaCatalog
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaSourceRepository
import com.zxhhyj.music.domain.settings.SongSortEnum
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.ScanReport
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaSourceViewModelTest {

    private class FakeRepository : MediaSourceRepository {
        override val catalog = MutableStateFlow<CatalogLoadState>(CatalogLoadState.Ready)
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
    fun playScanAndToggleAreForwarded() = runBlocking {
        val repository = FakeRepository()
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
    }

    private fun availableSongs(repository: FakeRepository): List<SongBean> = repository.songs(source.id)
}
