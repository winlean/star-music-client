package com.zxhhyj.sae.platform

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import com.zxhhyj.sae.platform.audio.SystemSpatialization
import com.zxhhyj.sae.platform.audio.AudioOutputDevice
import com.zxhhyj.sae.platform.audio.AudioOutputDeviceType
import com.zxhhyj.sae.platform.audio.AudioOutputInfo
import com.zxhhyj.sae.platform.audio.Pcm16SinkFactory
import com.zxhhyj.sae.platform.audio.PcmEncoding
import com.zxhhyj.sae.platform.audio.PcmF32SinkFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import com.zxhhyj.sae.platform.audio.PcmSink

private const val BACKEND = "AudioTrack"
private val CANDIDATE_SAMPLE_RATES = intArrayOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

class AndroidAudioSinkFactory : Pcm16SinkFactory {
    override val format = PcmFormat(44_100, 2)
    override val supportsCustomSampleRate = true

    override fun resolveSampleRate(requestedSampleRate: Int): Int =
        resolveAndroidSampleRate(requestedSampleRate, AudioFormat.ENCODING_PCM_16BIT, format.sampleRate)

    override fun open(onFailure: (Throwable) -> Unit): PcmSink<ShortArray> = AndroidPcm16Sink(format)

    override fun open(format: PcmFormat, onFailure: (Throwable) -> Unit): PcmSink<ShortArray> =
        AndroidPcm16Sink(format)

    override fun describe(): AudioOutputInfo = describe(requestedSampleRate = format.sampleRate)

    override fun describe(requestedSampleRate: Int?): AudioOutputInfo = AudioOutputInfo(
        backend = BACKEND,
        sampleRate = requestedSampleRate?.takeIf { it > 0 }?.let(::resolveSampleRate),
        channels = format.channels,
        encoding = PcmEncoding.Pcm16,
        deviceSampleRate = nativeOutputSampleRate(),
        supportedSampleRates = supportedAndroidSampleRates(AudioFormat.ENCODING_PCM_16BIT),
    )
}

/** Android 32 位浮点推送式输出工厂（保留 24 位无损细节，音效由播放器在写前整块处理）。 */
class AndroidFloatAudioSinkFactory(
    private val audioManager: AudioManager? = null,
) : PcmF32SinkFactory {
    override val format = PcmFormat(nativeOutputSampleRate() ?: 48_000, 2)
    override val maxCallbackFrames = 2_048
    override val supportsCustomSampleRate = true
    override val appliesEffectsOnPull = false

    override fun resolveSampleRate(requestedSampleRate: Int): Int =
        resolveAndroidSampleRate(requestedSampleRate, AudioFormat.ENCODING_PCM_FLOAT, format.sampleRate)

    override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
        AndroidFloatSink(format, audioManager, purePlayback = false)

    override fun open(
        format: PcmFormat,
        processPulled: (FloatArray, Int) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = AndroidFloatSink(format, audioManager, purePlayback = false)

    override fun open(
        format: PcmFormat,
        purePlayback: Boolean,
        processPulled: (FloatArray, Int) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = AndroidFloatSink(format, audioManager, purePlayback)

    override fun describe(): AudioOutputInfo = describe(requestedSampleRate = format.sampleRate)

    override fun describe(requestedSampleRate: Int?): AudioOutputInfo = AudioOutputInfo(
        backend = BACKEND,
        sampleRate = requestedSampleRate?.takeIf { it > 0 }?.let(::resolveSampleRate),
        channels = format.channels,
        encoding = PcmEncoding.Float32,
        spatialization = audioManager.spatializationInfo(),
        deviceSampleRate = nativeOutputSampleRate(),
        supportedSampleRates = supportedAndroidSampleRates(AudioFormat.ENCODING_PCM_FLOAT),
    )
}

private abstract class BaseAndroidAudioSink<B : Any>(
    final override val format: PcmFormat,
    private val androidEncoding: Int,
    private val pcmEncoding: PcmEncoding,
    private val audioManager: AudioManager? = null,
    purePlayback: Boolean = false,
) : PcmSink<B> {
    protected val track: AudioTrack = openTrack(format, androidEncoding, purePlayback)
    protected var samplesWritten: Long = 0L
    private var started = false
    private val stateLock = Any()

    @Volatile
    private var closed = false

    override val progressFrames: Long get() = samplesWritten / format.channels

    override fun start() {
        if (started) return
        track.play()
        started = true
    }

    override fun pause() {
        if (!started) return
        track.pause()
        started = false
    }

    override fun isDrained(): Boolean = (track.playbackHeadPosition.toLong() and 0xFFFF_FFFFL) >= progressFrames

    // Guarded against concurrent close() so UI snapshots never read a released AudioTrack.
    override fun describe(): AudioOutputInfo? {
        return synchronized(stateLock) {
            if (closed) return@synchronized null
            runCatching {
                val attributes = track.audioAttributes
                val trackFormat = track.format
                AudioOutputInfo(
                    backend = BACKEND,
                    sampleRate = track.sampleRate,
                    channels = track.channelCount,
                    encoding = pcmEncoding,
                    bufferFrames = track.bufferSizeInFrames.takeIf { it > 0 },
                    deviceSampleRate = nativeOutputSampleRate(),
                    device = track.routedDevice?.toOutputDevice(),
                    streamActive = true,
                    directPlaybackSupported = if (Build.VERSION.SDK_INT >= 33) runCatching {
                        AudioManager.getDirectPlaybackSupport(trackFormat, attributes) !=
                            AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
                    }.getOrNull() else null,
                    spatialization = audioManager.spatializationInfo(attributes, trackFormat),
                    supportedSampleRates = supportedAndroidSampleRates(androidEncoding),
                )
            }.getOrNull()
        }
    }

    override fun close(): Unit = synchronized(stateLock) {
        if (closed) return
        closed = true
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.release() }
        Unit
    }
}

private class AndroidPcm16Sink(format: PcmFormat) :
    BaseAndroidAudioSink<ShortArray>(format, AudioFormat.ENCODING_PCM_16BIT, PcmEncoding.Pcm16) {
    override fun write(buffer: ShortArray, offsetSamples: Int, sampleCount: Int): Int {
        val written = track.write(buffer, offsetSamples, sampleCount, AudioTrack.WRITE_NON_BLOCKING)
        check(written >= 0) { "AudioTrack write failed: $written" }
        samplesWritten += written
        return written
    }
}

private class AndroidFloatSink(format: PcmFormat, audioManager: AudioManager?, purePlayback: Boolean) :
    BaseAndroidAudioSink<FloatArray>(format, AudioFormat.ENCODING_PCM_FLOAT, PcmEncoding.Float32, audioManager, purePlayback) {
    override fun write(buffer: FloatArray, offsetSamples: Int, sampleCount: Int): Int {
        val written = track.write(buffer, offsetSamples, sampleCount, AudioTrack.WRITE_NON_BLOCKING)
        check(written >= 0) { "AudioTrack write failed: $written" }
        samplesWritten += written
        return written
    }
}

private fun supportedAndroidSampleRates(encoding: Int): List<Int> =
    CANDIDATE_SAMPLE_RATES.filter { rate ->
        runCatching {
            AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, encoding) > 0
        }.getOrDefault(false)
    }

private fun resolveAndroidSampleRate(requestedSampleRate: Int, encoding: Int, fallbackRate: Int): Int {
    if (requestedSampleRate <= 0) return fallbackRate
    val minBuffer = runCatching {
        AudioTrack.getMinBufferSize(requestedSampleRate, AudioFormat.CHANNEL_OUT_STEREO, encoding)
    }.getOrDefault(0)
    return if (minBuffer > 0) requestedSampleRate else fallbackRate
}

// Android 13 added queries for the current route. Older direct-playback probes check all
// connected devices and could incorrectly describe a disconnected listening path.
private fun AudioManager?.spatializationInfo(
    attributes: AudioAttributes? = null,
    format: AudioFormat? = null,
): SystemSpatialization? {
    if (this == null || Build.VERSION.SDK_INT < 33) return null
    return runCatching {
        val spatial = spatializer
        SystemSpatialization(
            deviceSupported = spatial.isAvailable,
            enabled = spatial.isEnabled,
            formatSupported = if (attributes != null && format != null) {
                runCatching { spatial.canBeSpatialized(attributes, format) }.getOrNull()
            } else null,
            excludedByApp = attributes?.spatializationBehavior == AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER,
        )
    }.getOrNull()
}

private fun openTrack(format: PcmFormat, encoding: Int, purePlayback: Boolean): AudioTrack {
    val channelMask = AudioFormat.CHANNEL_OUT_STEREO
    val minBuffer = AudioTrack.getMinBufferSize(format.sampleRate, channelMask, encoding)
    check(minBuffer > 0) { "Unsupported AudioTrack sample rate: ${format.sampleRate} (encoding=$encoding)" }
    val minFloor = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 32 * 1024 else 16 * 1024
    val bufferSize = minBuffer.coerceAtLeast(minFloor)
    val audioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .apply {
                    if (purePlayback && Build.VERSION.SDK_INT >= 33) {
                        setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
                    }
                }
                .build(),
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(format.sampleRate)
                .setChannelMask(channelMask)
                .setEncoding(encoding)
                .build(),
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(bufferSize)
        .build()
    if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
        audioTrack.release()
        error("AudioTrack initialization failed (rate=${format.sampleRate}, encoding=$encoding)")
    }
    return audioTrack
}

private fun nativeOutputSampleRate(): Int? =
    runCatching { AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) }.getOrNull()?.takeIf { it > 0 }

private fun AudioDeviceInfo.toOutputDevice(): AudioOutputDevice = AudioOutputDevice(
    type = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioOutputDeviceType.Speaker
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_AUX_LINE -> AudioOutputDeviceType.WiredHeadphones
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID -> AudioOutputDeviceType.Bluetooth
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_DOCK -> AudioOutputDeviceType.Usb
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC -> AudioOutputDeviceType.Hdmi
        else -> AudioOutputDeviceType.Other
    },
    name = productName?.toString()?.trim()?.takeIf { it.isNotEmpty() },
)
