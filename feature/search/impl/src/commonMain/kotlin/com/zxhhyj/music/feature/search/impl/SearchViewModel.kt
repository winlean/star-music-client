package com.zxhhyj.music.feature.search.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaSearchResults
import com.zxhhyj.music.domain.library.SearchRepository
import com.zxhhyj.music.feature.search.api.SearchOutput
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn


/**
 * 搜索 ViewModel（MVVM + 单向数据流）：查询关键字与目录状态共同派生 UI 状态。
 * Search ViewModel (MVVM + unidirectional data flow): the query and catalog state derive the UI state.
 */
class SearchViewModel(
    private val repository: SearchRepository,
    private val playback: MediaPlaybackRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")

    /** 远端源搜索的输入；与本地查询分开，避免每次按键都打服务端。 / Remote query, debounced separately. */
    private val remoteQuery = MutableStateFlow("")

    /**
     * 服务端搜索结果（Navidrome / 云曲库）；300ms 防抖，失败静默为空。
     * Server search results, debounced; failures collapse to an empty list.
     */
    val remoteSongs: StateFlow<List<SongBean>> = remoteQuery
        .debounce(300)
        .mapLatest { keyword ->
            if (keyword.isBlank()) emptyList()
            else runCatching { repository.searchRemote(keyword) }.getOrDefault(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /** 当前查询结果。 / Current query results. */
    val uiState: StateFlow<UiState<MediaSearchResults>> =
        combine(query, repository.catalog) { keyword, catalog ->
            when (catalog) {
                CatalogLoadState.Loading -> UiState.Loading
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, catalog.detail)
                CatalogLoadState.Ready -> UiState.Content(repository.search(keyword))
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    private val outputChannel = Channel<SearchOutput>(Channel.BUFFERED)

    val outputs: Flow<SearchOutput> = outputChannel.receiveAsFlow()

    fun onQueryChange(value: String) {
        query.value = value
        remoteQuery.value = value
    }

    fun retryLoad() {
        repository.retryLoad()
    }

    fun play(songs: List<SongBean>, index: Int) {
        playback.play(songs, index)
    }

    fun openAlbum(name: String) {
        outputChannel.trySend(SearchOutput.OpenAlbum(name))
    }

    fun openArtist(name: String) {
        outputChannel.trySend(SearchOutput.OpenArtist(name))
    }

    override fun onCleared() {
        outputChannel.close()
    }
}
