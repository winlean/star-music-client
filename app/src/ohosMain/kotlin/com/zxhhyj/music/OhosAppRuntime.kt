@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING", "UNUSED_ANONYMOUS_PARAMETER")

package com.zxhhyj.music

import androidx.compose.ui.window.ComposeArkUIViewController
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.StarMusicAppContent
import com.zxhhyj.music.app.startup.createRuntimePlan
import com.zxhhyj.music.di.initStarKoin
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.sae.platform.OhosAudioDecoderFactory
import com.zxhhyj.sae.platform.OhosAudioSinkFactory
import com.zxhhyj.sae.platform.audio.DefaultEffectRackFactory
import com.zxhhyj.sae.platform.createPcmF32MusicPlayer
import com.zxhhyj.music.platform.mediaDataSource
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.initMainHandler
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value

@OptIn(ExperimentalForeignApi::class)
fun createStarMusicArkUI(env: napi_env): napi_value {
    initMainHandler(env)
    initStarKoin()
    AppInitializer.initialize(
        createRuntimePlan(
            createPlayer = {
                createPcmF32MusicPlayer(
                    decoderFactory = OhosAudioDecoderFactory(),
                    sinkFactory = OhosAudioSinkFactory(),
                    dataSource = mediaDataSource,
                    effectRackFactory = DefaultEffectRackFactory(),
                    hooks = SaeRuntime.playbackHooks,
                )
            },
        )
    )
    return ComposeArkUIViewController(env) { StarMusicAppContent() }
}
