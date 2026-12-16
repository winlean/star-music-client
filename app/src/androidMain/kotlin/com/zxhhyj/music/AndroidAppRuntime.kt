package com.zxhhyj.music

import android.app.Application
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.di.initStarKoin
import com.zxhhyj.music.app.startup.RuntimeStartup
import com.zxhhyj.music.app.startup.StartupOrder
import com.zxhhyj.music.app.startup.createRuntimePlan
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.sae.platform.AndroidAudioSinkFactory
import com.zxhhyj.music.platform.AndroidPlatform
import com.zxhhyj.sae.platform.FfmpegAudioDecoderFactory
import com.zxhhyj.sae.platform.audio.DefaultEffectRackFactory
import com.zxhhyj.sae.platform.createPcm16MusicPlayer
import com.zxhhyj.music.platform.mediaDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

fun initializeAndroidApp(application: Application, requestPlaybackService: () -> Unit) {
    AndroidPlatform.init(application)
    initStarKoin()
    val foregroundPlayback = RuntimeStartup("android.playback-service", StartupOrder.PlaybackListeners) {
        graph.player.pause.onEach { if (!it) requestPlaybackService() }.launchIn(scope)
        graph.player.currentSong.onEach { if (it != null) requestPlaybackService() }.launchIn(scope)
    }
    AppInitializer.initialize(
        createRuntimePlan(
            createPlayer = {
                createPcm16MusicPlayer(
                    decoderFactory = FfmpegAudioDecoderFactory(),
                    sinkFactory = AndroidAudioSinkFactory(),
                    dataSource = mediaDataSource,
                    effectRackFactory = DefaultEffectRackFactory(),
                    hooks = SaeRuntime.playbackHooks,
                    dispatcher = Dispatchers.IO,
                )
            },
            extraStartup = listOf(foregroundPlayback),
        )
    )
}
