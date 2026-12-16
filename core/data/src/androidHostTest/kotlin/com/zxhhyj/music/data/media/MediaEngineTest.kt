package com.zxhhyj.music.data.media

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.music.data.media.index.StormMediaIndex
import com.zxhhyj.music.domain.model.media.preserveLocalMetadata
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.sae.data.media.DefaultMediaEngine
import com.zxhhyj.sae.data.media.MediaSourceStore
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
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.media.embeddedLyricsOrNull
import com.zxhhyj.sae.domain.model.media.withEmbeddedLyrics
import com.zxhhyj.storm.AndroidXSQLiteConnection
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@kotlin.test.Ignore("Needs an Android runtime: androidx.sqlite.bundled ships its native driver only as an Android .so.")
class MediaEngineTest {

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

    private class InMemoryStore(initial: List<MediaSource>) : MediaSourceStore {
        private var sources: List<MediaSource> = initial
        override fun load(): List<MediaSource> = sources
        override fun save(sources: List<MediaSource>) {
            this.sources = sources
        }
    }

    private suspend fun withTestEngineAndIndex(
        provider: MediaSourceProvider,
        test: suspend (DefaultMediaEngine, MediaIndex, MediaSource) -> Unit,
    ) {
        val file = File.createTempFile("star-music-engine-cancel-", ".db").apply { delete() }
        val index = StormMediaIndex {
            AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = file.absolutePath))
        }
        val source = MediaSource(id = "fake-1", providerType = "fake", displayName = "Fake source")
        val engine = DefaultMediaEngine(
            index = index,
            providers = MediaSourceProviderRegistry(listOf(FakeFactory(provider))),
            sourceStore = InMemoryStore(listOf(source)),
            mergeMetadata = { item, previous -> item.preserveLocalMetadata(previous) },
        )
        try {
            engine.initialize()
            test(engine, index, source)
        } finally {
            engine.close()
            file.delete()
        }
    }

    @Test
    fun scanAndResolveThroughProviderSpi() {
        runBlocking {
            val file = File.createTempFile("star-music-engine-", ".db").apply { delete() }
            val index = StormMediaIndex {
                AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = file.absolutePath))
            }
            val fakeSource = MediaSource(
                id = "fake-1",
                providerType = "fake",
                displayName = "Fake source",
            )
            val engine = DefaultMediaEngine(
                index = index,
                providers = MediaSourceProviderRegistry(listOf(FakeFactory())),
                sourceStore = InMemoryStore(listOf(fakeSource)),
                mergeMetadata = { item, previous -> item.preserveLocalMetadata(previous) },
            )
            try {
                engine.initialize()
                engine.addSource(fakeSource)
                val result = assertIs<ScanResult.Committed>(engine.scan(fakeSource.id))
                assertEquals(2, result.report.itemCount)
                assertEquals(2, engine.snapshot.value.items.getValue(fakeSource.id).size)
                assertEquals("READY", engine.states.value[fakeSource.id]?.status)
                val playback = engine.resolvePlayback(MediaItemRef(fakeSource.id, "one"))
                assertIs<ProviderResult.Success<PlaybackSource>>(playback)
                assertEquals("https://example.test/one", playback.value.uri)
            } finally {
                engine.close()
                file.delete()
            }
        }
    }

    @Test
    fun scanKeepsBackfilledMetadataForFileBasedSources() = runBlocking {
        // 文件型来源每次刷新只返回文件名。 / A file-based source that only reports file names.
        val fileNameOnly = object : MediaSourceProvider {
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
            ): ProviderResult<MediaPage> = ProviderResult.Success(
                MediaPage(
                    items = listOf(
                        MediaItem(
                            ref = MediaItemRef(source.id, "one"),
                            name = "Track 01.flac",
                            kind = MediaItemKind.AUDIO,
                        )
                    )
                )
            )

            override suspend fun resolvePlayback(
                source: MediaSource,
                ref: MediaItemRef,
            ): ProviderResult<PlaybackSource> = ProviderResult.Success(
                PlaybackSource(uri = "https://example.test/one")
            )
        }

        withTestEngineAndIndex(fileNameOnly) { engine, index, source ->
            assertIs<ScanResult.Committed>(engine.scan(source.id))
            // 缓存前只显示文件名。 / Before caching only the file name is shown.
            val item = engine.snapshot.value.items.getValue(source.id).single()
            assertEquals("Track 01.flac", item.toSongBean().songName)

            // 模拟缓存后的标签回填。 / Simulate the tag backfill after caching.
            val enriched = item.copy(
                audio = AudioMetadata(
                    title = "Real Title",
                    artist = "Real Artist",
                    durationMs = 215_000L,
                ),
                artworkKey = "file:/cache/cover.jpg",
                extraJson = null.withEmbeddedLyrics("[00:00.00]歌词"),
            )
            index.upsertItem(enriched)

            // 再次刷新时 provider 仍只给文件名，回填结果必须保留。 / The provider still reports file names; backfilled values must survive.
            assertIs<ScanResult.Committed>(engine.scan(source.id))
            val afterScan = engine.snapshot.value.items.getValue(source.id).single()
            assertEquals("Real Title", afterScan.audio?.title)
            assertEquals("Real Artist", afterScan.audio?.artist)
            assertEquals(215_000L, afterScan.audio?.durationMs)
            assertEquals("file:/cache/cover.jpg", afterScan.artworkKey)
            assertEquals("[00:00.00]歌词", afterScan.extraJson.embeddedLyricsOrNull())
        }
    }

    private companion object {
        fun track(source: MediaSource, key: String) = MediaItem(
            ref = MediaItemRef(source.id, key),
            name = key,
            audio = AudioMetadata(title = key, artist = "Artist"),
        )

        fun page(vararg items: MediaItem, nextCursor: String? = null) =
            ProviderResult.Success(MediaPage(items.toList(), nextCursor))
    }
}
