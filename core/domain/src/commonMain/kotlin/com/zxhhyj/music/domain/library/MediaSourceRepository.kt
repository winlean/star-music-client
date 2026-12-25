package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 已加载索引中可展示的详情或确认不存在的来源。 / Detail content or confirmed absence in a loaded index. */
sealed interface MediaSourceContent {
    data class Available(
        val source: MediaSource,
        val state: MediaSourceState?,
        val songs: List<SongBean>,
    ) : MediaSourceContent

    data object Missing : MediaSourceContent
}

/** 媒体源详情页的只读数据与动作契约。 / Data and action contract of the media-source detail page. */
interface MediaSourceRepository {

    val catalog: Flow<CatalogLoadState>

    val states: StateFlow<Map<String, MediaSourceState>>

    val importingLocal: StateFlow<Boolean>

    /** 已加载索引中的来源；不存在时返回 null。 / Source in the loaded index; null when absent. */
    fun source(sourceId: String): MediaSource?

    /** 已加载索引中该来源的歌曲。 / Songs of the source in the loaded index. */
    fun songs(sourceId: String): List<SongBean>

    suspend fun scan(sourceId: String, fullRescan: Boolean = false): ScanResult

    suspend fun setEnabled(sourceId: String, enabled: Boolean)

    /** 删除来源及其索引；受保护的本地来源由实现忽略。 / Remove a source and its index; protected local source is ignored by the implementation. */
    suspend fun removeSource(sourceId: String)
}
