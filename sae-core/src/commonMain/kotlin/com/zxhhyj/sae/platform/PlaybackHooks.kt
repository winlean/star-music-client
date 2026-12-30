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
    /** The player discarded a partial cache. Never emitted for an in-place seek or pause. */
    var onPlaybackDownloadStopped: ((sourceId: String, itemKey: String) -> Unit)? = null
}

/** Runtime tuning uses lambdas so changes take effect immediately without reading app settings. */
class PlaybackTuning(
    crossfadeEnabled: () -> Boolean = { false },
    val crossfadeDurationMs: () -> Int = { DEFAULT_CROSSFADE_MS },
    /** 目标输出采样率（Hz）；null 表示自动跟随音源。 / Target output sample rate in Hz; null follows the source. */
    outputSampleRate: () -> Int? = { null },
    /** 播放速度倍率（0.5..4.0）。 / Playback speed multiplier. */
    playbackSpeed: () -> Float = { 1f },
    /** 是否启用回放增益音量平衡。 / Whether ReplayGain loudness normalization is enabled. */
    volumeBalanceEnabled: () -> Boolean = { false },
    /** 重采样质量档位。 / Resampler quality preset. */
    val resamplerQuality: () -> ResamplerQuality = { ResamplerQuality.SINC_8 },
    /** 应用内输出音量线性增益（0.0..1.0，静音时返回 0.0）。 / In-app output linear gain (0.0 when muted). */
    val outputGain: () -> Float = { 1f },
    val purePlayback: () -> Boolean = { false },
) {
    // Preserve the user's preferences. Volume, mute and interruption ducking always remain live.
    val outputSampleRate: () -> Int? = { if (purePlayback()) null else outputSampleRate() }
    val crossfadeEnabled: () -> Boolean = { !purePlayback() && crossfadeEnabled() }
    val volumeBalanceEnabled: () -> Boolean = { !purePlayback() && volumeBalanceEnabled() }
    val playbackSpeed: () -> Float = { if (purePlayback()) 1f else playbackSpeed() }

    companion object {
        const val DEFAULT_CROSSFADE_MS: Int = 800
    }
}
