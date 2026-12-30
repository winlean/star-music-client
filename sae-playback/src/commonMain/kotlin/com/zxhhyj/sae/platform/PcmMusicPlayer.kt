@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.zxhhyj.sae.platform

import com.zxhhyj.sae.data.media.MediaByteStream
import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.playback.PlaybackErrorClassifier
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import com.zxhhyj.sae.platform.audio.AudioCapabilities
import com.zxhhyj.sae.platform.audio.AudioDecoder
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo
import com.zxhhyj.sae.platform.audio.AudioLevelMeter
import com.zxhhyj.sae.platform.audio.AudioLevelSnapshot
import com.zxhhyj.sae.platform.audio.AudioOutputInfo
import com.zxhhyj.sae.platform.audio.AudioPipelineInfo
import com.zxhhyj.sae.platform.audio.AudioSourceInfo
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
import com.zxhhyj.sae.platform.audio.ReplayGainParser
import com.zxhhyj.sae.platform.audio.ResamplerQuality
import com.zxhhyj.sae.platform.audio.SincResampler
import com.zxhhyj.sae.platform.audio.WsolaTempoShifter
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
    Pcm16Path(sinkFactory), decoderFactory::open, { decoderFactory.unavailableReason }, { decoderFactory.info },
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
    PcmF32Path(sinkFactory), decoderFactory::open, { decoderFactory.unavailableReason }, { decoderFactory.info },
    dataSource, effectRackFactory, hooks, dispatcher,
)

private const val BLOCK_FRAMES = 2_048

private class SpeedSpan(
    val endFrame: Long,
    val sourceMsPerFrame: Double,
)

private class PcmTrack<D : AudioDecoder>(
    val decoder: D,
    val startMs: Int,
    val durationMs: Int,
    val stream: MediaByteStream? = null,
) : AutoCloseable {
    var gain = 1f
    var eof = false
    var framesSubmitted = 0L
    var framesDecoded = 0L
    var firstSinkFrame: Long? = null
    var lastObservedSinkFrame = 0L
    var elapsedSourceMs = startMs.toDouble()
    var tempo: WsolaTempoShifter? = null
    private val speedSpans = ArrayDeque<SpeedSpan>()

    fun recordDecodedBlock(outputFrames: Int, sourceMsPerFrame: Double) {
        if (outputFrames <= 0) return
        val newEnd = framesDecoded + outputFrames
        framesDecoded = newEnd
        val tail = speedSpans.lastOrNull()
        if (tail != null && tail.sourceMsPerFrame == sourceMsPerFrame) {
            speedSpans[speedSpans.lastIndex] = SpeedSpan(newEnd, sourceMsPerFrame)
        } else {
            speedSpans.addLast(SpeedSpan(newEnd, sourceMsPerFrame))
        }
    }

    fun advanceTo(observedFrame: Long, fallbackSourceMsPerFrame: Double) {
        var cursor = lastObservedSinkFrame
        while (cursor < observedFrame) {
            val head = speedSpans.firstOrNull()
            if (head == null) {
                elapsedSourceMs += (observedFrame - cursor) * fallbackSourceMsPerFrame
                cursor = observedFrame
                break
            }
            val stepEnd = minOf(observedFrame, head.endFrame)
            if (stepEnd > cursor) {
                elapsedSourceMs += (stepEnd - cursor) * head.sourceMsPerFrame
                cursor = stepEnd
            }
            if (cursor >= head.endFrame) {
                speedSpans.removeFirst()
            }
        }
        lastObservedSinkFrame = observedFrame
    }

    override fun close() = decoder.close()
}

private interface PcmPath<D : AudioDecoder, B : Any> {
    val format: PcmFormat
    val crossfade: Boolean
    val supportsCustomSampleRate: Boolean
    val supportsTempo: Boolean
    val supportsResampler: Boolean
    val effectBlockFrames: Int
    val output: B

    fun resolveSampleRate(requestedSampleRate: Int): Int
    fun wrapResampler(decoder: D, targetSampleRate: Int, quality: ResamplerQuality): D = decoder
    fun beginBlock()
    fun decode(
        track: PcmTrack<D>,
        requestedSamples: Int,
        targetGain: Float,
        step: Float,
        playbackSpeed: Float,
        volumeBalanceEnabled: Boolean,
    ): Int
    fun finishBlock(
        rack: EffectRack?,
        samples: Int,
        outputGain: Float,
        levelMeter: AudioLevelMeter,
    )
    fun openSink(
        format: PcmFormat,
        rack: EffectRack?,
        outputGain: () -> Float,
        levelMeter: AudioLevelMeter,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<B>

    /** Static output parameters while no sink is open. */
    fun describeOutput(requestedSampleRate: Int?): AudioOutputInfo?
}

private class Pcm16Path(private val sinkFactory: Pcm16SinkFactory) : PcmPath<Pcm16Decoder, ShortArray> {
    override val format = sinkFactory.format
    override val crossfade = true
    override val supportsCustomSampleRate = sinkFactory.supportsCustomSampleRate
    override val supportsTempo = false
    override val supportsResampler = false
    override val effectBlockFrames = BLOCK_FRAMES
    override val output = ShortArray(BLOCK_FRAMES * format.channels)
    private val decoded = ShortArray(output.size)
    private val scratch = ShortArray(output.size)
    private val mix = FloatArray(output.size)

    override fun resolveSampleRate(requestedSampleRate: Int): Int =
        sinkFactory.resolveSampleRate(requestedSampleRate)

    override fun beginBlock() = mix.fill(0f)

    override fun decode(
        track: PcmTrack<Pcm16Decoder>,
        requestedSamples: Int,
        targetGain: Float,
        step: Float,
        playbackSpeed: Float,
        volumeBalanceEnabled: Boolean,
    ): Int {
        val count = readPcmBlock(decoded, scratch, requestedSamples, track.decoder::read)
        check(count % format.channels == 0) { "Decoder returned an incomplete PCM frame" }
        track.eof = count < requestedSamples
        val replayGain = if (volumeBalanceEnabled) {
            track.decoder.replayGainDb?.let(ReplayGainParser::dbToLinear) ?: 1f
        } else {
            1f
        }
        if (replayGain != 1f) {
            for (index in 0 until count) {
                decoded[index] = (decoded[index] * replayGain).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }
        track.gain = mixPcmRamp(decoded, count, format.channels, mix, track.gain, targetGain, step)
        return count
    }

    override fun finishBlock(
        rack: EffectRack?,
        samples: Int,
        outputGain: Float,
        levelMeter: AudioLevelMeter,
    ) {
        for (index in 0 until samples) {
            output[index] = mix[index].roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        rack?.processPcm16(output, samples, format.channels)
        val gain = outputGain.coerceIn(0f, 1f)
        if (gain != 1f) {
            for (index in 0 until samples) {
                output[index] = (output[index] * gain).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }
        levelMeter.recordPcm16(output, samples, format.channels)
    }

    override fun openSink(
        format: PcmFormat,
        rack: EffectRack?,
        outputGain: () -> Float,
        levelMeter: AudioLevelMeter,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<ShortArray> = sinkFactory.open(format, onFailure)

    override fun describeOutput(requestedSampleRate: Int?): AudioOutputInfo? =
        sinkFactory.describe(requestedSampleRate)
}

private class PcmF32Path(private val sinkFactory: PcmF32SinkFactory) : PcmPath<PcmF32Decoder, FloatArray> {
    override val format = sinkFactory.format
    override val crossfade = true
    override val supportsCustomSampleRate = sinkFactory.supportsCustomSampleRate
    override val supportsTempo = true
    override val supportsResampler = true
    override val effectBlockFrames = maxOf(BLOCK_FRAMES, sinkFactory.maxCallbackFrames)
    override val output = FloatArray(BLOCK_FRAMES * format.channels)
    private val decoded = FloatArray(output.size)
    private val scratch = FloatArray(output.size)
    private val mix = FloatArray(output.size)

    override fun resolveSampleRate(requestedSampleRate: Int): Int =
        sinkFactory.resolveSampleRate(requestedSampleRate)

    override fun wrapResampler(
        decoder: PcmF32Decoder,
        targetSampleRate: Int,
        quality: ResamplerQuality,
    ): PcmF32Decoder = if (decoder.format.sampleRate == targetSampleRate) {
        decoder
    } else {
        ResamplingF32Decoder(decoder, targetSampleRate, quality)
    }

    override fun beginBlock() = mix.fill(0f)

    override fun decode(
        track: PcmTrack<PcmF32Decoder>,
        requestedSamples: Int,
        targetGain: Float,
        step: Float,
        playbackSpeed: Float,
        volumeBalanceEnabled: Boolean,
    ): Int {
        val requestedFrames = requestedSamples / format.channels
        val speed = playbackSpeed.coerceIn(WsolaTempoShifter.MIN_SPEED, WsolaTempoShifter.MAX_SPEED)
        val useTempo = speed < 0.99f || speed > 1.01f
        val frames = if (useTempo || track.tempo != null) {
            val shifter = track.tempo ?: WsolaTempoShifter(track.decoder.format.sampleRate, format.channels).also {
                track.tempo = it
            }
            if (!useTempo && !shifter.hasPendingOutput()) {
                track.tempo = null
                readPcmFrames(decoded, scratch, format.channels, requestedFrames, track.decoder::read)
            } else {
                val countFrames = shifter.read(decoded, requestedFrames, speed, track.decoder::read)
                if (!useTempo && !shifter.hasPendingOutput()) track.tempo = null
                countFrames
            }
        } else {
            readPcmFrames(decoded, scratch, format.channels, requestedFrames, track.decoder::read)
        }
        track.eof = frames < requestedFrames
        val count = frames * format.channels
        val replayGain = if (volumeBalanceEnabled) {
            track.decoder.replayGainDb?.let(ReplayGainParser::dbToLinear) ?: 1f
        } else {
            1f
        }
        if (replayGain != 1f) {
            for (index in 0 until count) {
                decoded[index] *= replayGain
            }
        }
        track.gain = mixF32Ramp(decoded, count, format.channels, mix, track.gain, targetGain, step)
        return count
    }

    // 拉取式输出端在消费时应用效果；推送式输出端在写入前整块处理一次，避免部分写入时重复叠加音效。
    // Pull sinks apply effects at consumption time; push sinks apply them once per block before writing.
    override fun finishBlock(
        rack: EffectRack?,
        samples: Int,
        outputGain: Float,
        levelMeter: AudioLevelMeter,
    ) {
        mix.copyInto(output, destinationOffset = 0, startIndex = 0, endIndex = samples)
        if (!sinkFactory.appliesEffectsOnPull) {
            val frames = samples / format.channels
            rack?.process(output, frames)
            val gain = outputGain.coerceIn(0f, 1f)
            if (gain != 1f) {
                for (index in 0 until samples) {
                    output[index] *= gain
                }
            }
            levelMeter.recordFloat(output, frames, format.channels)
        }
    }

    override fun openSink(
        format: PcmFormat,
        rack: EffectRack?,
        outputGain: () -> Float,
        levelMeter: AudioLevelMeter,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = if (sinkFactory.appliesEffectsOnPull) {
        sinkFactory.open(
            format,
            purePlayback = rack == null,
            processPulled = { buffer, frames ->
                rack?.process(buffer, frames)
                val gain = outputGain().coerceIn(0f, 1f)
                if (gain != 1f) {
                    val sampleCount = frames * format.channels
                    for (index in 0 until sampleCount) {
                        buffer[index] *= gain
                    }
                }
                levelMeter.recordFloat(buffer, frames, format.channels)
            },
            onFailure = onFailure,
        )
    } else {
        sinkFactory.open(format, rack == null, { _, _ -> }, onFailure)
    }

    override fun describeOutput(requestedSampleRate: Int?): AudioOutputInfo? =
        sinkFactory.describe(requestedSampleRate)
}

private class ResamplingF32Decoder(
    private val delegate: PcmF32Decoder,
    targetSampleRate: Int,
    quality: ResamplerQuality,
) : PcmF32Decoder {
    override val format = PcmFormat(targetSampleRate, delegate.format.channels)
    override val sourceInfo = delegate.sourceInfo
    override val durationMs: Long get() = delegate.durationMs
    override val replayGainDb: Float? get() = delegate.replayGainDb
    private val resampler = SincResampler(
        inputRate = delegate.format.sampleRate,
        outputRate = targetSampleRate,
        channels = delegate.format.channels,
        quality = quality,
    )

    override fun read(target: FloatArray, maxFrames: Int): Int =
        resampler.read(target, maxFrames, delegate::read)

    override fun seek(positionMs: Long): Boolean {
        resampler.reset()
        return delegate.seek(positionMs)
    }

    override fun close() = delegate.close()
}

/** Range reads outlive the opening coroutine and survive in-place seeks. Only Transport mutates this. */
private class CacheSession(val sourceId: String, val itemKey: String) {
    var pending = false
}

private sealed interface Command<out D : AudioDecoder> {
    data class Prepare(val source: PlaybackSource, val play: Boolean) : Command<Nothing>
    data class Seek(val positionMs: Int) : Command<Nothing>
    data class Play(val enabled: Boolean) : Command<Nothing>
    data class Loaded<D : AudioDecoder>(val requestId: Long, val track: PcmTrack<D>) : Command<D>
    data class Failed(val requestId: Long, val error: Throwable) : Command<Nothing>
    data class CacheProgress(val session: CacheSession, val fraction: Float?) : Command<Nothing>
    data class Cached(val session: CacheSession, val path: String, val refresh: Boolean = true) : Command<Nothing>
    data class SinkFailed(val generation: Long, val error: Throwable) : Command<Nothing>
    object Reconfigure : Command<Nothing>
    object Clear : Command<Nothing>
}

private class PcmMusicPlayer<D : AudioDecoder, B : Any>(
    private val path: PcmPath<D, B>,
    private val openDecoder: (MediaInput, Int?) -> D?,
    private val unavailableReason: () -> String?,
    private val decoderInfo: () -> AudioDecoderInfo?,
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
        tempo = path.supportsTempo,
        spatial = spatialAudio != null,
        outputSampleRate = path.supportsCustomSampleRate,
        volumeBalance = true,
        resamplerQuality = path.supportsResampler,
        audioLevel = true,
        volumeControl = true,
        purePlayback = path.supportsCustomSampleRate && path.supportsResampler,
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

    // Published by the transport coroutine for cross-thread pipeline snapshots; never used for playback decisions.
    @Volatile
    private var liveSink: PcmSink<B>? = null
    @Volatile
    private var liveSource: AudioSourceInfo? = null
    private val levelMeter = AudioLevelMeter()
    @Volatile
    private var liveReplayGainDb: Float? = null

    override fun audioPipelineInfo(): AudioPipelineInfo {
        val sourceInfo = liveSource
        val sinkInfo = liveSink?.let { open -> runCatching { open.describe() }.getOrNull() }
        val requested = hooks.tuning.outputSampleRate()?.takeIf { it > 0 }
        return AudioPipelineInfo(
            output = sinkInfo ?: path.describeOutput(requested),
            decoder = decoderInfo(),
            source = sourceInfo?.takeIf { it === liveSource },
            purePlayback = if (capabilities.purePlayback) hooks.tuning.purePlayback() else null,
        )
    }

    override fun audioLevel(): AudioLevelSnapshot? = levelMeter.snapshot(paused = _pauseFlow.value)

    override fun activeReplayGainDb(): Float? = liveReplayGainDb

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

    override fun reconfigureOutput() {
        if (path.supportsCustomSampleRate) {
            commands.trySend(Command.Reconfigure)
        }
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

    /** One coroutine owns the installed decoders, pending PCM block and sink lifecycle. */
    private inner class Transport {
        private val format = path.format
        private var activeFormat = format
        private val blockSamples = BLOCK_FRAMES * format.channels
        private var sink: PcmSink<B>? = null
        private var sinkGeneration = 0L
        private var streamRack: EffectRack? = null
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
        private var activeStream: MediaByteStream? = null
        private var cacheSession: CacheSession? = null
        private val intent = PcmTransportIntent()
        private var fadeOnArrival = false

        private fun stopCacheProgress() {
            val session = cacheSession ?: return
            cacheSession = null
            if (session.pending) hooks.onPlaybackDownloadStopped?.invoke(session.sourceId, session.itemKey)
        }

        private fun cancelLoad() {
            activeStream?.cancel()
            activeStream = null
            loadJob?.cancel()
            loadJob = null
        }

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
                cancelLoad()
                try {
                    stopCacheProgress()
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
                                } catch (e: CancellationException) {
                                    throw e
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
                    is Command.Seek -> {
                        val activeSource = source ?: return
                        val activeTrack = current
                        if (activeTrack != null && activeTrack.stream != null) {
                            seekInPlace(activeTrack, command.positionMs)
                        } else {
                            load(activeSource, command.positionMs, crossfade = false)
                        }
                    }
                    is Command.Play -> {
                        if (source == null) return
                        val changed = intent.playing != command.enabled
                        intent.setPlaying(command.enabled)
                        if (changed) {
                            if (command.enabled) sink?.start() else {
                                sink?.pause()
                                levelMeter.reset()
                            }
                        }
                        if (!command.enabled) current?.let(::updateProgress)
                        if (command.enabled && current == null && !intent.isLoading) {
                            source?.let { load(it, positionMs = 0, crossfade = false) }
                        }
                    }
                    is Command.Loaded -> install(command)
                    is Command.CacheProgress -> if (command.session === cacheSession) {
                        val session = command.session
                        session.pending = true
                        hooks.onPlaybackDownloadProgress?.invoke(session.sourceId, session.itemKey, command.fraction)
                    }
                    is Command.Cached -> if (command.session === cacheSession) {
                        val session = command.session
                        cacheSession = null
                        if (command.refresh || session.pending) {
                            val name = command.path.substringAfterLast('/').substringAfterLast('\\')
                            hooks.onPlaybackFileCached?.invoke(command.path, name, session.sourceId, session.itemKey)
                        }
                    }
                    is Command.Failed -> if (intent.finishLoad(command.requestId)) fail(command.error)
                    is Command.SinkFailed -> if (command.generation == sinkGeneration && sink != null) fail(command.error)
                    is Command.Reconfigure -> {
                        val activeSource = source ?: return
                        val desired = hooks.tuning.outputSampleRate()?.takeIf { it > 0 }?.let(path::resolveSampleRate)
                        if (desired != null && !path.supportsResampler && current?.decoder?.format?.sampleRate == desired) return
                        load(activeSource, positionMs = _currentProgressFlow.value, crossfade = false)
                    }
                    is Command.Clear -> {
                        cancelLoad()
                        stopCacheProgress()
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

        private suspend fun seekInPlace(track: PcmTrack<D>, positionMs: Int) {
            val requestId = intent.beginLoad()
            cancelLoad()
            // Detach decoder without closing it; loadJob exclusively owns it until Command.Loaded returns.
            current = null
            if (currentInBlock === track) currentInBlock = null
            val previousSink = sink
            val previousFade = fadingOut
            sink = null
            liveSink = null
            liveSource = null
            levelMeter.reset()
            liveReplayGainDb = null
            sinkGeneration++
            fadingOut = null
            outputOffset = 0
            outputSize = 0
            currentSamplesInBlock = 0
            sinkSamplesSubmitted = 0L
            fadeStep = 0f
            activeFormat = format
            try {
                previousSink?.close()
            } finally {
                try {
                    previousFade?.close()
                } finally {
                    rack.reset()
                }
            }

            val target = if (track.durationMs > 0) positionMs.coerceAtMost(track.durationMs) else positionMs
            _currentProgressFlow.value = target
            val stream = track.stream
            activeStream = stream
            loadJob = playerScope.launch {
                var ownedTrack: PcmTrack<D>? = track
                try {
                    check(target == 0 || track.decoder.seek(target.toLong())) {
                        "Audio decoder could not seek to the requested position"
                    }
                    ensureActive()
                    val nextTrack = PcmTrack(track.decoder, target, track.durationMs, stream)
                    if (commands.trySend(Command.Loaded(requestId, nextTrack)).isSuccess) {
                        ownedTrack = null
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    commands.trySend(Command.Failed(requestId, error))
                } finally {
                    if (stream != null && activeStream === stream) activeStream = null
                    ownedTrack?.close()
                }
            }
        }

        private suspend fun load(
            next: PlaybackSource,
            positionMs: Int,
            crossfade: Boolean,
            refreshMetadata: Boolean = false,
            forcedSampleRate: Int? = null,
        ) {
            val previous = source
            val requestId = intent.beginLoad()
            cancelLoad()
            stopCacheProgress()
            if (previous != null && previous != next) dataSource.releaseSource(previous)
            source = next
            fadeOnArrival = crossfade
            if (!crossfade) clearAudio()
            _currentProgressFlow.value = positionMs
            val sourceId = next.sourceId
            val itemKey = next.itemKey
            val session = if (sourceId != null && itemKey != null) CacheSession(sourceId, itemKey) else null
            cacheSession = session
            loadJob = playerScope.launch {
                var input: MediaInput? = null
                var decoder: D? = null
                var ownedStream: MediaByteStream? = null
                var registeredStream: MediaByteStream? = null
                try {
                    val openedInput = dataSource.openInput(
                        next,
                        onProgress = { fraction ->
                            if (session != null) commands.trySend(Command.CacheProgress(session, fraction))
                        },
                        onCached = { path ->
                            if (session != null) commands.trySend(Command.Cached(session, path))
                        },
                    )
                    input = openedInput
                    if (openedInput is MediaInput.Stream) {
                        ownedStream = openedInput.stream
                        registeredStream = openedInput.stream
                        activeStream = openedInput.stream
                    }
                    ensureActive()
                    if (session != null && openedInput is MediaInput.LocalFile) {
                        commands.trySend(Command.Cached(session, openedInput.path, refreshMetadata))
                    }
                    ensureActive()
                    // Ownership of openedInput moves to openDecoderForOutput (closes Stream on failure).
                    input = null
                    val opened = openDecoderForOutput(openedInput, forcedSampleRate)
                    decoder = opened
                    if (path.supportsCustomSampleRate) {
                        check(opened.format.channels == format.channels && opened.format.sampleRate > 0) {
                            "Decoder PCM format ${opened.format} is incompatible with sink format $format"
                        }
                    } else {
                        check(opened.format == format) {
                            "Decoder PCM format ${opened.format} is incompatible with sink format $format"
                        }
                    }
                    val durationMs = opened.durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    val target = if (durationMs > 0) positionMs.coerceAtMost(durationMs) else positionMs
                    check(target == 0 || opened.seek(target.toLong())) { "Audio decoder could not seek to the requested position" }
                    ensureActive()
                    val loaded = Command.Loaded(requestId, PcmTrack(opened, target, durationMs, ownedStream))
                    if (commands.trySend(loaded).isSuccess) {
                        decoder = null
                        ownedStream = null
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    commands.trySend(Command.Failed(requestId, error))
                } finally {
                    if (registeredStream != null && activeStream === registeredStream) activeStream = null
                    input?.close()
                    decoder?.close()
                }
            }
        }

        private fun openDecoderForOutput(input: MediaInput, forcedSampleRate: Int?): D {
            fun open(rate: Int?): D = openDecoder(input, rate) ?: throw DecoderUnavailableException(
                unavailableReason() ?: "Unable to open audio with the decoder factory",
            )
            if (!path.supportsCustomSampleRate) return open(format.sampleRate)
            val requestedRate = forcedSampleRate ?: hooks.tuning.outputSampleRate()?.takeIf { it > 0 }
            val quality = hooks.tuning.resamplerQuality()
            if (requestedRate != null) {
                val targetRate = path.resolveSampleRate(requestedRate)
                if (path.supportsResampler) {
                    if (input is MediaInput.Stream) {
                        // Stream ownership transfers on open(null); never retry on a closed stream.
                        val native = open(null)
                        return if (native.format.sampleRate == targetRate) {
                            native
                        } else {
                            path.wrapResampler(native, targetRate, quality)
                        }
                    }
                    val native = try {
                        open(null)
                    } catch (_: DecoderUnavailableException) {
                        null
                    }
                    if (native != null) {
                        return if (native.format.sampleRate == targetRate) {
                            native
                        } else {
                            path.wrapResampler(native, targetRate, quality)
                        }
                    }
                }
                return open(targetRate)
            }
            // 自动模式：先按音源原始采样率打开，若设备不支持该采样率再按选定质量重采样到回退值。
            // Auto mode: open at the source rate first, resampling to the fallback rate if unsupported.
            val opened = open(null)
            val resolved = path.resolveSampleRate(opened.format.sampleRate)
            if (resolved == opened.format.sampleRate) return opened
            if (path.supportsResampler) {
                return path.wrapResampler(opened, resolved, quality)
            }
            opened.close()
            if (input is MediaInput.Stream) {
                throw DecoderUnavailableException("Stream decoder does not support requested sample rate $resolved")
            }
            return open(resolved)
        }

        private fun install(loaded: Command.Loaded<D>) {
            if (!intent.finishLoad(loaded.requestId)) {
                loaded.track.close()
                return
            }
            loadJob = null
            try {
                val sameFormat = current?.decoder?.format == loaded.track.decoder.format
                if (fadeOnArrival && intent.playing && current?.eof == false && sameFormat) {
                    val duration = hooks.tuning.crossfadeDurationMs().coerceIn(200, 3_000)
                    val previousFade = fadingOut
                    fadingOut = null
                    previousFade?.close()
                    fadingOut = current
                    fadeStep = 1f / (activeFormat.sampleRate * duration / 1000)
                    loaded.track.gain = 0f
                } else {
                    clearAudio()
                }
                current = loaded.track
                activeFormat = loaded.track.decoder.format
                liveReplayGainDb = loaded.track.decoder.replayGainDb
                liveSource = loaded.track.decoder.sourceInfo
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
                val device = sink ?: return false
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
            stopCacheProgress()
            intent.setPlaying(false)
            _pauseFlow.value = true
            if (active.durationMs > 0) _currentProgressFlow.value = active.durationMs
            clearAudio()
            completionListener?.invoke()
        }

        private suspend fun fillOutput(active: PcmTrack<D>) {
            path.beginBlock()
            val speed = hooks.tuning.playbackSpeed()
            val volumeBalance = hooks.tuning.volumeBalanceEnabled()
            val activeCount = if (active.eof) 0 else path.decode(active, blockSamples, targetGain = 1f, fadeStep, speed, volumeBalance)
            val oldCount = fadingOut?.let { previous ->
                // A muted or exhausted old track must not extend the new track's tail.
                val count = if (previous.eof || previous.gain <= 0f || activeCount == 0) 0
                    else path.decode(previous, activeCount, targetGain = 0f, -fadeStep, speed, volumeBalance)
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
            if (activeCount > 0) {
                val effectiveSpeed = if (path.supportsTempo) {
                    speed.coerceIn(WsolaTempoShifter.MIN_SPEED, WsolaTempoShifter.MAX_SPEED)
                } else {
                    1f
                }
                active.recordDecodedBlock(
                    outputFrames = activeCount / activeFormat.channels,
                    sourceMsPerFrame = effectiveSpeed.toDouble() * 1000.0 / activeFormat.sampleRate,
                )
            }
            if (outputSize > 0) {
                if (sink == null) {
                    val targetFormat = activeFormat
                    streamRack = if (hooks.tuning.purePlayback()) null else rack
                    streamRack?.prepare(targetFormat.sampleRate, targetFormat.channels, path.effectBlockFrames)
                    val generation = ++sinkGeneration
                    val opened = try {
                        path.openSink(
                            targetFormat,
                            streamRack,
                            outputGain = hooks.tuning.outputGain,
                            levelMeter = levelMeter,
                            onFailure = { error -> commands.trySend(Command.SinkFailed(generation, error)) },
                        )
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        val activeSource = source
                        if (path.supportsCustomSampleRate && targetFormat.sampleRate != format.sampleRate && activeSource != null) {
                            // 声明支持但实际创建失败时，回退默认采样率重新装载当前曲目。
                            // Fall back to the default sample rate if opening the requested sink fails.
                            load(activeSource, _currentProgressFlow.value, crossfade = false, forcedSampleRate = format.sampleRate)
                            return
                        }
                        throw error
                    }
                    if (opened.format != targetFormat) {
                        opened.close()
                        error("Opened sink has unexpected PCM format ${opened.format}, expected $targetFormat")
                    }
                    sink = opened
                    liveSink = opened
                    opened.start()
                }
                if (active.firstSinkFrame == null) active.firstSinkFrame = sinkSamplesSubmitted / activeFormat.channels
                path.finishBlock(streamRack, outputSize, hooks.tuning.outputGain(), levelMeter)
            }
        }

        private fun recordWritten(count: Int) {
            val previousOffset = outputOffset
            outputOffset += count
            sinkSamplesSubmitted += count
            val active = currentInBlock ?: return
            val previousFrames = minOf(previousOffset, currentSamplesInBlock) / activeFormat.channels
            val writtenFrames = minOf(outputOffset, currentSamplesInBlock) / activeFormat.channels
            active.framesSubmitted += writtenFrames - previousFrames
        }

        private fun updateProgress(active: PcmTrack<D>) {
            if (active !== current || intent.isLoading) return
            val firstFrame = active.firstSinkFrame ?: return
            val device = sink ?: return
            val frames = (device.progressFrames - firstFrame).coerceIn(0L, active.framesSubmitted)
            if (frames > active.lastObservedSinkFrame) {
                val fallbackSpeed = if (path.supportsTempo) {
                    hooks.tuning.playbackSpeed().coerceIn(WsolaTempoShifter.MIN_SPEED, WsolaTempoShifter.MAX_SPEED)
                } else {
                    1f
                }
                active.advanceTo(frames, fallbackSpeed.toDouble() * 1000.0 / activeFormat.sampleRate)
            }
            val limit = active.durationMs.takeIf { it > 0 } ?: Int.MAX_VALUE
            _currentProgressFlow.value = active.elapsedSourceMs.toLong().coerceIn(0L, limit.toLong()).toInt()
        }

        private fun clearAudio() {
            val previousSink = sink
            val previousTrack = current
            val previousFade = fadingOut
            sink = null
            liveSink = null
            liveSource = null
            levelMeter.reset()
            liveReplayGainDb = null
            sinkGeneration++
            current = null
            fadingOut = null
            currentInBlock = null
            outputOffset = 0
            outputSize = 0
            currentSamplesInBlock = 0
            sinkSamplesSubmitted = 0L
            fadeStep = 0f
            activeFormat = format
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
            cancelLoad()
            stopCacheProgress()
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
