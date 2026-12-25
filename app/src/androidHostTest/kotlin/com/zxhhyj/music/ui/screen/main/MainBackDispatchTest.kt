package com.zxhhyj.music.ui.screen.main

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.navigation.BackPriority
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.screen.play.PlaybackTab
import com.zxhhyj.music.ui.screen.play.usesWidePlayback
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.ui.theme.WindowSizeClass
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainBackDispatchTest {
    private val shell = MainNavigationShell()
    private val panel = shell.playback.panelController
    private val tabs = shell.playback.pageState
    private var privacyExits = 0

    @AfterTest
    fun close() = shell.dispose()

    private fun back(hasSong: Boolean = true, agreed: Boolean = true) = shell.dispatchBack(
        compact = true,
        widePlayback = false,
        hasSong = hasSong,
        privacyAgreed = agreed,
        onPrivacyExit = { privacyExits++ },
    )

    private fun chrome() = shell.navigationChrome(compact = true, privacyAgreed = true)

    @Test
    fun eachBackClosesOnlyTheFrontLayerAndTheRootYieldsToTheSystem() {
        shell.navigator.push(ScreenDestination.Album)
        val visit = shell.history.currentEntryId
        panel.swipeTo(PanelState.EXPANDED)
        tabs.select(PlaybackTab.Queue)
        shell.overlay.showSheet(SheetDestination.MediaLibMenu)
        shell.overlay.showSheet(SheetDestination.Timer)
        shell.overlay.showDialog(DialogDestination.CustomTimer)

        assertTrue(back())
        assertTrue(shell.dialogs.isEmpty())
        assertEquals(2, shell.sheets.size)
        assertTrue(back())
        assertEquals(SheetDestination.MediaLibMenu, shell.sheets.single().route)
        assertTrue(back())
        assertTrue(shell.sheets.isEmpty())
        assertEquals(PlaybackTab.Queue, tabs.compactTab)
        assertTrue(back())
        assertEquals(PlaybackTab.Player, tabs.compactTab)
        assertEquals(PanelState.EXPANDED, panel.panelState)
        assertTrue(chrome().backBlocked)
        assertTrue(back())
        assertEquals(PanelState.COLLAPSED, panel.panelState)
        assertEquals(visit, shell.history.currentEntryId)
        assertFalse(chrome().backBlocked)
        assertTrue(chrome().canPop)
        assertTrue(back())
        assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
        assertFalse(chrome().hasBackTarget)
        assertFalse(back())
    }

    @Test
    fun localMenuAndSelectionTakePrecedenceOverPageNavigation() {
        shell.selection.start(shell.mediaLib.selectionScope, "track", 0)
        var dismissals = 0
        val registration = shell.backDispatcher.register(BackPriority.Sheet) {
            dismissals++
            true
        }
        assertFalse(chrome().canNavigatePages)
        assertTrue(back())
        assertEquals(1, dismissals)
        registration.cancel()
        assertTrue(shell.selection.active)
        assertTrue(chrome().hasBackTarget)
        assertTrue(back())
        assertFalse(shell.selection.active)
        assertFalse(chrome().hasBackTarget)
    }

    @Test
    fun pageSheetStaysAbovePlayerAndDisposingAnOutgoingPageKeepsTheNewMenu() {
        shell.navigator.push(ScreenDestination.MediaLibrarySettings)
        panel.swipeTo(PanelState.EXPANDED)
        val first = shell.pageSheets.register("actions", { error("old menu") }) {}
        var dismissed = false
        val current = shell.pageSheets.register("actions", { dismissed = true }) {}
        first()
        assertTrue(back())
        assertTrue(dismissed)
        assertEquals(PanelState.EXPANDED, panel.panelState)
        current()
        assertTrue(back())
        assertEquals(PanelState.COLLAPSED, panel.panelState)
        assertTrue(chrome().canNavigatePages)
        assertEquals(ScreenDestination.MediaLibrarySettings, shell.navigator.currentScreen)
    }

    @Test
    fun nonDismissibleDialogAndBusyPageNeverPopTheUnderlyingPage() {
        shell.navigator.push(ScreenDestination.MediaLibrarySettings)
        shell.overlay.showDialog(DialogDestination.RefreshLocalMediaLib)
        assertTrue(back())
        assertEquals(DialogDestination.RefreshLocalMediaLib, shell.dialogs.single().route)
        shell.overlay.showDialog(DialogDestination.DeleteSongs(emptyList()))
        val release = shell.pageNavigationBlocker.acquire()
        assertTrue(back())
        assertEquals(1, shell.dialogs.size)
        shell.overlay.dismissAllDialogs()
        assertTrue(back())
        assertEquals(ScreenDestination.MediaLibrarySettings, shell.navigator.currentScreen)
        release()
        assertTrue(back())
        assertFalse(chrome().hasBackTarget)
    }

    @Test
    fun emptyPlayerCollapsesWithoutFirstChangingAnInvisibleTab() {
        tabs.select(PlaybackTab.Queue)
        panel.swipeTo(PanelState.EXPANDED)
        assertTrue(back(hasSong = false))
        assertEquals(PanelState.COLLAPSED, panel.panelState)
        assertFalse(back(hasSong = false))
    }

    @Test
    fun privacyBackExitsWithoutUncoveringTheLibrary() {
        shell.overlay.showSheet(SheetDestination.Start)
        assertTrue(back(agreed = false))
        assertEquals(1, privacyExits)
        assertEquals(SheetDestination.Start, shell.sheets.single().route)
    }

    @Test
    fun landscapePhoneAndMediumWidthWindowsStillUsePhonePlaybackBack() {
        fun wide(width: Int, height: Int) =
            WindowSizeClass.calculateFromSize(DpSize(width.dp, height.dp)).usesWidePlayback

        assertFalse(wide(390, 860))
        assertFalse(wide(860, 390))
        assertFalse(wide(720, 960))
        assertTrue(wide(1024, 768))
    }
}
