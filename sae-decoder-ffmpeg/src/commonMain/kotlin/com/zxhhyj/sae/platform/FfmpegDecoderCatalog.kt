package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.AVFormatContext
import com.zxhhyj.ffmpeg.FFmpeg
import com.zxhhyj.sae.platform.audio.AudioSourceInfo
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo

/**
 * FFmpeg 音频后端的能力目录，Android 与 HarmonyOS 解码器共用。
 *
 * `com.zxhhyj:ffmpeg` 没有公开枚举已编译解码器的 API，所以编码与容器列表与 ffmpeg 仓库
 * `ffmpeg-native.sh` 中的 `--enable-decoder` / `--enable-demuxer` 保持一致。
 * 升级原生库并调整裁剪配置时需要同步这里。
 *
 * Capability catalog shared by the Android and HarmonyOS FFmpeg decoders. The
 * `com.zxhhyj:ffmpeg` artifact exposes no API to enumerate compiled decoders, so these lists mirror the
 * `--enable-decoder` / `--enable-demuxer` flags in the ffmpeg repository's `ffmpeg-native.sh` and must be kept in
 * sync when the native build configuration changes.
 */
internal object FfmpegDecoderCatalog {
    private const val BACKEND = "FFmpeg"

    /** 已启用的音频解码器（展示名）。 / Enabled audio decoders (display names). */
    val codecs: List<String> = listOf(
        "FLAC",
        "ALAC",
        "MP3",
        "AAC",
        "Vorbis",
        "Opus",
        "PCM (s8–s64, u8–u32, f16–f64)",
        "A-law / μ-law",
    )

    /** 已启用的解封装器（展示名）。 / Enabled demuxers (display names). */
    val containers: List<String> = listOf(
        "FLAC",
        "MP3",
        "AAC (ADTS)",
        "MP4 / M4A / MOV",
        "Ogg",
        "WAV",
        "Matroska / WebM",
        "AIFF",
        "AU",
    )

    fun info(): AudioDecoderInfo {
        val available = FFmpeg.available
        return AudioDecoderInfo(
            backend = BACKEND,
            version = if (available) runCatching { displayVersion(FFmpeg.version) }.getOrNull() ?: FFmpeg.CORE_VERSION else FFmpeg.CORE_VERSION,
            available = available,
            unavailableReason = if (available) null else UNAVAILABLE_REASON,
            codecs = codecs,
            containers = containers,
        )
    }

    const val UNAVAILABLE_REASON: String = "FFmpeg native backend unavailable"

    /** 原生库报告的版本可能带 git 标签前缀，如 `n9.1`。 / Native versions may carry a git tag prefix such as `n9.1`. */
    internal fun displayVersion(version: String): String =
        if (version.length > 1 && version[0] == 'n' && version[1].isDigit()) version.substring(1) else version
}

/** Capture on the decoder thread once, never query a live FFmpeg context from the UI. */
internal fun AVFormatContext.audioSourceInfo(): AudioSourceInfo? = bestAudioStream?.let { index ->
    val codec = stream(index).codecParameters
    AudioSourceInfo(
        codec = codec.codecName?.takeIf { it.isNotBlank() },
        sampleRate = codec.sampleRate.takeIf { it > 0 },
        bitsPerSample = codec.bitsPerSample.takeIf { it > 0 },
        channels = codec.channels.takeIf { it > 0 },
    )
}
