package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.NavigationHistoryState
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs

/** 外壳控件和系统返回共用的状态。 / State shared by shell controls and system back. */
internal data class MainNavigationChrome(
    val currentScreen: ScreenDestination,
    val currentHome: HomeNavigationDestination,
    val canPop: Boolean,
    val history: NavigationHistoryState,
    val backBlocked: Boolean,
    val canNavigatePages: Boolean,
    val hasBackTarget: Boolean,
)

/**
 * 渲染直接读取 nav3 栈快照（[MainNavigationShell.navigationState]），只订阅浏览历史；回调仍读取实时导航状态。
 * Rendering reads the nav3 stack snapshots directly (via [MainNavigationShell.navigationState]) and only subscribes to
 * browsing history; callbacks still use live navigation state.
 */
@Composable
internal fun MainNavigationShell.observeNavigationChrome(
    compact: Boolean,
    privacyAgreed: Boolean,
): MainNavigationChrome {
    val state = navigationState
    val screen = when (val key = state.currentKey) {
        ScreenDestination.MediaLibraryKey, ScreenDestination.MoreKey -> ScreenDestination.Main
        ScreenDestination.SearchKey -> ScreenDestination.Search(SearchScreenTabs.Single)
        else -> key
    }
    val homePage = if (state.currentTopLevelKey == ScreenDestination.MoreKey) {
        HomeNavigationDestination.More
    } else {
        HomeNavigationDestination.MediaLib
    }
    val canPop = state.currentSubStack.size > 1
    val historyState by history.uiState.collectAsState(initial = history.currentUiState)

    val backBlocked = dialogs.isNotEmpty() || sheets.isNotEmpty() ||
        playback.panelController.panelState == PanelState.EXPANDED || pageNavigationBlocker.blocked
    val canNavigatePages = privacyAgreed && !backBlocked
    val selectionBack = state.currentTopLevelKey == ScreenDestination.MediaLibraryKey &&
        mediaLib.selectionActive
    val pageBack = if (compact) {
        canPop || historyState.canGoBackFromHome
    } else {
        historyState.canGoBack
    }

    return MainNavigationChrome(
        currentScreen = screen,
        currentHome = homePage,
        canPop = canPop,
        history = historyState,
        backBlocked = backBlocked || selectionBack,
        canNavigatePages = canNavigatePages,
        hasBackTarget = backBlocked || (canNavigatePages && (pageBack || selectionBack)),
    )
}
