package com.zxhhyj.music.ui.screen.main

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.scene.SceneInfo
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.zxhhyj.music.navigation.NAV_TAB_ORDER_META
import com.zxhhyj.music.navigation.starEntryProvider
import com.zxhhyj.music.navigation.toEntries

private const val PAGE_TRANSITION_MS = 300
private val PageTransitionEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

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
    predictivePageBack: Boolean,
    onBack: () -> Unit,
) {
    val entryProvider = remember(shell) { starEntryProvider(shell) }
    val entries = shell.navigationState.toEntries(entryProvider)
    val scenes = rememberSceneState(entries = entries, sceneStrategies = emptyList(), onBack = onBack)
    // 只预览当前子栈的父页。拼接在它前面的其他页签不属于这次手势。
    val events = rememberNavigationEventState(
        currentInfo = SceneInfo(scenes.currentScene),
        backInfo = if (predictivePageBack) scenes.previousScenes.takeLast(1).map { SceneInfo(it) } else emptyList(),
    )
    NavigationBackHandler(events, isBackEnabled = predictivePageBack, onBackCompleted = onBack)
    val directionSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    NavDisplay(
        sceneState = scenes,
        navigationEventState = events,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        transitionSpec = {
            val fromOrder = initialState.entries.lastOrNull()?.metadata?.get(NAV_TAB_ORDER_META) as? Int
            val toOrder = targetState.entries.lastOrNull()?.metadata?.get(NAV_TAB_ORDER_META) as? Int
            val isTabSwitch = fromOrder != null && toOrder != null && shell.navigationState.currentSubStack.size == 1
            if (isTabSwitch) {
                tabSlideTransition(forward = toOrder >= fromOrder, directionSign = directionSign)
            } else {
                pagePushTransition(directionSign = directionSign)
            }
        },
        popTransitionSpec = { pagePopTransition(directionSign = directionSign) },
        predictivePopTransitionSpec = { pagePopTransition(directionSign = directionSign) },
    )
}

private fun pagePushTransition(directionSign: Int): ContentTransform {
    val spec = tween<IntOffset>(PAGE_TRANSITION_MS, easing = PageTransitionEasing)
    return ContentTransform(
        targetContentEnter = slideInHorizontally(spec) { width -> width * directionSign },
        initialContentExit = slideOutHorizontally(spec) { width -> -(width / 4) * directionSign },
        targetContentZIndex = 1f,
    )
}

private fun pagePopTransition(directionSign: Int): ContentTransform {
    val spec = tween<IntOffset>(PAGE_TRANSITION_MS, easing = PageTransitionEasing)
    return ContentTransform(
        targetContentEnter = slideInHorizontally(spec) { width -> -(width / 4) * directionSign },
        initialContentExit = slideOutHorizontally(spec) { width -> width * directionSign },
        targetContentZIndex = -1f,
    )
}

private fun tabSlideTransition(forward: Boolean, directionSign: Int): ContentTransform {
    val spec = tween<IntOffset>(PAGE_TRANSITION_MS, easing = PageTransitionEasing)
    val sign = (if (forward) 1 else -1) * directionSign
    return (slideInHorizontally(spec) { width -> width * sign }) togetherWith
        (slideOutHorizontally(spec) { width -> -width * sign })
}
