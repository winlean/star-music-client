package com.zxhhyj.sae.platform

import com.zxhhyj.sae.data.media.MediaByteStream
import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.data.media.MediaReadSession
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.platform.audio.AudioDecoder
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo
import com.zxhhyj.sae.platform.audio.AudioOutputInfo
import com.zxhhyj.sae.platform.audio.AudioSourceInfo
import com.zxhhyj.sae.platform.audio.EffectRack
import com.zxhhyj.sae.platform.audio.EffectRackComponents
import com.zxhhyj.sae.platform.audio.EffectRackFactory
import com.zxhhyj.sae.platform.audio.Pcm16Decoder
import com.zxhhyj.sae.platform.audio.Pcm16DecoderFactory
import com.zxhhyj.sae.platform.audio.Pcm16SinkFactory
import com.zxhhyj.sae.platform.audio.PcmF32Decoder
import com.zxhhyj.sae.platform.audio.PcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmF32SinkFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import com.zxhhyj.sae.platform.audio.PcmSink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PcmMusicPlayerTest {
    private enum class Kind { S16, F32 }

    @Test
    fun streamingInputReusesDecoderOnSeekCancelsOnClearAndReportsCachedOnce() = runTest {
        var openCount = 0
        var cancelCount = 0
        var streamCloseCount = 0
        var progressCallback: ((Float?) -> Unit)? = null
        val progress = mutableListOf<Float?>()
        val stopped = mutableListOf<String>()
        var cachedCallback: (suspend (String) -> Unit)? = null
        val cachedEvents = mutableListOf<List<String>>()
        val decoders = mutableListOf<FloatDecoder>()
        val stream = object : MediaByteStream {
            override val size: Long = 100_000L
            override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int = 0
            override fun cancel() { cancelCount++ }
            override fun close() { streamCloseCount++ }
        }
        val dataSource = object : MediaDataSource {
            override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String =
                error("Expected openInput")
            override suspend fun openInput(
                source: PlaybackSource,
                onProgress: (Float?) -> Unit,
                onCached: (suspend (String) -> Unit)?,
            ): MediaInput {
                openCount++
                progressCallback = onProgress
                onProgress(0.0625f)
                cachedCallback = onCached
                return MediaInput.Stream(stream, hint = "stream.flac")
            }
            override suspend fun open(source: PlaybackSource, offset: Long): MediaReadSession =
                error("Expected openInput")
            override fun listCachedFiles(): Map<String, String> = emptyMap()
        }
        val hooks = PlaybackHooks().apply {
            onPlaybackDownloadProgress = { _, _, fraction -> progress += fraction }
            onPlaybackDownloadStopped = { _, key -> stopped += key }
            onPlaybackFileCached = { path, name, id, key -> cachedEvents += listOf(path, name, id, key) }
        }
        val player = createPcmF32MusicPlayer(
            object : PcmF32DecoderFactory {
                override val available = true
                override val unavailableReason: String? = null
                override fun open(localPath: String): PcmF32Decoder = error("Expected MediaInput overload")
                override fun open(input: MediaInput, sampleRate: Int?): PcmF32Decoder {
                    assertTrue(input is MediaInput.Stream)
                    return FloatDecoder(PcmFormat(48_000, 2), 48_000 * 10).also { decoders += it }
                }
            },
            object : PcmF32SinkFactory {
                override val format = PcmFormat(48_000, 2)
                override val maxCallbackFrames = 8_192
                override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
                    PullSink(format, processPulled, onFailure)
            },
            dataSource,
            EffectRackFactory { EffectRackComponents(TestRack(), limiterAvailable = true) },
            hooks,
            StandardTestDispatcher(testScheduler),
        )
        try {
            player.prepare(PlaybackSource("https://example.test/stream.flac", sourceId = "lib", itemKey = "s1"), true)
            settle()
            assertEquals(1, openCount)
            assertEquals(1, decoders.size)
            assertTrue(cachedEvents.isEmpty(), "Stream must not fire onCached before promotion")
            // The opening job has returned. The decoder still pulls more ranges during playback.
            assertEquals(listOf<Float?>(0.0625f), progress)
            val report = assertNotNull(progressCallback)
            report(0.1875f)
            settle()
            assertEquals(listOf<Float?>(0.0625f, 0.1875f), progress)

            // Fast in-place seek reuses the open decoder and stream without calling openInput again.
            player.seekTo(2_500)
            settle()
            assertEquals(1, openCount)
            assertEquals(1, decoders.size)
            assertEquals(0, decoders.single().closeCount)
            assertEquals(listOf(2_500L), decoders.single().seeks)
            assertEquals(2_500, player.currentProgressFlow.value)

            report(0.75f)
            settle()
            assertEquals(0.75f, progress.last())
            cachedCallback?.invoke("/cache/stream.flac")
            settle()
            assertEquals(listOf(listOf("/cache/stream.flac", "stream.flac", "lib", "s1")), cachedEvents)

            player.clearSource()
            settle()
            assertEquals(1, decoders.single().closeCount)
            assertTrue(stopped.isEmpty(), "A promoted cache must survive clear")
        } finally {
            player.release()
            runCurrent()
        }
        assertEquals(0, streamCloseCount, "Close is owned by decoder.close() in FFmpeg wrapper")
        assertEquals(0, cancelCount, "Healthy installed stream must not be cancelled by seekInPlace")
    }

    @Test
    fun replacingAnUnfinishedCacheRejectsLateProgressEvenForTheSameKey() = runTest {
        val callbacks = mutableListOf<(Float?) -> Unit>()
        val observed = mutableListOf<Float?>()
        val stopped = mutableListOf<String>()
        val hooks = PlaybackHooks().apply {
            onPlaybackDownloadProgress = { _, _, value -> observed += value }
            onPlaybackDownloadStopped = { _, key -> stopped += key }
        }
        val dataSource = FakeDataSource { _, progress ->
            callbacks += progress
            progress(0.0625f)
            kotlinx.coroutines.awaitCancellation()
        }
        val fixture = fixture(Kind.F32, dataSource = dataSource, hooks = hooks)
        val song = PlaybackSource("https://example.test/track", sourceId = "lib", itemKey = "a")
        val player = fixture.player
        try {
            player.prepare(song, true)
            settle()
            player.pause()
            settle()
            assertTrue(stopped.isEmpty())
            player.prepare(song, true)
            settle()
            assertEquals(listOf("a"), stopped)
            callbacks[0](0.5f)
            callbacks[1](0.25f)
            settle()
            player.clearSource()
            settle()
            callbacks[1](0.9f)
            settle()
            assertEquals(listOf<Float?>(0.0625f, 0.0625f, 0.25f), observed)
            assertEquals(listOf("a", "a"), stopped)
        } finally {
            player.release()
            runCurrent()
        }
    }

    @Test
    fun failedLoadClearsPartialProgress() = runTest {
        val stopped = mutableListOf<String>()
        val hooks = PlaybackHooks().apply {
            onPlaybackDownloadStopped = { _, key -> stopped += key }
        }
        val fixture = fixture(Kind.F32, dataSource = FakeDataSource { _, progress ->
            progress(0.0625f)
            error("interrupted")
        }, hooks = hooks)
        try {
            fixture.player.prepare(PlaybackSource("https://example.test/track", sourceId = "lib", itemKey = "a"), true)
            settle()
            assertEquals(listOf("a"), stopped)
        } finally {
            fixture.player.release()
            runCurrent()
        }
        assertEquals(1, stopped.size)
    }

    @Test
    fun seekWhilePlayingContinuesFromTheTarget() = runTest {
        for (kind in Kind.entries) {
            val fixture = fixture(kind)
            try {
                fixture.player.prepare(PlaybackSource("old"), true)
                settle()
                advanceOutput(fixture)
                assertTrue(fixture.player.currentProgressFlow.value > 0, kind.name)

                fixture.player.seekTo(2_000)
                settle()
                assertEquals(listOf(2_000L), fixture.decoders.last().seeks)
                assertFalse(fixture.player.pauseFlow.value, kind.name)
                assertEquals(1, fixture.sinks.first().closeCount)
                assertEquals(1, fixture.decoders.first().closeCount)
                val atSeek = fixture.player.currentProgressFlow.value
                assertTrue(atSeek >= 2_000, kind.name)
                advanceOutput(fixture)
                assertTrue(fixture.player.currentProgressFlow.value > atSeek, kind.name)
            } finally {
                fixture.player.release()
                runCurrent()
            }
        }
    }

    @Test
    fun seekWhilePausedDoesNotStartAndResumesAtTheTarget() = runTest {
        for (kind in Kind.entries) {
            val fixture = fixture(kind)
            try {
                fixture.player.prepare(PlaybackSource("old"), true)
                settle()
                advanceOutput(fixture)
                fixture.player.pause()
                settle()
                fixture.player.seekTo(1_500)
                settle()

                assertTrue(fixture.player.pauseFlow.value, kind.name)
                assertEquals(1_500, fixture.player.currentProgressFlow.value)
                assertEquals(1, fixture.sinks.size, "Paused seek must not open an output device")
                assertEquals(listOf(1_500L), fixture.decoders.last().seeks)
                fixture.player.start()
                settle()
                advanceOutput(fixture)
                assertFalse(fixture.player.pauseFlow.value, kind.name)
                assertTrue(fixture.player.currentProgressFlow.value >= 1_500, kind.name)
            } finally {
                fixture.player.release()
                runCurrent()
            }
        }
    }

    @Test
    fun seekImmediatelyFollowedByStartDoesNotReloadFromZero() = runTest {
        for (kind in Kind.entries) {
            val fixture = fixture(kind)
            try {
                fixture.player.prepare(PlaybackSource("old"), true)
                settle()
                fixture.player.seekTo(2_800)
                fixture.player.start()
                settle()
                assertEquals(2, fixture.decoders.size)
                assertEquals(listOf(2_800L), fixture.decoders.last().seeks)
                repeat(3) {
                    advanceOutput(fixture)
                    assertTrue(fixture.player.currentProgressFlow.value >= 2_800, kind.name)
                }
                assertFalse(fixture.player.pauseFlow.value, kind.name)
            } finally {
                fixture.player.release()
                runCurrent()
            }
        }
    }

    @Test
    fun sourceLeaseIsReleasedOnSwitchAndClearButReusedBySeek() = runTest {
        val released = mutableListOf<String>()
        val dataSource = object : MediaDataSource {
            override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String = source.uri
            override suspend fun open(source: PlaybackSource, offset: Long): MediaReadSession =
                error("Expected localize, not open")
            override suspend fun releaseSource(source: PlaybackSource) {
                released += source.uri
            }
            override fun listCachedFiles(): Map<String, String> = emptyMap()
        }
        val fixture = fixture(Kind.F32, dataSource = dataSource)
        try {
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            fixture.player.seekTo(2_000)
            settle()
            assertTrue(released.isEmpty(), "Seeking the same source must keep its lease")

            fixture.player.prepare(PlaybackSource("new"), true)
            settle()
            assertEquals(listOf("old"), released)

            fixture.player.clearSource()
            settle()
            assertEquals(listOf("old", "new"), released)
        } finally {
            fixture.player.release()
            runCurrent()
        }
    }

    @Test
    fun latestLoadKeepsLatestPlayIntentAndStaleLocalizationCannotOpenDecoder() = runTest {
        for (kind in Kind.entries) {
            val pending = mutableListOf<Continuation<String>>()
            val source = FakeDataSource { _, _ -> suspendCoroutine { pending += it } }
            val fixture = fixture(kind, dataSource = source)
            try {
                fixture.player.prepare(PlaybackSource("old"), false)
                settle()
                fixture.player.start()
                fixture.player.seekTo(1_000)
                fixture.player.pause()
                settle()
                assertEquals(2, pending.size)
                pending[1].resume("latest")
                settle()
                assertTrue(fixture.player.pauseFlow.value)
                assertEquals(1_000, fixture.player.currentProgressFlow.value)
                assertEquals(listOf(1_000L), fixture.decoders.single().seeks)
                pending[0].resume("stale")
                settle()
                assertEquals(1, fixture.decoders.size)
                assertTrue(fixture.sinks.isEmpty())
                fixture.player.start()
                settle()
                assertFalse(fixture.player.pauseFlow.value)
            } finally {
                fixture.player.release()
                runCurrent()
            }
        }
    }

    @Test
    fun anAlreadyOpenedSupersededDecoderIsClosedExactlyOnce() = runTest {
        val fixture = fixture(Kind.S16)
        try {
            fixture.onOpen = { path ->
                if (path == "old") fixture.player.prepare(PlaybackSource("new"), true)
            }
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            assertEquals(2, fixture.decoders.size)
            assertEquals(1, fixture.decoders.first().closeCount)
            assertEquals(0, fixture.decoders.last().closeCount)
            assertEquals(1, fixture.sinks.size)
            assertTrue((fixture.sinks.single() as PushSink).written.all { it == 2_000.toShort() })
        } finally {
            fixture.player.release()
            runCurrent()
        }
        assertTrue(fixture.decoders.all { it.closeCount == 1 })
        assertEquals(1, fixture.rack.releaseCount)
    }

    @Test
    fun s16PartialWritesProcessOneBlockAndWaitForDeviceDrain() = runTest {
        val fixture = fixture(Kind.S16, totalFrames = 100, initialQuota = 1)
        var completions = 0
        fixture.player.completionListener = { completions++ }
        try {
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            val sink = fixture.sinks.single() as PushSink
            assertEquals(1, sink.written.size)
            assertEquals(0L, sink.progressFrames)
            assertEquals(listOf(200), fixture.rack.s16Sizes)
            sink.quota = 99
            settle()
            assertEquals(100, sink.written.size)
            assertEquals(50L, sink.progressFrames)
            assertEquals(1, fixture.player.currentProgressFlow.value)

            fixture.player.pause()
            settle()
            sink.quota = 100
            settle()
            assertEquals(100, sink.written.size)
            fixture.player.start()
            settle()
            assertEquals(200, sink.written.size)
            assertEquals(1, fixture.rack.s16Sizes.size)
            assertEquals(0, completions)
            sink.drained = true
            settle()
            assertEquals(1, completions)
            assertTrue(fixture.player.pauseFlow.value)
            assertEquals(1, sink.closeCount)
            assertEquals(1, fixture.decoders.single().closeCount)
            settle()
            assertEquals(1, completions)
        } finally {
            fixture.player.release()
            runCurrent()
        }
    }

    @Test
    fun s16CrossfadeKeepsSinkAndDoesNotCountOldPendingBlockAsNewProgress() = runTest {
        val hooks = PlaybackHooks().apply { tuning = PlaybackTuning({ true }, { 200 }) }
        val fixture = fixture(Kind.S16, hooks = hooks)
        try {
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            val sink = fixture.sinks.single() as PushSink
            assertEquals(4_096, sink.written.size)
            assertTrue(fixture.player.capabilities.crossfade)
            fixture.player.prepare(PlaybackSource("new"), true)
            settle()
            assertEquals(1, fixture.sinks.size)
            assertEquals(1, fixture.rack.prepareCount)
            assertEquals(0, fixture.player.currentProgressFlow.value)

            sink.quota = 4_096
            settle()
            assertEquals(8_192, sink.written.size)
            assertEquals(0, fixture.player.currentProgressFlow.value)
            sink.quota = 4_096
            settle()
            assertEquals(2_048 * 1_000 / 44_100, fixture.player.currentProgressFlow.value)
            assertEquals(1_000.toShort(), sink.written[8_192])
            assertEquals(sink.written[8_192], sink.written[8_193])
            assertTrue(sink.written.last().toInt() in 1_100..1_500)
            sink.quota = 4_096 * 5
            settle()
            assertEquals(1, fixture.decoders.first().closeCount)
            assertEquals(0, fixture.decoders.last().closeCount)
            assertEquals(1, fixture.sinks.size)
        } finally {
            fixture.player.release()
            runCurrent()
        }
    }

    @Test
    fun f32CrossfadeFadesTheOldTrackIntoTheNewOneOnTheConsumptionPath() = runTest {
        val hooks = PlaybackHooks().apply { tuning = PlaybackTuning({ true }, { 200 }) }
        val fixture = fixture(Kind.F32, hooks = hooks)
        try {
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            val sink = fixture.sinks.single() as PullSink
            assertTrue(fixture.player.capabilities.crossfade)
            assertEquals(2_048, sink.queuedFrames)

            sink.consume(2_048)
            settle()
            fixture.player.prepare(PlaybackSource("new"), true)
            settle()

            // 换曲保留同一个 sink 与已 prepare 的效果架，进度回到新曲起点。
            // The swap keeps one sink and one prepared rack while progress resets to the new track.
            assertEquals(1, fixture.sinks.size)
            assertEquals(1, fixture.rack.prepareCount)
            assertEquals(0, fixture.player.currentProgressFlow.value)

            val levels = mutableListOf<Float>()
            repeat(12) {
                val chunk = sink.consume(2_048)
                settle()
                if (chunk.isNotEmpty()) levels += chunk.first()
            }

            // 旧曲 0.5 淡出、新曲 0.25 淡入：混合从 0.5 单调下降，淡化结束后只剩新曲。
            // Old 0.5 fades out while new 0.25 fades in: the mix starts at 0.5, falls monotonically,
            // and settles on the new track once the fade ends.
            assertEquals(0.5f, levels.first(), 1e-6f)
            assertTrue(levels.zipWithNext().all { (before, after) -> after <= before + 1e-4f })
            assertEquals(0.25f, levels.last(), 1e-4f)
            assertEquals(1, fixture.decoders.first().closeCount)
            assertEquals(0, fixture.decoders.last().closeCount)
        } finally {
            fixture.player.release()
            runCurrent()
        }
    }

    @Test
    fun f32ProgressAndEffectsUseConsumedFramesAndEofWaitsForAnEmptyCallback() = runTest {
        val fixture = fixture(Kind.F32, totalFrames = 1_500)
        var completions = 0
        fixture.player.completionListener = { completions++ }
        try {
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            val sink = fixture.sinks.single() as PullSink
            assertTrue(fixture.player.capabilities.crossfade)
            assertEquals(1_500, sink.queuedFrames)
            assertEquals(0, fixture.player.currentProgressFlow.value)
            assertTrue(fixture.rack.f32Sizes.isEmpty())
            assertEquals(Triple(48_000, 2, 8_192), fixture.rack.context)

            fixture.rack.gain = 0.5f
            val first = sink.consume(1_000)
            settle()
            assertTrue(first.all { it == 0.25f })
            assertEquals(listOf(1_000), fixture.rack.f32Sizes)
            assertEquals(20, fixture.player.currentProgressFlow.value)
            assertEquals(0, completions)

            val tail = sink.consume(1_000)
            assertTrue(tail.take(1_000).all { it == 0.25f })
            assertTrue(tail.drop(1_000).all { it == 0f })
            settle()
            assertEquals(listOf(1_000, 500), fixture.rack.f32Sizes)
            assertEquals(0, completions)
            assertEquals(31, fixture.player.currentProgressFlow.value)
            sink.consume(1_000)
            settle()
            assertEquals(1, completions)
            assertTrue(fixture.player.pauseFlow.value)
            assertEquals(1, sink.closeCount)
        } finally {
            fixture.player.release()
            runCurrent()
        }
    }

    @Test
    fun formatMismatchAndSinkFailureStopPlaybackAndCloseOwnedResources() = runTest {
        for (kind in Kind.entries) {
            val fixture = fixture(kind, decoderFormat = PcmFormat(22_050, 2))
            val errors = mutableListOf<PlaybackError>()
            fixture.player.errorListener = { errors += it }
            try {
                fixture.player.prepare(PlaybackSource("old"), true)
                settle()
                assertTrue(fixture.player.pauseFlow.value)
                assertEquals(1, fixture.decoders.single().closeCount)
                assertTrue(fixture.sinks.isEmpty())
                assertTrue(errors.single().detail.orEmpty().contains("incompatible"))
            } finally {
                fixture.player.release()
                runCurrent()
            }
        }
        val fixture = fixture(Kind.F32)
        val errors = mutableListOf<PlaybackError>()
        fixture.player.errorListener = { errors += it }
        try {
            fixture.player.prepare(PlaybackSource("old"), true)
            settle()
            val sink = fixture.sinks.single() as PullSink
            sink.onFailure(IllegalStateException("renderer failed"))
            settle()
            assertEquals("renderer failed", errors.single().detail)
            assertTrue(fixture.player.pauseFlow.value)
            assertEquals(1, sink.closeCount)
            assertEquals(1, fixture.decoders.single().closeCount)
            assertEquals(0, fixture.rack.releaseCount)
        } finally {
            fixture.player.release()
            runCurrent()
        }
        assertEquals(1, fixture.rack.releaseCount)
    }

    @Test
    fun localizationReportsDownloadAndMetadataHooksWithoutOpeningAStream() = runTest {
        val source = PlaybackSource("https://example.test/music", sourceId = "library", itemKey = "track")
        val dataSource = FakeDataSource { _, progress ->
            progress(0.5f)
            progress(1f)
            "/cache/song.flac"
        }
        val downloads = mutableListOf<Triple<String, String, Float?>>()
        val cached = mutableListOf<List<String>>()
        val hooks = PlaybackHooks().apply {
            onPlaybackDownloadProgress = { id, key, fraction -> downloads += Triple(id, key, fraction) }
            onPlaybackFileCached = { path, name, id, key -> cached += listOf(path, name, id, key) }
        }
        val fixture = fixture(Kind.S16, dataSource = dataSource, hooks = hooks)
        try {
            fixture.player.prepare(source, false)
            settle()
            assertEquals(listOf(listOf("/cache/song.flac", "song.flac", "library", "track")), cached)
            assertEquals(listOf<Triple<String, String, Float?>>(Triple("library", "track", 0.5f), Triple("library", "track", 1f)), downloads)
            assertEquals(1, fixture.decoders.size)
            assertTrue(fixture.player.pauseFlow.value)
        } finally {
            fixture.player.release()
            runCurrent()
        }
    }

    @Test
    fun pipelineInfoPublishesTheLiveSinkUntilCleared() = runTest {
        for (kind in Kind.entries) {
            val fixture = fixture(kind)
            try {
                val idle = assertNotNull(fixture.player.audioPipelineInfo(), kind.name)
                assertEquals(FACTORY_BACKEND, idle.output?.backend, kind.name)
                assertEquals(false, idle.output?.streamActive, kind.name)
                assertEquals(TEST_DECODER_INFO, idle.decoder, kind.name)

                fixture.player.prepare(PlaybackSource("old"), true)
                settle()
                advanceOutput(fixture)
                val playing = assertNotNull(fixture.player.audioPipelineInfo(), kind.name)
                assertEquals(SINK_BACKEND, playing.output?.backend, kind.name)
                assertEquals(true, playing.output?.streamActive, kind.name)

                fixture.player.clearSource()
                settle()
                val cleared = assertNotNull(fixture.player.audioPipelineInfo(), kind.name)
                assertEquals(FACTORY_BACKEND, cleared.output?.backend, kind.name)
            } finally {
                fixture.player.release()
                runCurrent()
            }
        }
    }

    @Test
    fun purePlaybackTemporarilyOverridesProcessingButKeepsVolumeAndLivePreferences() {
        var pure = true
        var rate = 96_000
        var volume = 0.4f
        val tuning = PlaybackTuning(
            purePlayback = { pure },
            outputSampleRate = { rate },
            playbackSpeed = { 1.5f },
            volumeBalanceEnabled = { true },
            crossfadeEnabled = { true },
            outputGain = { volume },
        )
        assertNull(tuning.outputSampleRate())
        assertEquals(1f, tuning.playbackSpeed())
        assertFalse(tuning.crossfadeEnabled())
        assertFalse(tuning.volumeBalanceEnabled())
        assertEquals(0.4f, tuning.outputGain())
        volume = 0f
        rate = 88_200
        assertEquals(0f, tuning.outputGain())
        pure = false
        assertEquals(88_200, tuning.outputSampleRate())
        assertEquals(1.5f, tuning.playbackSpeed())
        assertTrue(tuning.crossfadeEnabled())
        assertTrue(tuning.volumeBalanceEnabled())
    }

    @Test
    fun purePlaybackBypassesEffectsOnPullAndRestoresOnReconfigure() = runTest {
        verifyPurePlayback(pull = true)
    }

    @Test
    fun purePlaybackBypassesEffectsOnPushAndRestoresOnReconfigure() = runTest {
        verifyPurePlayback(pull = false)
    }

    private suspend fun TestScope.verifyPurePlayback(pull: Boolean) {
        var pure = false
        var volume = 0.5f
        val hooks = PlaybackHooks().apply {
            tuning = PlaybackTuning(purePlayback = { pure }, outputSampleRate = { 96_000 }, outputGain = { volume })
        }
        val rack = TestRack().apply { gain = 0f }
        val source = AudioSourceInfo("flac", 48_000, 24, 2)
        val streams = mutableListOf<Boolean>()
        val seeks = mutableListOf<Long>()
        val sinks = mutableListOf<PullSink>()
        val player = createPcmF32MusicPlayer(
            object : PcmF32DecoderFactory {
                override val available = true
                override val unavailableReason: String? = null
                override fun open(localPath: String): PcmF32Decoder =
                    object : PcmF32Decoder by FloatDecoder(PcmFormat(48_000, 2), 480_000) {
                        override val sourceInfo = source
                        override fun seek(positionMs: Long): Boolean {
                            seeks += positionMs
                            return true
                        }
                    }
            },
            object : PcmF32SinkFactory {
                override val format = PcmFormat(48_000, 2)
                override val maxCallbackFrames = 4096
                override val supportsCustomSampleRate = true
                override val appliesEffectsOnPull = pull
                override fun resolveSampleRate(requestedSampleRate: Int) = requestedSampleRate
                override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
                    error("Expected stream settings")
                override fun open(
                    format: PcmFormat,
                    purePlayback: Boolean,
                    processPulled: (FloatArray, Int) -> Unit,
                    onFailure: (Throwable) -> Unit,
                ): PcmSink<FloatArray> {
                    streams += purePlayback
                    return PullSink(format, processPulled, onFailure).also { sinks += it }
                }
            },
            FakeDataSource(),
            EffectRackFactory { EffectRackComponents(rack) },
            hooks,
            StandardTestDispatcher(testScheduler),
        )
        try {
            assertTrue(player.capabilities.purePlayback)
            player.prepare(PlaybackSource("track"), true)
            settle()
            assertEquals(source, player.audioPipelineInfo()?.source)
            assertEquals(96_000, player.audioPipelineInfo()?.output?.sampleRate)
            assertTrue(sinks.last().consume(2048).all { it == 0f })
            settle()
            val position = player.currentProgressFlow.value
            assertTrue(position > 0)
            pure = true
            player.reconfigureOutput()
            settle()
            assertEquals(position.toLong(), seeks.last())
            assertEquals(true, player.audioPipelineInfo()?.purePlayback)
            assertEquals(48_000, player.audioPipelineInfo()?.output?.sampleRate)
            assertTrue(sinks.last().consume(2048).all { it == 0.25f })
            volume = 0f
            // A push sink can already have a fully processed block waiting for space.
            repeat(3) {
                settle()
                sinks.last().consume(2048)
            }
            settle()
            assertTrue(sinks.last().consume(1024).all { it == 0f })
            volume = 1f
            pure = false
            player.reconfigureOutput()
            settle()
            assertEquals(listOf(false, true, false), streams)
            assertEquals(96_000, player.audioPipelineInfo()?.output?.sampleRate)
            assertTrue(sinks.last().consume(1024).all { it == 0f })
            player.clearSource()
            settle()
            assertNull(player.audioPipelineInfo()?.source)
        } finally {
            player.release()
            runCurrent()
        }
    }

    @Test
    fun variableSampleRateSupportsAutoFixedReconfigureAndFallback() = runTest {
        var desiredRate: Int? = null
        val requestedDecoderRates = mutableListOf<Int?>()
        val openedSinkRates = mutableListOf<Int>()
        val sourceRates = mapOf("hi" to 96_000, "cd" to 44_100)
        val supportedRates = setOf(44_100, 48_000, 96_000)
        var failNextRate: Int? = null
        val hooks = PlaybackHooks().apply {
            tuning = PlaybackTuning(
                crossfadeEnabled = { true },
                crossfadeDurationMs = { 200 },
                outputSampleRate = { desiredRate },
            )
        }
        val decoders = mutableListOf<TestDecoder>()
        val sinks = mutableListOf<PullSink>()
        val rack = TestRack()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val player = createPcmF32MusicPlayer(
            object : PcmF32DecoderFactory {
                override val available = true
                override val unavailableReason: String? = null
                override val info = TEST_DECODER_INFO
                override fun open(localPath: String): PcmF32Decoder = error("Expected sample-rate overload")
                override fun open(localPath: String, sampleRate: Int?): PcmF32Decoder {
                    requestedDecoderRates += sampleRate
                    val actualRate = sampleRate ?: sourceRates.getValue(localPath)
                    return FloatDecoder(PcmFormat(actualRate, 2), actualRate * 10).also { decoders += it }
                }
            },
            object : PcmF32SinkFactory {
                override val format = PcmFormat(48_000, 2)
                override val maxCallbackFrames = 8_192
                override val supportsCustomSampleRate = true
                override fun resolveSampleRate(requestedSampleRate: Int): Int =
                    if (requestedSampleRate in supportedRates) requestedSampleRate else format.sampleRate
                override fun describe(requestedSampleRate: Int?) = AudioOutputInfo(
                    backend = FACTORY_BACKEND,
                    sampleRate = requestedSampleRate?.let(::resolveSampleRate),
                    channels = format.channels,
                    encoding = null,
                )
                override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
                    error("Expected format overload")
                override fun open(
                    format: PcmFormat,
                    processPulled: (FloatArray, Int) -> Unit,
                    onFailure: (Throwable) -> Unit,
                ): PcmSink<FloatArray> {
                    if (failNextRate == format.sampleRate) {
                        failNextRate = null
                        throw IllegalStateException("Rate rejected by device")
                    }
                    openedSinkRates += format.sampleRate
                    return PullSink(format, processPulled, onFailure).also { sinks += it }
                }
            },
            FakeDataSource(),
            EffectRackFactory { EffectRackComponents(rack, limiterAvailable = true) },
            hooks,
            dispatcher,
        )
        try {
            assertTrue(player.capabilities.outputSampleRate)
            // 空闲自动模式返回 null，指定模式返回目标采样率
            assertNull(player.audioPipelineInfo()?.output?.sampleRate)
            desiredRate = 176_400
            assertEquals(48_000, player.audioPipelineInfo()?.output?.sampleRate)

            // 自动模式播放 96 kHz 音源：直接以 96 kHz 解码和建流
            desiredRate = null
            player.prepare(PlaybackSource("hi"), true)
            settle()
            assertEquals(listOf<Int?>(null), requestedDecoderRates)
            assertEquals(listOf(96_000), openedSinkRates)
            assertEquals(96_000, player.audioPipelineInfo()?.output?.sampleRate)

            // 切到不同采样率歌曲（44.1 kHz）时不走交叉淡化，直接重开 sink
            player.prepare(PlaybackSource("cd"), true)
            settle()
            assertEquals(listOf(96_000, 44_100), openedSinkRates)
            assertEquals(1, sinks.first().closeCount)
            sinks.last().consume(2_048)
            settle()
            val beforeReconfigure = player.currentProgressFlow.value
            assertTrue(beforeReconfigure > 0)

            // 运行期切换到指定 96 kHz：保持进度并重开
            desiredRate = 96_000
            player.reconfigureOutput()
            settle()
            assertEquals(96_000, openedSinkRates.last())
            assertEquals(96_000, player.audioPipelineInfo()?.output?.sampleRate)
            assertEquals(listOf(beforeReconfigure.toLong()), decoders.last().seeks)

            // 声明支持但实际建流失败时，回退默认 48 kHz（先清空确保触发新建 sink）
            player.clearSource()
            settle()
            failNextRate = 96_000
            player.prepare(PlaybackSource("hi"), true)
            settle()
            assertEquals(48_000, openedSinkRates.last())
            assertEquals(48_000, player.audioPipelineInfo()?.output?.sampleRate)
            // 验证回退期间保持进度和正常打开
            assertTrue(openedSinkRates.contains(48_000))
        } finally {
            player.release()
            runCurrent()
        }
    }

    @Test
    fun pushModeFloatSinkAppliesEffectsOncePerBlockEvenWithPartialWrites() = runTest {
        var pullCallbackCount = 0
        var rackProcessCalls = 0
        val sinkWrites = mutableListOf<Int>()
        val rack = object : EffectRack {
            override fun prepare(sampleRate: Int, channels: Int, maxBlockFrames: Int) {}
            override fun processPcm16(buffer: ShortArray, sampleCount: Int, channels: Int) = error("Unexpected PCM16")
            override fun process(buffer: FloatArray, frames: Int) {
                rackProcessCalls++
            }
            override fun reset() {}
            override fun release() {}
        }
        val pushSink = object : TestSink<FloatArray>(PcmFormat(48_000, 2)) {
            private var quota = 1_024
            private var writtenSamples = 0L
            override val progressFrames: Long get() = writtenSamples / format.channels
            override fun write(buffer: FloatArray, offsetSamples: Int, sampleCount: Int): Int {
                val count = minOf(quota, sampleCount)
                quota -= count
                writtenSamples += count
                if (count > 0) sinkWrites += count
                return count
            }
            override fun isDrained() = true
            override fun advanceOutput() {
                quota += 1_024
            }
        }
        val player = createPcmF32MusicPlayer(
            object : PcmF32DecoderFactory {
                override val available = true
                override val unavailableReason: String? = null
                override fun open(localPath: String): PcmF32Decoder = FloatDecoder(PcmFormat(48_000, 2), 2_048)
            },
            object : PcmF32SinkFactory {
                override val format = PcmFormat(48_000, 2)
                override val maxCallbackFrames = 2_048
                override val appliesEffectsOnPull = false
                override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
                    pushSink
            },
            FakeDataSource(),
            EffectRackFactory { EffectRackComponents(rack, limiterAvailable = true) },
            PlaybackHooks(),
            StandardTestDispatcher(testScheduler),
        )
        try {
            player.prepare(PlaybackSource("song"), true)
            settle()
            // 第一块 2048 帧（4096 样本）只写入 1024 样本，继续推进 3 次后才写完这一块。
            assertEquals(1, rackProcessCalls)
            assertEquals(0, pullCallbackCount)
            repeat(3) {
                pushSink.advanceOutput()
                settle()
            }
            assertEquals(1, rackProcessCalls, "Partial writes must not re-run effects on the same block")
            assertEquals(4, sinkWrites.size)
            assertEquals(4_096, sinkWrites.sum())
            assertEquals(0, pullCallbackCount)
        } finally {
            player.release()
            runCurrent()
        }
    }

    @Test
    fun floatPlayerExposesLevelReplayGainAndResamplerCapabilities() = runTest {
        var volumeBalanceEnabled = true
        var speed = 1.0f
        var desiredRate: Int? = 96_000
        val hooks = PlaybackHooks().apply {
            tuning = PlaybackTuning(
                outputSampleRate = { desiredRate },
                playbackSpeed = { speed },
                volumeBalanceEnabled = { volumeBalanceEnabled },
                resamplerQuality = { com.zxhhyj.sae.platform.audio.ResamplerQuality.SINC_16 },
            )
        }
        val written = mutableListOf<Float>()
        val openedRates = mutableListOf<Int>()
        var lastSink: TestSink<FloatArray>? = null
        val player = createPcmF32MusicPlayer(
            object : PcmF32DecoderFactory {
                override val available = true
                override val unavailableReason: String? = null
                override val info = TEST_DECODER_INFO
                override fun open(localPath: String): PcmF32Decoder =
                    object : TestDecoder(PcmFormat(44_100, 2), 44_100), PcmF32Decoder {
                        override val replayGainDb: Float = -6.0f
                        override fun read(target: FloatArray, maxFrames: Int): Int {
                            val frames = readSamples(minOf(maxFrames, 512) * format.channels) / format.channels
                            target.fill(0.8f, toIndex = frames * format.channels)
                            return frames
                        }
                    }
            },
            object : PcmF32SinkFactory {
                override val format = PcmFormat(48_000, 2)
                override val maxCallbackFrames = 2_048
                override val supportsCustomSampleRate = true
                override val appliesEffectsOnPull = false
                override fun resolveSampleRate(requestedSampleRate: Int): Int = requestedSampleRate
                override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
                    error("Expected format overload")
                override fun open(format: PcmFormat, processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> {
                    openedRates += format.sampleRate
                    return object : TestSink<FloatArray>(format) {
                        private var frames = 0L
                        private var quota = 8_192
                        override val progressFrames: Long get() = frames
                        override fun write(buffer: FloatArray, offsetSamples: Int, sampleCount: Int): Int {
                            val count = minOf(quota, sampleCount)
                            repeat(count) { written += buffer[offsetSamples + it] }
                            quota -= count
                            frames += count / format.channels
                            return count
                        }
                        override fun isDrained() = true
                        override fun advanceOutput() {
                            quota += 8_192
                        }
                    }.also { lastSink = it }
                }
            },
            FakeDataSource(),
            EffectRackFactory { EffectRackComponents(TestRack(), limiterAvailable = true) },
            hooks,
            StandardTestDispatcher(testScheduler),
        )
        try {
            assertTrue(player.capabilities.tempo)
            assertTrue(player.capabilities.volumeBalance)
            assertTrue(player.capabilities.resamplerQuality)
            assertTrue(player.capabilities.audioLevel)
            assertTrue(player.capabilities.volumeControl)
            assertEquals(null, player.audioLevel())
            assertEquals(null, player.activeReplayGainDb())

            player.prepare(PlaybackSource("gain"), true)
            settle()
            assertEquals(96_000, openedRates.last())
            assertEquals(-6.0f, player.activeReplayGainDb())
            val level = player.audioLevel()
            assertTrue(level != null && level.peakDb > -30f, "Expected active audio level, got $level")
            // 0.8 * 10^(-6/20) ≈ 0.40095；跳过重采样起始瞬态后采样校验。
            assertTrue(written.drop(200).take(100).all { kotlin.math.abs(it - 0.40095f) < 0.03f })

            player.pause()
            settle()
            assertEquals(null, player.audioLevel())

            // 关闭音量平衡并切换 2x 变速后继续播放应保持正常输出。
            volumeBalanceEnabled = false
            speed = 2.0f
            player.start()
            settle()
            lastSink?.advanceOutput()
            settle()
            assertTrue(player.audioLevel() != null)

            player.clearSource()
            settle()
            assertEquals(null, player.audioLevel())
            assertEquals(null, player.activeReplayGainDb())
        } finally {
            player.release()
            runCurrent()
        }
    }

    private fun TestScope.settle() {
        repeat(3) {
            runCurrent()
            advanceTimeBy(5)
        }
        runCurrent()
    }

    private fun TestScope.advanceOutput(fixture: Fixture) {
        fixture.sinks.last().advanceOutput()
        settle()
    }

    private fun TestScope.fixture(
        kind: Kind,
        totalFrames: Int? = null,
        initialQuota: Int = 4_096,
        decoderFormat: PcmFormat? = null,
        dataSource: MediaDataSource = FakeDataSource(),
        hooks: PlaybackHooks = PlaybackHooks(),
    ): Fixture {
        val format = if (kind == Kind.S16) PcmFormat(44_100, 2) else PcmFormat(48_000, 2)
        val frames = totalFrames ?: format.sampleRate * 10
        val decoders = mutableListOf<TestDecoder>()
        val sinks = mutableListOf<TestSink<*>>()
        val rack = TestRack()
        val effectFactory = EffectRackFactory { EffectRackComponents(rack, limiterAvailable = true) }
        val dispatcher = StandardTestDispatcher(testScheduler)
        lateinit var fixture: Fixture
        val player = when (kind) {
            Kind.S16 -> createPcm16MusicPlayer(
                object : Pcm16DecoderFactory {
                    override val available = true
                    override val unavailableReason: String? = null
                    override val info = TEST_DECODER_INFO
                    override fun open(localPath: String): Pcm16Decoder {
                        val decoder = ShortDecoder(decoderFormat ?: format, frames, if (localPath == "new") 2_000 else 1_000)
                        decoders += decoder
                        fixture.onOpen?.invoke(localPath)
                        return decoder
                    }
                },
                object : Pcm16SinkFactory {
                    override val format = PcmFormat(44_100, 2)
                    override fun describe() = AudioOutputInfo(FACTORY_BACKEND, format.sampleRate, format.channels, null)
                    override fun open(onFailure: (Throwable) -> Unit): PcmSink<ShortArray> =
                        PushSink(format, initialQuota).also { sinks += it }
                },
                dataSource, effectFactory, hooks, dispatcher,
            )
            Kind.F32 -> createPcmF32MusicPlayer(
                object : PcmF32DecoderFactory {
                    override val available = true
                    override val unavailableReason: String? = null
                    override val info = TEST_DECODER_INFO
                    override fun open(localPath: String): PcmF32Decoder {
                        val decoder = FloatDecoder(decoderFormat ?: format, frames, if (localPath == "new") 0.25f else 0.5f)
                        decoders += decoder
                        fixture.onOpen?.invoke(localPath)
                        return decoder
                    }
                },
                object : PcmF32SinkFactory {
                    override val format = PcmFormat(48_000, 2)
                    override val maxCallbackFrames = 8_192
                    override fun describe() = AudioOutputInfo(FACTORY_BACKEND, format.sampleRate, format.channels, null)
                    override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
                        PullSink(format, processPulled, onFailure).also { sinks += it }
                },
                dataSource, effectFactory, hooks, dispatcher,
            )
        }
        fixture = Fixture(player, decoders, sinks, rack)
        return fixture
    }

    private class Fixture(
        val player: MusicPlayer,
        val decoders: List<TestDecoder>,
        val sinks: List<TestSink<*>>,
        val rack: TestRack,
    ) {
        var onOpen: ((String) -> Unit)? = null
    }

    private class FakeDataSource(
        private val resolve: suspend (PlaybackSource, (Float?) -> Unit) -> String = { source, _ -> source.uri },
    ) : MediaDataSource {
        override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String = resolve(source, onProgress)
        override suspend fun open(source: PlaybackSource, offset: Long): MediaReadSession = error("Expected localize, not open")
        override fun listCachedFiles(): Map<String, String> = emptyMap()
    }

    private abstract class TestDecoder(final override val format: PcmFormat, frames: Int) : AudioDecoder {
        private val totalSamples = frames * format.channels
        private var cursor = 0
        val seeks = mutableListOf<Long>()
        var closeCount = 0
        override val durationMs = frames * 1_000L / format.sampleRate

        protected fun readSamples(maxSamples: Int): Int {
            check(closeCount == 0)
            val count = minOf(totalSamples - cursor, maxSamples)
            cursor += count
            return count
        }

        override fun seek(positionMs: Long): Boolean {
            seeks += positionMs
            cursor = (positionMs * format.sampleRate / 1_000 * format.channels).coerceAtMost(totalSamples.toLong()).toInt()
            return true
        }

        override fun close() {
            closeCount++
        }
    }

    private class ShortDecoder(format: PcmFormat, frames: Int, private val value: Int) : TestDecoder(format, frames), Pcm16Decoder {
        override fun read(target: ShortArray, maxShorts: Int): Int = readSamples(minOf(maxShorts, 1_023)).also {
            target.fill(value.toShort(), toIndex = it)
        }
    }

    private class FloatDecoder(format: PcmFormat, frames: Int, private val value: Float = 0.5f) : TestDecoder(format, frames), PcmF32Decoder {
        override fun read(target: FloatArray, maxFrames: Int): Int =
            (readSamples(minOf(maxFrames, 480) * format.channels) / format.channels).also {
                target.fill(value, toIndex = it * format.channels)
            }
    }

    private abstract class TestSink<B : Any>(override val format: PcmFormat) : PcmSink<B> {
        var closeCount = 0
        protected var playing = false

        override fun start() { playing = true }
        override fun pause() { playing = false }
        override fun close() { closeCount++; playing = false }
        override fun describe() = AudioOutputInfo(SINK_BACKEND, format.sampleRate, format.channels, null, streamActive = true)
        abstract fun advanceOutput()
    }

    private class PushSink(format: PcmFormat, var quota: Int) : TestSink<ShortArray>(format) {
        val written = mutableListOf<Short>()
        var drained = false
        override val progressFrames: Long get() = written.size.toLong() / format.channels
        override fun write(buffer: ShortArray, offsetSamples: Int, sampleCount: Int): Int {
            check(playing)
            val count = minOf(quota, sampleCount)
            repeat(count) { written += buffer[offsetSamples + it] }
            quota -= count
            return count
        }
        override fun isDrained() = drained
        override fun advanceOutput() { quota += 4_096 }
    }

    private class PullSink(
        format: PcmFormat,
        private val process: (FloatArray, Int) -> Unit,
        val onFailure: (Throwable) -> Unit,
    ) : TestSink<FloatArray>(format) {
        private val samples = ArrayDeque<Float>()
        private var submittedFrames = 0L
        private var consumedFrames = 0L
        private var emptyAt = -1L
        val queuedFrames: Int get() = samples.size / format.channels
        override val progressFrames: Long get() = consumedFrames
        override fun write(buffer: FloatArray, offsetSamples: Int, sampleCount: Int): Int {
            check(playing)
            val count = minOf(4_096 - samples.size, sampleCount)
            repeat(count) { samples.addLast(buffer[offsetSamples + it]) }
            submittedFrames += count / format.channels
            return count
        }
        fun consume(frames: Int): FloatArray {
            check(playing)
            val actual = minOf(frames, queuedFrames)
            val result = FloatArray(frames * format.channels)
            repeat(actual * format.channels) { result[it] = samples.removeFirst() }
            if (actual > 0) {
                process(result, actual)
                consumedFrames += actual
                emptyAt = -1L
            } else {
                emptyAt = consumedFrames
            }
            return result
        }
        override fun isDrained() = consumedFrames == submittedFrames && emptyAt == submittedFrames
        override fun advanceOutput() { consume(1_024) }
    }

    private class TestRack : EffectRack {
        var context: Triple<Int, Int, Int>? = null
        var prepareCount = 0
        var releaseCount = 0
        var gain = 1f
        val s16Sizes = mutableListOf<Int>()
        val f32Sizes = mutableListOf<Int>()
        override fun prepare(sampleRate: Int, channels: Int, maxBlockFrames: Int) {
            prepareCount++
            context = Triple(sampleRate, channels, maxBlockFrames)
        }
        override fun processPcm16(buffer: ShortArray, sampleCount: Int, channels: Int) { s16Sizes += sampleCount }
        override fun process(buffer: FloatArray, frames: Int) {
            f32Sizes += frames
            repeat(frames * checkNotNull(context).second) { buffer[it] *= gain }
        }
        override fun reset() = Unit
        override fun release() { releaseCount++ }
    }
}

private const val FACTORY_BACKEND = "test-factory"
private const val SINK_BACKEND = "test-sink"
private val TEST_DECODER_INFO = AudioDecoderInfo(backend = "test", version = "1", available = true, codecs = listOf("FLAC"))
