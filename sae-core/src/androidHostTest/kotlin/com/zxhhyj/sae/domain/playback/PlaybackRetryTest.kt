package com.zxhhyj.sae.domain.playback

import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import com.zxhhyj.sae.platform.MusicPlayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 播放票据续期与下载失败重试。
 *
 * 两条规则：快过期的签名 URL 在解析阶段换一次；播放中途因票据过期导致缓存下载失败时，
 * 重新解析一次并回到原位置，且**只重试一次**。
 */
class PlaybackRetryTest {

    private var now = 1_800_000_000_000L

    private class FakePlayer : MusicPlayer {
        val preparedSource = MutableStateFlow<PlaybackSource?>(null)
        val preparations = MutableStateFlow<List<String>>(emptyList())
        val seeks = MutableStateFlow<List<Pair<String?, Int>>>(emptyList())
        override val pauseFlow = MutableStateFlow(true)
        override val currentProgressFlow = MutableStateFlow(0)
        override val songDurationFlow = MutableStateFlow(0)
        override var completionListener: (() -> Unit)? = null
        override var errorListener: ((PlaybackError) -> Unit)? = null

        override fun prepare(source: PlaybackSource, playWhenReady: Boolean) {
            preparedSource.value = source
            preparations.update { it + source.uri }
            pauseFlow.value = !playWhenReady
        }

        override fun start() { pauseFlow.value = false }
        override fun pause() { pauseFlow.value = true }
        override fun seekTo(position: Int) {
            seeks.update { it + (preparedSource.value?.uri to position) }
            currentProgressFlow.value = position
        }
        override fun release() = Unit
    }

    private fun item() = MediaItem(
        ref = MediaItemRef("star-music-cloud:https%3A%2F%2Fmusic.example:u1", "t1"),
        name = "t1",
    )

    private fun engineWith(
        player: FakePlayer,
        scope: CoroutineScope,
        resolver: suspend (MediaItemRef) -> ProviderResult<PlaybackSource>,
    ) = DefaultPlaybackEngine(player, resolver, scope, nowMillis = { now })

    private fun error(code: PlaybackErrorCode, detail: String? = null) = PlaybackError(code, detail)

    @Test
    fun `expired ticket is refreshed once before preparing`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var calls = 0
        val engine = engineWith(player, scope) {
            calls++
            val expires = if (calls == 1) now - 1 else now + 60_000
            ProviderResult.Success(PlaybackSource("https://api.test/stream?ticket=$calls", expiresAtEpochMs = expires))
        }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }
            assertEquals(2, calls, "过期票据必须重取一次")
            assertEquals("https://api.test/stream?ticket=2", player.preparedSource.value?.uri)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `confirmed expired ticket on playback retries once and restores position`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var calls = 0
        val errors = mutableListOf<PlaybackError>()
        val engine = engineWith(player, scope) {
            calls++
            ProviderResult.Success(PlaybackSource("https://api.test/stream?ticket=$calls", expiresAtEpochMs = now + 60_000))
        }
        val errorCollector = scope.launch { engine.errors.collect { errors += it } }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }
            player.currentProgressFlow.value = 42_000
            // 播放中途票据真实到期。
            now += 120_000

            player.errorListener?.invoke(error(PlaybackErrorCode.TICKET_EXPIRED, "HTTP 403"))
            withTimeout(5_000) { player.preparations.first { it.size >= 2 } }
            withTimeout(5_000) { player.seeks.first { it.isNotEmpty() } }

            assertEquals(2, calls, "确认票据过期后只重试一次解析")
            assertEquals("https://api.test/stream?ticket=2", player.preparedSource.value?.uri)
            assertEquals(42_000, player.seeks.value.last().second, "重试后要回到原位置")
            assertTrue(errors.isEmpty(), "重试成功时不应上报错误：$errors")

            // 第二次确认过期不再重试，错误上抛给 UI。
            now += 120_000
            player.errorListener?.invoke(error(PlaybackErrorCode.TICKET_EXPIRED, "HTTP 403"))
            withTimeout(5_000) { while (errors.isEmpty()) kotlinx.coroutines.delay(10) }
            assertEquals(1, errors.size)
            assertEquals(2, calls, "第二次失败不能再次重试")
        } finally {
            errorCollector.cancel()
            scope.cancel()
        }
    }

    @Test
    fun `ticket error without confirmed expiry is not retried`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var calls = 0
        val errors = mutableListOf<PlaybackError>()
        val engine = engineWith(player, scope) {
            calls++
            ProviderResult.Success(PlaybackSource("https://api.test/stream?ticket=$calls", expiresAtEpochMs = now + 60_000))
        }
        val errorCollector = scope.launch { engine.errors.collect { errors += it } }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }
            player.errorListener?.invoke(error(PlaybackErrorCode.TICKET_EXPIRED, "HTTP 403"))
            withTimeout(5_000) { while (errors.isEmpty()) kotlinx.coroutines.delay(10) }
            assertEquals(1, calls, "未确认过期不能续票重试")
            assertEquals(1, errors.size)
        } finally {
            errorCollector.cancel()
            scope.cancel()
        }
    }

    @Test
    fun `download failure is not retried`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var calls = 0
        val errors = mutableListOf<PlaybackError>()
        val engine = engineWith(player, scope) {
            calls++
            ProviderResult.Success(PlaybackSource("https://api.test/stream?ticket=$calls", expiresAtEpochMs = now + 60_000))
        }
        val errorCollector = scope.launch { engine.errors.collect { errors += it } }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }
            now += 120_000
            player.errorListener?.invoke(error(PlaybackErrorCode.DOWNLOAD_FAILED, "HTTP 500"))
            withTimeout(5_000) { while (errors.isEmpty()) kotlinx.coroutines.delay(10) }
            assertEquals(1, calls, "普通下载失败不再盲目重试")
            assertEquals(1, errors.size)
        } finally {
            errorCollector.cancel()
            scope.cancel()
        }
    }

    @Test
    fun `switching track while expired ticket is resolving never seeks new track to old position`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val itemB = MediaItem(
            ref = MediaItemRef("star-music-cloud:https%3A%2F%2Fmusic.example:u1", "t2"),
            name = "t2",
        )
        val aRetry = CompletableDeferred<ProviderResult<PlaybackSource>>()
        val aRetryStarted = CompletableDeferred<Unit>()
        var calls = 0
        val engine = engineWith(player, scope) { ref ->
            calls++
            when {
                ref == itemB.ref -> ProviderResult.Success(
                    PlaybackSource("https://api.test/stream?b=1", expiresAtEpochMs = now + 60_000),
                )
                calls == 1 -> ProviderResult.Success(
                    PlaybackSource("https://api.test/stream?a=1", expiresAtEpochMs = now + 60_000),
                )
                else -> {
                    aRetryStarted.complete(Unit)
                    aRetry.await()
                }
            }
        }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }
            player.currentProgressFlow.value = 60_000
            now += 120_000

            player.errorListener?.invoke(error(PlaybackErrorCode.TICKET_EXPIRED, "HTTP 403"))
            withTimeout(5_000) { aRetryStarted.await() }

            // A 的续票仍在进行中时切到 B；B 必须从头准备，不能继承 A 的 60000ms。
            engine.play(listOf(itemB), 0)
            withTimeout(5_000) { player.preparations.first { it.any { uri -> "b=1" in uri } } }
            assertTrue(
                player.seeks.value.none { it.second == 60_000 },
                "切歌后不得把旧恢复位置写给新曲目：${player.seeks.value}",
            )
        } finally {
            aRetry.cancel()
            scope.cancel()
        }
    }

    @Test
    fun `fatal playback error invalidates prepared source so play resolves again`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var calls = 0
        val errors = mutableListOf<PlaybackError>()
        val engine = engineWith(player, scope) {
            calls++
            ProviderResult.Success(PlaybackSource("https://api.test/stream?ticket=$calls", expiresAtEpochMs = now + 60_000))
        }
        val errorCollector = scope.launch { engine.errors.collect { errors += it } }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }

            player.errorListener?.invoke(error(PlaybackErrorCode.DOWNLOAD_FAILED, "network lost"))
            withTimeout(5_000) { while (errors.isEmpty()) kotlinx.coroutines.delay(10) }

            // 网络恢复后再次点击播放：必须重新解析并 prepare，而不是播放已释放的旧元素。
            engine.start()
            withTimeout(5_000) { player.preparations.first { it.size >= 2 } }
            assertEquals(2, calls)
            assertEquals("https://api.test/stream?ticket=2", player.preparedSource.value?.uri)
        } finally {
            errorCollector.cancel()
            scope.cancel()
        }
    }

    @Test
    fun `account switch rejects retry of old source`() = runBlocking {
        val player = FakePlayer()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var calls = 0
        val errors = mutableListOf<PlaybackError>()
        val engine = engineWith(player, scope) { ref ->
            calls++
            if (calls == 1) {
                ProviderResult.Success(
                    PlaybackSource("https://api.test/stream?ticket=1", sourceId = "account-a", expiresAtEpochMs = now + 60_000),
                )
            } else {
                ProviderResult.Failure(
                    com.zxhhyj.sae.domain.model.media.ProviderError(
                        com.zxhhyj.sae.domain.model.media.ProviderErrorCode.UNAUTHORIZED,
                        "Account switched",
                    ),
                )
            }
        }
        val errorCollector = scope.launch { engine.errors.collect { errors += it } }
        try {
            engine.play(listOf(item()), 0)
            withTimeout(5_000) { player.preparations.first { it.isNotEmpty() } }
            now += 120_000
            player.errorListener?.invoke(error(PlaybackErrorCode.TICKET_EXPIRED, "HTTP 403"))
            withTimeout(5_000) { while (errors.isEmpty()) kotlinx.coroutines.delay(10) }
            assertEquals(2, calls)
            assertEquals(1, player.preparations.value.size, "切号后不得再用旧资源 prepare")
            assertEquals(1, errors.size)
        } finally {
            errorCollector.cancel()
            scope.cancel()
        }
    }
}
