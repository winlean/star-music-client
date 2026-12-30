package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.media_lib
import com.zxhhyj.music.resources.load_failed_title
import com.zxhhyj.music.resources.startup_load_failed_hint
import com.zxhhyj.music.ui.component.LibraryLoadingList
import com.zxhhyj.music.ui.feature.PrimaryNavEntry
import com.zxhhyj.music.ui.feature.StarPrimaryNavigation
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppTopBar
import com.zxhhyj.ui.basic.ErrorContent
import com.zxhhyj.ui.basic.Text
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.starui.tokens.StarNavigationMode
import com.zxhhyj.ui.basic.StarAdaptiveScaffold
import com.zxhhyj.ui.theme.AppWindowSize
import com.zxhhyj.ui.theme.StarTheme

internal val LocalFullSidebar = compositionLocalOf { false }

/** 外壳的布局断点与导航组件保持一致，横屏时不把挖孔和侧边系统栏算入可用宽度。 */
@Composable
internal fun BoxWithConstraintsScope.mainWindowSize(): AppWindowSize {
    val safe = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val horizontal = with(LocalDensity.current) {
        (safe.getLeft(this, direction) + safe.getRight(this, direction)).toDp()
    }
    return AppWindowSize((maxWidth - horizontal).coerceAtLeast(0.dp), maxHeight)
}

@Composable
internal fun StartupMainScreen(failed: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        MainAppScaffold(
            windowSize = mainWindowSize(),
            navigator = null,
            currentScreen = ScreenDestination.Main,
            currentHome = HomeNavigationDestination.MediaLib,
            entries = StarPrimaryNavigation,
        ) {
            AppScaffold(
                modifier = Modifier.fillMaxSize(),
                topBar = { AppTopBar(title = { Text(stringResource(Res.string.media_lib)) }) },
            ) { insets ->
                val modifier = Modifier.fillMaxSize().padding(insets)
                if (failed) {
                    ErrorContent(
                        title = stringResource(Res.string.load_failed_title),
                        message = stringResource(Res.string.startup_load_failed_hint),
                        modifier = modifier,
                    )
                } else {
                    LibraryLoadingList(Modifier.padding(insets))
                }
            }
        }
    }
}

@Composable
internal fun MainAppScaffold(
    windowSize: AppWindowSize,
    navigator: MainNavigator?,
    currentScreen: ScreenDestination,
    currentHome: HomeNavigationDestination,
    entries: List<PrimaryNavEntry>,
    playerVisible: Boolean = false,
    canPop: Boolean = false,
    onCreatePlaylist: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val compactNavigation: @Composable () -> Unit = {
        MainBottomNavigation(
            playerVisible = playerVisible,
            windowSize = windowSize,
            navigator = navigator,
            currentScreen = currentScreen,
            currentHome = currentHome,
            canPop = canPop,
            entries = entries,
        )
    }
    StarAdaptiveScaffold<Unit>(
        entries = emptyList(),
        selectedId = null,
        onSelect = {},
        modifier = Modifier.fillMaxSize(),
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        adaptiveContent = false,
        gutter = false,
        // 底部空间已由 MainBottomNavigation 预留，内层页面和局部菜单无需重复避让。
        contentModifier = Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        insetPaddingValues = PaddingValues(bottom = StarTheme.sizes.itemVerticalPadding),
        navigationContent = { layout ->
            if (layout.navigation == StarNavigationMode.Bottom) {
                Column { compactNavigation() }
            } else {
                Box(Modifier.fillMaxHeight()) {
                    AdaptiveMainNavigation(
                        expanded = layout.navigation == StarNavigationMode.Sidebar,
                        currentScreen = currentScreen,
                        currentHome = currentHome,
                        onHomeClick = { navigator?.showHome(it) },
                        onScreenClick = { navigator?.showScreen(it) },
                        onCreatePlaylist = onCreatePlaylist,
                        entries = entries,
                        enabled = navigator != null,
                    )
                    Box(Modifier.align(Alignment.CenterEnd).width(StarTheme.sizes.border).fillMaxHeight().background(StarTheme.colors.outline.copy(alpha = 0.6f)))
                }
            }
        },
        bottomBar = { layout ->
            Column {
                bottomBar()
                if (layout.navigation != StarNavigationMode.Bottom) compactNavigation()
            }
        },
    ) {
        // The nested page sees the narrower content area after the sidebar is measured.
        CompositionLocalProvider(
            LocalFullSidebar provides (windowSize.adaptiveLayout.navigation == StarNavigationMode.Sidebar),
            content = content,
        )
    }
}
