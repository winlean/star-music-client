package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.NavigationHistoryState
import com.zxhhyj.music.ui.navigation.ScreenDestination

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
    val historyState by history.uiState.collectAsState(initial = history.currentUiState)
    return navigationChrome(compact, privacyAgreed, historyState)
}

internal fun MainNavigationShell.navigationChrome(
    compact: Boolean,
    privacyAgreed: Boolean,
    historyState: NavigationHistoryState = history.currentUiState,
): MainNavigationChrome {
    val canPop = navigator.canPop
    val blocked = pageBackBlocked
    val pageBack = if (compact) {
        canPop || historyState.canGoBackFromHome
    } else {
        historyState.canGoBack
    }

    return MainNavigationChrome(
        currentScreen = navigator.currentScreen,
        currentHome = navigator.currentHome,
        canPop = canPop,
        history = historyState,
        backBlocked = blocked,
        canNavigatePages = privacyAgreed && !blocked,
        hasBackTarget = blocked || (privacyAgreed && pageBack),
    )
}
