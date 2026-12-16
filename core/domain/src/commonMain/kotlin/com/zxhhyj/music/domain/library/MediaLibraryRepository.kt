package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.Flow

/** 媒体库首页的只读数据与动作契约。 / Read-only data and action contract of the media-library home. */
interface MediaLibraryRepository {

    /** 媒体目录加载状态；可观察。 / Observable media catalog load state. */
    val catalog: Flow<CatalogLoadState>

    /** 当前歌曲快照。 / Current song snapshot. */
    fun songs(): List<SongBean>

    /** 隐藏给定歌曲。 / Hide the given songs. */
    fun hideSongs(songs: Collection<SongBean>)

    /** 重新加载媒体库。 / Retry loading the media library. */
    fun retryLoad()
}
