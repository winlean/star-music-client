package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.feature.medialibrary.api.MediaLibrarySettingsOutput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaLibrarySettingsRepository
import com.zxhhyj.music.domain.library.MediaLibrarySettingsState
import com.zxhhyj.music.domain.library.MediaLibrarySourceRow
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.media.ScanResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn


/**
 * 媒体库设置 ViewModel（MVVM + 单向数据流）。
 * Media-library settings ViewModel (MVVM + unidirectional data flow).
 */
class MediaLibrarySettingsViewModel(
    private val repository: MediaLibrarySettingsRepository,
) : ViewModel() {

    /** 来源列表；只在目录就绪后读取来源数据。 / Source list; reads source data only when the catalog is ready. */
    val sourcesState: StateFlow<UiState<List<MediaLibrarySourceRow>>> =
        combine(repository.catalog, repository.sources) { catalog, rows ->
            when (catalog) {
                CatalogLoadState.Loading -> UiState.Loading
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, catalog.detail)
                CatalogLoadState.Ready -> UiState.Content(rows)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    val pageState: StateFlow<MediaLibrarySettingsState> get() = repository.pageState

    val importingLocal: StateFlow<Boolean> get() = repository.importingLocal

    val excludeShortSongsEnabled: Boolean get() = repository.excludeShortSongsEnabled


    private val outputChannel = Channel<MediaLibrarySettingsOutput>(Channel.BUFFERED)

    val outputs: Flow<MediaLibrarySettingsOutput> = outputChannel.receiveAsFlow()

    suspend fun scanSource(sourceId: String, fullRescan: Boolean = false): ScanResult =
        repository.scan(sourceId, fullRescan)

    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) = repository.setSourceEnabled(sourceId, enabled)

    suspend fun removeSource(sourceId: String) = repository.removeSource(sourceId)

    suspend fun setExcludeShortSongs(enabled: Boolean) = repository.setExcludeShortSongs(enabled)


    fun openMediaSource(id: String) {
        outputChannel.trySend(MediaLibrarySettingsOutput.OpenMediaSource(id))
    }

    fun openHiddenSongs() {
        outputChannel.trySend(MediaLibrarySettingsOutput.OpenHiddenSongs)
    }

    fun openAccount() {
        outputChannel.trySend(MediaLibrarySettingsOutput.OpenAccount)
    }

    fun requestLocalRefresh() {
        outputChannel.trySend(MediaLibrarySettingsOutput.ShowRefreshLocalDialog)
    }

    override fun onCleared() {
        outputChannel.close()
    }
}
