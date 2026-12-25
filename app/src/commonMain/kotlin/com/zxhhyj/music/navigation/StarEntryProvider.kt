package com.zxhhyj.music.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import com.zxhhyj.music.ui.navigation.LocalAppPageCanGoBack
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.screen.main.MainNavigationShell
import com.zxhhyj.music.ui.screen.main.StarPage
import com.zxhhyj.ui.basic.LocalAppBackHandler
import com.zxhhyj.ui.theme.LocalAppWindowSize
import com.zxhhyj.ui.theme.StarTheme

internal const val NAV_TAB_ORDER_META: String = "star.nav.tabOrder"

internal fun shouldShowEntryBackButton(
    isCompact: Boolean,
    route: ScreenDestination,
    topLevelKeys: Set<ScreenDestination>,
    activeSubStack: List<ScreenDestination>?,
): Boolean {
    if (!isCompact) return false
    val isTopLevelRoot = route in topLevelKeys || route == ScreenDestination.Main
    if (!isTopLevelRoot) return true
    return activeSubStack?.indexOf(route)?.let { it > 0 } == true
}

/**
 * 把 [StarPage] 包装成 typed entryProvider：每个 [ScreenDestination] 子类（含 3 个顶层根 key）注册一个 entry。
 * Wraps [StarPage] into a typed entryProvider: every [ScreenDestination] subclass (including the 3 top-level root
 * keys) gets exactly one entry.
 *
 * `entry` 是 `EntryProviderScope` 上的 DSL 成员扩展（nav3 1.2.x），因此无需单独 import；
 * 页面装配全部收敛到这一处，[StarNavigationState.toEntries] 只负责拼装各子栈的 entries。
 * `entry` is a DSL member extension of `EntryProviderScope` in nav3 1.2.x, so it needs no import; page wiring lives
 * only here and [StarNavigationState.toEntries] merely concatenates the per-sub-stack entries.
 */
internal fun starEntryProvider(
    shell: MainNavigationShell,
): (ScreenDestination) -> NavEntry<ScreenDestination> = entryProvider<ScreenDestination> {
    entry<ScreenDestination.MediaLibraryKey>(metadata = mapOf(NAV_TAB_ORDER_META to 0)) { route ->
        StarPageEntry(route, shell)
    }
    entry<ScreenDestination.MoreKey>(metadata = mapOf(NAV_TAB_ORDER_META to 3)) { route ->
        StarPageEntry(route, shell)
    }
    entry<ScreenDestination.SearchKey>(metadata = mapOf(NAV_TAB_ORDER_META to 1)) { route ->
        StarPageEntry(route, shell)
    }
    entry<ScreenDestination.Search> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.MediaLibrarySettings> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.MediaSource> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Lyric> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.HiddenSong> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Album> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Setting> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.About> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Singer> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.PlayList>(metadata = mapOf(NAV_TAB_ORDER_META to 2)) { route ->
        StarPageEntry(route, shell)
    }
    entry<ScreenDestination.Lab> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Misc> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Personalize> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Theme> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.SingerCnt> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.AlbumCnt> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.PlayListCnt> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Account> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.LocalMediaLib> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Stats> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Downloads> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.Audio> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.AudioOutput> { route -> StarPageEntry(route, shell) }
    entry<ScreenDestination.SongTagEdit> { route -> StarPageEntry(route, shell) }
}

/**
 * 按条目自身在子栈中的位置提供标题栏返回键（窄屏根页不显示返回键，退场转场期间不丢失返回键），
 * 并补齐不透明页面底色以防止左右滑动转场透底。
 */
@Composable
private fun StarPageEntry(route: ScreenDestination, shell: MainNavigationShell) {
    val isCompact = LocalAppWindowSize.current.isCompact
    val parentBackHandler = LocalAppBackHandler.current
    val showBack = remember(route, shell, isCompact) {
        val nav = shell.navigationState
        shouldShowEntryBackButton(
            isCompact = isCompact,
            route = route,
            topLevelKeys = nav.topLevelKeys,
            activeSubStack = nav.subStacks[nav.currentTopLevelKey],
        )
    }
    CompositionLocalProvider(
        LocalAppPageCanGoBack provides showBack,
        LocalAppBackHandler provides if (showBack) parentBackHandler else null,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(StarTheme.colors.background)) {
            StarPage(route, shell)
        }
    }
}
