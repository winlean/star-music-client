package com.zxhhyj.sae.domain.playback

import com.zxhhyj.sae.data.media.IndexedMediaSnapshot
import com.zxhhyj.sae.data.media.MediaEngine
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.platform.MusicPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** SAE 组合入口用 fake ports 独立组装：同一 mediaEngine 解析来源，两个实例互不串源。 */
class StarAudioEngineTest {

    private class FakeMediaEngine(private val uriPrefix: String) : MediaEngine {
        override val snapshot = MutableStateFlow(IndexedMediaSnapshot())
        override val sources: StateFlow<List<MediaSource>> = MutableStateFlow(emptyList())
        override val states: StateFlow<Map<String, MediaSourceState>> = MutableStateFlow(emptyMap())

        override suspend fun initialize() = Unit
        override suspend fun addSource(source: MediaSource) = Unit
        override suspend fun testSource(source: MediaSource): ProviderResult<Unit> = ProviderResult.Success(Unit)
        override suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) = Unit
        override suspend fun removeSource(sourceId: String) = Unit
        override suspend fun scan(sourceId: String, fullRescan: Boolean): ScanResult = ScanResult.Rejected(
            com.zxhhyj.sae.domain.model.media.ScanRejection.NO_ITEMS,
        )
        override suspend fun scanAll(fullRescan: Boolean) = com.zxhhyj.sae.domain.model.media.BatchScanReport(emptyList())
        override suspend fun importLocalItems(items: List<MediaItem>): ScanResult = ScanResult.Rejected(
            com.zxhhyj.sae.domain.model.media.ScanRejection.NO_ITEMS,
        )
        override fun indexedItem(ref: MediaItemRef): MediaItem? = null
        override suspend fun updateIndexedItem(ref: MediaItemRef, transform: (MediaItem) -> MediaItem): MediaItem? = null
        override suspend fun removeIndexedItems(refs: Collection<MediaItemRef>) = Unit
        override suspend fun resolvePlayback(ref: MediaItemRef): ProviderResult<PlaybackSource> =
            ProviderResult.Success(PlaybackSource(uri = "$uriPrefix://${ref.sourceId}/${ref.itemKey}"))
        override suspend fun search(query: String, limitPerSource: Int) =
            emptyList<com.zxhhyj.sae.data.media.MediaSearchHit>()
        override suspend fun lyrics(ref: MediaItemRef): ProviderResult<String?> = ProviderResult.Success(null)
        override suspend fun deleteItem(ref: MediaItemRef): ProviderResult<Unit> = ProviderResult.Success(Unit)
        override fun capabilities(sourceId: String) = emptySet<com.zxhhyj.sae.domain.model.media.MediaCapability>()
        override suspend fun close() = Unit
    }

    private class FakePlayer : MusicPlayer {
        override val pauseFlow: StateFlow<Boolean> = MutableStateFlow(true)
        override val currentProgressFlow: StateFlow<Int> = MutableStateFlow(0)
        override val songDurationFlow: StateFlow<Int> = MutableStateFlow(0)
        override var completionListener: (() -> Unit)? = null
        override var errorListener: ((PlaybackError) -> Unit)? = null
        val prepared = mutableListOf<String>()

        override fun prepare(source: PlaybackSource, playWhenReady: Boolean) {
            prepared += source.uri
        }

        override fun start() = Unit
        override fun pause() = Unit
        override fun seekTo(position: Int) = Unit
        override fun release() = Unit
    }

    @Test
    fun componentsAreCreatedLazilyAndShared() {
        var mediaCreations = 0
        var playerCreations = 0
        val media = FakeMediaEngine("remote")
        val player = FakePlayer()
        val engine = StarAudioEngine(
            mediaEngineFactory = { mediaCreations++; media },
            playerFactory = { playerCreations++; player },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        try {
            assertEquals(0, mediaCreations)
            assertEquals(0, playerCreations)
            assertSame(player, engine.player)
            assertSame(engine.playbackEngine, engine.playbackEngine)
            assertEquals(1, playerCreations)
            assertEquals(0, mediaCreations, "Creating the queue must not open source storage")
            val item = MediaItem(MediaItemRef("remote-source", "track"), name = "track")
            engine.playbackEngine.play(listOf(item), 0)
            assertSame(media, engine.mediaEngine)
            assertEquals(1, mediaCreations)
            assertEquals(listOf("remote://remote-source/track"), player.prepared)
            assertEquals(item.ref, engine.playbackEngine.currentItem.value?.ref)
        } finally {
            engine.releasePlayback()
        }
    }

    @Test
    fun twoEnginesResolveThroughTheirOwnMediaEngine() {
        val playerA = FakePlayer()
        val playerB = FakePlayer()
        val a = StarAudioEngine({ FakeMediaEngine("alpha") }, { playerA }, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val b = StarAudioEngine({ FakeMediaEngine("beta") }, { playerB }, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val item = MediaItem(MediaItemRef("s", "k"), name = "k", kind = MediaItemKind.AUDIO)
        try {
            a.playbackEngine.play(listOf(item), 0)
            b.playbackEngine.play(listOf(item), 0)
            assertEquals(listOf("alpha://s/k"), playerA.prepared)
            assertEquals(listOf("beta://s/k"), playerB.prepared)
        } finally {
            a.releasePlayback()
            b.releasePlayback()
        }
    }
}
