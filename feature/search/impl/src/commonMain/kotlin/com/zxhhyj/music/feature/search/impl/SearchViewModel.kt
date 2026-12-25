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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 远端搜索的一次查询状态；`query` 用于识别结果是否属于当前输入。
 * State of one remote search run; [query] tells the UI whether the result belongs to the current input.
 */
sealed interface RemoteSearchState {
    val query: String?

    data object Idle : RemoteSearchState {
        override val query: String? = null
    }

    data class Loading(override val query: String) : RemoteSearchState

    data class Success(override val query: String, val songs: List<SongBean>) : RemoteSearchState

    data class Failed(override val query: String) : RemoteSearchState
}

/**
 * 搜索 ViewModel（MVVM + 单向数据流）：查询关键字与目录状态共同派生 UI 状态。
 * Search ViewModel (MVVM + unidirectional data flow): the query and catalog state derive the UI state.
 */
class SearchViewModel(
    private val repository: SearchRepository,
    private val playback: MediaPlaybackRepository,
    private val history: SearchHistoryRepository = SearchHistoryRepository.inMemory(),
) : ViewModel() {

    private val query = MutableStateFlow("")

    /** 远端源搜索的输入；与本地查询分开，避免每次按键都打服务端。 / Remote query, debounced separately. */
    private val remoteQuery = MutableStateFlow("")

    /** 每次重试递增，重新触发当前关键词的远端搜索。 / Increment to retry the current remote query. */
    private val remoteRetry = MutableStateFlow(0)

    private val recent = MutableStateFlow(
        history.load()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_RECENT_QUERIES)
    )

    /** 最近搜索词，最新的在前。 / Recent queries, newest first. */
    val recentQueries: StateFlow<List<String>> = recent.asStateFlow()

    /**
     * 服务端搜索状态（Navidrome / 云曲库）；300ms 防抖。失败显示可重试的状态，不再静默吞掉。
     * Remote search state with a 300ms debounce; failures become a retryable state instead of disappearing silently.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val remoteSearch: StateFlow<RemoteSearchState> =
        combine(remoteQuery, remoteRetry) { keyword, _ -> keyword.trim() }
            .debounce(300)
            .flatMapLatest { keyword ->
                flow {
                    if (keyword.isEmpty()) {
                        emit(RemoteSearchState.Idle)
                    } else {
                        emit(RemoteSearchState.Loading(keyword))
                        try {
                            emit(RemoteSearchState.Success(keyword, repository.searchRemote(keyword)))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            emit(RemoteSearchState.Failed(keyword))
                        }
                    }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = RemoteSearchState.Idle,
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

    /** 记录一次搜索（回车或点结果时），把词移到最前并去重。 / Record a search (Enter or result click), move it to the front and dedupe. */
    fun recordSearchHistory(value: String = query.value) {
        val keyword = value.trim()
        if (keyword.isEmpty()) return
        val updated = listOf(keyword) + recent.value.filterNot { it.equals(keyword, ignoreCase = true) }
        updateHistory(updated.take(MAX_RECENT_QUERIES))
    }

    fun removeRecentQuery(value: String) {
        updateHistory(recent.value.filterNot { it == value })
    }

    fun clearRecentQueries() {
        updateHistory(emptyList())
    }

    fun retryRemoteSearch() {
        remoteRetry.value++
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

    private fun updateHistory(queries: List<String>) {
        recent.value = queries
        history.save(queries)
    }

    override fun onCleared() {
        outputChannel.close()
    }

    private companion object {
        const val MAX_RECENT_QUERIES = 8
    }
}
