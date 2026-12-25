package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.domain.model.media.BatchScanReport
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanResult
import kotlinx.coroutines.flow.StateFlow

/** 媒体源持久化。 / Persistence contract for configured media sources. */
interface MediaSourceStore {
    fun load(): List<MediaSource>
    fun save(sources: List<MediaSource>)
}

/** 引擎日志端口；kernel 不依赖平台日志，由 app 注入。 / Engine log port; the app injects the platform logger. */
interface EngineLogger {
    fun d(tag: String, message: String)
    fun e(tag: String, message: String, error: Throwable? = null)

    object None : EngineLogger {
        override fun d(tag: String, message: String) = Unit
        override fun e(tag: String, message: String, error: Throwable?) = Unit
    }
}

/** 一次提交的源配置与索引内容。 / Source configuration and indexed items from the same commit. */
data class IndexedMediaSnapshot(
    val sources: List<MediaSource> = emptyList(),
    val items: Map<String, List<MediaItem>> = emptyMap(),
)

/** 一次服务端搜索的结果；[error] 非空表示这个源这次没搜成，但不影响其它源。 / One source's search outcome. */
data class MediaSearchHit(
    val source: MediaSource,
    val items: List<MediaItem> = emptyList(),
    val error: ProviderError? = null,
)

/** 媒体引擎。 / High-level media engine facade. */
interface MediaEngine {
    val snapshot: StateFlow<IndexedMediaSnapshot>
    val sources: StateFlow<List<MediaSource>>
    val states: StateFlow<Map<String, MediaSourceState>>

    suspend fun initialize()
    suspend fun addSource(source: MediaSource)
    suspend fun testSource(source: MediaSource): ProviderResult<Unit>
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)
    suspend fun removeSource(sourceId: String)

    /** 扫描并提交一个源的快照；默认按已索引元数据增量跳过未变更条目，[fullRescan] 为 true 时强制全量重扫。 */
    suspend fun scan(sourceId: String, fullRescan: Boolean = false): ScanResult

    /** 报告所有已配置源的结果，不扫描禁用源。 / Reports an outcome for every configured source, without scanning disabled sources. */
    suspend fun scanAll(fullRescan: Boolean = false): BatchScanReport

    /** 只增量写入所选条目，不替换快照；通用引擎不假定来源是本地库。 / Upserts selected items for one registered source without replacing the snapshot. */
    suspend fun importLocalItems(items: List<MediaItem>): ScanResult

    /** 从当前已提交快照读取条目，包括禁用源。 / Reads an item from the committed snapshot, including disabled sources. */
    fun indexedItem(ref: MediaItemRef): MediaItem?

    /** 仅返回实际提交的更新；转换必须纯且不可改变引用。 / Returns only a committed change; the transform must be pure and keep the reference. */
    suspend fun updateIndexedItem(ref: MediaItemRef, transform: (MediaItem) -> MediaItem): MediaItem?

    /** 原子移除已索引条目，不修改原文件或用户收藏。 / Atomically removes indexed items without changing files or user collections. */
    suspend fun removeIndexedItems(refs: Collection<MediaItemRef>)

    suspend fun resolvePlayback(ref: MediaItemRef): ProviderResult<PlaybackSource>

    /** 逐个启用源做服务端搜索；不实现 SEARCH 的源直接跳过。 / Server-side search across enabled sources that declare SEARCH. */
    suspend fun search(query: String, limitPerSource: Int = 50): List<MediaSearchHit>

    /** 取歌词原文；源不实现 LYRICS 时返回 UNSUPPORTED。 / Raw lyrics from the owning provider. */
    suspend fun lyrics(ref: MediaItemRef): ProviderResult<String?>

    /** 让源删除一个条目；索引由调用方在成功后更新。 / Ask the provider to delete one item; the caller updates the index. */
    suspend fun deleteItem(ref: MediaItemRef): ProviderResult<Unit>

    /** 某个来源当前声明的能力；来源未注册时为空集。 / Capabilities declared by a source's provider. */
    fun capabilities(sourceId: String): Set<MediaCapability>

    suspend fun close()
}
