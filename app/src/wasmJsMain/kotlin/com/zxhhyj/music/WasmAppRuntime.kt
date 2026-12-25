@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.StarMusicAppContent
import com.zxhhyj.music.app.startup.createRuntimePlan
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.music.di.initStarKoin
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.platformHttpClient
import com.zxhhyj.music.platform.preloadAppFontFamily
import com.zxhhyj.sae.platform.MusicPlayer
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.js.ExperimentalWasmJsInterop

/**
 * 浏览器宿主入口。
 *
 * 与 Android/OHOS 的差别：这里没有本地媒体库、没有 TagLib 后端，数据库走 sql.js；
 * 播放器目前是占位实现（见 [BrowserMusicPlayer]）。
 */
@OptIn(ExperimentalComposeUiApi::class)
fun createStarMusicWebApp() {
    // Compose 启动前先把中文字体读进内存：否则 Skiko 默认字体不含 CJK，首帧会闪一下豆腐。
    // Load the CJK font before Compose starts; otherwise Skiko's default non-CJK font paints a tofu frame.
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            preloadAppFontFamily()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // 字体加载失败不应让整个 Web 端起不来；退回系统字体。 / Font failure must not block the web app; fall back to system fonts.
            PlatformLog.e("WasmAppRuntime", "Unable to preload the web font", error)
        }
        // 浏览器端默认没有网络图片加载器：复用共享 Ktor HttpClient。
        SingletonImageLoader.setSafe { context: PlatformContext ->
            ImageLoader.Builder(context)
                .components { add(KtorNetworkFetcherFactory(httpClient = { platformHttpClient })) }
                .build()
        }
        initStarKoin()
        AppInitializer.initialize(
            createRuntimePlan(
                createPlayer = { BrowserMusicPlayer(SaeRuntime.playbackHooks) },
            ),
        )
        registerWebFlushListeners {
            AppInitializer.flushPendingWritesAsync()
        }
        syncWebDocumentLang()
        ComposeViewport(viewportContainerId = "compose-target") {
            StarMusicAppContent()
        }
    }
}

@JsFun("""() => {
  const lang = (navigator.language || '').toLowerCase();
  document.documentElement.lang = lang.startsWith('zh') ? 'zh-CN' : 'en';
}""")
private external fun syncWebDocumentLang()

@JsFun("""(onHide) => {
  if (globalThis.__smFlushRegistered) return;
  globalThis.__smFlushRegistered = true;
  window.addEventListener('pagehide', () => { onHide(); });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') onHide();
  });
}""")
private external fun registerWebFlushListeners(onHide: () -> Unit)
