package com.zxhhyj.music.feature.browse.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.AlbumCatalogRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.feature.browse.api.AlbumListOutput
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn


/**
 * 专辑列表 ViewModel（MVVM + 单向数据流，对齐 PlaylistList 试点）。
 * Album list ViewModel (MVVM + unidirectional data flow, aligned with the playlist pilot).
 */
class AlbumListViewModel(
    private val repository: AlbumCatalogRepository,
) : ViewModel() {

    val uiState: StateFlow<UiState<List<String>>> = repository.catalog
        .map { state ->
            when (state) {
                CatalogLoadState.Loading -> UiState.Loading
                CatalogLoadState.Ready -> UiState.Content(repository.names())
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, state.detail)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    private val outputChannel = Channel<AlbumListOutput>(Channel.BUFFERED)

    val outputs: Flow<AlbumListOutput> = outputChannel.receiveAsFlow()

    fun retryLoad() {
        repository.retryLoad()
    }

    fun openSearch() {
        outputChannel.trySend(AlbumListOutput.OpenAlbumSearch)
    }

    fun openAlbum(name: String) {
        outputChannel.trySend(AlbumListOutput.OpenAlbum(name))
    }

    override fun onCleared() {
        outputChannel.close()
    }
}
