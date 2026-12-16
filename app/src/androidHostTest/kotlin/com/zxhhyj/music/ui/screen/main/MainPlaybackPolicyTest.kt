package com.zxhhyj.music.ui.screen.main

import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 所有尺寸共用资料库根，播放层状态独立于页面栈和浏览历史。/ All sizes share the library root, with player-panel state independent of the page stacks and browsing history. */
class MainPlaybackPolicyTest {

    @Test
    fun everyWindowStartsAtOnlyTheProtectedLibraryRoot() {
        val shell = MainNavigationShell()
        try {
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
            assertFalse(shell.navigator.pop())
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertEquals(1, shell.history.entryIds.size)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun settingsReturnsToTheLibraryThroughNormalPageHistory() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.showHome(HomeNavigationDestination.More)
            val ids = shell.history.entryIds
            assertEquals(2, ids.size)

            assertTrue(shell.navigator.historyBack())
            assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
            assertFalse(shell.history.canGoBack)

            assertTrue(shell.navigator.historyForward())
            assertEquals(HomeNavigationDestination.More, shell.navigator.currentHome)
            assertEquals(ids, shell.history.entryIds)
            assertFalse(shell.history.canGoForward)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun miniPlayerVisibilityDependsOnlyOnHavingACurrentSong() {
        assertFalse(showMiniPlayer(hasCurrentSong = false))
        assertTrue(showMiniPlayer(hasCurrentSong = true))
    }

    @Test
    fun openingAndClosingThePlayerPreservesPageEntriesAndSelectedCategory() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.showHome(HomeNavigationDestination.More)
            shell.navigator.push(ScreenDestination.PlayListCnt("00000000-0000-4000-8000-000000000001"))
            val mainRoutes = shell.navigationState.currentSubStack.toList()
            val homeRoutes = shell.navigationState.topLevelStack.toList()
            val ids = shell.history.entryIds
            val currentId = shell.history.currentEntryId
            val panel = shell.playback.panelController

            for (state in listOf(PanelState.EXPANDED, PanelState.EXPANDED, PanelState.COLLAPSED, PanelState.COLLAPSED)) {
                panel.swipeTo(state)

                assertEquals(state, panel.panelState)
                assertEquals(mainRoutes, shell.navigationState.currentSubStack.toList())
                assertEquals(homeRoutes, shell.navigationState.topLevelStack.toList())
                assertEquals(ids, shell.history.entryIds)
                assertEquals(currentId, shell.history.currentEntryId)
                assertEquals(
                    listOf(MainNavigationItem.Playlists),
                    MainNavigationItem.entries.filter { it.isSelected(shell.navigator.currentScreen, shell.navigator.currentHome) },
                )
            }
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun playerPanelChangesPreserveTheForwardPageBranch() {
        val shell = MainNavigationShell()
        try {
            shell.navigator.push(ScreenDestination.AlbumCnt("Fixture album"))
            shell.navigator.push(ScreenDestination.Search(SearchScreenTabs.Single))
            val searchRoute = shell.navigationState.currentKey
            val ids = shell.history.entryIds
            assertTrue(shell.navigator.historyBack())
            val albumVisitId = shell.history.currentEntryId

            shell.playback.panelController.swipeTo(PanelState.EXPANDED)
            shell.playback.panelController.swipeTo(PanelState.COLLAPSED)

            assertEquals(ScreenDestination.AlbumCnt("Fixture album"), shell.navigator.currentScreen)
            assertEquals(ids, shell.history.entryIds)
            assertEquals(albumVisitId, shell.history.currentEntryId)
            assertTrue(shell.history.canGoForward)
            assertTrue(shell.navigator.historyForward())
            assertEquals(searchRoute, shell.navigationState.currentKey)
            assertEquals(PanelState.COLLAPSED, shell.playback.panelController.panelState)
            assertEquals(ids, shell.history.entryIds)
        } finally {
            shell.dispose()
        }
    }

    @Test
    fun pageHistorySnapshotsDoNotRestorePlayerPanelState() {
        val shell = MainNavigationShell()
        try {
            shell.playback.panelController.swipeTo(PanelState.EXPANDED)
            shell.navigator.push(ScreenDestination.Album)
            shell.playback.panelController.swipeTo(PanelState.COLLAPSED)

            assertTrue(shell.navigator.historyBack())
            assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
            assertEquals(PanelState.COLLAPSED, shell.playback.panelController.panelState)

            shell.playback.panelController.swipeTo(PanelState.EXPANDED)
            assertTrue(shell.navigator.historyForward())
            assertEquals(ScreenDestination.Album, shell.navigator.currentScreen)
            assertEquals(PanelState.EXPANDED, shell.playback.panelController.panelState)
        } finally {
            shell.dispose()
        }
    }
}
