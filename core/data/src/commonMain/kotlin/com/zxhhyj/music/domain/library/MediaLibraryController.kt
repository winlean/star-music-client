package com.zxhhyj.music.domain.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.zxhhyj.music.data.library.libraryData
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.cache.AppCache
import com.zxhhyj.music.data.cache.CachePolicy
import com.zxhhyj.music.data.cache.CachedResource
import com.zxhhyj.sae.data.media.DefaultMediaEngine
import com.zxhhyj.sae.data.media.IndexedMediaSnapshot
import com.zxhhyj.sae.data.media.cache.playbackCacheKey
import com.zxhhyj.music.data.media.mediaEngine
import com.zxhhyj.sae.data.media.provider.navidrome.NAVIDROME_PROVIDER_TYPE
import com.zxhhyj.music.data.media.StarMusicCloudProvider
import com.zxhhyj.music.data.media.starMusicCloudSource
import com.zxhhyj.sae.domain.model.media.BatchScanReport
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaIndexState
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanError
import com.zxhhyj.sae.domain.model.media.ScanRejection
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.media.SourceScanResult
import com.zxhhyj.sae.domain.model.media.toMediaItem
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.domain.settings.SongSortEnum
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.mediaDataSource
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.sae.util.StableHash
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.serializer

/** 媒体源命令、目录查询与播放解析的统一入口。/ Unified source commands, catalog queries and playback resolution. */
object MediaLibraryController {
    private val indexState = MutableStateFlow<MediaIndexState>(MediaIndexState.Loading)
    private val _catalog = MutableStateFlow<MediaCatalogState>(MediaCatalogState.Loading)
    val catalog: StateFlow<MediaCatalogState> = _catalog.asStateFlow()

    private data class Publication(val state: MediaCatalogState, val current: MediaCatalog)
    private var publication by mutableStateOf(Publication(MediaCatalogState.Loading, MediaCatalog.Empty))
    val currentCatalog: MediaCatalog get() = publication.current
    val currentState: MediaCatalogState get() = publication.state

    private val initializationLock = Mutex()
    private val projectionLock = Mutex()
    private val cloudSyncLock = Mutex()

    /** 远端歌词缓存；key 用 sourceId+itemKey，null 表示这次查过但确实没有。 / Remote lyrics cache. */
    private const val MAX_CACHED_LYRICS = 32
    private val lyricsCache = linkedMapOf<Pair<String, Long>, String?>()
    private val lyricsLock = Mutex()
    private var runtimeScope: CoroutineScope? = null
    private var observation: Job? = null
    private var lastInput: CatalogInput? = null

    private data class Preferences(
        val loaded: Boolean,
        val error: String?,
        val hiddenSongs: List<SongBean>,
        val sort: SongSortEnum,
        val descending: Boolean,
        val excludeShortSongs: Boolean,
    )

    private data class CatalogInput(val indexed: IndexedMediaSnapshot, val preferences: Preferences)

    private fun preferences() = Preferences(
        libraryData.isLoaded,
        libraryData.loadError,
        libraryData.hiddenSongs,
        SongSortEnum.entries.getOrElse(SettingsController.SongSort) { SongSortEnum.SONG_NAME },
        SettingsController.EnableDescending,
        SettingsController.EnableExcludeSongsUnderOneMinute,
    )

    private fun publish(state: MediaCatalogState) {
        publication = Publication(state, (state as? MediaCatalogState.Ready)?.catalog ?: publication.current)
        _catalog.value = state
    }

    /** 同步发布初始目录，再观察已提交索引和用户偏好。/ Publishes the initial catalog, then observes committed data and preferences. */
    suspend fun initializeIndex(scope: CoroutineScope) = initializationLock.withLock {
        runtimeScope = scope
        if (indexState.value == MediaIndexState.Ready && observation?.isActive == true) return@withLock
        indexState.value = MediaIndexState.Loading
        projectionLock.withLock {
            lastInput = null
            publish(MediaCatalogState.Loading)
        }
        try {
            PlatformLog.d("MediaIndex", "initialize start")
            mediaEngine.initialize()
            PlatformLog.d("MediaIndex", "engine initialized")
            libraryData.ensureLoaded()
            PlatformLog.d("MediaIndex", "library data loaded")
            refreshCatalog()
            PlatformLog.d("MediaIndex", "catalog ready")
            indexState.value = MediaIndexState.Ready
            observation = scope.launch {
                combine(mediaEngine.snapshot, snapshotFlow { preferences() }) { _, _ -> Unit }
                    .collect { refreshCatalog() }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            indexState.value = MediaIndexState.Failed(error)
            publish(MediaCatalogState.Failed(error))
            throw error
        }
    }

    /** 同一个输入只投影一次；调用方不读数据库重建目录。/ Projects each input only once; callers never rebuild from the database. */
    suspend fun refreshCatalog() = withContext(Dispatchers.Default) {
        projectionLock.withLock {
            val input = CatalogInput(mediaEngine.snapshot.value, preferences())
            if (input == lastInput) return@withLock
            val (indexed, prefs) = input
            val state = when {
                !prefs.loaded -> MediaCatalogState.Loading
                prefs.error != null -> MediaCatalogState.Failed(IllegalStateException(prefs.error))
                else -> MediaCatalogState.Ready(MediaCatalog.build(
                    indexed.sources, indexed.items, prefs.hiddenSongs,
                    prefs.sort, prefs.descending, prefs.excludeShortSongs,
                ))
            }
            lastInput = input
            publish(state)
        }
    }

    fun retryLoad() {
        val scope = runtimeScope ?: return
        scope.launch {
            try {
                if (libraryData.loadError != null) libraryData.retryLoad()
                initializeIndex(scope)
                refreshCatalog()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                PlatformLog.e("MediaCatalog", "Unable to retry media catalog load", error)
            }
        }
    }

    private suspend fun indexFailure(): ScanResult.Failed? =
        (indexState.first { it != MediaIndexState.Loading } as? MediaIndexState.Failed)
            ?.let { ScanResult.Failed(ScanError.IndexWrite(it.cause)) }

    val PROVIDER_LOCAL: String = LOCAL_MEDIA_SOURCE_ID
    val PROVIDER_NAVIDROME: String = NAVIDROME_PROVIDER_TYPE
    val PROVIDER_STAR_MUSIC_CLOUD: String = StarMusicCloudProvider.TYPE
    val STATUS_SYNCING: String = DefaultMediaEngine.STATUS_SYNCING
    val STATUS_READY: String = DefaultMediaEngine.STATUS_READY
    val STATUS_ERROR: String = DefaultMediaEngine.STATUS_ERROR
    val sources get() = mediaEngine.sources
    val states get() = mediaEngine.states

    suspend fun addSource(source: MediaSource) {
        mediaEngine.addSource(source)
        refreshCatalog()
    }

    suspend fun testSource(source: MediaSource): ProviderResult<Unit> = mediaEngine.testSource(source)

    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        mediaEngine.setSourceEnabled(sourceId, enabled)
        refreshCatalog()
    }

    suspend fun removeSource(sourceId: String) {
        // 歌单与隐藏项保留原引用，来源删除不重写用户数据。/ Source removal does not rewrite playlist or hidden references.
        cloudLibrarySyncCache(sourceId).invalidate()
        mediaEngine.removeSource(sourceId)
        refreshCatalog()
    }

    fun indexedItem(ref: MediaItemRef) = mediaEngine.indexedItem(ref)

    suspend fun resolvePlayback(ref: MediaItemRef): ProviderResult<PlaybackSource> = mediaEngine.resolvePlayback(ref)

    suspend fun scan(sourceId: String, fullRescan: Boolean = false): ScanResult =
        commitAndProject { mediaEngine.scan(sourceId, fullRescan) }

    /**
     * 云曲库同步。默认强制刷新；后台自动同步显式传 force=false，在近期成功过时复用本地索引。
     * 本地索引是展示用的快照，启动后台同步和缓存命中都不会把它清空。
     */
    suspend fun syncStarMusicCloud(force: Boolean = true): ScanResult? = cloudSyncLock.withLock {
        indexFailure()?.let { return@withLock it }
        val user = StarMusicAuthRepository.user
        val server = StarMusicAuthRepository.sessionServerUrl
        val target = if (user != null && server != null) starMusicCloudSource(user.sub, server) else null
        val obsolete = obsoleteCloudSources(sources.value, target, PROVIDER_STAR_MUSIC_CLOUD)
        val obsoleteIds = obsolete.mapTo(mutableSetOf()) { it.id }
        // 混合队列只移除失效来源的条目：本地、Navidrome 与其他来源必须原样保留。
        for (ref in queueRefsToPrune(
            queue = PlayerManager.currentQueue.value,
            obsoleteSourceIds = obsoleteIds,
            providerType = PROVIDER_STAR_MUSIC_CLOUD,
            targetSourceId = target?.id,
        )) {
            PlayerManager.removePermanentlyDeleted(ref)
        }
        for (source in obsolete) {
            cloudLibrarySyncCache(source.id).invalidate()
            setSourceEnabled(source.id, false)
            try {
                removeSource(source.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                PlatformLog.e("CloudLibrary", "Unable to clear obsolete cloud index", error)
            }
        }
        if (target == null) return@withLock null
        if (sources.value.none { it.id == target.id && it.enabled }) addSource(target)
        val cache = cloudLibrarySyncCache(target.id)
        if (!force && cache.peek()?.isFresh(AppCache.registry.nowEpochMs()) == true) {
            return@withLock null
        }
        val result = scan(target.id)
        if (result is ScanResult.Committed) {
            cache.refresh(force = true) { AppCache.registry.nowEpochMs() }
        }
        result
    }

    private fun cloudLibrarySyncCache(targetId: String): CachedResource<Long> =
        AppCache.registry.resource(
            key = "cloud.library.synced.${StableHash.sha256Hex(targetId)}",
            serializer = Long.serializer(),
            policy = CachePolicy(freshForMs = CLOUD_LIBRARY_SYNC_FRESH_MS),
        )

    suspend fun importLocalPaths(paths: List<String>): ScanResult {
        indexFailure()?.let { return it }
        return try {
            importLocalSongs(mediaLibrary.readImportSongs(paths))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            ScanResult.Failed(ScanError.Provider(ProviderError(
                ProviderErrorCode.IO, error.message ?: "Unable to read selected media", cause = error,
            )))
        }
    }

    suspend fun importLocalSongs(songs: List<SongBean>): ScanResult = commitAndProject {
        mediaEngine.importLocalItems(songs.map { song ->
            song.toMediaItem(LOCAL_MEDIA_SOURCE_ID, mediaLibrary.parentPath(song.data))
        })
    }

    suspend fun scanAll(fullRescan: Boolean = false): BatchScanReport {
        val failure = indexFailure()
        if (failure != null) return BatchScanReport(sources.value.map { source ->
            SourceScanResult(source.id, if (source.enabled) failure else ScanResult.Rejected(ScanRejection.SOURCE_DISABLED))
        })
        return mediaEngine.scanAll(fullRescan).also { report ->
            if (report.results.any { it.result is ScanResult.Committed }) refreshCatalog()
        }
    }

    private suspend fun commitAndProject(commit: suspend () -> ScanResult): ScanResult {
        indexFailure()?.let { return it }
        return commit().also { if (it is ScanResult.Committed) refreshCatalog() }
    }

    fun hideSong(song: SongBean) = addHiddenSongs(listOf(song))

    fun unHideSong(song: SongBean) = libraryData.updateHiddenSongs(
        libraryData.hiddenSongs.filterNot { it.storageKey() == song.storageKey() },
    )

    fun addHiddenSongs(songs: Collection<SongBean>) {
        if (songs.isNotEmpty()) libraryData.updateHiddenSongs((libraryData.hiddenSongs + songs).distinctBy(SongBean::storageKey))
    }

    /** 只移出索引，不删文件、不删歌单引用。/ Removes indexed tracks without deleting files or playlist references. */
    suspend fun removeSongs(songs: Collection<SongBean>) {
        mediaEngine.removeIndexedItems(songs.map { it.libraryRef() })
        refreshCatalog()
    }

    /** 本地文件删除完成后提交索引；文件系统与索引不是同一事务。/ Removes the index entry after deleting the local file; the two stores are not transactional together. */
    /**
     * 跨源服务端搜索：只问声明了 SEARCH 的启用源，本地索引的命中仍由搜索页自己提供。
     * Server-side search over enabled sources that declare SEARCH; index hits stay in the search UI.
     */
    suspend fun searchProviders(query: String): List<com.zxhhyj.sae.data.media.MediaSearchHit> =
        mediaEngine.search(query)

    /**
     * 取一首歌的歌词：先看索引里的内嵌歌词，再问拥有它的源（云端 / Navidrome 同名 .lrc）。
     * 结果按条目缓存；失败或没有歌词都返回 null，界面保持「无歌词」而不是报错。
     * Lyrics for one song: embedded first, then the owning provider. Failures and empty results both
     * return null so the UI falls back to "no lyrics" instead of surfacing an error.
     */
    suspend fun lyricsFor(song: SongBean): String? {
        song.lyric?.takeIf { it.isNotBlank() }?.let { return it }
        val key = song.storageKey() to song.dateModified
        lyricsLock.withLock { if (lyricsCache.containsKey(key)) return lyricsCache[key] }
        val ref = MediaItemRef(song.sourceId ?: LOCAL_MEDIA_SOURCE_ID, song.data)
        val text = when (val result = mediaEngine.lyrics(ref)) {
            is ProviderResult.Success -> result.value?.takeIf { it.isNotBlank() }
            is ProviderResult.Failure -> return null
        }
        lyricsLock.withLock {
            lyricsCache[key] = text
            if (lyricsCache.size > MAX_CACHED_LYRICS) lyricsCache.remove(lyricsCache.keys.first())
        }
        return text
    }

    /** 这个条目所在的源是否支持删除（云端 / Navidrome 目前只有只读接口）。 */
    fun canDeleteFromSource(song: SongBean): Boolean {
        val sourceId = song.sourceId ?: LOCAL_MEDIA_SOURCE_ID
        if (sourceId == LOCAL_MEDIA_SOURCE_ID) return false
        return com.zxhhyj.sae.domain.model.media.MediaCapability.DELETE in mediaEngine.capabilities(sourceId)
    }

    /** 删除源上的一个条目；成功后同步移除索引，失败把结构化错误交还界面。 / Delete on the provider, then drop the index row. */
    suspend fun deleteFromSource(song: SongBean): ProviderResult<Unit> {
        val ref = song.libraryRef()
        return when (val result = mediaEngine.deleteItem(ref)) {
            is ProviderResult.Success -> {
                // 云端已删：只回收临时播放缓存、索引与播放队列。显式下载的本地副本保留，由「移除本地副本」单独处理。
                mediaDataSource.deleteCached(playbackCacheKey(ref.sourceId, ref.itemKey))
                removeSongs(listOf(song))
                withContext(Dispatchers.Main) { PlayerManager.removePermanentlyDeleted(ref) }
                result
            }

            is ProviderResult.Failure -> result
        }
    }

    suspend fun deleteLocalFile(song: SongBean): Boolean = withContext(Dispatchers.Default) {
        val ref = song.libraryRef()
        if (ref.sourceId != LOCAL_MEDIA_SOURCE_ID) return@withContext false
        if (!mediaLibrary.deleteFile(ref.itemKey)) return@withContext false
        finalizeLocalDelete(song, ref)
        true
    }

    // 本地文件删除后的索引与播放队列清理必须完成，不能因调用方取消留下悬空索引。
    // Index and playback-queue cleanup after local file deletion must finish even if the caller is cancelled.
    @Suppress("level:nonCancellableCleanup")
    private suspend fun finalizeLocalDelete(song: SongBean, ref: MediaItemRef) {
        withContext(NonCancellable) {
            removeSongs(listOf(song))
            withContext(Dispatchers.Main) { PlayerManager.removePermanentlyDeleted(ref) }
        }
    }
}

private fun SongBean.libraryRef() = MediaItemRef(sourceId ?: LOCAL_MEDIA_SOURCE_ID, data)

/** 启动后台同步的防重复窗口；手动刷新始终绕过。 */
private const val CLOUD_LIBRARY_SYNC_FRESH_MS: Long = 15L * 60 * 1000

/**
 * 切号时要移出播放队列的引用。
 *
 * 只挑失效来源（旧账号/旧服务器）的条目；同一个引用在队列里出现多次也只删一次。
 * Removing an account must not discard local or other-source queue entries.
 */
internal fun obsoleteCloudSources(
    sources: List<MediaSource>,
    target: MediaSource?,
    providerType: String,
): List<MediaSource> = sources.filter { it.providerType == providerType && it.id != target?.id }

internal fun queueRefsToPrune(
    queue: List<MediaItem>,
    obsoleteSourceIds: Set<String>,
    providerType: String? = null,
    targetSourceId: String? = null,
): List<MediaItemRef> =
    queue.asSequence()
        .map { it.ref }
        .filter { ref ->
            ref.sourceId in obsoleteSourceIds ||
                (providerType != null &&
                    ref.sourceId.startsWith("$providerType:") &&
                    ref.sourceId != targetSourceId)
        }
        .distinct()
        .toList()
