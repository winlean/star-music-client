package com.zxhhyj.sae.platform.audio

/**
 * 平台能力声明；UI 用它 gate 入口，实现层用它 guard 调用。
 * Platform capabilities; UI gates entries and implementations guard calls with it.
 */
data class AudioCapabilities(
    val crossfade: Boolean = false,
    val equalizer: Boolean = false,
    val limiter: Boolean = false,
    val reverb: Boolean = false,
    val tempo: Boolean = false,
    val spatial: Boolean = false,
    val outputSampleRate: Boolean = false,
    val volumeBalance: Boolean = false,
    val resamplerQuality: Boolean = false,
    val audioLevel: Boolean = false,
    val volumeControl: Boolean = false,
    val purePlayback: Boolean = false,
)
