package com.zxhhyj.sae.platform

import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.platform.audio.AudioCapabilities
import kotlinx.coroutines.flow.StateFlow

/**
 * 跨平台音频播放器（替代直接使用 media3 ExoPlayer）。
 *
 * SAE 的播放契约，由公共播放管线或独立播放器实现。没有平台 API 或应用业务依赖。
 */
interface MusicPlayer {

    /**
     * 平台能力声明；UI 用它 gate 入口，实现层用它 guard 调用。
     * Platform capabilities; UI gates entries and implementations guard calls with it.
     */
    val capabilities: AudioCapabilities get() = AudioCapabilities()

    /** 可选效果控制；旧 Equalizer 实现仍兼容，新后端不必伪装支持 EQ。 */
    val equalizer: Equalizer? get() = this as? Equalizer

    /** 可选空间音效控制；不支持时为 null。 / Optional spatial-audio controls; null when unsupported. */
    val spatialAudio: SpatialAudioControl? get() = null

    /** true 表示当前处于暂停状态。 */
    val pauseFlow: StateFlow<Boolean>

    /** 当前播放进度（毫秒）。 */
    val currentProgressFlow: StateFlow<Int>

    /** 当前歌曲总时长（毫秒）。 */
    val songDurationFlow: StateFlow<Int>

    /** 一首歌曲播放完成。 */
    var completionListener: (() -> Unit)?

    /**
     * 播放出错；平台只上报错误类型与原始 detail，文案由 UI 映射。
     * Playback error; the platform reports the typed error plus raw detail, the UI maps the copy.
     */
    var errorListener: ((PlaybackError) -> Unit)?

    fun prepare(source: PlaybackSource, playWhenReady: Boolean)

    fun start()

    fun pause()

    fun clearSource() = pause()

    fun seekTo(position: Int)

    fun release()
}
