package com.zxhhyj.music.feature.browse.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.AlbumDetailContent
import com.zxhhyj.music.domain.library.AlbumDetailRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.feature.browse.api.AlbumDetailOutput
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.media.MediaSource
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn


/**
 * 专辑详情 ViewModel（MVVM + 单向数据流）。
 * Album detail ViewModel (MVVM + unidirectional data flow).
 */
class AlbumDetailViewModel(
    private val albumName: String,
    private val repository: AlbumDetailRepository,
    private val playback: MediaPlaybackRepository,
) : ViewModel() {

    val uiState: StateFlow<UiState<AlbumDetailContent>> = repository.catalog
        .map { state ->
            when (state) {
                CatalogLoadState.Loading -> UiState.Loading
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, state.detail)
                CatalogLoadState.Ready -> UiState.Content(repository.content(albumName))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    val sources: StateFlow<List<MediaSource>> get() = repository.sources

    private val outputChannel = Channel<AlbumDetailOutput>(Channel.BUFFERED)

    val outputs: Flow<AlbumDetailOutput> = outputChannel.receiveAsFlow()

    fun play(index: Int) {
        playback.play(repository.songs(albumName), index)
    }

    fun playArtist(artistName: String) {
        playback.play(repository.artistSongs(artistName), 0)
    }

    fun openArtist(artistName: String) {
        outputChannel.trySend(AlbumDetailOutput.OpenArtist(artistName))
    }

    fun retryLoad() = repository.retryLoad()

    override fun onCleared() {
        outputChannel.close()
    }
}
