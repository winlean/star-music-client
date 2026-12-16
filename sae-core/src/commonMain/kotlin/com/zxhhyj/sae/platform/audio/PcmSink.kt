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
}

interface Pcm16SinkFactory {
    val format: PcmFormat
    fun open(onFailure: (Throwable) -> Unit): PcmSink<ShortArray>
}

interface PcmF32SinkFactory {
    val format: PcmFormat
    val maxCallbackFrames: Int

    /** The consumer processes only valid PCM frames, before handing them to the device. */
    fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray>
}
