package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.ScanResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 曲库显示选项重建状态。 / Library display-option rebuild state. */
data class MediaLibrarySettingsState(val reloadingIndex: Boolean = false)

/** 来源行所需的当前配置、共享同步状态和歌曲数。 / Current configuration, shared sync state, and song count for a source row. */
data class MediaLibrarySourceRow(
    val source: MediaSource,
    val state: MediaSourceState?,
    val songCount: Int,
)

/**
 * 媒体库设置页的只读数据与动作契约（NiA 风格：UI 只依赖领域接口）。
 * Data and action contract of the media-library settings page (NiA-style: UI depends on the domain interface only).
 */
interface MediaLibrarySettingsRepository {

    /** 媒体目录加载状态。 / Media catalog load state. */
    val catalog: Flow<CatalogLoadState>

    /** 目录就绪后的来源行。 / Source rows once the catalog is ready. */
    val sources: Flow<List<MediaLibrarySourceRow>>

    /** 曲库显示选项重建状态。 / Library display-option rebuild state. */
    val pageState: StateFlow<MediaLibrarySettingsState>

    /** 本地媒体是否正在导入。 / Whether local media is currently being imported. */
    val importingLocal: StateFlow<Boolean>

    val excludeShortSongsEnabled: Boolean

    suspend fun scan(sourceId: String, fullRescan: Boolean = false): ScanResult

    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)

    /** 删除来源及其索引；受保护的本地来源由实现忽略。 / Remove a source and its index; protected local source is ignored by the implementation. */
    suspend fun removeSource(sourceId: String)

    suspend fun setExcludeShortSongs(enabled: Boolean)

}
