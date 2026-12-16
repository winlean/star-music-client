package com.zxhhyj.music.ui.screen.main

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.navigation3.ui.NavDisplay
import com.zxhhyj.music.navigation.starEntryProvider
import com.zxhhyj.music.navigation.toEntries
import com.zxhhyj.music.ui.navigation.LocalAppPageCanGoBack

/**
 * 主页面显示层：Navigation 3 的单一 NavDisplay。
 * Main page display layer: a single Navigation 3 NavDisplay.
 *
 * 每条 top-level 子栈单独装饰后按顶部顺序拼接，因此非当前标签的 saveable/ViewModel 状态不会丢。
 * Each top-level sub-stack is decorated separately and concatenated, so other tabs keep their state.
 */
@Composable
internal fun MainPageContent(
    shell: MainNavigationShell,
) {
    val canGoBack = shell.navigationState.currentSubStack.size > 1
    val entries = shell.navigationState.toEntries(starEntryProvider(shell))
    CompositionLocalProvider(LocalAppPageCanGoBack provides canGoBack) {
        NavDisplay(
            entries = entries,
            modifier = Modifier.fillMaxSize().clipToBounds(),
            onBack = { shell.backDispatcher.dispatch() },
        )
    }
}
