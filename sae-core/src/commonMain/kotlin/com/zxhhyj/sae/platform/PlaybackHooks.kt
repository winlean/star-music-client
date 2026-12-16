package com.zxhhyj.sae.platform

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
) {
    companion object {
        const val DEFAULT_CROSSFADE_MS: Int = 800
    }
}
