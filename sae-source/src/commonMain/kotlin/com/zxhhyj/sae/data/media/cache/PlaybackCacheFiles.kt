package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.util.StableHash

/** 播放缓存文件名规则的版本；改变后会生成全新的缓存键与文件名，不复用旧文件。 */
const val PLAYBACK_CACHE_FILE_VERSION = "v3"

/** 一次回填的候选文件。 / One candidate file for the backfill. */
data class CachedMediaFile(
    val fileName: String,
    val filePath: String,
    val sourceId: String,
    val itemKey: String,
)

/** Stable indexed-item cache key. */
fun playbackCacheKey(sourceId: String, itemKey: String): String =
    StableHash.sha256Hex("$PLAYBACK_CACHE_FILE_VERSION:$sourceId:$itemKey")

/**
 * 从「索引条目 + 缓存文件」挑出需要回填的项。
 *
 * 只有非本地来源、音频条目、且标题缺失或仍是文件名占位的条目才需要读标签。
 * Pick the items that need a backfill from indexed items and cached files. Only non-local audio
 * items whose title is missing or still the file-name placeholder are considered.
 */
fun cachedMediaFileCandidates(
    sources: List<MediaSource>,
    itemsForSource: (String) -> List<MediaItem>,
    cachedFiles: Map<String, String>,
): List<CachedMediaFile> {
    if (cachedFiles.isEmpty()) return emptyList()
    val candidates = mutableListOf<CachedMediaFile>()
    for (source in sources) {
        if (source.id == LOCAL_MEDIA_SOURCE_ID) continue
        for (item in itemsForSource(source.id)) {
            if (item.kind != MediaItemKind.AUDIO) continue
            val title = item.audio?.title
            if (title != null && title != item.name) continue
            val path = cachedFiles[playbackCacheKey(item.ref.sourceId, item.ref.itemKey)] ?: continue
            candidates += CachedMediaFile(
                fileName = path.substringAfterLast('/'),
                filePath = path,
                sourceId = item.ref.sourceId,
                itemKey = item.ref.itemKey,
            )
        }
    }
    return candidates
}
