package com.zxhhyj.music.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.navigation3.runtime.NavBackStack
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.state.rememberRetained
import com.zxhhyj.navigation.NavigationState

/** 应用导航状态 = 以 [ScreenDestination] 为 key 的通用 [NavigationState]。 / App navigation state specialized to [ScreenDestination]. */
typealias StarNavigationState = NavigationState<ScreenDestination>

/**
 * 记住导航状态：用 [rememberRetained] 跨配置变更保留栈，不使用 `rememberNavBackStack`。
 * Remember the navigation state: [rememberRetained] keeps the stacks across configuration changes instead of
 * `rememberNavBackStack`.
 *
 * 顶层栈与四条子栈都由 Compose 快照列表驱动，压栈 / 弹栈会自动触发重组。
 * The top-level stack and all four sub-stacks are Compose snapshot lists, so pushes and pops recompose automatically.
 */
@Composable
fun rememberStarNavigationState(): StarNavigationState = rememberRetained(
    key = "star-navigation-state",
    factory = {
        val start = ScreenDestination.MediaLibraryKey
        StarNavigationState(
            startKey = start,
            topLevelStack = NavBackStack<ScreenDestination>(mutableStateListOf(start)),
            subStacks = listOf(
                ScreenDestination.MediaLibraryKey,
                ScreenDestination.MoreKey,
                ScreenDestination.SearchKey,
                ScreenDestination.PlayList,
            ).associateWith { NavBackStack<ScreenDestination>(mutableStateListOf(it)) },
        )
    },
)
