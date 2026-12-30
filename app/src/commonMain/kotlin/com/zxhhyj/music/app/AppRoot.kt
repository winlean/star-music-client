package com.zxhhyj.music.app

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import com.zxhhyj.music.platform.appFontFamily
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.starDarkColorScheme
import com.zxhhyj.ui.theme.starLightColorScheme
import com.zxhhyj.ui.theme.starTextStyles
import com.zxhhyj.music.ui.screen.main.StartupMainScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.data.library.libraryData
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.ui.settings.LocalUiSettings
import com.zxhhyj.music.ui.settings.UiSettings
import com.zxhhyj.music.ui.component.MusicToast
import com.zxhhyj.music.ui.component.MusicToastHost
import com.zxhhyj.music.ui.component.LibraryLoadingList
import com.zxhhyj.music.ui.component.playbackErrorToastText
import com.zxhhyj.music.ui.feature.PlatformMountedEffects
import com.zxhhyj.music.ui.screen.main.MainScreen
import com.zxhhyj.music.ui.state.ProvideRootViewModelStoreOwner
import com.zxhhyj.music.ui.theme.StarMusicTheme

@Composable
fun StarMusicAppContent() {
    ProvideRootViewModelStoreOwner {
        val resolver = LocalFontFamilyResolver.current
        val appFont: FontFamily? = appFontFamily()
        var fontsReady by remember { mutableStateOf(appFont == null) }
        LaunchedEffect(resolver, appFont) {
            if (appFont != null) {
                try {
                    // 把应用字体注册成 Web 端的回退字体，并等它真正可渲染后再画第一个字。
                    // Register the app font as the web fallback and wait until it is renderable before the first glyph.
                    resolver.preload(appFont)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // 字体失败时仍让应用继续启动，退回默认字体。 / Keep starting with the fallback if the font cannot load.
                }
            }
            fontsReady = true
        }
        if (!fontsReady) {
            // The font-free view can draw while the Web font is still loading.
            val startupColors = if (isSystemInDarkTheme()) starDarkColorScheme() else starLightColorScheme()
            StarTheme(colorScheme = startupColors) {
                Box(Modifier.fillMaxSize().background(startupColors.background).safeDrawingPadding()) {
                    LibraryLoadingList()
                }
            }
            return@ProvideRootViewModelStoreOwner
        }
        StarMusicBootstrap {
            StarMusicTheme {
                StarMusicContent()
            }
        }
    }
}

/**
 * App 根内容：立即渲染主界面，库快照的加载态由各 screen 自己用 [LoadingContent] 承担。
 *
 * 为什么不再做全局加载门（global loading gate）：
 * - 全局 loading 会在数据未就绪时挡住整个外壳（侧栏、导航、播放条），页面切换像卡死；
 * - 页面按各自的 [com.zxhhyj.music.ui.model.UiState] 渲染加载界面，外壳仍可交互。
 *
 * [AppInitializer] 也会在后台触发同一份加载（幂等）。
 * App root renders the shell immediately; each screen owns its loading state via LoadingContent.
 */
@Composable
internal fun StarMusicContent() {
    LaunchedEffect(Unit) {
        libraryData.ensureLoaded()
    }
    // 播放错误由领域层以类型化事件上报，UI 层按错误码映射文案后转成 Toast。
    // Playback errors arrive as typed domain events; the UI maps the error code to copy before showing a toast.
    LaunchedEffect(Unit) {
        PlayerManager.errors.collect { error ->
            MusicToast.failure(playbackErrorToastText(error))
        }
    }
    // 平台级挂载 effect（Android：音频抖动、通知权限）；放在主界面前，生命周期随根界面。
    // Platform-level mounted effects (Android: audio becoming noisy, notification permission), mounted with the root UI.
    PlatformMountedEffects()
    CompositionLocalProvider(
        LocalUiSettings provides UiSettings(
            showSoundQualityLabel = SettingsController.EnableShowSoundQualityLabel,
        ),
    ) {
        MainScreen()
        MusicToastHost()
    }
}

@Composable
fun StarMusicBootstrap(content: @Composable () -> Unit) {
    val state by AppInitializer.settingsState.collectAsState()
    if (state == SettingsStartupState.Ready) {
        content()
    } else {
        // Do not instantiate settings-dependent state until the persisted settings have loaded.
        StarTheme(
            colorScheme = if (isSystemInDarkTheme()) starDarkColorScheme() else starLightColorScheme(),
            // 启动页也使用预加载的应用字体，否则它会在主主题生效前先画一帧豆腐。
            // The startup screen must use the preloaded app font too, or it paints tofu before the main theme applies.
            typography = starTextStyles(fontFamily = appFontFamily()),
        ) {
            StartupMainScreen(failed = state == SettingsStartupState.Failed)
        }
    }
}
