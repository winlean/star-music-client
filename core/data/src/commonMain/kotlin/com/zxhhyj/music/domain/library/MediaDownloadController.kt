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

/**
 * 云端歌曲下载状态：列表里的「未下载」图标在播放/编辑触发下载后变成进度，完成后变成已缓存。
 *
 * 状态按 `sourceId:itemKey` 的稳定 key 保存；缓存判定复用播放器写缓存时的 key 算法。
 * Download state for cloud songs: the "not downloaded" icon in lists turns into progress when playback
 * or editing triggers a download, then becomes cached. States are keyed by the stable `sourceId:itemKey`
 * and cache detection reuses the players' cache-key algorithm.
 */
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

    fun onProgress(sourceId: String, itemKey: String, fraction: Float?) {
        val key = playbackCacheKey(sourceId, itemKey)
        _states.update { it + (key to DownloadState.Downloading(fraction?.coerceIn(0f, 1f))) }
    }

    fun onCached(sourceId: String, itemKey: String) {
        _states.update { it + (playbackCacheKey(sourceId, itemKey) to DownloadState.Cached) }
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
        _states.update { it + (playbackCacheKey(sourceId, itemKey) to DownloadState.Failed(message)) }
    }

    /** 本地歌曲不参与下载状态。 / Local songs have no download state. */
    private fun defaultState(song: SongBean): DownloadState {
        if (song.sourceId == null || song.sourceId == LOCAL_MEDIA_SOURCE_ID) return DownloadState.Cached
        return if (isCached(song)) DownloadState.Cached else DownloadState.NotCached
    }
}

/** 清空缓存目录的纯逻辑，便于用假 MediaDataSource 测试。 */
internal suspend fun clearPlaybackCache(dataSource: MediaDataSource): Int {
    var removed = 0
    for (key in dataSource.listCachedFiles().keys) {
        if (dataSource.deleteCached(key)) removed++
    }
    return removed
}
