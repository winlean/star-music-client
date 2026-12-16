package com.zxhhyj.music.feature.playlist.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.LibraryCatalogRepository
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.feature.playlist.api.PlaylistListOutput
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
 * 歌单列表 ViewModel（MVVM + 单向数据流）。
 * Playlist list ViewModel (MVVM + unidirectional data flow).
 *
 * 状态只从 [LibraryCatalogRepository] 派生；导航意图通过 [outputs] 事件交给外层协调器。
 * State is derived only from [LibraryCatalogRepository]; navigation intents leave through [outputs].
 */
class PlaylistListViewModel(
    private val repository: LibraryCatalogRepository,
) : ViewModel() {

    /** UI 状态；由媒体目录状态流映射而来。 / UI state mapped from the catalog state flow. */
    val uiState: StateFlow<UiState<List<PlayListBean>>> = repository.catalog
        .map { state ->
            when (state) {
                CatalogLoadState.Loading -> UiState.Loading
                CatalogLoadState.Ready -> UiState.Content(repository.playlists())
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, state.detail)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    private val outputChannel = Channel<PlaylistListOutput>(Channel.BUFFERED)

    /** 导航/浮层意图。 / Navigation and overlay intents. */
    val outputs: Flow<PlaylistListOutput> = outputChannel.receiveAsFlow()

    fun retryLoad() {
        repository.retryLoad()
    }

    fun createPlaylist() {
        outputChannel.trySend(PlaylistListOutput.OpenCreatePlaylist)
    }

    fun openPlaylistMenu(playList: PlayListBean) {
        outputChannel.trySend(PlaylistListOutput.OpenPlaylistMenu(playList))
    }

    fun openPlaylist(id: String) {
        outputChannel.trySend(PlaylistListOutput.OpenPlaylistDetail(id))
    }

    override fun onCleared() {
        outputChannel.close()
    }
}
