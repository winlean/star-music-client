package com.zxhhyj.music.ui.screen.main

import com.zxhhyj.music.feature.browse.api.AlbumListOutput
import com.zxhhyj.music.feature.medialibrary.api.MediaLibraryOutput
import com.zxhhyj.music.feature.playlist.api.PlaylistListOutput
import com.zxhhyj.music.ui.presentation.settings.SettingsOutput
import com.zxhhyj.music.feature.browse.api.ArtistListOutput

import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.screen.medialib.MediaLibComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 页面返回：页面优先级先问活动组件，再问历史或外壳。 */
class PageBackDispatchTest {

    @Test
    fun shellStartsOnHomeWithTheMediaLibraryComponent() {
        val shell = MainNavigationShell()
        try {
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
            assertIs<MediaLibComponent>(shell.mediaLib)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun activePageComponentConsumesBackBeforePageHistory() {
        val shell = MainNavigationShell()
        try {
            assertFalse(shell.dispatchPageBack(compact = false))

            shell.selection.start("media_library", "song-key", 0)
            assertTrue(shell.dispatchPageBack(compact = false))
            assertFalse(shell.selection.active)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun compactBackPopsDetailPages() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.push(ScreenDestination.Search(com.zxhhyj.music.ui.navigation.SearchScreenTabs.Single))
            shell.navigator.push(ScreenDestination.About)
            assertEquals(ScreenDestination.About, shell.navigator.currentScreen)

            assertTrue(shell.dispatchPageBack(compact = true))
            assertEquals(ScreenDestination.Search(com.zxhhyj.music.ui.navigation.SearchScreenTabs.Single), shell.navigator.currentScreen)

            assertTrue(shell.dispatchPageBack(compact = true))
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun wideBackUsesPageHistoryInsteadOfPoppingTheStack() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.push(ScreenDestination.About)
            assertTrue(shell.dispatchPageBack(compact = false))
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            // 历史恢复后，前进仍然回到详情页。/ Forward still returns to the detail page after history restoration.
            assertTrue(shell.navigator.historyForward())
            assertEquals(ScreenDestination.About, shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun homeTabSwitchIsUndoneByHistoryBack() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.showHome(HomeNavigationDestination.More)
            assertEquals(HomeNavigationDestination.More, shell.navigator.currentHome)
            assertTrue(shell.dispatchPageBack(compact = false))
            assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun compactHomeBackSkipsDetailsEvenAfterChangingTabsFromADetail() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.showHome(HomeNavigationDestination.More)
            shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(ScreenDestination.MediaLibrarySettings))
            shell.navigator.showHome(HomeNavigationDestination.MediaLib)

            assertTrue(shell.dispatchPageBack(compact = true))
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertEquals(HomeNavigationDestination.More, shell.navigator.currentHome)
            assertTrue(shell.dispatchPageBack(compact = true))
            assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
            assertFalse(shell.dispatchPageBack(compact = true))
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun switchingBackToHomeTabAlwaysReturnsToItsRoot() {
        val shell = MainNavigationShell()
        try {
            // 首页栈里进入过搜索二级页，之后切到设置再回首页时，不应该回到搜索页。
            shell.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenSearch)
            assertEquals(ScreenDestination.Search(SearchScreenTabs.Single), shell.navigator.currentScreen)

            shell.navigator.showHome(HomeNavigationDestination.More)
            assertEquals(HomeNavigationDestination.More, shell.navigator.currentHome)

            shell.navigator.showHome(HomeNavigationDestination.MediaLib)
            assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertEquals(
                listOf(ScreenDestination.MediaLibraryKey),
                shell.navigationState.currentSubStack.toList(),
            )
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun switchingToATopLevelScreenReturnsToItsRoot() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.showScreen(ScreenDestination.Search(SearchScreenTabs.Single))
            shell.navigator.push(ScreenDestination.Account)
            assertEquals(ScreenDestination.Account, shell.navigator.currentScreen)

            shell.navigator.showHome(HomeNavigationDestination.More)
            shell.navigator.showScreen(ScreenDestination.Search(SearchScreenTabs.Single))

            assertEquals(ScreenDestination.Search(SearchScreenTabs.Single), shell.navigator.currentScreen)
            assertEquals(listOf(ScreenDestination.SearchKey), shell.navigationState.currentSubStack.toList())
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun mediaLibraryPresenterRoutesPageIntentsThroughTheShell() {
        val shell = MainNavigationShell()
        try {
            shell.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenAlbums)
            assertEquals(ScreenDestination.Album, shell.navigator.currentScreen)

            shell.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenSearch)
            assertEquals(ScreenDestination.Search(SearchScreenTabs.Single), shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun settingsPresenterRoutesPageIntentsThroughTheShell() {
        val shell = MainNavigationShell()
        try {
            shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(ScreenDestination.About))
            assertEquals(ScreenDestination.About, shell.navigator.currentScreen)

            shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(ScreenDestination.Lab))
            assertEquals(ScreenDestination.Lab, shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun playlistPresenterRoutesDetailIntentThroughTheShell() {
        val shell = MainNavigationShell()
        try {
            shell.coordinator.onPlaylistListOutput(PlaylistListOutput.OpenPlaylistDetail("uuid-1"))
            assertEquals(ScreenDestination.PlayListCnt("uuid-1"), shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun browsePresentersRouteIntentsThroughTheShell() {
        val shell = MainNavigationShell()
        try {
            shell.coordinator.onAlbumListOutput(AlbumListOutput.OpenAlbum("album-a"))
            assertEquals(ScreenDestination.AlbumCnt("album-a"), shell.navigator.currentScreen)

            shell.coordinator.onArtistListOutput(ArtistListOutput.OpenArtist("artist-a"))
            assertEquals(ScreenDestination.SingerCnt("artist-a"), shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun disposeReleasesPageComponentsAndHistory() {
        val shell = MainNavigationShell()
        shell.selection.start("media_library", "song-key", 0)
        shell.navigator.push(ScreenDestination.About)

        shell.dispose()

        assertFalse(shell.mediaLib.backHandler.dispatch())
        assertFalse(shell.playback.backHandler.dispatch())
        assertFalse(shell.dispatchPageBack(compact = false))
        assertEquals(2, shell.navigator.pageCount)
    }

    @Test
    fun wideInPagePopAlignsHistoryInsteadOfAppendingAVisit() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.push(ScreenDestination.Account)
            shell.navigator.push(ScreenDestination.About)
            val ids = shell.history.entryIds
            val accountVisitId = ids[1]

            // 例如歌曲标签编辑保存后关闭页面：pop 是一次回退，不能再追加新访问。
            assertTrue(shell.navigator.pop())
            assertEquals(ScreenDestination.Account, shell.navigator.currentScreen)
            assertEquals(ids, shell.history.entryIds)
            assertEquals(accountVisitId, shell.history.currentEntryId)
            assertTrue(shell.history.canGoForward)

            // 宽屏顶栏的「后退」不能再回到刚刚退出的 About。
            assertTrue(shell.navigator.historyBack())
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertTrue(shell.navigator.historyForward())
            assertEquals(ScreenDestination.Account, shell.navigator.currentScreen)
            assertTrue(shell.navigator.historyForward())
            assertEquals(ScreenDestination.About, shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun widePopUpToAlignsHistoryWithTheKeptPage() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.push(ScreenDestination.PlayList)
            shell.navigator.push(ScreenDestination.PlayListCnt("playlist-a"))
            shell.navigator.push(ScreenDestination.Account)
            val ids = shell.history.entryIds
            val playListVisitId = ids[1]

            assertTrue(shell.navigator.popUpTo { it == ScreenDestination.PlayList })
            assertEquals(ScreenDestination.PlayList, shell.navigator.currentScreen)
            assertEquals(ids, shell.history.entryIds)
            assertEquals(playListVisitId, shell.history.currentEntryId)
            assertTrue(shell.history.canGoForward)

            assertTrue(shell.navigator.historyBack())
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertTrue(shell.navigator.historyForward())
            assertEquals(ScreenDestination.PlayList, shell.navigator.currentScreen)
            assertTrue(shell.navigator.historyForward())
            assertEquals(ScreenDestination.PlayListCnt("playlist-a"), shell.navigator.currentScreen)
        } finally {
            shell.dispose()
        }
    }
}
