package com.zxhhyj.music.data.media

import com.zxhhyj.music.data.media.index.mediaIndex
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.music.domain.model.media.preserveLocalMetadata
import com.zxhhyj.music.domain.library.resolveDownloadedPlayback
import com.zxhhyj.music.domain.playback.PlaybackBackendBinding
import com.zxhhyj.sae.domain.playback.PlaybackEngine
import com.zxhhyj.sae.domain.playback.StarAudioEngine
import com.zxhhyj.sae.platform.MusicPlayer
import com.zxhhyj.sae.platform.PlaybackHooks
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.platformLocalStoreCapabilities
import kotlin.concurrent.Volatile
import com.zxhhyj.sae.data.media.DefaultMediaEngine
import com.zxhhyj.sae.data.media.EngineLogger
import com.zxhhyj.sae.data.media.MediaEngine

/**
 * Star Audio Engine（SAE）在 app 内的唯一装配点。
 *
 * 媒体调度（DefaultMediaEngine + MediaIndex 端口 + 来源注册表）与来源解析、
 * 播放队列（[StarAudioEngine.playbackEngine]）共用同一个 engine 实例；应用策略（设置存储、
 * 元数据合并、旧索引清理、日志、本地源保护）都在这里以端口注入，kernel 不知道它们。
 * The single Star Audio Engine (SAE) assembly point in the app. Media dispatch, source resolution and
 * the playback queue share one engine instance; application policies (settings store, metadata merge,
 * legacy index cleanup, logging, local-source protection) are injected as ports.
 */
object SaeRuntime {
    /** 音频焦点临时压低音量（Ducking）的线性倍率。 / Linear gain factor during transient ducking focus loss. */
    const val AUDIO_DUCK_GAIN_FACTOR: Float = 0.25f

    /** App-owned callback ports; passed to its player, not shared by independent SAE instances. */
    val playbackHooks = PlaybackHooks()

    /** 临时降音倍率（1.0 为正常，不修改用户保存的音量设置）。 / Transient duck multiplier without mutating saved volume. */
    @Volatile
    var audioDuckFactor: Float = 1f
        private set

    fun setAudioDucking(ducked: Boolean) {
        audioDuckFactor = if (ducked) AUDIO_DUCK_GAIN_FACTOR else 1f
    }

    val engine: StarAudioEngine by lazy {
        StarAudioEngine(
            mediaEngineFactory = {
                DefaultMediaEngine(
                    index = mediaIndex,
                    providers = createInstalledMediaSourceRegistry(),
                    sourceStore = SettingsMediaSourceStore,
                    defaultSources = { if (platformLocalStoreCapabilities.isNotEmpty()) listOf(LocalMediaSource) else emptyList() },
                    protectedSourceIds = setOf(LOCAL_MEDIA_SOURCE_ID),
                    mergeMetadata = { item, previous -> item.preserveLocalMetadata(previous) },
                    legacyItemFilter = { item -> item.ref.sourceId != LOCAL_MEDIA_SOURCE_ID || !item.ref.itemKey.startsWith("blob:") },
                    localPlaybackResolver = { ref -> resolveDownloadedPlayback(ref) },
                    logger = object : EngineLogger {
                        override fun d(tag: String, message: String) = PlatformLog.d(tag, message)
                        override fun e(tag: String, message: String, error: Throwable?) =
                            PlatformLog.e(tag, message, error)
                    },
                )
            },
            playerFactory = { PlaybackBackendBinding.create() },
        )
    }

    /** 当前已装配来源描述符；UI 只读这里，不再由平台入口传布尔开关。/ Installed source descriptors for the UI. */
    fun sourceDescriptors() = installedMediaSourceDescriptors()
}

/** 兼容入口：进程级媒体引擎。/ Compatibility entry: process-wide media engine. */
val mediaEngine: MediaEngine get() = SaeRuntime.engine.mediaEngine

/** 兼容入口：进程级播放器。/ Compatibility entry: process-wide player. */
val saePlayer: MusicPlayer get() = SaeRuntime.engine.player

/** 兼容入口：进程级播放队列。/ Compatibility entry: process-wide playback queue. */
val saePlaybackEngine: PlaybackEngine get() = SaeRuntime.engine.playbackEngine
