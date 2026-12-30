package com.zxhhyj.sae.platform.audio

/**
 * 音频管线快照：解码器能力与送往输出设备的 PCM 参数，供「音频输出信息」页展示。
 * 所有字段都是只读快照；未知值为 null，而不是猜测的默认值。
 *
 * Audio pipeline snapshot: decoder capabilities and the PCM parameters handed to the output device. Every field is
 * a read-only snapshot; unknown values are null rather than guessed defaults.
 */
data class AudioPipelineInfo(
    val output: AudioOutputInfo?,
    val decoder: AudioDecoderInfo?,
    val source: AudioSourceInfo? = null,
    val purePlayback: Boolean? = null,
)

/** The opened audio stream, before decoding, downmixing and resampling. */
data class AudioSourceInfo(
    val codec: String?,
    val sampleRate: Int?,
    val bitsPerSample: Int?,
    val channels: Int?,
)

/** 送往设备的 PCM 采样编码。 / PCM sample encoding handed to the device. */
enum class PcmEncoding(val bitsPerSample: Int) {
    Pcm16(16),
    Float32(32),
}

/** 输出设备类型。 / Output device category. */
enum class AudioOutputDeviceType {
    Speaker,
    WiredHeadphones,
    Bluetooth,
    Usb,
    Hdmi,
    Other,
}

/** 实际路由到的输出设备。 / The device audio is actually routed to. */
data class AudioOutputDevice(
    val type: AudioOutputDeviceType,
    /** 设备上报的名称，可能为空。 / Name reported by the device; may be absent. */
    val name: String? = null,
)

/**
 * 输出端参数：引擎写入设备的格式，以及设备侧能拿到的路由与原生参数。
 * Output parameters: the format the engine writes, plus routing and native parameters when available.
 */
data class AudioOutputInfo(
    /** 平台输出 API，例如 AudioTrack、OHAudio。 / Platform output API, e.g. AudioTrack or OHAudio. */
    val backend: String,
    val sampleRate: Int?,
    val channels: Int?,
    val encoding: PcmEncoding?,
    /** 输出缓冲区大小（帧）。 / Output buffer size in frames. */
    val bufferFrames: Int? = null,
    /** Platform-reported mix rate only. Never infer a DAC rate from supported rates. */
    val deviceSampleRate: Int? = null,
    /** 当前路由设备；未打开输出流或平台不提供时为 null。 / Current route; null when no stream is open or unsupported. */
    val device: AudioOutputDevice? = null,
    /** 输出流是否已打开（正在或刚刚播放）。 / Whether an output stream is currently open. */
    val streamActive: Boolean = false,
    /** 当前设备上报支持的采样率列表（Hz）；未知时为空。 / Sample rates reported by the active device in Hz; empty when unknown. */
    val supportedSampleRates: List<Int> = emptyList(),
    /** Format-specific capability, never proof of the path selected by the system. */
    val directPlaybackSupported: Boolean? = null,
    val spatialization: SystemSpatialization? = null,
    /** Per-renderer effect mode read back from OHAudio. */
    val systemEffectsDisabled: Boolean? = null,
    val preferredDevice: Boolean = false,
)

/** Unknown properties are omitted. The system switch alone cannot establish actual rendering. */
data class SystemSpatialization(
    val deviceSupported: Boolean? = null,
    val enabled: Boolean? = null,
    val formatSupported: Boolean? = null,
    val excludedByApp: Boolean = false,
)

/** 解码后端能力。 / Decoder backend capabilities. */
data class AudioDecoderInfo(
    /** 后端名称，例如 FFmpeg。 / Backend name, e.g. FFmpeg. */
    val backend: String,
    val version: String?,
    val available: Boolean,
    val unavailableReason: String? = null,
    /** 可解码的编码格式（展示名）。 / Decodable codecs (display names). */
    val codecs: List<String>,
    /** 可解封装的容器格式（展示名）。 / Demuxable containers (display names). */
    val containers: List<String> = emptyList(),
)
