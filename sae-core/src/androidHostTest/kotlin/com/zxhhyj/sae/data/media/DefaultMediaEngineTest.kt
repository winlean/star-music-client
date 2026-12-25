package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.data.media.index.MediaIndex
import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.MediaSourceProvider
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderRegistry
import com.zxhhyj.sae.domain.model.media.AudioMetadata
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
import com.zxhhyj.sae.domain.model.media.ScanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DefaultMediaEngineTest {
    private val localSource = MediaSource(id = "local", providerType = "local", displayName = "Local")

    private class FakeProvider(
        private val browsePage: suspend (MediaSource, String?) -> ProviderResult<MediaPage> = { source, cursor ->
            when (cursor) {
                null -> page(track(source, "one"), nextCursor = "page-2")
                "page-2" -> page(track(source, "two"))
                else -> error("Unexpected cursor: $cursor")
            }
        },
    ) : MediaSourceProvider {
        override val type: String = "fake"
        override val displayName: String = "Fake"
        override val capabilities: Set<MediaCapability> = setOf(
            MediaCapability.BROWSE,
            MediaCapability.PLAY,
        )

        override suspend fun test(source: MediaSource): ProviderResult<Unit> =
            ProviderResult.Success(Unit)

        override suspend fun browse(
            source: MediaSource,
            parentKey: String?,
            cursor: String?,
        ): ProviderResult<MediaPage> = browsePage(source, cursor)

        override suspend fun resolvePlayback(
            source: MediaSource,
            ref: MediaItemRef,
        ): ProviderResult<PlaybackSource> = ProviderResult.Success(
            PlaybackSource(uri = "https://example.test/${ref.itemKey}")
        )
    }

    private class FakeFactory(
        private val provider: MediaSourceProvider = FakeProvider(),
    ) : MediaSourceProviderFactory {
        override val type: String = provider.type
        override val displayName: String = provider.displayName
        override val descriptor = MediaSourceDescriptor(
            type = provider.type,
            displayName = provider.displayName,
            capabilities = provider.capabilities,
        )
        override fun create(): MediaSourceProvider = provider
    }

    private class FakeIndex(
        initialItems: List<MediaItem> = emptyList(),
        private val writeFailure: IOException? = null,
    ) : MediaIndex {
        private val snapshots = ConcurrentHashMap(initialItems.groupBy { it.ref.sourceId })
        private val states = ConcurrentHashMap<String, MediaSourceState>()
        val replacements = ConcurrentLinkedQueue<Pair<String, List<MediaItem>>>()

        override suspend fun initialize() = Unit

        override suspend fun replaceSourceSnapshot(sourceId: String, items: List<MediaItem>) {
            val snapshot = items.toList()
            replacements.add(sourceId to snapshot)
            writeFailure?.let { throw it }
            snapshots[sourceId] = snapshot
        }

        override suspend fun upsertItem(item: MediaItem) = upsertItems(listOf(item))

        override suspend fun upsertItems(items: List<MediaItem>) {
            writeFailure?.let { throw it }
            items.groupBy { it.ref.sourceId }.forEach { (sourceId, additions) ->
                snapshots.compute(sourceId) { _, previous ->
                    (previous.orEmpty() + additions).associateBy { it.ref.itemKey }.values.toList()
                }
            }
        }

        override suspend fun listItems(sourceId: String?): List<MediaItem> =
            if (sourceId == null) snapshots.values.flatten() else snapshots[sourceId].orEmpty()

        override suspend fun countItems(sourceId: String?): Long = listItems(sourceId).size.toLong()

        override suspend fun deleteItem(sourceId: String, itemKey: String) =
            deleteItems(listOf(MediaItemRef(sourceId, itemKey)))

        override suspend fun deleteItems(refs: Collection<MediaItemRef>) {
            writeFailure?.let { throw it }
            refs.groupBy { it.sourceId }.forEach { (sourceId, removed) ->
                snapshots.computeIfPresent(sourceId) { _, previous -> previous.filterNot { it.ref in removed } }
            }
        }

        override suspend fun clearSource(sourceId: String) {
            snapshots.remove(sourceId)
            states.remove(sourceId)
        }

        override suspend fun upsertSourceState(state: MediaSourceState) {
            states[state.sourceId] = state
        }

        override suspend fun sourceState(sourceId: String): MediaSourceState? = states[sourceId]

        override suspend fun close() = Unit
    }

    private class InMemoryStore(initial: List<MediaSource>) : MediaSourceStore {
        private var sources: List<MediaSource> = initial
        override fun load(): List<MediaSource> = sources
        override fun save(sources: List<MediaSource>) {
            this.sources = sources
        }
    }

    private suspend fun withFakeEngine(
        sources: List<MediaSource>,
        provider: MediaSourceProvider,
        index: FakeIndex,
        test: suspend (DefaultMediaEngine) -> Unit,
    ) {
        val engine = DefaultMediaEngine(
            index = index,
            providers = MediaSourceProviderRegistry(listOf(FakeFactory(provider))),
            sourceStore = InMemoryStore(listOf(localSource.copy(enabled = false)) + sources),
        )
        try {
            engine.initialize()
            test(engine)
        } finally {
            engine.close()
        }
    }

    @Test
    fun emptyScanCommitsAndClearsOnlyItsSource() = runBlocking {
        val source = source("empty")
        val otherSource = source("other")
        val otherItems = listOf(track(otherSource, "untouched"))
        val index = FakeIndex(listOf(track(source, "old")) + otherItems)
        val provider = FakeProvider { _, _ -> page() }

        withFakeEngine(listOf(source, otherSource), provider, index) { engine ->
            val result = assertIs<ScanResult.Committed>(engine.scan(source.id))
            assertEquals(source.id, result.report.sourceId)
            assertEquals(0, result.report.itemCount)
            assertEquals(listOf(source.id to emptyList<MediaItem>()), index.replacements.toList())
            assertSnapshot(engine, source, emptyList())
            assertSnapshot(engine, otherSource, otherItems)
        }
    }

    @Test
    fun providerFailureAfterFirstPageDiscardsPartialResultsAndKeepsPreviousSnapshot() = runBlocking {
        val source = source("interrupted")
        val previous = listOf(track(source, "old"))
        val index = FakeIndex(previous)
        val providerError = ProviderError(ProviderErrorCode.NETWORK, "Second page failed")
        val provider = FakeProvider { scanned, cursor ->
            when (cursor) {
                null -> page(track(scanned, "partial"), nextCursor = "page-2")
                "page-2" -> ProviderResult.Failure(providerError)
                else -> error("Unexpected cursor: $cursor")
            }
        }

        withFakeEngine(listOf(source), provider, index) { engine ->
            val result = assertIs<ScanResult.Failed>(engine.scan(source.id))
            assertEquals(providerError, assertIs<ScanError.Provider>(result.error).error)
            assertTrue(index.replacements.isEmpty())
            assertSnapshot(engine, source, previous)
        }
    }

    @Test
    fun indexWriteFailureDoesNotPublishTheCandidateSnapshot() = runBlocking {
        val source = source("write-failure")
        val previous = listOf(track(source, "old"))
        val candidate = track(source, "new")
        val writeFailure = IOException("Snapshot write failed")
        val index = FakeIndex(previous, writeFailure = writeFailure)
        val provider = FakeProvider { _, _ -> page(candidate) }

        withFakeEngine(listOf(source), provider, index) { engine ->
            val result = assertIs<ScanResult.Failed>(engine.scan(source.id))
            assertSame(writeFailure, assertIs<ScanError.IndexWrite>(result.error).cause)
            assertEquals(listOf(source.id to listOf(candidate)), index.replacements.toList())
            assertSnapshot(engine, source, previous)
        }
    }

    @Test
    fun scanPropagatesProviderCancellationAndRestoresReadyState() = runBlocking {
        val source = source("cancelled")
        val previous = listOf(track(source, "old"))
        val cancelled = CancellationException("Provider scan cancelled")
        val interrupt = AtomicBoolean(false)
        val index = FakeIndex()
        val provider = FakeProvider { scanned, cursor ->
            if (!interrupt.get()) {
                page(previous.single())
            } else {
                when (cursor) {
                    null -> page(track(scanned, "partial"), nextCursor = "cancel")
                    "cancel" -> throw cancelled
                    else -> error("Unexpected cursor: $cursor")
                }
            }
        }

        withFakeEngine(listOf(source), provider, index) { engine ->
            assertIs<ScanResult.Committed>(engine.scan(source.id))
            val previousState = engine.states.value[source.id]
            assertEquals(DefaultMediaEngine.STATUS_READY, previousState?.status)
            interrupt.set(true)

            val thrown = assertFailsWith<CancellationException> { engine.scan(source.id) }

            assertEquals(cancelled.message, thrown.message)
            assertEquals(previousState, engine.states.value[source.id])
            assertEquals(listOf(source.id to previous), index.replacements.toList())
            assertSnapshot(engine, source, previous)
            interrupt.set(false)
            assertIs<ScanResult.Committed>(engine.scan(source.id))
        }
    }

    @Test
    fun cancellingFirstScanRemovesSyncingState() = runBlocking {
        withTimeout(5_000) {
            val source = source("first-cancelled")
            val started = CompletableDeferred<Unit>()
            val index = FakeIndex()
            val provider = FakeProvider { _, _ ->
                started.complete(Unit)
                awaitCancellation()
            }

            withFakeEngine(listOf(source), provider, index) { engine ->
                val scan = async { engine.scan(source.id) }
                started.await()
                assertEquals(DefaultMediaEngine.STATUS_SYNCING, engine.states.value[source.id]?.status)
                scan.cancelAndJoin()

                assertFailsWith<CancellationException> { scan.await() }
                assertNull(engine.states.value[source.id])
                assertTrue(index.replacements.isEmpty())
                assertSnapshot(engine, source, emptyList())
            }
        }
    }

    @Test
    fun concurrentScanOfSameSourceReturnsBusyWithoutChangingActiveScan() = runBlocking {
        withTimeout(5_000) {
            val source = source("busy")
            val previous = listOf(track(source, "old"))
            val candidate = track(source, "new")
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val browseCalls = AtomicInteger()
            val index = FakeIndex(previous)
            val provider = FakeProvider { _, _ ->
                browseCalls.incrementAndGet()
                started.complete(Unit)
                release.await()
                page(candidate)
            }

            withFakeEngine(listOf(source), provider, index) { engine ->
                val activeScan = async { engine.scan(source.id) }
                started.await()
                val activeState = engine.states.value[source.id]

                assertIs<ScanResult.Busy>(engine.scan(source.id))
                assertEquals(1, browseCalls.get())
                assertEquals(DefaultMediaEngine.STATUS_SYNCING, activeState?.status)
                assertEquals(activeState, engine.states.value[source.id])
                assertTrue(index.replacements.isEmpty())
                assertSnapshot(engine, source, previous)

                release.complete(Unit)
                val committed = assertIs<ScanResult.Committed>(activeScan.await())
                assertEquals(1, committed.report.itemCount)
                assertSnapshot(engine, source, listOf(candidate))
            }
        }
    }

    @Test
    fun scanRejectsIneligibleSourcesWithoutBrowsingOrWriting() = runBlocking {
        val disabled = source("disabled").copy(enabled = false)
        val unsupported = source("unsupported").copy(providerType = "not-installed")
        val index = FakeIndex()
        val provider = FakeProvider { source, _ -> error("Unexpected browse for ${source.id}") }

        withFakeEngine(listOf(disabled, unsupported), provider, index) { engine ->
            val missingResult = assertIs<ScanResult.Rejected>(engine.scan("missing"))
            assertEquals(ScanRejection.SOURCE_NOT_FOUND, missingResult.reason)
            val disabledResult = assertIs<ScanResult.Rejected>(engine.scan(disabled.id))
            assertEquals(ScanRejection.SOURCE_DISABLED, disabledResult.reason)
            val unsupportedResult = assertIs<ScanResult.Rejected>(engine.scan(unsupported.id))
            assertEquals(ScanRejection.PROVIDER_UNAVAILABLE, unsupportedResult.reason)
            assertTrue(index.replacements.isEmpty())
        }
    }

    @Test
    fun scanAllReportsEverySourceAndContinuesAfterFailure() = runBlocking {
        val failed = source("failed")
        val committed = source("committed")
        val disabled = source("disabled").copy(enabled = false)
        val candidate = track(committed, "new")
        val previousDisabled = listOf(track(disabled, "old"))
        val index = FakeIndex(previousDisabled)
        val providerError = ProviderError(ProviderErrorCode.NETWORK, "Source is unreachable")
        val browsed = ConcurrentLinkedQueue<String>()
        val provider = FakeProvider { source, _ ->
            browsed.add(source.id)
            when (source.id) {
                failed.id -> ProviderResult.Failure(providerError)
                committed.id -> page(candidate)
                else -> error("Unexpected browse for ${source.id}")
            }
        }

        withFakeEngine(listOf(failed, committed, disabled), provider, index) { engine ->
            val results = engine.scanAll().results
            assertEquals(listOf(localSource.id, failed.id, committed.id, disabled.id), results.map { it.sourceId })
            val resultsBySource = results.associate { it.sourceId to it.result }
            val failedResult = assertIs<ScanResult.Failed>(resultsBySource[failed.id])
            assertEquals(providerError, assertIs<ScanError.Provider>(failedResult.error).error)
            val committedResult = assertIs<ScanResult.Committed>(resultsBySource[committed.id])
            assertEquals(committed.id, committedResult.report.sourceId)
            assertEquals(1, committedResult.report.itemCount)
            for (source in listOf(localSource, disabled)) {
                val rejected = assertIs<ScanResult.Rejected>(resultsBySource[source.id])
                assertEquals(ScanRejection.SOURCE_DISABLED, rejected.reason)
            }
            assertEquals(listOf(failed.id, committed.id), browsed.toList())
            assertSnapshot(engine, committed, listOf(candidate))
            assertSnapshot(engine, disabled, previousDisabled)
        }
    }

    @Test
    fun incrementalImportKeepsUnselectedItemsAndDoesNotScan() = runBlocking {
        val remote = source("remote")
        val original = track(localSource, "old")
        val selected = track(localSource, "selected")
        val untouched = track(remote, "remote-track")
        val index = FakeIndex(listOf(original, untouched))
        val engine = DefaultMediaEngine(
            index = index,
            providers = MediaSourceProviderRegistry(listOf(FakeFactory(FakeProvider { _, _ ->
                error("Import must not browse any provider")
            }))),
            sourceStore = InMemoryStore(listOf(localSource, remote)),
        )
        try {
            engine.initialize()
            val result = assertIs<ScanResult.Committed>(engine.importLocalItems(listOf(selected, selected)))
            assertEquals(1, result.report.itemCount)
            assertTrue(index.replacements.isEmpty())
            assertSnapshot(engine, localSource, listOf(original, selected))
            assertSnapshot(engine, remote, listOf(untouched))
        } finally {
            engine.close()
        }
    }

    @Test
    fun changesReachCanonicalSnapshotAndCannotRecreateRemovedItems() = runBlocking {
        val source = source("editable")
        val item = track(source, "track")
        val index = FakeIndex(listOf(item))
        withFakeEngine(listOf(source), FakeProvider(), index) { engine ->
            val updated = item.copy(name = "Edited")
            assertEquals(updated, engine.updateIndexedItem(item.ref) { it.copy(name = updated.name) })
            assertEquals(listOf(updated), index.listItems(source.id))
            assertEquals(updated, engine.indexedItem(item.ref))
            assertEquals(listOf(updated), engine.snapshot.value.items[source.id])
            assertNull(engine.updateIndexedItem(item.ref) { it })

            engine.setSourceEnabled(source.id, false)
            assertEquals(false, engine.snapshot.value.sources.single { it.id == source.id }.enabled)
            assertEquals(listOf(updated), engine.snapshot.value.items[source.id])

            engine.removeSource(source.id)
            assertTrue(engine.snapshot.value.sources.none { it.id == source.id })
            assertNull(engine.snapshot.value.items[source.id])
            assertNull(engine.updateIndexedItem(item.ref) { error("Missing items must never be upserted") })
            assertTrue(index.listItems(source.id).isEmpty())
        }
    }

    @Test
    fun failedIncrementalIndexWriteKeepsPublishedSnapshot() = runBlocking {
        val source = source("editable")
        val item = track(source, "track")
        val index = FakeIndex(listOf(item), writeFailure = IOException("Disk write failed"))
        withFakeEngine(listOf(source), FakeProvider(), index) { engine ->
            val initial = engine.snapshot.value
            assertFailsWith<IOException> { engine.updateIndexedItem(item.ref) { it.copy(name = "Edited") } }
            assertFailsWith<IOException> { engine.removeIndexedItems(listOf(item.ref)) }
            assertSame(initial, engine.snapshot.value)
            assertEquals(listOf(item), index.listItems(source.id))
        }
    }

    @Test
    fun deletionRejectsAnInFlightScanAndRemovesOnlyMatchingReferences() = runBlocking {
        withTimeout(5_000) {
            val source = source("deletion")
            val otherSource = source("other")
            val removed = track(source, "shared-key")
            val kept = track(otherSource, "shared-key")
            val index = FakeIndex(listOf(removed, kept))
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val provider = FakeProvider { _, _ ->
                started.complete(Unit)
                release.await()
                page(removed)
            }
            withFakeEngine(listOf(source, otherSource), provider, index) { engine ->
                val scan = async { engine.scan(source.id) }
                started.await()
                engine.removeIndexedItems(listOf(removed.ref))
                release.complete(Unit)
                assertEquals(ScanRejection.SOURCE_CHANGED, assertIs<ScanResult.Rejected>(scan.await()).reason)
                assertTrue(index.replacements.isEmpty())
                assertTrue(index.listItems(source.id).isEmpty())
                assertNull(engine.indexedItem(removed.ref))
                assertEquals(kept, engine.indexedItem(kept.ref))
                assertNull(engine.updateIndexedItem(removed.ref) { error("A deletion must stay deleted") })
            }
        }
    }

    @Test
    fun concurrentFolderBrowseBoundsParallelismAndCollectsNestedFolders() = runBlocking {
        withTimeout(5_000) {
            val source = source("tree")
            val index = FakeIndex()
            val active = AtomicInteger()
            val peak = AtomicInteger()
            val visitedCounts = ConcurrentHashMap<String, AtomicInteger>()
            val firstBatchReady = CompletableDeferred<Unit>()
            val releaseBatch = CompletableDeferred<Unit>()
            val folderProvider = object : MediaSourceProvider {
                override val type = "fake"
                override val displayName = "Tree"
                override val capabilities = setOf(MediaCapability.BROWSE, MediaCapability.PLAY)
                override suspend fun test(source: MediaSource) = ProviderResult.Success(Unit)
                override suspend fun resolvePlayback(source: MediaSource, ref: MediaItemRef) =
                    ProviderResult.Success(PlaybackSource(uri = "https://example.test/${ref.itemKey}"))

                override suspend fun browse(
                    source: MediaSource,
                    parentKey: String?,
                    cursor: String?,
                ): ProviderResult<MediaPage> {
                    if (parentKey == null) {
                        val artists = (1..10).map { folder(source, "artist-$it") }
                        return ProviderResult.Success(MediaPage(artists + folder(source, "artist-1")))
                    }
                    visitedCounts.computeIfAbsent(parentKey) { AtomicInteger() }.incrementAndGet()
                    val nowActive = active.incrementAndGet()
                    peak.accumulateAndGet(nowActive, ::maxOf)
                    try {
                        if (parentKey.startsWith("artist-")) {
                            if (nowActive >= 6) firstBatchReady.complete(Unit)
                            firstBatchReady.await()
                            releaseBatch.complete(Unit)
                            releaseBatch.await()
                            val albumKey = "album-${parentKey.removePrefix("artist-")}"
                            return page(folder(source, albumKey))
                        }
                        return page(track(source, "song-$parentKey"))
                    } finally {
                        active.decrementAndGet()
                    }
                }
            }
            val engine = DefaultMediaEngine(
                index = index,
                providers = MediaSourceProviderRegistry(listOf(FakeFactory(folderProvider))),
                sourceStore = InMemoryStore(listOf(localSource.copy(enabled = false), source)),
            )
            try {
                engine.initialize()
                val committed = assertIs<ScanResult.Committed>(engine.scan(source.id))
                assertEquals(10, committed.report.itemCount)
                assertEquals(6, peak.get())
                assertTrue(visitedCounts.values.all { it.get() == 1 })
                val expectedKeys = (1..10).map { "song-album-$it" }.toSet()
                assertEquals(expectedKeys, engine.snapshot.value.items[source.id].orEmpty().map { it.ref.itemKey }.toSet())
            } finally {
                engine.close()
            }
        }
    }

    @Test
    fun concurrentFolderFailureDiscardsPartialResultsAndKeepsPreviousSnapshot() = runBlocking {
        withTimeout(5_000) {
            val source = source("tree-fail")
            val previous = listOf(track(source, "old"))
            val index = FakeIndex(previous)
            val failure = ProviderError(ProviderErrorCode.NETWORK, "Album failed")
            val folderProvider = object : MediaSourceProvider {
                override val type = "fake"
                override val displayName = "TreeFail"
                override val capabilities = setOf(MediaCapability.BROWSE, MediaCapability.PLAY)
                override suspend fun test(source: MediaSource) = ProviderResult.Success(Unit)
                override suspend fun resolvePlayback(source: MediaSource, ref: MediaItemRef) =
                    ProviderResult.Success(PlaybackSource(uri = "https://example.test/${ref.itemKey}"))

                override suspend fun browse(
                    source: MediaSource,
                    parentKey: String?,
                    cursor: String?,
                ): ProviderResult<MediaPage> = when (parentKey) {
                    null -> page(folder(source, "ok"), folder(source, "boom"))
                    "ok" -> page(track(source, "partial-song"))
                    "boom" -> ProviderResult.Failure(failure)
                    else -> page()
                }
            }
            val engine = DefaultMediaEngine(
                index = index,
                providers = MediaSourceProviderRegistry(listOf(FakeFactory(folderProvider))),
                sourceStore = InMemoryStore(listOf(localSource.copy(enabled = false), source)),
            )
            try {
                engine.initialize()
                val result = assertIs<ScanResult.Failed>(engine.scan(source.id))
                assertEquals(failure, assertIs<ScanError.Provider>(result.error).error)
                assertTrue(index.replacements.isEmpty())
                assertSnapshot(engine, source, previous)
            } finally {
                engine.close()
            }
        }
    }

    @Test
    fun scanPassesPreviousItemsByDefaultAndClearsThemOnFullRescan() = runBlocking {
        val source = source("incremental")
        val initial = track(source, "track-1")
        val index = FakeIndex(listOf(initial))
        val calls = mutableListOf<Pair<Boolean, Map<String, MediaItem>>>()
        val incrementalProvider = object : MediaSourceProvider {
            override val type = "fake"
            override val displayName = "Incremental"
            override val capabilities = setOf(MediaCapability.BROWSE, MediaCapability.PLAY)
            override suspend fun test(source: MediaSource) = ProviderResult.Success(Unit)
            override suspend fun resolvePlayback(source: MediaSource, ref: MediaItemRef) =
                ProviderResult.Success(PlaybackSource(uri = "https://example.test/${ref.itemKey}"))
            override suspend fun browse(source: MediaSource, parentKey: String?, cursor: String?) = page(initial)
            override suspend fun browse(
                source: MediaSource,
                parentKey: String?,
                cursor: String?,
                previousItems: Map<String, MediaItem>,
                fullRescan: Boolean,
            ): ProviderResult<MediaPage> {
                calls += fullRescan to previousItems
                return page(initial)
            }
        }
        val engine = DefaultMediaEngine(
            index = index,
            providers = MediaSourceProviderRegistry(listOf(FakeFactory(incrementalProvider))),
            sourceStore = InMemoryStore(listOf(localSource.copy(enabled = false), source)),
        )
        try {
            engine.initialize()
            assertIs<ScanResult.Committed>(engine.scan(source.id))
            assertEquals(false, calls.last().first)
            assertEquals(mapOf("track-1" to initial), calls.last().second)

            assertIs<ScanResult.Committed>(engine.scan(source.id, fullRescan = true))
            assertEquals(true, calls.last().first)
            assertTrue(calls.last().second.isEmpty())
        } finally {
            engine.close()
        }
    }

    private fun assertSnapshot(engine: DefaultMediaEngine, source: MediaSource, expected: List<MediaItem>) {
        assertEquals(expected, engine.snapshot.value.items[source.id])
    }

    private companion object {
        fun source(id: String) = MediaSource(id = id, providerType = "fake", displayName = id)

        fun folder(source: MediaSource, key: String) = MediaItem(
            ref = MediaItemRef(source.id, key),
            name = key,
            kind = MediaItemKind.FOLDER,
        )

        fun track(source: MediaSource, key: String) = MediaItem(
            ref = MediaItemRef(source.id, key),
            name = key,
            audio = AudioMetadata(title = key, artist = "Artist"),
        )

        fun page(vararg items: MediaItem, nextCursor: String? = null) =
            ProviderResult.Success(MediaPage(items.toList(), nextCursor))
    }
}
