package com.zxhhyj.music.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.screen.main.MainNavigationShell
import com.zxhhyj.music.ui.screen.main.StarPage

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
@Composable
internal fun starEntryProvider(
    shell: MainNavigationShell,
): (ScreenDestination) -> NavEntry<ScreenDestination> = entryProvider<ScreenDestination> {
    entry<ScreenDestination.MediaLibraryKey> { route -> StarPage(route, shell) }
    entry<ScreenDestination.MoreKey> { route -> StarPage(route, shell) }
    entry<ScreenDestination.SearchKey> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Search> { route -> StarPage(route, shell) }
    entry<ScreenDestination.MediaLibrarySettings> { route -> StarPage(route, shell) }
    entry<ScreenDestination.MediaSource> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Lyric> { route -> StarPage(route, shell) }
    entry<ScreenDestination.HiddenSong> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Album> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Setting> { route -> StarPage(route, shell) }
    entry<ScreenDestination.About> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Singer> { route -> StarPage(route, shell) }
    entry<ScreenDestination.PlayList> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Lab> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Misc> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Personalize> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Theme> { route -> StarPage(route, shell) }
    entry<ScreenDestination.SingerCnt> { route -> StarPage(route, shell) }
    entry<ScreenDestination.AlbumCnt> { route -> StarPage(route, shell) }
    entry<ScreenDestination.PlayListCnt> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Account> { route -> StarPage(route, shell) }
    entry<ScreenDestination.LocalMediaLib> { route -> StarPage(route, shell) }
    entry<ScreenDestination.Stats> { route -> StarPage(route, shell) }
    entry<ScreenDestination.SongTagEdit> { route -> StarPage(route, shell) }
}
