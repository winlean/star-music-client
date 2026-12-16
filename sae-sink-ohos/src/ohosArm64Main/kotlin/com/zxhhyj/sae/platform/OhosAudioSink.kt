@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)

package com.zxhhyj.sae.platform

import com.zxhhyj.sae.platform.audio.PcmF32SinkFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import com.zxhhyj.sae.platform.audio.PcmSink
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.AudioKit.OHAudio.AUDIO_DATA_CALLBACK_RESULT_INVALID
import platform.AudioKit.OHAudio.AUDIO_DATA_CALLBACK_RESULT_VALID
import platform.AudioKit.OHAudio.AUDIOSTREAM_LATENCY_MODE_NORMAL
import platform.AudioKit.OHAudio.AUDIOSTREAM_SAMPLE_F32LE
import platform.AudioKit.OHAudio.AUDIOSTREAM_SUCCESS
import platform.AudioKit.OHAudio.AUDIOSTREAM_TYPE_RENDERER
import platform.AudioKit.OHAudio.AUDIOSTREAM_USAGE_MUSIC
import platform.AudioKit.OHAudio.OH_AudioRenderer
import platform.AudioKit.OHAudio.OH_AudioRenderer_Flush
import platform.AudioKit.OHAudio.OH_AudioRenderer_Pause
import platform.AudioKit.OHAudio.OH_AudioRenderer_Release
import platform.AudioKit.OHAudio.OH_AudioRenderer_Start
import platform.AudioKit.OHAudio.OH_AudioRenderer_Stop
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_Create
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_Destroy
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_GenerateRenderer
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetChannelCount
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetLatencyMode
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererWriteDataCallback
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetSampleFormat
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetSamplingRate
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererInfo
import platform.posix.memcpy
import platform.posix.memset
import platform.posix.usleep
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi

class OhosAudioSinkFactory : PcmF32SinkFactory {
    override val format = PcmFormat(48_000, 2)
    override val maxCallbackFrames = 8_192

    override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
        OhosAudioSink(format, maxCallbackFrames, processPulled, onFailure)
}

private class OhosAudioSink(
    override val format: PcmFormat,
    private val maxCallbackFrames: Int,
    private val processPulled: (FloatArray, Int) -> Unit,
    private val onFailure: (Throwable) -> Unit,
) : PcmSink<FloatArray> {
    private val ring = PcmRing(capacityFrames = 96_000, channels = format.channels)
    private val scratch = FloatArray(maxCallbackFrames * format.channels)
    private val stableRef = StableRef.create(this)
    private val activeCallbacks = AtomicInt(0)
    private var builder: CPointer<OH_AudioStreamBuilder>? = null
    private var renderer: CPointer<OH_AudioRenderer>? = null
    private var started = false

    @Volatile
    private var closed = false

    @Volatile
    private var failed = false

    @Volatile
    private var consumedFrames = 0L

    @Volatile
    private var lastEmptyReadAt = -1L

    private val onWrite = staticCFunction {
            _: CPointer<OH_AudioRenderer>?,
            userData: COpaquePointer?,
            audioData: COpaquePointer?,
            audioDataSize: Int,
        ->
        val sink = userData?.asStableRef<OhosAudioSink>()?.get()
        if (sink == null || audioData == null || audioDataSize <= 0) {
            AUDIO_DATA_CALLBACK_RESULT_INVALID
        } else {
            sink.fill(audioData, audioDataSize)
        }
    }

    init {
        try {
            createRenderer()
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    override val progressFrames: Long get() = consumedFrames

    override fun write(buffer: FloatArray, offsetSamples: Int, sampleCount: Int): Int {
        require(offsetSamples % format.channels == 0 && sampleCount % format.channels == 0)
        return ring.write(buffer, offsetSamples, sampleCount / format.channels) * format.channels
    }

    override fun isDrained(): Boolean {
        val submitted = ring.totalWrittenFrames
        return !failed && consumedFrames == submitted && lastEmptyReadAt == submitted
    }

    override fun start() {
        if (started) return
        check(OH_AudioRenderer_Start(checkNotNull(renderer)) == AUDIOSTREAM_SUCCESS) { "OHAudio renderer start failed" }
        started = true
    }

    override fun pause() {
        if (!started) return
        check(OH_AudioRenderer_Pause(checkNotNull(renderer)) == AUDIOSTREAM_SUCCESS) { "OHAudio renderer pause failed" }
        started = false
        awaitCallbacks()
    }

    override fun close() {
        if (closed) return
        closed = true
        renderer?.let {
            OH_AudioRenderer_Stop(it)
            awaitCallbacks()
            OH_AudioRenderer_Flush(it)
            OH_AudioRenderer_Release(it)
            awaitCallbacks()
        }
        renderer = null
        builder?.let { OH_AudioStreamBuilder_Destroy(it) }
        builder = null
        stableRef.dispose()
    }

    private fun awaitCallbacks() {
        while (activeCallbacks.load() != 0) usleep(1_000u)
    }

    private fun createRenderer() {
        val created = memScoped {
            val out = alloc<CPointerVar<OH_AudioStreamBuilder>>()
            check(OH_AudioStreamBuilder_Create(out.ptr, AUDIOSTREAM_TYPE_RENDERER) == AUDIOSTREAM_SUCCESS) {
                "OHAudio stream builder creation failed"
            }
            checkNotNull(out.value)
        }
        builder = created
        check(
            OH_AudioStreamBuilder_SetSamplingRate(created, format.sampleRate) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetChannelCount(created, format.channels) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetSampleFormat(created, AUDIOSTREAM_SAMPLE_F32LE) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetRendererInfo(created, AUDIOSTREAM_USAGE_MUSIC) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetLatencyMode(created, AUDIOSTREAM_LATENCY_MODE_NORMAL) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetRendererWriteDataCallback(created, onWrite, stableRef.asCPointer()) == AUDIOSTREAM_SUCCESS
        ) { "OHAudio stream builder configuration failed" }

        renderer = memScoped {
            val out = alloc<CPointerVar<OH_AudioRenderer>>()
            check(OH_AudioStreamBuilder_GenerateRenderer(created, out.ptr) == AUDIOSTREAM_SUCCESS) {
                "OHAudio renderer creation failed"
            }
            checkNotNull(out.value)
        }
    }

    private fun fill(audioData: COpaquePointer, audioDataSize: Int): Int {
        activeCallbacks.fetchAndAdd(1)
        try {
            if (closed || failed) {
                memset(audioData, 0, audioDataSize.toULong())
                return AUDIO_DATA_CALLBACK_RESULT_INVALID
            }
            val bytesPerFrame = Float.SIZE_BYTES * format.channels
            val frames = audioDataSize / bytesPerFrame
            check(audioDataSize % bytesPerFrame == 0 && frames in 1..maxCallbackFrames) { "Invalid OHAudio callback size: $audioDataSize" }

            val read = ring.read(scratch, frames)
            if (read > 0) processPulled(scratch, read)
            scratch.fill(0f, fromIndex = read * format.channels, toIndex = frames * format.channels)
            scratch.usePinned { pinned ->
                memcpy(audioData, pinned.addressOf(0), audioDataSize.toULong())
            }
            if (read > 0) {
                lastEmptyReadAt = -1L
                consumedFrames += read
            } else {
                lastEmptyReadAt = consumedFrames
            }
            return AUDIO_DATA_CALLBACK_RESULT_VALID
        } catch (error: Throwable) {
            failed = true
            memset(audioData, 0, audioDataSize.toULong())
            runCatching { onFailure(error) }
            return AUDIO_DATA_CALLBACK_RESULT_INVALID
        } finally {
            activeCallbacks.fetchAndAdd(-1)
        }
    }
}

/** The producer and native callback each own one monotonic cursor. */
private class PcmRing(private val capacityFrames: Int, private val channels: Int) {
    private val buffer = FloatArray(capacityFrames * channels)

    @Volatile
    private var writeFrame = 0L

    @Volatile
    private var readFrame = 0L

    val totalWrittenFrames: Long get() = writeFrame

    fun write(source: FloatArray, offsetSamples: Int, frames: Int): Int {
        val at = writeFrame
        val writable = minOf(capacityFrames - (at - readFrame), frames.toLong()).toInt()
        if (writable <= 0) return 0
        val firstFrame = (at % capacityFrames).toInt()
        val firstSamples = minOf(writable, capacityFrames - firstFrame) * channels
        source.copyInto(buffer, firstFrame * channels, offsetSamples, offsetSamples + firstSamples)
        source.copyInto(buffer, 0, offsetSamples + firstSamples, offsetSamples + writable * channels)
        writeFrame = at + writable
        return writable
    }

    fun read(target: FloatArray, frames: Int): Int {
        val at = readFrame
        val readable = minOf(writeFrame - at, frames.toLong()).toInt()
        if (readable <= 0) return 0
        val firstFrame = (at % capacityFrames).toInt()
        val firstSamples = minOf(readable, capacityFrames - firstFrame) * channels
        buffer.copyInto(target, 0, firstFrame * channels, firstFrame * channels + firstSamples)
        buffer.copyInto(target, firstSamples, 0, readable * channels - firstSamples)
        readFrame = at + readable
        return readable
    }
}
