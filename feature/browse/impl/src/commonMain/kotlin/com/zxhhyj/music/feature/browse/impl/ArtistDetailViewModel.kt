package com.zxhhyj.music.feature.browse.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.ArtistDetailContent
import com.zxhhyj.music.domain.library.ArtistDetailRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.feature.browse.api.ArtistDetailOutput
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
 * 歌手详情 ViewModel（MVVM + 单向数据流）。
 * Artist detail ViewModel (MVVM + unidirectional data flow).
 */
class ArtistDetailViewModel(
    private val artistName: String,
    private val repository: ArtistDetailRepository,
    private val playback: MediaPlaybackRepository,
) : ViewModel() {

    val uiState: StateFlow<UiState<ArtistDetailContent>> = repository.catalog
        .map { state ->
            when (state) {
                CatalogLoadState.Loading -> UiState.Loading
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, state.detail)
                CatalogLoadState.Ready -> UiState.Content(repository.content(artistName))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    val sources: StateFlow<List<MediaSource>> get() = repository.sources

    private val outputChannel = Channel<ArtistDetailOutput>(Channel.BUFFERED)

    val outputs: Flow<ArtistDetailOutput> = outputChannel.receiveAsFlow()

    fun play(index: Int) {
        playback.play(repository.songs(artistName), index)
    }

    fun playAlbum(albumName: String) {
        playback.play(repository.albumSongs(albumName), 0)
    }

    fun openAlbum(albumName: String) {
        outputChannel.trySend(ArtistDetailOutput.OpenAlbum(albumName))
    }

    fun retryLoad() = repository.retryLoad()

    override fun onCleared() {
        outputChannel.close()
    }
}
