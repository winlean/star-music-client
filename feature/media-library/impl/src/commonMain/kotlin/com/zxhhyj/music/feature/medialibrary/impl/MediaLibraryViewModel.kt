package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.feature.medialibrary.api.MediaLibraryOutput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaLibraryRepository
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.presentation.SelectionGateway
import com.zxhhyj.music.ui.selection.MediaSelectionScope
import com.zxhhyj.music.ui.selection.selectionKey
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 媒体库首页 ViewModel（MVVM + 单向数据流）：目录状态派生、选择交互与页面动作。
 * Media-library home ViewModel (MVVM + unidirectional data flow): derived catalog state, selection interaction,
 * and page actions.
 */
class MediaLibraryViewModel(
    private val repository: MediaLibraryRepository,
    private val playback: MediaPlaybackRepository,
    private val selection: SelectionGateway,
) : ViewModel() {

    private val selectionScope: String = MediaSelectionScope.MediaLibrary

    private fun render(state: CatalogLoadState): UiState<List<SongBean>> = when (state) {
        CatalogLoadState.Loading -> UiState.Loading
        is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, state.detail)
        CatalogLoadState.Ready -> UiState.Content(repository.songs())
    }

    val uiState: StateFlow<UiState<List<SongBean>>> = repository.catalog
        .map(::render)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = render(repository.currentState),
        )

    private val outputChannel = Channel<MediaLibraryOutput>(Channel.BUFFERED)

    val outputs: Flow<MediaLibraryOutput> = outputChannel.receiveAsFlow()

    /** 是否处于选择模式。/ Whether the library is in selection mode. */
    val selectionActive: Boolean get() = selection.isActiveIn(selectionScope)

    /** 当前选中的歌曲数。/ Number of selected songs. */
    val selectedCount: Int get() = selection.count

    fun songs(): List<SongBean> = repository.songs()

    fun isSelected(song: SongBean): Boolean = selection.isSelected(song.selectionKey())

    fun selectedSongs(): List<SongBean> = songs().filter(::isSelected)

    /** 点击：选择模式下切换，否则播放。/ Click: toggle while selecting, otherwise play. */
    fun songClick(index: Int) {
        val list = songs()
        val song = list.getOrNull(index) ?: return
        if (selection.isActiveIn(selectionScope)) {
            selection.toggle(song.selectionKey())
        } else {
            playback.play(list, index)
        }
    }

    /** 长按：未选择时从该歌开始，否则切换选中。/ Long press: start selecting here, or toggle when already selecting. */
    fun songLongClick(index: Int) {
        val list = songs()
        val song = list.getOrNull(index) ?: return
        if (selection.isActiveIn(selectionScope)) {
            selection.toggle(song.selectionKey())
        } else {
            selection.start(selectionScope, song.selectionKey(), index)
        }
    }

    fun selectAll() {
        selection.selectAll(songs().map { it.selectionKey() })
    }

    fun clearSelection() {
        selection.clear()
    }

    /** 隐藏选中歌曲并退出选择模式。/ Hide selected songs and leave selection mode. */
    fun hideSelected() {
        val selected = selectedSongs()
        if (selected.isEmpty()) return
        repository.hideSongs(selected)
        selection.clear()
    }

    /** 请求确认删除选中歌曲；没有选中时不发事件。/ Request deletion of selected songs; emits nothing when empty. */
    fun requestDeleteSelected() {
        val selected = selectedSongs()
        if (selected.isEmpty()) return
        outputChannel.trySend(MediaLibraryOutput.RequestDeleteSongs(selected))
    }

    fun retryLoad() = repository.retryLoad()

    fun openSearch() = outputChannel.trySend(MediaLibraryOutput.OpenSearch)

    fun openPlaylists() = outputChannel.trySend(MediaLibraryOutput.OpenPlaylists)

    fun openAlbums() = outputChannel.trySend(MediaLibraryOutput.OpenAlbums)

    fun openSingers() = outputChannel.trySend(MediaLibraryOutput.OpenSingers)


    fun openAlbum(name: String) = outputChannel.trySend(MediaLibraryOutput.OpenAlbum(name))

    fun openArtist(name: String) = outputChannel.trySend(MediaLibraryOutput.OpenArtist(name))

    fun openHomeLayout() = outputChannel.trySend(MediaLibraryOutput.OpenHomeLayout)

    fun openLibrarySettings() = outputChannel.trySend(MediaLibraryOutput.OpenLibrarySettings)

    fun openLibraryMenu() = outputChannel.trySend(MediaLibraryOutput.OpenLibraryMenu)

    override fun onCleared() {
        outputChannel.close()
    }
}
