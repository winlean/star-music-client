package com.zxhhyj.sae.domain.playback

import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import com.zxhhyj.sae.platform.MusicPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PlaybackEngineTest {

    private class FakeMusicPlayer : MusicPlayer {
        val preparedSource = MutableStateFlow<PlaybackSource?>(null)
        val preparations = MutableStateFlow<List<Pair<String, Boolean>>>(emptyList())
        val seeks = MutableStateFlow<List<Pair<String?, Int>>>(emptyList())

        override val pauseFlow = MutableStateFlow(true)
        override val currentProgressFlow = MutableStateFlow(0)
        override val songDurationFlow = MutableStateFlow(0)
        override var completionListener: (() -> Unit)? = null
        override var errorListener: ((PlaybackError) -> Unit)? = null

        override fun prepare(source: PlaybackSource, playWhenReady: Boolean) {
            preparations.update { it + (source.uri to playWhenReady) }
            preparedSource.value = source
            pauseFlow.value = !playWhenReady
        }

        override fun start() {
            pauseFlow.value = false
        }

        override fun pause() {
            pauseFlow.value = true
        }

        override fun seekTo(position: Int) {
            seeks.update { it + (preparedSource.value?.uri to position) }
            currentProgressFlow.value = position
        }

        override fun release() = Unit
    }

    private class ControlledResolver {
        private data class Call(val ref: MediaItemRef, val result: Continuation<ProviderResult<PlaybackSource>>?)
        private val calls = mutableListOf<Call>()
        val refs: List<MediaItemRef> get() = calls.map { it.ref }

        // 模拟在取消之后仍返回的 provider。 / Models a provider that can return after cancellation.
        suspend fun resolve(ref: MediaItemRef): ProviderResult<PlaybackSource> = suspendCoroutine { continuation ->
            calls += Call(ref, continuation)
        }

        fun complete(index: Int, uri: String) {
            val call = calls[index]
            calls[index] = call.copy(result = null)
            checkNotNull(call.result).resume(ProviderResult.Success(PlaybackSource(uri)))
        }

        fun completeRemaining() {
            calls.indices.filter { calls[it].result != null }.forEach { complete(it, "test://discarded") }
        }
    }

    private fun fixture(player: FakeMusicPlayer, resolver: ControlledResolver) = DefaultPlaybackEngine(
        player, resolver::resolve, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    )

    @Test
    fun startWhileResolvingReusesTheRequestAndUpdatesItsIntent() {
        val player = FakeMusicPlayer()
        val resolver = ControlledResolver()
        val engine = fixture(player, resolver)
        val song = MediaItem(MediaItemRef("source", "item"), name = "Song")
        try {
            engine.install(listOf(song), 0)
            engine.start()
            engine.start()
            assertEquals(listOf(song.ref), resolver.refs)
            assertEquals(emptyList(), player.preparations.value)

            resolver.complete(0, "test://song")
            assertEquals(listOf("test://song" to true), player.preparations.value)
        } finally {
            engine.release()
            resolver.completeRemaining()
        }
    }

    @Test
    fun seekWhileResolvingDoesNotReachTheOldSourceAndPauseWins() {
        val player = FakeMusicPlayer()
        val resolver = ControlledResolver()
        val engine = fixture(player, resolver)
        val old = MediaItem(MediaItemRef("old", "same-key"), name = "Old")
        val next = MediaItem(MediaItemRef("next", "same-key"), name = "Next")
        try {
            engine.play(listOf(old, next), 0)
            resolver.complete(0, "test://old")
            engine.skipToNext()
            engine.seekTo(52_000)
            engine.pause()
            assertEquals(emptyList(), player.seeks.value)
            assertEquals(listOf(old.ref, next.ref), resolver.refs)

            resolver.complete(1, "test://next")
            engine.seekTo(53_000)
            assertEquals("test://next" to false, player.preparations.value.last())
            assertEquals(listOf("test://next" to 53_000), player.seeks.value)
            assertEquals(true, player.pauseFlow.value)
        } finally {
            engine.release()
            resolver.completeRemaining()
        }
    }

    @Test
    fun seekingLocalProcFdSourceReacquiresAFreshFdByResolvingAgain() {
        val player = FakeMusicPlayer()
        val song = MediaItem(MediaItemRef("local", "file://song.flac"), name = "Song")
        var resolutions = 0
        val engine = DefaultPlaybackEngine(
            player,
            {
                resolutions++
                ProviderResult.Success(PlaybackSource(uri = "/proc/self/fd/${100 + resolutions}"))
            },
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        try {
            engine.play(listOf(song), 0)
            assertEquals(1, resolutions)
            assertEquals("/proc/self/fd/101", player.preparedSource.value?.uri)

            engine.seekTo(52_000)

            assertEquals(2, resolutions)
            assertEquals("/proc/self/fd/102", player.preparedSource.value?.uri)
            assertEquals("/proc/self/fd/102" to 52_000, player.seeks.value.last())
        } finally {
            engine.release()
        }
    }

    @Test
    fun staleResolverResultCannotPrepareEvenWhenReselectingTheSameRef() {
        val player = FakeMusicPlayer()
        val resolver = ControlledResolver()
        val engine = fixture(player, resolver)
        val song = MediaItem(MediaItemRef("source", "item"), name = "Song")
        try {
            engine.play(listOf(song), 0)
            engine.play(listOf(song), 0)
            assertEquals(listOf(song.ref, song.ref), resolver.refs)

            resolver.complete(1, "test://current")
            resolver.complete(0, "test://stale")
            assertEquals(listOf("test://current" to true), player.preparations.value)
        } finally {
            engine.release()
            resolver.completeRemaining()
        }
    }

    @Test
    fun unavailableLocalFilePausesPlaybackWithoutPublishingItsUriAndCanRetry() = runBlocking {
        val player = FakeMusicPlayer()
        val old = MediaItem(MediaItemRef("source", "old"), name = "Old")
        val local = MediaItem(MediaItemRef("local", "file://private/song.flac"), name = "Local")
        var localAccessible = false
        val engine = DefaultPlaybackEngine(
            player,
            { ref ->
                if (ref == local.ref && !localAccessible) {
                    ProviderResult.Failure(ProviderError(ProviderErrorCode.LOCAL_FILE_UNAVAILABLE, ref.itemKey))
                } else {
                    ProviderResult.Success(PlaybackSource(uri = ref.itemKey))
                }
            },
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        try {
            engine.play(listOf(old, local), 0)
            assertEquals(false, player.pauseFlow.value)

            val reported = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(1_000) { engine.errors.first() }
            }
            engine.skipToNext()
            assertEquals(PlaybackError(PlaybackErrorCode.LOCAL_FILE_UNAVAILABLE), reported.await())
            assertEquals(true, player.pauseFlow.value)
            assertEquals(listOf(old.ref.itemKey to true), player.preparations.value)
            assertEquals(local, engine.currentItem.value)

            localAccessible = true
            engine.start()
            assertEquals(local.ref.itemKey to true, player.preparations.value.last())
            assertEquals(false, player.pauseFlow.value)
        } finally {
            engine.release()
        }
    }

    @Test
    fun otherProviderFailuresAndThrownExceptionsRetainTheirPreviousDetail() = runBlocking {
        val failures: List<ProviderErrorCode?> =
            ProviderErrorCode.entries.filterNot { it == ProviderErrorCode.LOCAL_FILE_UNAVAILABLE } + null
        for (code in failures) {
            val player = FakeMusicPlayer()
            val detail = "Resolution failed: $code"
            val engine = DefaultPlaybackEngine(
                player,
                {
                    if (code == null) throw IllegalStateException(detail)
                    ProviderResult.Failure(ProviderError(code, detail))
                },
                CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            )
            try {
                val reported = async(start = CoroutineStart.UNDISPATCHED) {
                    withTimeout(1_000) { engine.errors.first() }
                }
                engine.play(listOf(MediaItem(MediaItemRef("remote", "item"), name = "Song")), 0)
                assertEquals(PlaybackError(PlaybackErrorCode.UNKNOWN, detail), reported.await())
                assertEquals(emptyList(), player.preparations.value)
            } finally {
                engine.release()
            }
        }
    }

    @Test
    fun queueRemovalPreservesOccurrencesAndTheCurrentTrack() {
        val engine = DefaultPlaybackEngine(
            FakeMusicPlayer(),
            { ref -> ProviderResult.Success(PlaybackSource(uri = "test://${ref.itemKey}")) },
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        val duplicate = MediaItem(MediaItemRef("test", "duplicate"), name = "duplicate")
        val middle = MediaItem(MediaItemRef("test", "middle"), name = "middle")
        val next = MediaItem(MediaItemRef("test", "next"), name = "next")
        try {
            engine.install(listOf(duplicate, middle, duplicate, next, duplicate), 2)
            engine.removeAt(0, duplicate.ref)
            assertEquals(listOf(middle, duplicate, next, duplicate), engine.queue.value)
            assertEquals(1, engine.index.value)
            assertEquals(duplicate, engine.currentItem.value)
            engine.remove(duplicate.ref)
            assertEquals(listOf(middle, next), engine.queue.value)
            assertEquals(1, engine.index.value)
            assertEquals(next, engine.currentItem.value)
        } finally {
            engine.release()
        }
    }

    @Test
    fun resolvesPlaybackAndWrapsListLoop() {
        val player = FakeMusicPlayer()
        val engine = DefaultPlaybackEngine(
            player,
            { ref -> ProviderResult.Success(PlaybackSource(uri = "test://${ref.itemKey}")) },
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        val items = listOf("one", "two", "three").map { key ->
            MediaItem(ref = MediaItemRef("test", key), name = key)
        }
        try {
            engine.play(items, 1)
            assertEquals("test://two", player.preparedSource.value?.uri)
            assertEquals(1, engine.index.value)

            engine.skipToNext()
            assertEquals(2, engine.index.value)

            engine.skipToNext()
            assertEquals(0, engine.index.value)

            assertNotNull(engine.currentItem.value)
        } finally {
            engine.release()
        }
    }
}
