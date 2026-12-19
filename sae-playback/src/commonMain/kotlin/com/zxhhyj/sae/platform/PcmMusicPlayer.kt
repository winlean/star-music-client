@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.zxhhyj.sae.platform

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.playback.PlaybackErrorClassifier
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import com.zxhhyj.sae.platform.audio.AudioCapabilities
import com.zxhhyj.sae.platform.audio.AudioDecoder
import com.zxhhyj.sae.platform.audio.EffectRack
import com.zxhhyj.sae.platform.audio.EffectRackFactory
import com.zxhhyj.sae.platform.audio.Pcm16Decoder
import com.zxhhyj.sae.platform.audio.Pcm16DecoderFactory
import com.zxhhyj.sae.platform.audio.Pcm16SinkFactory
import com.zxhhyj.sae.platform.audio.PcmF32Decoder
import com.zxhhyj.sae.platform.audio.PcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmF32SinkFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import com.zxhhyj.sae.platform.audio.PcmSink
import com.zxhhyj.sae.platform.audio.PcmTransportIntent
import com.zxhhyj.sae.platform.audio.mixF32Ramp
import com.zxhhyj.sae.platform.audio.mixPcmRamp
import com.zxhhyj.sae.platform.audio.readPcmBlock
import com.zxhhyj.sae.platform.audio.readPcmFrames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

fun createPcm16MusicPlayer(
    decoderFactory: Pcm16DecoderFactory,
    sinkFactory: Pcm16SinkFactory,
    dataSource: MediaDataSource,
    effectRackFactory: EffectRackFactory,
    hooks: PlaybackHooks = PlaybackHooks(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): MusicPlayer = PcmMusicPlayer(
    Pcm16Path(sinkFactory), decoderFactory::open, { decoderFactory.unavailableReason },
    dataSource, effectRackFactory, hooks, dispatcher,
)

fun createPcmF32MusicPlayer(
    decoderFactory: PcmF32DecoderFactory,
    sinkFactory: PcmF32SinkFactory,
    dataSource: MediaDataSource,
    effectRackFactory: EffectRackFactory,
    hooks: PlaybackHooks = PlaybackHooks(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): MusicPlayer = PcmMusicPlayer(
    PcmF32Path(sinkFactory), decoderFactory::open, { decoderFactory.unavailableReason },
    dataSource, effectRackFactory, hooks, dispatcher,
)

private const val BLOCK_FRAMES = 2_048

private class PcmTrack<D : AudioDecoder>(
    val decoder: D,
    val startMs: Int,
    val durationMs: Int,
) : AutoCloseable {
    var gain = 1f
    var eof = false
    var framesSubmitted = 0L
    var firstSinkFrame: Long? = null

    override fun close() = decoder.close()
}

private interface PcmPath<D : AudioDecoder, B : Any> {
    val format: PcmFormat
    val crossfade: Boolean
    val effectBlockFrames: Int
    val output: B

    fun beginBlock()
    fun decode(track: PcmTrack<D>, requestedSamples: Int, targetGain: Float, step: Float): Int
    fun finishBlock(rack: EffectRack, samples: Int)
    fun openSink(rack: EffectRack, onFailure: (Throwable) -> Unit): PcmSink<B>
}

private class Pcm16Path(private val sinkFactory: Pcm16SinkFactory) : PcmPath<Pcm16Decoder, ShortArray> {
    override val format = sinkFactory.format
    override val crossfade = true
    override val effectBlockFrames = BLOCK_FRAMES
    override val output = ShortArray(BLOCK_FRAMES * format.channels)
    private val decoded = ShortArray(output.size)
    private val scratch = ShortArray(output.size)
    private val mix = FloatArray(output.size)

    override fun beginBlock() = mix.fill(0f)

    override fun decode(track: PcmTrack<Pcm16Decoder>, requestedSamples: Int, targetGain: Float, step: Float): Int {
        val count = readPcmBlock(decoded, scratch, requestedSamples, track.decoder::read)
        check(count % format.channels == 0) { "Decoder returned an incomplete PCM frame" }
        track.eof = count < requestedSamples
        track.gain = mixPcmRamp(decoded, count, format.channels, mix, track.gain, targetGain, step)
        return count
    }

    override fun finishBlock(rack: EffectRack, samples: Int) {
        for (index in 0 until samples) {
            output[index] = mix[index].roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        rack.processPcm16(output, samples, format.channels)
    }

    override fun openSink(rack: EffectRack, onFailure: (Throwable) -> Unit): PcmSink<ShortArray> =
        sinkFactory.open(onFailure)
}

private class PcmF32Path(private val sinkFactory: PcmF32SinkFactory) : PcmPath<PcmF32Decoder, FloatArray> {
    override val format = sinkFactory.format
    override val crossfade = true
    override val effectBlockFrames = maxOf(BLOCK_FRAMES, sinkFactory.maxCallbackFrames)
    override val output = FloatArray(BLOCK_FRAMES * format.channels)
    private val decoded = FloatArray(output.size)
    private val scratch = FloatArray(output.size)
    private val mix = FloatArray(output.size)

    override fun beginBlock() = mix.fill(0f)

    override fun decode(track: PcmTrack<PcmF32Decoder>, requestedSamples: Int, targetGain: Float, step: Float): Int {
        val requestedFrames = requestedSamples / format.channels
        val frames = readPcmFrames(decoded, scratch, format.channels, requestedFrames, track.decoder::read)
        track.eof = frames < requestedFrames
        val count = frames * format.channels
        track.gain = mixF32Ramp(decoded, count, format.channels, mix, track.gain, targetGain, step)
        return count
    }

    // 拉取式输出端在消费时应用效果，因此这里只拷贝混合后的原始采样。
    // Pull sinks apply effects at consumption time, so only the mixed raw block is copied here.
    override fun finishBlock(rack: EffectRack, samples: Int) {
        mix.copyInto(output, destinationOffset = 0, startIndex = 0, endIndex = samples)
    }

    override fun openSink(rack: EffectRack, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
        sinkFactory.open(rack::process, onFailure)
}

private sealed interface Command<out D : AudioDecoder> {
    data class Prepare(val source: PlaybackSource, val play: Boolean) : Command<Nothing>
    data class Seek(val positionMs: Int) : Command<Nothing>
    data class Play(val enabled: Boolean) : Command<Nothing>
    data class Loaded<D : AudioDecoder>(val requestId: Long, val track: PcmTrack<D>) : Command<D>
    data class Failed(val requestId: Long, val error: Throwable) : Command<Nothing>
    data class SinkFailed(val generation: Long, val error: Throwable) : Command<Nothing>
    object Clear : Command<Nothing>
}

private class PcmMusicPlayer<D : AudioDecoder, B : Any>(
    private val path: PcmPath<D, B>,
    private val openDecoder: (String) -> D?,
    private val unavailableReason: () -> String?,
    private val dataSource: MediaDataSource,
    effectRackFactory: EffectRackFactory,
    private val hooks: PlaybackHooks,
    dispatcher: CoroutineDispatcher,
) : MusicPlayer {
    private val effectComponents = effectRackFactory.create()
    private val rack = effectComponents.rack
    override val equalizer: Equalizer? get() = effectComponents.equalizer
    override val spatialAudio: SpatialAudioControl? get() = effectComponents.spatialAudio
    override val capabilities = AudioCapabilities(
        crossfade = path.crossfade,
        equalizer = equalizer != null,
        limiter = effectComponents.limiterAvailable,
        spatial = spatialAudio != null,
    )

    private val playerScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val commands = Channel<Command<D>>(Channel.UNLIMITED, onUndeliveredElement = { command ->
        if (command is Command.Loaded) command.track.close()
    })

    private val _pauseFlow = MutableStateFlow(true)
    override val pauseFlow: StateFlow<Boolean> = _pauseFlow

    private val _currentProgressFlow = MutableStateFlow(0)
    override val currentProgressFlow: StateFlow<Int> = _currentProgressFlow

    private val _songDurationFlow = MutableStateFlow(0)
    override val songDurationFlow: StateFlow<Int> = _songDurationFlow

    @Volatile
    override var errorListener: ((PlaybackError) -> Unit)? = null
    @Volatile
    override var completionListener: (() -> Unit)? = null

    init {
        require(path.format.sampleRate > 0 && path.format.channels > 0)
        playerScope.launch(start = CoroutineStart.UNDISPATCHED) { Transport().run() }
    }

    override fun prepare(source: PlaybackSource, playWhenReady: Boolean) {
        commands.trySend(Command.Prepare(source, playWhenReady))
    }

    override fun start() {
        commands.trySend(Command.Play(true))
    }

    override fun pause() {
        commands.trySend(Command.Play(false))
    }

    override fun seekTo(position: Int) {
        commands.trySend(Command.Seek(position.coerceAtLeast(0)))
    }

    override fun clearSource() {
        commands.trySend(Command.Clear)
    }

    override fun release() {
        try {
            commands.cancel()
        } finally {
            playerScope.cancel()
        }
    }

    private suspend fun localize(source: PlaybackSource): String {
        val context = currentCoroutineContext()
        val sourceId = source.sourceId
        val itemKey = source.itemKey
        return dataSource.localize(source) { fraction ->
            if (context.isActive && sourceId != null && itemKey != null) {
                hooks.onPlaybackDownloadProgress?.invoke(sourceId, itemKey, fraction)
            }
        }
    }

    private suspend fun reportCached(source: PlaybackSource, path: String) {
        val sourceId = source.sourceId ?: return
        val itemKey = source.itemKey ?: return
        hooks.onPlaybackFileCached?.invoke(path, path.substringAfterLast('/').substringAfterLast('\\'), sourceId, itemKey)
    }

    /** One coroutine owns the installed decoders, pending PCM block and sink lifecycle. */
    private inner class Transport {
        private val format = path.format
        private val blockSamples = BLOCK_FRAMES * format.channels
        private var sink: PcmSink<B>? = null
        private var sinkGeneration = 0L
        private var sinkSamplesSubmitted = 0L
        private var current: PcmTrack<D>? = null
        private var fadingOut: PcmTrack<D>? = null
        private var fadeStep = 0f
        private var outputSize = 0
        private var outputOffset = 0
        private var currentInBlock: PcmTrack<D>? = null
        private var currentSamplesInBlock = 0

        private var source: PlaybackSource? = null
        private var loadJob: Job? = null
        private val intent = PcmTransportIntent()
        private var fadeOnArrival = false

        suspend fun run() {
            try {
                while (currentCoroutineContext().isActive) {
                    val queued = commands.tryReceive()
                    val command = queued.getOrNull()
                    if (command != null) {
                        handle(command)
                        continue
                    }
                    if (queued.isClosed) break
                    if (!intent.playing || current == null) {
                        handle(commands.receiveCatching().getOrNull() ?: break)
                    } else if (!pump()) {
                        delay(5)
                    }
                }
            } finally {
                loadJob?.cancel()
                try {
                    commands.cancel()
                } finally {
                    try {
                        clearAudio()
                    } finally {
                        withContext(NonCancellable) {
                            val lastSource = source
                            if (lastSource != null) {
                                try {
                                    dataSource.releaseSource(lastSource)
                                } catch (_: Throwable) {
                                }
                            }
                        }
                        _pauseFlow.value = true
                        rack.release()
                    }
                }
            }
        }

        private suspend fun handle(command: Command<D>) {
            try {
                when (command) {
                    is Command.Prepare -> {
                        val crossfade = path.crossfade && command.play && intent.playing && current?.eof == false &&
                            source != command.source && hooks.tuning.crossfadeEnabled()
                        intent.setPlaying(command.play)
                        _songDurationFlow.value = 0
                        load(command.source, positionMs = 0, crossfade = crossfade, refreshMetadata = true)
                    }
                    is Command.Seek -> source?.let { load(it, command.positionMs, crossfade = false) }
                    is Command.Play -> {
                        if (source == null) return
                        val changed = intent.playing != command.enabled
                        intent.setPlaying(command.enabled)
                        if (changed) {
                            if (command.enabled) sink?.start() else sink?.pause()
                        }
                        if (!command.enabled) current?.let(::updateProgress)
                        if (command.enabled && current == null && !intent.isLoading) {
                            source?.let { load(it, positionMs = 0, crossfade = false) }
                        }
                    }
                    is Command.Loaded -> install(command)
                    is Command.Failed -> if (intent.finishLoad(command.requestId)) fail(command.error)
                    is Command.SinkFailed -> if (command.generation == sinkGeneration && sink != null) fail(command.error)
                    is Command.Clear -> {
                        loadJob?.cancel()
                        loadJob = null
                        intent.stop()
                        clearAudio()
                        source?.let { dataSource.releaseSource(it) }
                        source = null
                        _songDurationFlow.value = 0
                        _currentProgressFlow.value = 0
                    }
                }
                _pauseFlow.value = !intent.playing
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                fail(error)
            }
        }

        private suspend fun load(next: PlaybackSource, positionMs: Int, crossfade: Boolean, refreshMetadata: Boolean = false) {
            val previous = source
            val requestId = intent.beginLoad()
            loadJob?.cancel()
            loadJob = null
            if (previous != null && previous != next) dataSource.releaseSource(previous)
            source = next
            fadeOnArrival = crossfade
            if (!crossfade) clearAudio()
            _currentProgressFlow.value = positionMs
            loadJob = playerScope.launch {
                var decoder: D? = null
                try {
                    val localPath = localize(next)
                    ensureActive()
                    if (refreshMetadata) reportCached(next, localPath)
                    ensureActive()
                    val opened = openDecoder(localPath) ?: throw DecoderUnavailableException(
                        unavailableReason() ?: "Unable to open audio with the decoder factory",
                    )
                    decoder = opened
                    check(opened.format == format) {
                        "Decoder PCM format ${opened.format} is incompatible with sink format $format"
                    }
                    val durationMs = opened.durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    val target = if (durationMs > 0) positionMs.coerceAtMost(durationMs) else positionMs
                    check(target == 0 || opened.seek(target.toLong())) { "Audio decoder could not seek to the requested position" }
                    ensureActive()
                    val loaded = Command.Loaded(requestId, PcmTrack(opened, target, durationMs))
                    if (commands.trySend(loaded).isSuccess) decoder = null
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    commands.trySend(Command.Failed(requestId, error))
                } finally {
                    decoder?.close()
                }
            }
        }

        private fun install(loaded: Command.Loaded<D>) {
            if (!intent.finishLoad(loaded.requestId)) {
                loaded.track.close()
                return
            }
            loadJob = null
            try {
                if (fadeOnArrival && intent.playing && current?.eof == false) {
                    val duration = hooks.tuning.crossfadeDurationMs().coerceIn(200, 3_000)
                    val previousFade = fadingOut
                    fadingOut = null
                    previousFade?.close()
                    fadingOut = current
                    fadeStep = 1f / (format.sampleRate * duration / 1000)
                    loaded.track.gain = 0f
                } else {
                    clearAudio()
                }
                current = loaded.track
            } catch (error: Throwable) {
                loaded.track.close()
                throw error
            }
            _songDurationFlow.value = loaded.track.durationMs
            _currentProgressFlow.value = loaded.track.startMs
        }

        private suspend fun pump(): Boolean {
            try {
                val active = checkNotNull(current)
                updateProgress(active)
                if (outputOffset == outputSize) {
                    fillOutput(active)
                    if (outputSize == 0) {
                        if (!intent.isLoading && (sink?.isDrained() != false)) complete(active)
                        return false
                    }
                }
                val device = checkNotNull(sink)
                val requested = outputSize - outputOffset
                val written = device.write(path.output, outputOffset, requested)
                check(written in 0..requested) { "PCM sink returned $written for $requested requested samples" }
                if (written == 0) return false
                recordWritten(written)
                updateProgress(active)
                return true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                fail(error)
                return false
            }
        }

        private fun complete(active: PcmTrack<D>) {
            updateProgress(active)
            intent.setPlaying(false)
            _pauseFlow.value = true
            if (active.durationMs > 0) _currentProgressFlow.value = active.durationMs
            clearAudio()
            completionListener?.invoke()
        }

        private fun fillOutput(active: PcmTrack<D>) {
            path.beginBlock()
            val activeCount = if (active.eof) 0 else path.decode(active, blockSamples, targetGain = 1f, fadeStep)
            val oldCount = fadingOut?.let { previous ->
                // A muted or exhausted old track must not extend the new track's tail.
                val count = if (previous.eof || previous.gain <= 0f || activeCount == 0) 0
                    else path.decode(previous, activeCount, targetGain = 0f, -fadeStep)
                if (count == 0 || previous.eof || previous.gain <= 0f) {
                    fadingOut = null
                    previous.close()
                }
                count
            } ?: 0
            outputOffset = 0
            outputSize = maxOf(activeCount, oldCount)
            currentInBlock = active
            currentSamplesInBlock = activeCount
            if (outputSize > 0) {
                if (sink == null) {
                    rack.prepare(format.sampleRate, format.channels, path.effectBlockFrames)
                    val generation = ++sinkGeneration
                    val opened = path.openSink(rack) { error -> commands.trySend(Command.SinkFailed(generation, error)) }
                    sink = opened
                    check(opened.format == format) { "Opened sink has unexpected PCM format ${opened.format}" }
                    opened.start()
                }
                if (active.firstSinkFrame == null) active.firstSinkFrame = sinkSamplesSubmitted / format.channels
                path.finishBlock(rack, outputSize)
            }
        }

        private fun recordWritten(count: Int) {
            val previousOffset = outputOffset
            outputOffset += count
            sinkSamplesSubmitted += count
            val active = currentInBlock ?: return
            val previousFrames = minOf(previousOffset, currentSamplesInBlock) / format.channels
            val writtenFrames = minOf(outputOffset, currentSamplesInBlock) / format.channels
            active.framesSubmitted += writtenFrames - previousFrames
        }

        private fun updateProgress(active: PcmTrack<D>) {
            if (active !== current || intent.isLoading) return
            val firstFrame = active.firstSinkFrame ?: return
            val device = sink ?: return
            val frames = (device.progressFrames - firstFrame).coerceIn(0L, active.framesSubmitted)
            val position = active.startMs + frames * 1000 / format.sampleRate
            val limit = active.durationMs.takeIf { it > 0 } ?: Int.MAX_VALUE
            _currentProgressFlow.value = position.coerceAtMost(limit.toLong()).toInt()
        }

        private fun clearAudio() {
            val previousSink = sink
            val previousTrack = current
            val previousFade = fadingOut
            sink = null
            sinkGeneration++
            current = null
            fadingOut = null
            currentInBlock = null
            outputOffset = 0
            outputSize = 0
            currentSamplesInBlock = 0
            sinkSamplesSubmitted = 0L
            fadeStep = 0f
            try {
                previousSink?.close()
            } finally {
                try {
                    previousTrack?.close()
                } finally {
                    try {
                        previousFade?.close()
                    } finally {
                        rack.reset()
                    }
                }
            }
        }

        private suspend fun fail(error: Throwable) {
            loadJob?.cancel()
            loadJob = null
            intent.stop()
            _pauseFlow.value = true
            runCatching { clearAudio() }.exceptionOrNull()?.let { if (it !== error) error.addSuppressed(it) }
            source?.let { dataSource.releaseSource(it) }
            val classified = PlaybackErrorClassifier.fromPcmFailure(
                error = error,
                expiresAtEpochMs = source?.expiresAtEpochMs,
                nowMillis = kotlin.time.Clock.System.now().toEpochMilliseconds(),
                decoderUnavailable = error is DecoderUnavailableException,
            )
            errorListener?.invoke(classified)
        }
    }
}


private class DecoderUnavailableException(message: String) : Exception(message)
