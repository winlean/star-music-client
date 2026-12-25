package com.zxhhyj.music.feature.medialibrary.impl

import com.zxhhyj.music.feature.medialibrary.api.MediaSourceOutput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaSourceContent
import com.zxhhyj.music.domain.library.MediaSourceRepository
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn


/**
 * 媒体源详情 ViewModel（MVVM + 单向数据流）。 * Media-source detail ViewModel (MVVM + unidirectional data flow).
 */
class MediaSourceViewModel(
    private val sourceId: String,
    private val repository: MediaSourceRepository,
    private val playback: MediaPlaybackRepository,
) : ViewModel() {

    val importingLocal: StateFlow<Boolean> get() = repository.importingLocal

    /** 同页收集同一份曲库快照的详情；扫描进度独立更新。/ Detail from one catalog snapshot with independent scan progress. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: Flow<UiState<MediaSourceContent>> = flow<UiState<MediaSourceContent>> {
        emitAll(repository.catalog.flatMapLatest { state ->
            when (state) {
                CatalogLoadState.Loading -> flowOf(UiState.Loading)
                is CatalogLoadState.Failed -> flowOf(UiState.Error(ErrorKind.Storage, state.detail))
                CatalogLoadState.Ready -> observeReadyContent()
            }
        })
    }.distinctUntilChanged()

    private val outputChannel = Channel<MediaSourceOutput>(Channel.BUFFERED)

    val outputs: Flow<MediaSourceOutput> = outputChannel.receiveAsFlow()

    /** 使用页面当前显示的歌曲与索引播放。/ Plays the displayed songs and index. */
    fun play(songs: List<SongBean>, index: Int = 0) {
        if (index in songs.indices) playback.play(songs, index)
    }

    suspend fun scan(fullRescan: Boolean = false): ScanResult = repository.scan(sourceId, fullRescan)

    suspend fun setEnabled(enabled: Boolean) = repository.setEnabled(sourceId, enabled)

    suspend fun removeSource() = repository.removeSource(sourceId)

    fun openAccount() {
        outputChannel.trySend(MediaSourceOutput.OpenAccount)
    }

    fun sourceMissing() {
        outputChannel.trySend(MediaSourceOutput.SourceMissing)
    }

    override fun onCleared() {
        outputChannel.close()
    }

    private fun observeReadyContent(): Flow<UiState<MediaSourceContent>> {
        val source = repository.source(sourceId)
            ?: return flowOf(UiState.Content(MediaSourceContent.Missing))
        val songs = repository.songs(sourceId)
        return repository.states.map { states ->
            UiState.Content(MediaSourceContent.Available(source, states[sourceId], songs))
        }
    }
}
