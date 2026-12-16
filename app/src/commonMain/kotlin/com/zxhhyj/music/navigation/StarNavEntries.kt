package com.zxhhyj.music.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavEntry
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.navigation.toEntries as toNavigationEntries

/**
 * 应用侧入口：把通用 [com.zxhhyj.navigation.NavigationState.toEntries] 特化到 [ScreenDestination]。
 * App-side shim: specializes the generic `NavigationState.toEntries` to [ScreenDestination].
 */
@Composable
fun StarNavigationState.toEntries(
    provider: (ScreenDestination) -> NavEntry<ScreenDestination>,
): SnapshotStateList<NavEntry<ScreenDestination>> = this.toNavigationEntries(provider)
