package com.zxhhyj.sae.platform.audio

interface PcmSink<B : Any> : AutoCloseable {
    val format: PcmFormat

    /** Cumulative content frames: submitted for push sinks, consumed for pull sinks. */
    val progressFrames: Long

    fun start()
    fun pause()

    /** Non-blocking write; offset, count and return value are interleaved samples, not frames. Zero means backpressure. */
    fun write(buffer: B, offsetSamples: Int, sampleCount: Int): Int

    /** Queried after all PCM has been submitted; true when the sink has finished consuming it. */
    fun isDrained(): Boolean

    /** Stops and discards queued audio, and guarantees no further consumer callbacks. */
    override fun close()

    /** Live output parameters of the open stream; may be called from any thread, null when unsupported. */
    fun describe(): AudioOutputInfo? = null
}

interface Pcm16SinkFactory {
    val format: PcmFormat

    /** 是否支持按目标采样率打开输出流。 / Whether the factory supports variable output sample rates. */
    val supportsCustomSampleRate: Boolean get() = false

    /** 校验并返回设备实际可接受的采样率，不支持时回退默认采样率。 / Validates the rate and falls back if unsupported. */
    fun resolveSampleRate(requestedSampleRate: Int): Int = format.sampleRate

    /** Static output parameters used while no stream is open; null when unsupported. */
    fun describe(): AudioOutputInfo? = null

    /** Static output parameters for the configured rate (null = auto); null when unsupported. */
    fun describe(requestedSampleRate: Int?): AudioOutputInfo? = describe()

    fun open(onFailure: (Throwable) -> Unit): PcmSink<ShortArray>

    fun open(format: PcmFormat, onFailure: (Throwable) -> Unit): PcmSink<ShortArray> = open(onFailure)
}

interface PcmF32SinkFactory {
    val format: PcmFormat
    val maxCallbackFrames: Int

    /** 是否支持按目标采样率打开输出流。 / Whether the factory supports variable output sample rates. */
    val supportsCustomSampleRate: Boolean get() = false

    /** 音效是否在拉取回调内应用；推送式输出端（如 Android AudioTrack）设为 false，由播放器在写前整块处理一次。 */
    val appliesEffectsOnPull: Boolean get() = true

    /** 校验并返回设备实际可接受的采样率，不支持时回退默认采样率。 / Validates the rate and falls back if unsupported. */
    fun resolveSampleRate(requestedSampleRate: Int): Int = format.sampleRate

    /** Static output parameters used while no stream is open; null when unsupported. */
    fun describe(): AudioOutputInfo? = null

    /** Static output parameters for the configured rate (null = auto); null when unsupported. */
    fun describe(requestedSampleRate: Int?): AudioOutputInfo? = describe()

    /** The consumer processes only valid PCM frames, before handing them to the device. */
    fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray>

    /** The consumer processes only valid PCM frames, before handing them to the device. */
    fun open(
        format: PcmFormat,
        processPulled: (FloatArray, Int) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = open(processPulled, onFailure)

    /** Configure the platform renderer for the same stream as the application DSP bypass. */
    fun open(
        format: PcmFormat,
        purePlayback: Boolean,
        processPulled: (FloatArray, Int) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = open(format, processPulled, onFailure)
}
