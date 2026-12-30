package com.zxhhyj.music

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.di.initStarKoin
import com.zxhhyj.music.app.startup.RuntimeStartup
import com.zxhhyj.music.app.startup.StartupOrder
import com.zxhhyj.music.app.startup.createRuntimePlan
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.sae.platform.AndroidFloatAudioSinkFactory
import com.zxhhyj.music.platform.AndroidPlatform
import com.zxhhyj.sae.platform.FfmpegPcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.DefaultEffectRackFactory
import com.zxhhyj.sae.platform.createPcmF32MusicPlayer
import com.zxhhyj.music.platform.mediaDataSource
import com.zxhhyj.music.platform.platformHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

fun initializeAndroidApp(application: Application, requestPlaybackService: () -> Unit) {
    AndroidPlatform.init(application)
    // 三端统一通过共享 Ktor HttpClient 为 Coil 提供网络请求。
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory(httpClient = { platformHttpClient }))
            }
            .build()
    }
    initStarKoin()
    val foregroundPlayback = RuntimeStartup("android.playback-service", StartupOrder.PlaybackListeners) {
        graph.player.pause.onEach { if (!it) requestPlaybackService() }.launchIn(scope)
        graph.player.currentSong.onEach { if (it != null) requestPlaybackService() }.launchIn(scope)
    }
    AppInitializer.initialize(
        createRuntimePlan(
            createPlayer = {
                createPcmF32MusicPlayer(
                    decoderFactory = FfmpegPcmF32DecoderFactory(),
                    sinkFactory = AndroidFloatAudioSinkFactory(application.getSystemService(android.media.AudioManager::class.java)),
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
