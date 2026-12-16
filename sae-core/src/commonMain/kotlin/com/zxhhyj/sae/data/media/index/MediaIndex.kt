package com.zxhhyj.sae.data.media.index

import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSourceState

/**
 * 媒体索引仓库。
 *
 * Android 由 Storm + SQLite 实现；HarmonyOS 由 Storm + Native SQLite 实现。
 * Storm-backed media index shared by every supported target.
 */
interface MediaIndex {
    suspend fun initialize()

    suspend fun replaceSourceSnapshot(sourceId: String, items: List<MediaItem>)

    suspend fun upsertItem(item: MediaItem)

    /** 同一事务增量写入，不移除未选中的条目。 / Upserts a batch atomically without removing unselected entries. */
    suspend fun upsertItems(items: List<MediaItem>)

    suspend fun listItems(sourceId: String? = null): List<MediaItem>

    suspend fun countItems(sourceId: String? = null): Long

    suspend fun deleteItem(sourceId: String, itemKey: String)

    /** 在同一事务删除指定条目。 / Deletes the specified items in one transaction. */
    suspend fun deleteItems(refs: Collection<MediaItemRef>)

    suspend fun clearSource(sourceId: String)

    suspend fun upsertSourceState(state: MediaSourceState)

    suspend fun sourceState(sourceId: String): MediaSourceState?

    suspend fun close()
}
