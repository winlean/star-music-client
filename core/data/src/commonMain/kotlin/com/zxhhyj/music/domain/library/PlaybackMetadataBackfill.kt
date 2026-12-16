package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.data.media.cache.cachedMediaFileCandidates
import com.zxhhyj.music.platform.mediaDataSource
import com.zxhhyj.music.data.media.mediaEngine
import kotlinx.coroutines.CancellationException

/**
 * 启动时对「已缓存的远程文件」做一次标签回填。
 *
 * 编排属于领域层：data 层只提供缓存文件列表与索引查询，不再反向依赖 [RemoteMetadata]。
 * Startup-time tag backfill for cached remote files. The orchestration belongs to the domain layer:
 * the data layer only exposes the cache list and index queries and no longer depends on RemoteMetadata.
 */
suspend fun backfillCachedPlaybackMetadata(): Int {
    val cachedFiles = try {
        mediaDataSource.listCachedFiles()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return 0
    }
    if (cachedFiles.isEmpty()) return 0
    val snapshot = mediaEngine.snapshot.value
    val candidates = cachedMediaFileCandidates(
        sources = snapshot.sources,
        itemsForSource = { sourceId -> snapshot.items[sourceId].orEmpty() },
        cachedFiles = cachedFiles,
    )
    if (candidates.isEmpty()) return 0
    return RemoteMetadata.applyCachedFiles(candidates)
}
