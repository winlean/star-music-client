package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.data.media.index.MediaIndex
import com.zxhhyj.sae.data.media.provider.MediaSourceProvider
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderRegistry
import com.zxhhyj.sae.domain.model.media.BatchScanReport
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanError
import com.zxhhyj.sae.domain.model.media.ScanRejection
import com.zxhhyj.sae.domain.model.media.ScanReport
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.media.SourceScanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * 默认媒体引擎：负责调度 provider、刷新索引并向外暴露统一状态。
 * Default engine: dispatches providers, refreshes the index and exposes unified state.
 */
class DefaultMediaEngine(
    private val index: MediaIndex,
    private val providers: MediaSourceProviderRegistry,
    private val sourceStore: MediaSourceStore,
    /** 首次初始化时补齐的来源（app 传入本地源）；引擎不假定任何来源必然存在。 */
    private val defaultSources: () -> List<MediaSource> = { emptyList() },
    /** 不可通过 removeSource 删除的来源 ID；app 传入本地源。 */
    private val protectedSourceIds: Set<String> = emptySet(),
    /** 刷新/导入时合并元数据（app 的标签回填策略）。 */
    private val mergeMetadata: (MediaItem, MediaItem?) -> MediaItem = { item, _ -> item },
    /** 旧索引条目过滤（app 的旧 blob URL 清理策略）；返回 false 表示丢弃。 */
    private val legacyItemFilter: (MediaItem) -> Boolean = { true },
    private val logger: EngineLogger = EngineLogger.None,
    /** 先于 Provider 解析的本地副本入口（例如显式下载）；仅 app 注入，kernel 不了解下载表。 */
    private val localPlaybackResolver: suspend (MediaItemRef) -> PlaybackSource? = { null },
) : MediaEngine {

    private val committed = MutableStateFlow(IndexedMediaSnapshot(sources = sourceStore.load().toList()))
    override val snapshot: StateFlow<IndexedMediaSnapshot> = committed.asStateFlow()
    override val sources: StateFlow<List<MediaSource>> = snapshot.select(IndexedMediaSnapshot::sources)

    private val _states = MutableStateFlow<Map<String, MediaSourceState>>(emptyMap())
    override val states: StateFlow<Map<String, MediaSourceState>> = _states.asStateFlow()

    private val scanningSources = MutableStateFlow<Set<String>>(emptySet())
    // 源配置改动与快照提交串行，浏览仍可并行。 / Serialize configuration changes with snapshot commits, not provider browsing.
    private val sourceChanges = Mutex()
    private val scanRevisions = mutableMapOf<String, Long>()
    private var nextScanRevision = 0L

    override suspend fun initialize() = sourceChanges.withLock {
        logger.d("MediaEngine", "initialize: start")
        index.initialize()
        logger.d("MediaEngine", "initialize: index ready")
        val current = committed.value.sources
        // 引擎不假定任何来源必然存在：默认来源只补齐缺失项，顺序保持在最前（兼容旧的本地优先）。
        val missingDefaults = defaultSources().filterNot { default -> current.any { it.id == default.id } }
        val sources = if (missingDefaults.isNotEmpty()) {
            (missingDefaults + current).also(sourceStore::save)
        } else {
            current
        }
        // 所有来源都加载索引；是否参与聚合由目录按 enabled 过滤。
        logger.d("MediaEngine", "initialize: loading sources ${sources.size}")
        val items = sources.associate { source ->
            val stored = index.listItems(source.id)
            val valid = stored.filter(legacyItemFilter)
            if (valid.size != stored.size) {
                index.replaceSourceSnapshot(source.id, valid)
            }
            source.id to valid
        }
        logger.d("MediaEngine", "initialize: sources loaded")
        committed.value = IndexedMediaSnapshot(sources, items)
    }

    override suspend fun addSource(source: MediaSource) = sourceChanges.withLock {
        require(providers.provider(source.providerType) != null) {
            "Unsupported media provider type: ${source.providerType}"
        }
        val current = committed.value
        val updated = current.sources.filterNot { it.id == source.id } + source
        if (updated == current.sources) return@withLock
        sourceStore.save(updated)
        if (current.sources.firstOrNull { it.id == source.id } != source) invalidateScan(source.id)
        // 动态恢复的来源（如账号绑定的云曲库）可能不在持久化的 source 列表里，
        // 但索引快照仍在本地；补回来源时一并恢复，缓存命中也可以立即展示。
        val restoredItems = if (source.id in current.items) {
            current.items
        } else {
            current.items + (source.id to index.listItems(source.id).filter(legacyItemFilter))
        }
        committed.value = current.copy(sources = updated, items = restoredItems)
    }

    override suspend fun testSource(source: MediaSource): ProviderResult<Unit> {
        val provider = providers.provider(source.providerType)
            ?: return ProviderResult.Failure(
                ProviderError(
                    ProviderErrorCode.UNSUPPORTED,
                    "Provider type is not registered: ${source.providerType}",
                )
            )
        return provider.test(source)
    }

    override suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) = sourceChanges.withLock {
        val current = committed.value
        val updated = current.sources.map { source ->
            if (source.id == sourceId && source.enabled != enabled) source.copy(enabled = enabled) else source
        }
        if (updated == current.sources) return@withLock
        sourceStore.save(updated)
        invalidateScan(sourceId)
        committed.value = current.copy(sources = updated)
    }

    override suspend fun removeSource(sourceId: String) = sourceChanges.withLock {
        if (sourceId in protectedSourceIds) return@withLock
        val current = committed.value
        if (current.sources.none { it.id == sourceId }) return@withLock
        index.clearSource(sourceId)
        val updated = current.sources.filterNot { it.id == sourceId }
        committed.value = IndexedMediaSnapshot(updated, current.items - sourceId)
        scanRevisions.remove(sourceId)
        _states.update { it - sourceId }
        sourceStore.save(updated)
    }

    override suspend fun scan(sourceId: String, fullRescan: Boolean): ScanResult =
        withSourceScan(sourceId) { scanReserved(sourceId, fullRescan) }

    override suspend fun scanAll(fullRescan: Boolean): BatchScanReport {
        currentCoroutineContext().ensureActive()
        val configured = committed.value.sources
        val pending = reserveScans(configured.filter { it.enabled }.map { it.id }.toSet()).toMutableSet()
        return try {
            withContext(Dispatchers.Default) {
                BatchScanReport(configured.map { source ->
                    currentCoroutineContext().ensureActive()
                    val result = when {
                        !source.enabled -> ScanResult.Rejected(ScanRejection.SOURCE_DISABLED)
                        source.id !in pending -> ScanResult.Busy
                        else -> {
                            val result = scanReserved(source.id, fullRescan)
                            pending.remove(source.id)
                            scanningSources.update { it - source.id }
                            result
                        }
                    }
                    SourceScanResult(source.id, result)
                })
            }
        } finally {
            scanningSources.update { it - pending }
        }
    }

    override suspend fun importLocalItems(items: List<MediaItem>): ScanResult {
        currentCoroutineContext().ensureActive()
        val provided = items.toList()
        if (provided.isEmpty()) return ScanResult.Rejected(ScanRejection.NO_ITEMS)
        // 通用增量导入：所有条目必须属于同一个已注册来源，且都是音频；引擎不假定来源是本地库。
        val sourceId = provided.map { it.ref.sourceId }.distinct().singleOrNull()
            ?: return ScanResult.Rejected(ScanRejection.INVALID_ITEMS)
        if (provided.any { it.kind != MediaItemKind.AUDIO }) {
            return ScanResult.Rejected(ScanRejection.INVALID_ITEMS)
        }
        return withSourceScan(sourceId) {
            sourceChanges.withLock {
                val source = committed.value.sources.firstOrNull { it.id == sourceId }
                    ?: return@withLock ScanResult.Rejected(ScanRejection.SOURCE_NOT_FOUND)
                if (!source.enabled) return@withLock ScanResult.Rejected(ScanRejection.SOURCE_DISABLED)
                val snapshot: List<MediaItem>
                val importedCount: Int
                try {
                    val byKey = index.listItems(source.id).associateBy { it.ref.itemKey }.toMutableMap()
                    val imported = provided.associateBy { it.ref.itemKey }.values.map { item ->
                        mergeMetadata(item, byKey[item.ref.itemKey])
                    }
                    imported.forEach { byKey[it.ref.itemKey] = it }
                    snapshot = byKey.values.toList()
                    importedCount = imported.size
                    currentCoroutineContext().ensureActive()
                    index.upsertItems(imported)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    return@withLock ScanResult.Failed(indexError(source.id, e))
                }
                publishItems(source.id, snapshot)
                ScanResult.Committed(ScanReport(source.id, importedCount))
            }
        }
    }

    override fun indexedItem(ref: MediaItemRef): MediaItem? =
        committed.value.items[ref.sourceId]?.firstOrNull { it.ref == ref }

    override suspend fun updateIndexedItem(ref: MediaItemRef, transform: (MediaItem) -> MediaItem): MediaItem? =
        sourceChanges.withLock {
            val items = committed.value.items[ref.sourceId] ?: return@withLock null
            val position = items.indexOfFirst { it.ref == ref }
            if (position < 0) return@withLock null
            val current = items[position]
            val updated = transform(current)
            require(updated.ref == ref) { "An indexed item update cannot change its reference" }
            if (updated == current) return@withLock null
            val nextItems = items.toMutableList().apply { set(position, updated) }
            currentCoroutineContext().ensureActive()
            index.upsertItem(updated)
            invalidateScan(ref.sourceId)
            publishItems(ref.sourceId, nextItems)
            updated
        }

    override suspend fun removeIndexedItems(refs: Collection<MediaItemRef>) {
        val removals = refs.toSet().groupBy { it.sourceId }
        if (removals.isEmpty()) return
        sourceChanges.withLock {
            val current = committed.value
            val affectedSources = current.sources.map { it.id }.filter { it in removals }
            val remaining = mutableMapOf<String, List<MediaItem>>()
            val indexedRemovals = mutableListOf<MediaItemRef>()
            for (sourceId in affectedSources) {
                val sourceRemovals = removals.getValue(sourceId).toHashSet()
                val items = current.items[sourceId].orEmpty()
                val kept = items.filterNot { item ->
                    if (item.ref in sourceRemovals) {
                        indexedRemovals.add(item.ref)
                        true
                    } else {
                        false
                    }
                }
                if (kept.size != items.size) remaining[sourceId] = kept
            }
            currentCoroutineContext().ensureActive()
            if (indexedRemovals.isNotEmpty()) index.deleteItems(indexedRemovals)
            // 正在浏览的旧结果可能包含被删除但尚未索引的文件。 / An in-flight scan may still contain a deleted file that had not yet been indexed.
            affectedSources.forEach(::invalidateScan)
            if (remaining.isNotEmpty()) committed.value = current.copy(items = current.items + remaining)
        }
    }

    private fun invalidateScan(sourceId: String) {
        scanRevisions[sourceId] = ++nextScanRevision
    }

    private fun scanRevision(sourceId: String): Long = scanRevisions[sourceId] ?: 0L

    private fun publishItems(sourceId: String, items: List<MediaItem>) {
        val current = committed.value
        committed.value = current.copy(items = current.items + (sourceId to items))
    }

    private fun reserveScans(sourceIds: Set<String>): Set<String> =
        sourceIds - scanningSources.getAndUpdate { it + sourceIds }

    private suspend fun withSourceScan(sourceId: String, block: suspend () -> ScanResult): ScanResult {
        currentCoroutineContext().ensureActive()
        if (reserveScans(setOf(sourceId)).isEmpty()) return ScanResult.Busy
        return try {
            withContext(Dispatchers.Default) { block() }
        } finally {
            scanningSources.update { it - sourceId }
        }
    }

    private data class ActiveScan(
        val source: MediaSource,
        val provider: MediaSourceProvider,
        val revision: Long,
        val previousState: MediaSourceState?,
        val syncingState: MediaSourceState,
        val previousItems: Map<String, MediaItem>,
        val fullRescan: Boolean,
    )

    private suspend fun scanReserved(sourceId: String, fullRescan: Boolean = false): ScanResult {
        val scan = sourceChanges.withLock {
            currentCoroutineContext().ensureActive()
            val source = committed.value.sources.firstOrNull { it.id == sourceId }
                ?: return ScanResult.Rejected(ScanRejection.SOURCE_NOT_FOUND)
            if (!source.enabled) return ScanResult.Rejected(ScanRejection.SOURCE_DISABLED)
            val provider = providers.provider(source.providerType)?.takeIf { MediaCapability.BROWSE in it.capabilities }
                ?: return ScanResult.Rejected(ScanRejection.PROVIDER_UNAVAILABLE)
            val previousState = _states.value[sourceId]
            val previousItems = if (fullRescan) {
                emptyMap()
            } else {
                committed.value.items[sourceId].orEmpty().associateBy { it.ref.itemKey }
            }
            val syncingState = MediaSourceState(
                sourceId = sourceId,
                status = STATUS_SYNCING,
                lastSyncAtEpochMs = previousState?.lastSyncAtEpochMs ?: 0L,
            )
            setState(syncingState)
            ActiveScan(source, provider, scanRevision(sourceId), previousState, syncingState, previousItems, fullRescan)
        }
        try {
            val collected = linkedMapOf<String, MediaItem>()
            val failure = collectScan(scan, collected)
            return sourceChanges.withLock {
                currentCoroutineContext().ensureActive()
                val current = committed.value.sources.firstOrNull { it.id == sourceId }
                val rejection = when {
                    current == null -> ScanRejection.SOURCE_NOT_FOUND
                    !current.enabled -> ScanRejection.SOURCE_DISABLED
                    scanRevision(sourceId) != scan.revision -> ScanRejection.SOURCE_CHANGED
                    else -> null
                }
                when {
                    rejection != null -> ScanResult.Rejected(rejection)
                    failure != null -> failScan(scan, ScanError.Provider(failure))
                    else -> commitScan(scan, collected.values)
                }
            }
        } finally {
            // 取消或拒绝只撤回自己发布的进行中状态。 / Cancellation or rejection only rolls back this scan's in-progress state.
            _states.update { states ->
                when {
                    states[sourceId] !== scan.syncingState -> states
                    scan.previousState != null -> states + (sourceId to scan.previousState)
                    else -> states - sourceId
                }
            }
        }
    }

    private suspend fun collectScan(scan: ActiveScan, output: MutableMap<String, MediaItem>): ProviderError? =
        try {
            when (
                val result = collect(
                    source = scan.source,
                    provider = scan.provider,
                    parentKey = null,
                    output = output,
                    visited = mutableSetOf(),
                    previousItems = scan.previousItems,
                    fullRescan = scan.fullRescan,
                )
            ) {
                is ProviderResult.Failure -> {
                    (result.error.cause as? CancellationException)?.let { throw it }
                    result.error
                }
                is ProviderResult.Success -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e("MediaEngine", "provider scan failed: ${scan.source.id}", e)
            ProviderError(ProviderErrorCode.UNKNOWN, e.message ?: "Media provider scan failed", cause = e)
        }

    @OptIn(ExperimentalTime::class)
    private suspend fun commitScan(scan: ActiveScan, collected: Collection<MediaItem>): ScanResult {
        val sourceId = scan.source.id
        val merged = try {
            // 保留缓存阶段回填的标签、封面和歌词。 / Keep metadata backfilled by the cache.
            val previousItems = index.listItems(sourceId).associateBy { it.ref.itemKey }
            val merged = collected.map { mergeMetadata(it, previousItems[it.ref.itemKey]) }
            currentCoroutineContext().ensureActive()
            index.replaceSourceSnapshot(sourceId, merged)
            merged
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            return failScan(scan, indexError(sourceId, e))
        }
        publishItems(sourceId, merged)
        setState(scan.syncingState.copy(status = STATUS_READY, lastSyncAtEpochMs = Clock.System.now().toEpochMilliseconds()))
        return ScanResult.Committed(ScanReport(sourceId, merged.size))
    }

    private fun failScan(scan: ActiveScan, error: ScanError): ScanResult.Failed {
        setState(scan.syncingState.copy(
            status = STATUS_ERROR,
            errorCode = when (error) {
                is ScanError.Provider -> error.error.code.name
                is ScanError.IndexWrite -> "INDEX_WRITE"
            },
            errorMessage = error.message,
        ))
        return ScanResult.Failed(error)
    }

    private fun indexError(sourceId: String, cause: Exception): ScanError.IndexWrite {
        logger.e("MediaEngine", "index write failed: $sourceId", cause)
        return ScanError.IndexWrite(cause)
    }

    private suspend fun collect(
        source: MediaSource,
        provider: MediaSourceProvider,
        parentKey: String?,
        output: MutableMap<String, MediaItem>,
        visited: MutableSet<String?>,
        previousItems: Map<String, MediaItem>,
        fullRescan: Boolean,
    ): ProviderResult<Unit> {
        if (!visited.add(parentKey)) return ProviderResult.Success(Unit)

        // 先串行拉取根目录（本地/云端等无目录源零并发开销）。
        val rootFolders = when (
            val root = browseFolder(source, provider, parentKey, previousItems, fullRescan)
        ) {
            is ProviderResult.Failure -> return root
            is ProviderResult.Success -> {
                for (item in root.value.audioItems) output[item.ref.itemKey] = item
                root.value.folderKeys.filter { visited.add(it) }
            }
        }
        if (rootFolders.isEmpty()) return ProviderResult.Success(Unit)

        // 存在子目录时（如 Navidrome 艺人/专辑树）使用受限并发 BFS 抓取。
        val channel = Channel<String>(Channel.UNLIMITED)
        val stateLock = Mutex()
        var inFlight = rootFolders.size
        var firstFailure: ProviderError? = null
        rootFolders.forEach { channel.trySend(it) }

        coroutineScope {
            val workerCount = FOLDER_BROWSE_PARALLELISM
            repeat(workerCount) {
                launch {
                    for (folderKey in channel) {
                        currentCoroutineContext().ensureActive()
                        val aborted = stateLock.withLock { firstFailure != null }
                        if (aborted) break
                        val result = browseFolder(
                            source = source,
                            provider = provider,
                            parentKey = folderKey,
                            previousItems = previousItems,
                            fullRescan = fullRescan,
                            isAborted = { stateLock.withLock { firstFailure != null } },
                        )
                        stateLock.withLock {
                            when (result) {
                                is ProviderResult.Failure -> {
                                    if (firstFailure == null) firstFailure = result.error
                                    inFlight--
                                    channel.close()
                                }
                                is ProviderResult.Success -> {
                                    if (firstFailure == null) {
                                        for (item in result.value.audioItems) {
                                            output[item.ref.itemKey] = item
                                        }
                                        for (childKey in result.value.folderKeys) {
                                            if (visited.add(childKey)) {
                                                inFlight++
                                                channel.trySend(childKey)
                                            }
                                        }
                                    }
                                    inFlight--
                                    if (inFlight == 0 || firstFailure != null) {
                                        channel.close()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return firstFailure?.let { ProviderResult.Failure(it) } ?: ProviderResult.Success(Unit)
    }

    private data class FolderBrowseResult(
        val audioItems: List<MediaItem>,
        val folderKeys: List<String>,
    )

    private suspend fun browseFolder(
        source: MediaSource,
        provider: MediaSourceProvider,
        parentKey: String?,
        previousItems: Map<String, MediaItem>,
        fullRescan: Boolean,
        isAborted: suspend () -> Boolean = { false },
    ): ProviderResult<FolderBrowseResult> {
        val audioItems = mutableListOf<MediaItem>()
        val folderKeys = mutableListOf<String>()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        do {
            currentCoroutineContext().ensureActive()
            if (isAborted()) return ProviderResult.Success(FolderBrowseResult(emptyList(), emptyList()))
            if (cursor != null && !cursors.add(cursor)) {
                return ProviderResult.Failure(ProviderError(ProviderErrorCode.IO, "Media provider repeated a page cursor"))
            }
            when (val pageResult = provider.browse(source, parentKey, cursor, previousItems, fullRescan)) {
                is ProviderResult.Failure -> return pageResult
                is ProviderResult.Success -> {
                    for (item in pageResult.value.items) {
                        currentCoroutineContext().ensureActive()
                        if (item.ref.sourceId != source.id) {
                            return ProviderResult.Failure(ProviderError(ProviderErrorCode.IO, "Media provider returned an item for another source"))
                        }
                        when (item.kind) {
                            MediaItemKind.AUDIO -> audioItems += item
                            MediaItemKind.FOLDER -> folderKeys += item.ref.itemKey
                            MediaItemKind.OTHER -> Unit
                        }
                    }
                    cursor = pageResult.value.nextCursor
                }
            }
        } while (cursor != null)
        return ProviderResult.Success(FolderBrowseResult(audioItems, folderKeys))
    }

    override suspend fun resolvePlayback(ref: MediaItemRef): ProviderResult<PlaybackSource> {
        localPlaybackResolver(ref)?.let { return ProviderResult.Success(it) }
        val source = committed.value.sources.firstOrNull { it.id == ref.sourceId && it.enabled }
            ?: return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.NOT_FOUND, "Media source not available: ${ref.sourceId}")
            )
        val provider = providers.provider(source.providerType)
            ?: return ProviderResult.Failure(
                ProviderError(
                    ProviderErrorCode.UNSUPPORTED,
                    "Provider type is not registered: ${source.providerType}",
                )
            )
        return provider.resolvePlayback(source, ref)
    }

    override suspend fun search(query: String, limitPerSource: Int): List<MediaSearchHit> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()
        return committed.value.sources
            .filter { it.enabled }
            .mapNotNull { source ->
                val provider = providers.provider(source.providerType) ?: return@mapNotNull null
                if (MediaCapability.SEARCH !in provider.capabilities) return@mapNotNull null
                when (val page = provider.search(source, keyword)) {
                    is ProviderResult.Success -> MediaSearchHit(
                        source = source,
                        items = page.value.items
                            .filter { it.ref.sourceId == source.id && it.kind == MediaItemKind.AUDIO }
                            .take(limitPerSource),
                    )

                    is ProviderResult.Failure -> MediaSearchHit(source = source, error = page.error)
                }
            }
    }

    override suspend fun lyrics(ref: MediaItemRef): ProviderResult<String?> {
        val source = committed.value.sources.firstOrNull { it.id == ref.sourceId }
            ?: return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.NOT_FOUND, "Media source not available: ${ref.sourceId}")
            )
        val provider = providers.provider(source.providerType)
            ?: return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.UNSUPPORTED, "Provider type is not registered: ${source.providerType}")
            )
        if (MediaCapability.LYRICS !in provider.capabilities) {
            return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.UNSUPPORTED, "lyrics are not supported by ${source.providerType}")
            )
        }
        return provider.lyrics(source, ref)
    }

    override suspend fun deleteItem(ref: MediaItemRef): ProviderResult<Unit> {
        val source = committed.value.sources.firstOrNull { it.id == ref.sourceId }
            ?: return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.NOT_FOUND, "Media source not available: ${ref.sourceId}")
            )
        val provider = providers.provider(source.providerType)
            ?: return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.UNSUPPORTED, "Provider type is not registered: ${source.providerType}")
            )
        if (MediaCapability.DELETE !in provider.capabilities) {
            return ProviderResult.Failure(
                ProviderError(ProviderErrorCode.UNSUPPORTED, "delete is not supported by ${source.providerType}")
            )
        }
        return provider.delete(source, ref)
    }

    override fun capabilities(sourceId: String): Set<MediaCapability> {
        val source = committed.value.sources.firstOrNull { it.id == sourceId } ?: return emptySet()
        return providers.provider(source.providerType)?.capabilities ?: emptySet()
    }

    override suspend fun close() {
        index.close()
    }

    private fun setState(state: MediaSourceState) {
        _states.update { it + (state.sourceId to state) }
    }

    companion object {
        const val STATUS_SYNCING: String = "SYNCING"
        const val STATUS_READY: String = "READY"
        const val STATUS_ERROR: String = "ERROR"
        private const val FOLDER_BROWSE_PARALLELISM: Int = 6
    }
}

/** 兼容视图，无独立状态、作用域或发布时序。 / Compatibility view with no state, scope or publication timing of its own. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private fun <T, R> StateFlow<T>.select(transform: (T) -> R): StateFlow<R> {
    val upstream = this
    return object : StateFlow<R> {
        override val value: R get() = transform(upstream.value)
        override val replayCache: List<R> get() = listOf(value)

        override suspend fun collect(collector: FlowCollector<R>): Nothing {
            upstream.map(transform).distinctUntilChanged().collect(collector)
            error("StateFlow unexpectedly completed")
        }
    }
}
