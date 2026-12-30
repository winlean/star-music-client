@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)

package com.zxhhyj.sae.platform

import com.zxhhyj.sae.platform.audio.AudioOutputDevice
import com.zxhhyj.sae.platform.audio.AudioOutputDeviceType
import com.zxhhyj.sae.platform.audio.AudioOutputInfo
import com.zxhhyj.sae.platform.audio.PcmEncoding
import com.zxhhyj.sae.platform.audio.PcmF32SinkFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import com.zxhhyj.sae.platform.audio.PcmSink
import com.zxhhyj.sae.platform.audio.SystemSpatialization
import cnames.structs.OH_AudioStreamManager
import cnames.structs.OH_AudioDeviceDescriptor
import cnames.structs.OH_AudioRoutingManager
import cnames.structs.OH_AudioSessionManager
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.AVCodecKit.Core.CH_LAYOUT_STEREO
import platform.AudioKit.OHAudio.AUDIOCOMMON_RESULT_SUCCESS
import platform.AudioKit.OHAudio.AUDIOSTREAM_DIRECT_PLAYBACK_PCM_SUPPORTED
import platform.AudioKit.OHAudio.AUDIOSTREAM_DIRECT_PLAYBACK_BITSTREAM_SUPPORTED
import platform.AudioKit.OHAudio.AUDIOSTREAM_DIRECT_PLAYBACK_NOT_SUPPORTED
import platform.AudioKit.OHAudio.AUDIOSTREAM_ENCODING_TYPE_RAW
import platform.AudioKit.OHAudio.EFFECT_NONE
import platform.AudioKit.OHAudio.EFFECT_DEFAULT
import platform.AudioKit.OHAudio.OH_AudioManager_GetAudioStreamManager
import platform.AudioKit.OHAudio.OH_AudioRenderer_GetEffectMode
import platform.AudioKit.OHAudio.OH_AudioRenderer_SetEffectMode
import platform.AudioKit.OHAudio.OH_AudioStreamInfo
import platform.AudioKit.OHAudio.OH_AudioStreamManager_GetDirectPlaybackSupport
import platform.AudioKit.OHAudio.OH_AudioStream_AudioEffectModeVar
import platform.AudioKit.OHAudio.OH_AudioStream_DirectPlaybackModeVar
import platform.AudioKit.OHAudio.AUDIOSTREAM_INTERRUPT_FORCE
import platform.AudioKit.OHAudio.AUDIOSTREAM_INTERRUPT_HINT_DUCK
import platform.AudioKit.OHAudio.AUDIOSTREAM_INTERRUPT_HINT_PAUSE
import platform.AudioKit.OHAudio.AUDIOSTREAM_INTERRUPT_HINT_RESUME
import platform.AudioKit.OHAudio.AUDIOSTREAM_INTERRUPT_HINT_STOP
import platform.AudioKit.OHAudio.AUDIOSTREAM_INTERRUPT_HINT_UNDUCK
import platform.AudioKit.OHAudio.AUDIOSTREAM_LATENCY_MODE_NORMAL
import platform.AudioKit.OHAudio.AUDIOSTREAM_SAMPLE_F32LE
import platform.AudioKit.OHAudio.AUDIOSTREAM_SUCCESS
import platform.AudioKit.OHAudio.AUDIOSTREAM_TYPE_RENDERER
import platform.AudioKit.OHAudio.AUDIOSTREAM_USAGE_MUSIC
import platform.AudioKit.OHAudio.CONCURRENCY_MIX_WITH_OTHERS
import platform.AudioKit.OHAudio.AUDIO_DATA_CALLBACK_RESULT_INVALID
import platform.AudioKit.OHAudio.AUDIO_DATA_CALLBACK_RESULT_VALID
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_ACCESSORY
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_BLUETOOTH_A2DP
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_BLUETOOTH_SCO
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_DISPLAY_PORT
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_EARPIECE
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_HDMI
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_HEARING_AID
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_NEARLINK
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_SPEAKER
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_USB_DEVICE
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_USB_HEADSET
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_WIRED_HEADPHONES
import platform.AudioKit.OHAudio.AUDIO_DEVICE_TYPE_WIRED_HEADSET
import platform.AudioKit.OHAudio.OH_AudioDeviceDescriptorArray
import platform.AudioKit.OHAudio.OH_AudioDeviceDescriptor_GetDeviceDisplayName
import platform.AudioKit.OHAudio.OH_AudioDeviceDescriptor_GetDeviceName
import platform.AudioKit.OHAudio.OH_AudioDeviceDescriptor_GetDeviceSampleRates
import platform.AudioKit.OHAudio.OH_AudioDeviceDescriptor_GetDeviceType
import platform.AudioKit.OHAudio.OH_AudioDevice_TypeVar
import platform.AudioKit.OHAudio.OH_AudioInterrupt_ForceType
import platform.AudioKit.OHAudio.OH_AudioInterrupt_Hint
import platform.AudioKit.OHAudio.OH_AudioManager_GetAudioRoutingManager
import platform.AudioKit.OHAudio.OH_AudioManager_GetAudioSessionManager
import platform.AudioKit.OHAudio.OH_AudioRenderer
import platform.AudioKit.OHAudio.OH_AudioRenderer_Flush
import platform.AudioKit.OHAudio.OH_AudioRenderer_GetFrameSizeInCallback
import platform.AudioKit.OHAudio.OH_AudioRenderer_GetSamplingRate
import platform.AudioKit.OHAudio.OH_AudioRenderer_Pause
import platform.AudioKit.OHAudio.OH_AudioRenderer_Release
import platform.AudioKit.OHAudio.OH_AudioRenderer_Start
import platform.AudioKit.OHAudio.OH_AudioRenderer_Stop
import platform.AudioKit.OHAudio.OH_AudioRoutingManager_GetPreferredOutputDevice
import platform.AudioKit.OHAudio.OH_AudioRoutingManager_ReleaseDevices
import platform.AudioKit.OHAudio.OH_AudioSessionManager_ActivateAudioSession
import platform.AudioKit.OHAudio.OH_AudioSessionManager_DeactivateAudioSession
import platform.AudioKit.OHAudio.OH_AudioSession_Strategy
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_Create
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_Destroy
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_GenerateRenderer
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetChannelCount
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetLatencyMode
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererInfo
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererErrorCallback
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererInterruptCallback
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererOutputDeviceChangeCallback
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetRendererWriteDataCallback
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetSampleFormat
import platform.AudioKit.OHAudio.OH_AudioStreamBuilder_SetSamplingRate
import platform.AudioKit.OHAudio.OH_AudioStream_DeviceChangeReason
import platform.AudioKit.OHAudio.OH_AudioStream_Result
import platform.AudioKit.OHAudio.REASON_OLD_DEVICE_UNAVAILABLE
import platform.posix.memcpy
import platform.posix.memset
import platform.posix.usleep
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/** OHAudio 焦点打断与输出设备变化事件。 / OHAudio focus interruption and output route events. */
enum class OhosAudioEvent {
    /** 临时打断（来电/通知音等）请求暂停，后续可能收到 [Resume]。 */
    InterruptPause,

    /** 永久失去焦点，暂停且不自动恢复。 */
    InterruptStop,

    /** 旧输出设备断开（如拔耳机），无论是否允许同播都必须暂停且不自动恢复。 */
    BecomingNoisy,

    /** 系统提示临时压低音量。 */
    Duck,

    /** 系统提示恢复正常音量。 */
    UnDuck,

    /** 临时打断结束，若此前因打断而暂停则恢复播放。 */
    Resume,
}

private val mixWithOthersSessionActive = AtomicInt(0)

/**
 * 配置当前进程的 OHAudio 会话混音策略（与系统及其他 App 同播）。
 * Configures the process OHAudio session concurrency strategy for mixing with other apps.
 */
fun setOhosMixWithOthers(enabled: Boolean): Boolean = memScoped {
    val managerOut = alloc<CPointerVar<OH_AudioSessionManager>>()
    if (OH_AudioManager_GetAudioSessionManager(managerOut.ptr) != AUDIOCOMMON_RESULT_SUCCESS) {
        return@memScoped false
    }
    val manager = managerOut.value ?: return@memScoped false
    if (enabled) {
        val strategy = alloc<OH_AudioSession_Strategy>()
        strategy.concurrencyMode = CONCURRENCY_MIX_WITH_OTHERS
        val ok = OH_AudioSessionManager_ActivateAudioSession(manager, strategy.ptr) == AUDIOCOMMON_RESULT_SUCCESS
        if (ok) mixWithOthersSessionActive.store(1)
        ok
    } else {
        if (mixWithOthersSessionActive.load() == 0) return@memScoped true
        val ok = OH_AudioSessionManager_DeactivateAudioSession(manager) == AUDIOCOMMON_RESULT_SUCCESS
        if (ok) mixWithOthersSessionActive.store(0)
        ok
    }
}

private val SUPPORTED_OHOS_SAMPLE_RATES = intArrayOf(
    8_000, 11_025, 12_000, 16_000, 22_050, 24_000, 32_000,
    44_100, 48_000, 64_000, 88_200, 96_000, 176_400, 192_000,
)

class OhosAudioSinkFactory(
    private val onAudioEvent: ((OhosAudioEvent) -> Unit)? = null,
    private val spatialization: () -> SystemSpatialization? = { null },
) : PcmF32SinkFactory {
    override val format = PcmFormat(48_000, 2)
    // 96k/192k 下系统回调缓冲可超过 8192 帧（实测 96kHz 约 8916 帧 / 92.88ms），留足空间。
    // System callback buffers exceed 8192 frames at 96k/192k (observed 8916 frames at 96kHz).
    override val maxCallbackFrames = 32_768
    override val supportsCustomSampleRate = true

    override fun resolveSampleRate(requestedSampleRate: Int): Int {
        if (requestedSampleRate <= 0) return format.sampleRate
        val route = queryPreferredOutputRoute(requestedSampleRate)
        if (route.supportedRates.isNotEmpty()) {
            return when {
                requestedSampleRate in route.supportedRates -> requestedSampleRate
                format.sampleRate in route.supportedRates -> format.sampleRate
                else -> route.sampleRate ?: format.sampleRate
            }
        }
        return if (requestedSampleRate in SUPPORTED_OHOS_SAMPLE_RATES) requestedSampleRate else format.sampleRate
    }

    override fun open(processPulled: (FloatArray, Int) -> Unit, onFailure: (Throwable) -> Unit): PcmSink<FloatArray> =
        open(format, processPulled, onFailure)

    override fun open(
        format: PcmFormat,
        processPulled: (FloatArray, Int) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = open(format, false, processPulled, onFailure)

    override fun open(
        format: PcmFormat,
        purePlayback: Boolean,
        processPulled: (FloatArray, Int) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): PcmSink<FloatArray> = OhosAudioSink(
        format, maxCallbackFrames, processPulled, onFailure, onAudioEvent, purePlayback, spatialization,
    )

    override fun describe(): AudioOutputInfo = describe(requestedSampleRate = format.sampleRate)

    override fun describe(requestedSampleRate: Int?): AudioOutputInfo = describeOhosOutput(
        sampleRate = requestedSampleRate?.takeIf { it > 0 }?.let(::resolveSampleRate),
        channels = format.channels,
        streamActive = false,
        spatialization = spatialization(),
    )
}

private fun describeOhosOutput(
    sampleRate: Int?,
    channels: Int,
    streamActive: Boolean,
    bufferFrames: Int? = null,
    spatialization: SystemSpatialization?,
    systemEffectsDisabled: Boolean? = null,
): AudioOutputInfo {
    val route = queryPreferredOutputRoute(sampleRate)
    return AudioOutputInfo(
        backend = "OHAudio",
        sampleRate = sampleRate,
        channels = channels,
        encoding = PcmEncoding.Float32,
        bufferFrames = bufferFrames,
        preferredDevice = true,
        directPlaybackSupported = if (streamActive && channels == 2 && sampleRate != null) {
            supportsDirectFloatPcm(sampleRate)
        } else null,
        spatialization = spatialization,
        systemEffectsDisabled = systemEffectsDisabled,
        device = route.device,
        streamActive = streamActive,
        supportedSampleRates = route.supportedRates,
    )
}

// API 19. Query the exact PCM format submitted by this sink, never an encoded passthrough profile.
private fun supportsDirectFloatPcm(rate: Int): Boolean? = memScoped {
    val manager = alloc<CPointerVar<OH_AudioStreamManager>>()
    if (OH_AudioManager_GetAudioStreamManager(manager.ptr) != AUDIOCOMMON_RESULT_SUCCESS) return@memScoped null
    val stream = alloc<OH_AudioStreamInfo>()
    stream.samplingRate = rate
    stream.channelLayout = CH_LAYOUT_STEREO
    stream.encodingType = AUDIOSTREAM_ENCODING_TYPE_RAW
    stream.sampleFormat = AUDIOSTREAM_SAMPLE_F32LE
    val mode = alloc<OH_AudioStream_DirectPlaybackModeVar>()
    val result = OH_AudioStreamManager_GetDirectPlaybackSupport(
        manager.value ?: return@memScoped null, stream.ptr, AUDIOSTREAM_USAGE_MUSIC, mode.ptr,
    )
    if (result != AUDIOCOMMON_RESULT_SUCCESS) return@memScoped null
    when (mode.value) {
        AUDIOSTREAM_DIRECT_PLAYBACK_PCM_SUPPORTED -> true
        AUDIOSTREAM_DIRECT_PLAYBACK_BITSTREAM_SUPPORTED, AUDIOSTREAM_DIRECT_PLAYBACK_NOT_SUPPORTED -> false
        else -> null
    }
}

private data class OhosRouteSnapshot(
    val device: AudioOutputDevice? = null,
    val sampleRate: Int? = null,
    val supportedRates: List<Int> = emptyList(),
)

/** 查询系统当前音乐输出首选设备及其支持的采样率。 / Queries the preferred music output route and rate. */
private fun queryPreferredOutputRoute(preferredRate: Int?): OhosRouteSnapshot = memScoped {
    val managerOut = alloc<CPointerVar<OH_AudioRoutingManager>>()
    if (OH_AudioManager_GetAudioRoutingManager(managerOut.ptr) != AUDIOCOMMON_RESULT_SUCCESS) {
        return@memScoped OhosRouteSnapshot()
    }
    val manager = managerOut.value ?: return@memScoped OhosRouteSnapshot()
    val arrayOut = alloc<CPointerVar<OH_AudioDeviceDescriptorArray>>()
    if (OH_AudioRoutingManager_GetPreferredOutputDevice(manager, AUDIOSTREAM_USAGE_MUSIC, arrayOut.ptr) != AUDIOCOMMON_RESULT_SUCCESS) {
        return@memScoped OhosRouteSnapshot()
    }
    val array = arrayOut.value ?: return@memScoped OhosRouteSnapshot()
    try {
        val count = array.pointed.size.toInt()
        val descriptors = array.pointed.descriptors ?: return@memScoped OhosRouteSnapshot()
        if (count <= 0) return@memScoped OhosRouteSnapshot()
        val descriptor = descriptors[0] ?: return@memScoped OhosRouteSnapshot()
        val device = readDevice(descriptor)
        val supportedRates = readDeviceSampleRates(descriptor)
        val nativeRate = selectPreferredSampleRate(supportedRates, preferredRate)
        OhosRouteSnapshot(device = device, sampleRate = nativeRate, supportedRates = supportedRates)
    } finally {
        OH_AudioRoutingManager_ReleaseDevices(manager, array)
    }
}

private fun readDevice(descriptor: CPointer<OH_AudioDeviceDescriptor>): AudioOutputDevice? = memScoped {
    val typeOut = alloc<OH_AudioDevice_TypeVar>()
    if (OH_AudioDeviceDescriptor_GetDeviceType(descriptor, typeOut.ptr) != AUDIOCOMMON_RESULT_SUCCESS) {
        return@memScoped null
    }
    val type = when (typeOut.value) {
        AUDIO_DEVICE_TYPE_SPEAKER,
        AUDIO_DEVICE_TYPE_EARPIECE,
        -> AudioOutputDeviceType.Speaker
        AUDIO_DEVICE_TYPE_WIRED_HEADSET,
        AUDIO_DEVICE_TYPE_WIRED_HEADPHONES,
        -> AudioOutputDeviceType.WiredHeadphones
        AUDIO_DEVICE_TYPE_BLUETOOTH_A2DP,
        AUDIO_DEVICE_TYPE_BLUETOOTH_SCO,
        AUDIO_DEVICE_TYPE_HEARING_AID,
        AUDIO_DEVICE_TYPE_NEARLINK,
        -> AudioOutputDeviceType.Bluetooth
        AUDIO_DEVICE_TYPE_USB_HEADSET,
        AUDIO_DEVICE_TYPE_USB_DEVICE,
        AUDIO_DEVICE_TYPE_ACCESSORY,
        -> AudioOutputDeviceType.Usb
        AUDIO_DEVICE_TYPE_HDMI,
        AUDIO_DEVICE_TYPE_DISPLAY_PORT,
        -> AudioOutputDeviceType.Hdmi
        else -> AudioOutputDeviceType.Other
    }
    val displayOut = alloc<CPointerVar<ByteVar>>()
    val displayName = if (OH_AudioDeviceDescriptor_GetDeviceDisplayName(descriptor, displayOut.ptr) == AUDIOCOMMON_RESULT_SUCCESS) {
        displayOut.value?.toKString()?.trim()?.takeIf { it.isNotEmpty() }
    } else {
        null
    }
    val name = displayName ?: run {
        val nameOut = alloc<CPointerVar<ByteVar>>()
        if (OH_AudioDeviceDescriptor_GetDeviceName(descriptor, nameOut.ptr) == AUDIOCOMMON_RESULT_SUCCESS) {
            nameOut.value?.toKString()?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }
    AudioOutputDevice(type = type, name = name)
}

private fun readDeviceSampleRates(descriptor: CPointer<OH_AudioDeviceDescriptor>): List<Int> = memScoped {
    val ratesOut = alloc<CPointerVar<UIntVar>>()
    val sizeOut = alloc<UIntVar>()
    if (OH_AudioDeviceDescriptor_GetDeviceSampleRates(descriptor, ratesOut.ptr, sizeOut.ptr) != AUDIOCOMMON_RESULT_SUCCESS) {
        return@memScoped emptyList()
    }
    val count = sizeOut.value.toInt()
    val rates = ratesOut.value ?: return@memScoped emptyList()
    if (count <= 0) return@memScoped emptyList()
    val result = ArrayList<Int>(count)
    for (index in 0 until count) {
        val rate = rates[index].toInt()
        if (rate > 0 && rate !in result) result.add(rate)
    }
    result.sorted()
}

private fun selectPreferredSampleRate(rates: List<Int>, preferredRate: Int?): Int? {
    if (rates.isEmpty()) return null
    if (preferredRate != null && preferredRate in rates) return preferredRate
    return if (48_000 in rates) 48_000 else rates.first()
}

private class OhosAudioSink(
    override val format: PcmFormat,
    private val maxCallbackFrames: Int,
    private val processPulled: (FloatArray, Int) -> Unit,
    private val onFailure: (Throwable) -> Unit,
    private val onAudioEvent: ((OhosAudioEvent) -> Unit)?,
    private val purePlayback: Boolean,
    private val spatialization: () -> SystemSpatialization?,
) : PcmSink<FloatArray> {
    private val ring = PcmRing(capacityFrames = maxOf(96_000, format.sampleRate * 2), channels = format.channels)
    private val scratch = FloatArray(maxCallbackFrames * format.channels)
    private val stableRef = StableRef.create(this)
    private val activeCallbacks = AtomicInt(0)
    private var builder: CPointer<OH_AudioStreamBuilder>? = null
    private var renderer: CPointer<OH_AudioRenderer>? = null
    @Volatile
    private var actualSampleRate: Int? = null
    private var systemEffectsDisabled: Boolean? = null

    @Volatile
    private var bufferFrames: Int? = null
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

    private val onInterrupt = staticCFunction {
            _: CPointer<OH_AudioRenderer>?,
            userData: COpaquePointer?,
            type: OH_AudioInterrupt_ForceType,
            hint: OH_AudioInterrupt_Hint,
        ->
        val sink = userData?.asStableRef<OhosAudioSink>()?.get()
        if (sink != null) sink.handleInterrupt(type, hint)
    }

    private val onDeviceChange = staticCFunction {
            _: CPointer<OH_AudioRenderer>?,
            userData: COpaquePointer?,
            reason: OH_AudioStream_DeviceChangeReason,
        ->
        val sink = userData?.asStableRef<OhosAudioSink>()?.get()
        if (sink != null) sink.handleDeviceChange(reason)
    }

    private val onError = staticCFunction {
            _: CPointer<OH_AudioRenderer>?,
            userData: COpaquePointer?,
            error: OH_AudioStream_Result,
        ->
        val sink = userData?.asStableRef<OhosAudioSink>()?.get()
        if (sink != null) sink.handleError(error)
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

    override fun describe(): AudioOutputInfo? = if (closed) null else describeOhosOutput(
        sampleRate = actualSampleRate,
        channels = format.channels,
        streamActive = true,
        bufferFrames = bufferFrames,
        spatialization = spatialization(),
        systemEffectsDisabled = systemEffectsDisabled,
    )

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
        val userData = stableRef.asCPointer()
        check(
            OH_AudioStreamBuilder_SetSamplingRate(created, format.sampleRate) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetChannelCount(created, format.channels) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetSampleFormat(created, AUDIOSTREAM_SAMPLE_F32LE) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetRendererInfo(created, AUDIOSTREAM_USAGE_MUSIC) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetLatencyMode(created, AUDIOSTREAM_LATENCY_MODE_NORMAL) == AUDIOSTREAM_SUCCESS &&
                OH_AudioStreamBuilder_SetRendererWriteDataCallback(created, onWrite, userData) == AUDIOSTREAM_SUCCESS,
        ) { "OHAudio stream builder configuration failed" }
        // 打断、输出设备变化与错误回调：注册失败不阻断播放，仅失去相应事件。
        // Interrupt, route-change, and error callbacks are best-effort so playback still works if registration fails.
        OH_AudioStreamBuilder_SetRendererInterruptCallback(created, onInterrupt, userData)
        OH_AudioStreamBuilder_SetRendererOutputDeviceChangeCallback(created, onDeviceChange, userData)
        OH_AudioStreamBuilder_SetRendererErrorCallback(created, onError, userData)

        val createdRenderer = memScoped {
            val out = alloc<CPointerVar<OH_AudioRenderer>>()
            check(OH_AudioStreamBuilder_GenerateRenderer(created, out.ptr) == AUDIOSTREAM_SUCCESS) {
                "OHAudio renderer creation failed"
            }
            checkNotNull(out.value)
        }
        renderer = createdRenderer
        // Best effort per stream. A rejected request must not break playback or appear successful.
        if (purePlayback) OH_AudioRenderer_SetEffectMode(createdRenderer, EFFECT_NONE)
        systemEffectsDisabled = memScoped {
            val mode = alloc<OH_AudioStream_AudioEffectModeVar>()
            if (OH_AudioRenderer_GetEffectMode(createdRenderer, mode.ptr) != AUDIOSTREAM_SUCCESS) return@memScoped null
            when (mode.value) {
                EFFECT_NONE -> true
                EFFECT_DEFAULT -> false
                else -> null
            }
        }
        // 建流后立即读取实际采样率并缓存，供 UI 线程安全读取。
        // Query and cache the active sample rate right after creation for thread-safe snapshots.
        actualSampleRate = memScoped {
            val out = alloc<IntVar>()
            if (OH_AudioRenderer_GetSamplingRate(createdRenderer, out.ptr) == AUDIOSTREAM_SUCCESS && out.value > 0) {
                out.value
            } else {
                null
            }
        }
    }

    private fun handleInterrupt(type: OH_AudioInterrupt_ForceType, hint: OH_AudioInterrupt_Hint) {
        activeCallbacks.fetchAndAdd(1)
        try {
            if (closed) return
            val callback = onAudioEvent ?: return
            when {
                type == AUDIOSTREAM_INTERRUPT_FORCE && hint == AUDIOSTREAM_INTERRUPT_HINT_PAUSE ->
                    runCatching { callback(OhosAudioEvent.InterruptPause) }
                type == AUDIOSTREAM_INTERRUPT_FORCE && hint == AUDIOSTREAM_INTERRUPT_HINT_STOP ->
                    runCatching { callback(OhosAudioEvent.InterruptStop) }
                hint == AUDIOSTREAM_INTERRUPT_HINT_DUCK ->
                    runCatching { callback(OhosAudioEvent.Duck) }
                hint == AUDIOSTREAM_INTERRUPT_HINT_UNDUCK ->
                    runCatching { callback(OhosAudioEvent.UnDuck) }
                hint == AUDIOSTREAM_INTERRUPT_HINT_RESUME ->
                    runCatching { callback(OhosAudioEvent.Resume) }
            }
        } finally {
            activeCallbacks.fetchAndAdd(-1)
        }
    }

    private fun handleDeviceChange(reason: OH_AudioStream_DeviceChangeReason) {
        activeCallbacks.fetchAndAdd(1)
        try {
            if (closed) return
            if (reason == REASON_OLD_DEVICE_UNAVAILABLE) {
                onAudioEvent?.let { callback -> runCatching { callback(OhosAudioEvent.BecomingNoisy) } }
            }
        } finally {
            activeCallbacks.fetchAndAdd(-1)
        }
    }

    private fun handleError(error: OH_AudioStream_Result) {
        activeCallbacks.fetchAndAdd(1)
        try {
            if (closed || failed) return
            failed = true
            runCatching { onFailure(IllegalStateException("OHAudio renderer error: $error")) }
        } finally {
            activeCallbacks.fetchAndAdd(-1)
        }
    }

    // 原生音频回调边界必须捕获所有 Throwable 并转为失败结果，避免异常跨越 C 回调栈帧。
    // The native audio callback boundary must catch every Throwable and report failure; exceptions must not cross C callback frames.
    @Suppress("level:noCatchThrowable")
    private fun fill(audioData: COpaquePointer, audioDataSize: Int): Int {
        activeCallbacks.fetchAndAdd(1)
        try {
            if (closed || failed) {
                memset(audioData, 0, audioDataSize.toULong())
                return AUDIO_DATA_CALLBACK_RESULT_INVALID
            }
            val bytesPerFrame = Float.SIZE_BYTES * format.channels
            val totalFrames = audioDataSize / bytesPerFrame
            check(audioDataSize % bytesPerFrame == 0 && totalFrames > 0) { "Invalid OHAudio callback size: $audioDataSize" }
            if (bufferFrames == null) {
                val queried = renderer?.let { activeRenderer ->
                    memScoped {
                        val out = alloc<IntVar>()
                        if (OH_AudioRenderer_GetFrameSizeInCallback(activeRenderer, out.ptr) == AUDIOSTREAM_SUCCESS && out.value > 0) {
                            out.value
                        } else {
                            null
                        }
                    }
                }
                bufferFrames = queried ?: totalFrames
            }

            // 按 scratch 容量分段填充，避免更高采样率或更大系统回调缓冲触发异常。
            // Fill in chunks up to maxCallbackFrames so oversized device callbacks never fail playback.
            var remaining = totalFrames
            var byteOffset = 0L
            while (remaining > 0) {
                val chunkFrames = minOf(remaining, maxCallbackFrames)
                val chunkSamples = chunkFrames * format.channels
                val chunkBytes = chunkFrames * bytesPerFrame
                val read = ring.read(scratch, chunkFrames)
                if (read > 0) processPulled(scratch, read)
                scratch.fill(0f, fromIndex = read * format.channels, toIndex = chunkSamples)
                scratch.usePinned { pinned ->
                    val dest = audioData.reinterpret<ByteVar>() + byteOffset
                    memcpy(dest, pinned.addressOf(0), chunkBytes.toULong())
                }
                if (read > 0) {
                    lastEmptyReadAt = -1L
                    consumedFrames += read
                } else {
                    lastEmptyReadAt = consumedFrames
                }
                byteOffset += chunkBytes
                remaining -= chunkFrames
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
