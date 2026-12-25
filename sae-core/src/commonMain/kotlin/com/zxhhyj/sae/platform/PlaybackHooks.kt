package com.zxhhyj.sae.platform

import com.zxhhyj.sae.platform.audio.ResamplerQuality

/**
 * Per-backend callback ports, not a process-wide engine singleton. The application owns and injects
 * its instance; independent SAE players never share tuning or cache callbacks implicitly.
 */
class PlaybackHooks {
    /** Re-evaluate user tuning at the point of use, including live crossfade changes. */
    var tuning: PlaybackTuning = PlaybackTuning()
    var onPlaybackFileCached: (suspend (filePath: String, fileName: String, sourceId: String, itemKey: String) -> Unit)? = null
    var onPlaybackDownloadProgress: ((sourceId: String, itemKey: String, fraction: Float?) -> Unit)? = null
}

/** Runtime tuning uses lambdas so changes take effect immediately without reading app settings. */
class PlaybackTuning(
    val crossfadeEnabled: () -> Boolean = { false },
    val crossfadeDurationMs: () -> Int = { DEFAULT_CROSSFADE_MS },
    /** 目标输出采样率（Hz）；null 表示自动跟随音源。 / Target output sample rate in Hz; null follows the source. */
    val outputSampleRate: () -> Int? = { null },
    /** 播放速度倍率（0.5..4.0）。 / Playback speed multiplier. */
    val playbackSpeed: () -> Float = { 1f },
    /** 是否启用回放增益音量平衡。 / Whether ReplayGain loudness normalization is enabled. */
    val volumeBalanceEnabled: () -> Boolean = { false },
    /** 重采样质量档位。 / Resampler quality preset. */
    val resamplerQuality: () -> ResamplerQuality = { ResamplerQuality.SINC_8 },
    /** 应用内输出音量线性增益（0.0..1.0，静音时返回 0.0）。 / In-app output linear gain (0.0 when muted). */
    val outputGain: () -> Float = { 1f },
) {
    companion object {
        const val DEFAULT_CROSSFADE_MS: Int = 800
    }
}
