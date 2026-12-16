package com.zxhhyj.music.domain.library

import com.zxhhyj.music.data.library.PlayListRepository
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean

/**
 * 播放列表的唯一入口：UI 通过本控制器读写歌单，不再直接依赖 data 层仓库。
 * Single entry point for playlists. The UI reads/writes playlists here instead of importing the
 * data-layer repository.
 */
object PlaylistController {

    val playList: List<PlayListBean> get() = PlayListRepository.playList

    fun create(name: String) {
        PlayListRepository.create(name)
    }

    fun create(name: String, songs: List<SongBean>): PlayListBean = PlayListRepository.create(name, songs)

    fun remove(model: PlayListBean) = PlayListRepository.remove(model.uuid)

    fun saveGenerated(name: String, songs: List<SongBean>): PlayListBean =
        PlayListRepository.saveGenerated(name, songs)

    fun addSong(model: PlayListBean, song: SongBean) {
        addSongs(model, listOf(song))
    }

    fun addSongs(model: PlayListBean, songs: List<SongBean>): Int = PlayListRepository.addSongs(model.uuid, songs)

    fun removeSong(model: PlayListBean, song: SongBean) {
        removeSongs(model, listOf(song))
    }

    fun removeSongs(model: PlayListBean, songs: List<SongBean>): Int = PlayListRepository.removeSongs(model.uuid, songs)

    /** 移除原始存储键的第 occurrence 次出现（从 0 开始）。/ Removes the zero-based occurrence of an exact stored key. */
    fun removeReference(playList: PlayListBean, key: String, occurrence: Int) =
        PlayListRepository.removeReference(playList.uuid, key, occurrence)

    fun rename(model: PlayListBean, name: String) = PlayListRepository.rename(model.uuid, name)
}
