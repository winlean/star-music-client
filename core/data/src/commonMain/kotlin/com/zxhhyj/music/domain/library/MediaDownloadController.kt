package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.cache.playbackCacheKey
import com.zxhhyj.music.platform.mediaDataSource
import com.zxhhyj.sae.domain.model.media.DownloadState
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 播放和编辑共享的临时缓存。用户主动下载的副本由 DownloadedTrackRegistry 管理。 */
object MediaDownloadController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    init {
        scope.launch { refresh() }
    }

    /** 歌曲的稳定缓存 key；本地歌曲不使用。 / Stable cache key of a song; unused for local songs. */
    fun key(song: SongBean): String = playbackCacheKey(
        sourceId = song.sourceId ?: LOCAL_MEDIA_SOURCE_ID,
        itemKey = song.data,
    )

    fun stateOf(song: SongBean): DownloadState = _states.value[key(song)] ?: defaultState(song)

    /** 从缓存目录刷新已下载集合；进行中/失败状态保留。 / Refresh cached keys; keep in-flight/failed states. */
    suspend fun refresh() {
        val cached = runCatching { mediaDataSource.listCachedFiles().keys }.getOrDefault(emptySet())
        _states.update { current ->
            val next = current.toMutableMap()
            cached.forEach { cacheKey ->
                next[cacheKey] = DownloadState.Cached
            }
            next
        }
    }

    fun isCached(song: SongBean): Boolean = key(song) in mediaDataSource.listCachedFiles()

    /**
     * 清除这台设备上的全部临时播放缓存；返回删除的文件数。
     *
     * 只删缓存目录里的副本，不动云端文件，也不是「移除下载」——下载副本将来落在用户目录时由独立入口管理。
     */
    suspend fun clearAllCached(): Int {
        val removed = clearPlaybackCache(mediaDataSource)
        if (removed > 0) {
            _states.update { emptyMap() }
            refresh()
        }
        return removed
    }

    fun onPlaybackProgress(sourceId: String, itemKey: String, fraction: Float?) {
        val key = playbackCacheKey(sourceId, itemKey)
        _states.update { it.withPlaybackProgress(key, DownloadState.Streaming(fraction?.coerceIn(0f, 1f))) }
    }

    fun onPlaybackStopped(sourceId: String, itemKey: String) {
        val key = playbackCacheKey(sourceId, itemKey)
        _states.update { it.withPlaybackProgress(key, null) }
    }

    fun onProgress(sourceId: String, itemKey: String, fraction: Float?) {
        val key = playbackCacheKey(sourceId, itemKey)
        _states.update {
            if (it[key] == DownloadState.Cached) it
            else it + (key to DownloadState.Downloading(fraction?.coerceIn(0f, 1f)))
        }
    }

    fun onEditCancelled(sourceId: String, itemKey: String) {
        val key = playbackCacheKey(sourceId, itemKey)
        _states.update { if (it[key] is DownloadState.Downloading) it - key else it }
    }

    fun markCached(sourceId: String, itemKey: String) {
        _states.update { it + (playbackCacheKey(sourceId, itemKey) to DownloadState.Cached) }
    }

    fun onCached(sourceId: String, itemKey: String) {
        markCached(sourceId, itemKey)
        // 下载完成立即用官方 TagLib 回填标签，并刷新列表/当前播放条，不必等下次启动。
        // Backfill tags with official TagLib right after the download finishes and refresh lists now.
        scope.launch {
            val path = runCatching { mediaDataSource.listCachedFiles()[playbackCacheKey(sourceId, itemKey)] }.getOrNull() ?: return@launch
            try {
                RemoteMetadata.applyCachedFile(
                    filePath = path,
                    fileName = path.substringAfterLast('/'),
                    sourceId = sourceId,
                    itemKey = itemKey,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 回填失败不影响下载状态；下次启动的存量修复还会重试。
                // Backfill failure must not break the download state; the startup repair retries later.
            }
        }
    }

    fun onFailed(sourceId: String, itemKey: String, message: String?) {
        val key = playbackCacheKey(sourceId, itemKey)
        _states.update { if (it[key] == DownloadState.Cached) it else it + (key to DownloadState.Failed(message)) }
    }

    /** 本地歌曲不参与下载状态。 / Local songs have no download state. */
    private fun defaultState(song: SongBean): DownloadState {
        if (song.sourceId == null || song.sourceId == LOCAL_MEDIA_SOURCE_ID) return DownloadState.Cached
        return if (isCached(song)) DownloadState.Cached else DownloadState.NotCached
    }
}

/** A stream may outlive a complete file download for the same song. Only discard its own progress. */
internal fun Map<String, DownloadState>.withPlaybackProgress(
    key: String,
    progress: DownloadState.Streaming?,
): Map<String, DownloadState> = when {
    progress == null -> if (this[key] is DownloadState.Streaming) this - key else this
    this[key] == DownloadState.Cached || this[key] is DownloadState.Downloading -> this
    else -> this + (key to progress)
}

/** 清空缓存目录的纯逻辑，便于用假 MediaDataSource 测试。 */
internal suspend fun clearPlaybackCache(dataSource: MediaDataSource): Int {
    var removed = 0
    for (key in dataSource.listCachedFiles().keys) {
        if (dataSource.deleteCached(key)) removed++
    }
    return removed
}
