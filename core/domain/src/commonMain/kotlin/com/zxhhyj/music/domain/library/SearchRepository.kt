package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.Flow

/** 搜索的只读仓库契约。 / Read-only repository contract for search. */
interface SearchRepository {

    /** 媒体目录加载状态；可观察。 / Observable media catalog load state. */
    val catalog: Flow<CatalogLoadState>

    /** 在当前目录上执行一次查询。 / Run one query over the current catalog. */
    fun search(query: String): MediaSearchResults

    /**
     * 问启用中的远端源做服务端搜索（Navidrome / 云曲库）。
     * 本地索引已经覆盖已索引内容，这里用于补齐「还没索引到」的条目。
     * Server-side search over enabled remote sources; complements the local index.
     */
    suspend fun searchRemote(query: String): List<SongBean>

    /** 重新加载媒体库。 / Retry loading the media library. */
    fun retryLoad()
}

/** 播放动作契约。 / Playback action contract. */
interface MediaPlaybackRepository {

    fun play(songs: List<SongBean>, index: Int)
}
