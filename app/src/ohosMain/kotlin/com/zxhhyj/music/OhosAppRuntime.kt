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
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.initMainHandler
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value

@OptIn(ExperimentalForeignApi::class)
fun createStarMusicArkUI(env: napi_env): napi_value {
    installOhosImageLoader()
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


/** OHOS 没有 JVM ServiceLoader，显式把 Ktor/Curl 网络 Fetcher 装进 Coil。 */
private fun installOhosImageLoader() {
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(
                    KtorNetworkFetcherFactory(
                        httpClient = {
                            HttpClient(Curl) {
                                engine {
                                    // OHOS 的 libcurl 不会自动使用系统 CA；使用系统 cacert.pem。
                                    caInfo = "/etc/ssl/certs/cacert.pem"
                                }
                            }
                        },
                    ),
                )
            }
            .build()
    }
}
