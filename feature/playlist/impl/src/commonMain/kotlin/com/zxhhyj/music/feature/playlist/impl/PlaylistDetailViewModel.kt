package com.zxhhyj.music.feature.playlist.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaReference
import com.zxhhyj.music.domain.library.PlaylistDetailContent
import com.zxhhyj.music.domain.library.PlaylistDetailRepository
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.feature.playlist.api.PlaylistDetailOutput
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 歌单详情 ViewModel（MVVM + 单向数据流）。
 * Playlist detail ViewModel (MVVM + unidirectional data flow).
 */
class PlaylistDetailViewModel(
    private val id: String,
    private val repository: PlaylistDetailRepository,
    private val playback: MediaPlaybackRepository,
) : ViewModel() {

    /** 歌单详情；目录就绪后缺失歌单为 `Content(null)`。 / Detail; `Content(null)` when the playlist is missing. */
    val uiState: StateFlow<UiState<PlaylistDetailContent?>> = repository.catalog
        .map { state ->
            when (state) {
                CatalogLoadState.Loading -> UiState.Loading
                CatalogLoadState.Ready -> UiState.Content(repository.content(id))
                is CatalogLoadState.Failed -> UiState.Error(ErrorKind.Storage, state.detail)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    private val outputChannel = Channel<PlaylistDetailOutput>(Channel.BUFFERED)

    val outputs: Flow<PlaylistDetailOutput> = outputChannel.receiveAsFlow()

    private fun currentPlaylist(): PlayListBean? = repository.playlist(id)

    private fun currentReferences(): List<MediaReference> =
        currentPlaylist()?.let { repository.references(it) }.orEmpty()

    fun playAll() {
        val songs = currentReferences().playableSongs()
        if (songs.isNotEmpty()) playback.play(songs, 0)
    }

    /** 校验点击行并把行位置转换为可播放队列位置。 / Validates the clicked row and maps it to the playable queue. */
    fun play(referenceIndex: Int, expectedKey: String) {
        val references = currentReferences()
        val reference = references.getOrNull(referenceIndex) as? MediaReference.Available ?: return
        if (reference.key != expectedKey) return
        val index = references.subList(0, referenceIndex).count { it is MediaReference.Available }
        playback.play(references.playableSongs(), index)
    }

    /** 只移除被点击的那一次存储键。 / Removes only the clicked occurrence of the stored key. */
    fun removeReference(referenceIndex: Int, expectedKey: String) {
        val playList = currentPlaylist() ?: return
        val keys = playList.songDataList
        if (keys.getOrNull(referenceIndex) != expectedKey) return
        val occurrence = keys.subList(0, referenceIndex).count { it == expectedKey }
        repository.removeReference(playList, expectedKey, occurrence)
    }

    fun openMenu() {
        currentPlaylist()?.let { outputChannel.trySend(PlaylistDetailOutput.OpenMenu(it)) }
    }

    fun backToPlaylistList() {
        outputChannel.trySend(PlaylistDetailOutput.BackToPlaylistList)
    }

    fun retryLoad() = repository.retryLoad()

    override fun onCleared() {
        outputChannel.close()
    }

    private fun List<MediaReference>.playableSongs(): List<SongBean> =
        mapNotNull { (it as? MediaReference.Available)?.song }
}
