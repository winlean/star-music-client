package com.zxhhyj.music.domain.library

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import kotlinx.coroutines.flow.Flow

/** 歌单与全部原始引用（含无法播放的条目）。 / Playlist and every stored reference, including unavailable entries. */
data class PlaylistDetailContent(val playlist: PlayListBean, val references: List<MediaReference>)

/** 歌单详情页的只读数据与动作契约。 / Read-only data and action contract of playlist details. */
interface PlaylistDetailRepository {

    val catalog: Flow<CatalogLoadState>

    /** 目录就绪后返回详情；歌单不存在时返回 null。 / Detail once ready; null when the playlist no longer exists. */
    fun content(id: String): PlaylistDetailContent?

    fun playlist(id: String): PlayListBean?

    fun references(playList: PlayListBean): List<MediaReference>

    fun removeReference(playList: PlayListBean, key: String, occurrence: Int)

    fun retryLoad()
}
