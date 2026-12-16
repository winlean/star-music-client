package com.zxhhyj.music.ui.overlay

import androidx.compose.runtime.mutableStateListOf
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 根级 OverlayHost 统一处理展示、关闭与旧回调安全。 / The root OverlayHost centralizes presentation, dismissal, and stale-callback safety. */
class NavOverlayHostTest {

    private val dialogs = mutableStateListOf<OverlayEntry<DialogDestination>>()
    private val sheets = mutableStateListOf<OverlayEntry<SheetDestination>>()
    private val host = SlotOverlayHost(dialogs, sheets)

    @Test
    fun dialogShowAndDismissByEntryId() {
        host.showDialog(DialogDestination.CreatePlayList)
        val firstId = assertNotNull(host.dialogEntryId)

        assertTrue(host.dismissDialog(firstId))
        assertNull(host.dialogEntryId)
        assertFalse(host.dismissDialog(firstId))
    }

    @Test
    fun staleDialogIdCannotCloseANewerDialog() {
        host.showDialog(DialogDestination.CreatePlayList)
        val oldId = assertNotNull(host.dialogEntryId)
        assertTrue(host.dismissDialog(oldId))

        host.showDialog(DialogDestination.CustomTimer)
        val newId = assertNotNull(host.dialogEntryId)

        assertNotEquals(oldId, newId)
        assertFalse(host.dismissDialog(oldId))
        assertEquals(DialogDestination.CustomTimer, dialogs.lastOrNull()?.route)
    }

    @Test
    fun aSecondDialogReplacesTheCurrentOne() {
        host.showDialog(DialogDestination.CreatePlayList)
        host.showDialog(DialogDestination.CustomTimer)
        assertEquals(DialogDestination.CustomTimer, dialogs.lastOrNull()?.route)
        assertEquals(1, dialogs.size)
    }

    @Test
    fun dismissAllDialogsClosesTheSlot() {
        host.showDialog(DialogDestination.CreatePlayList)
        host.dismissAllDialogs()
        assertNull(host.dialogEntryId)
        assertTrue(dialogs.isEmpty())
    }

    @Test
    fun sheetShowDismissAndPop() {
        host.showSheet(SheetDestination.Start)
        host.showSheet(SheetDestination.MediaLibMenu)
        assertEquals(SheetDestination.MediaLibMenu, sheets.lastOrNull()?.route)

        assertTrue(host.popSheet())
        assertEquals(SheetDestination.Start, sheets.lastOrNull()?.route)

        host.dismissSheet()
        assertNull(host.sheetEntryId)
        assertTrue(sheets.isEmpty())
    }

    @Test
    fun replaceSheetDismissesTheTopThenPushesTheReplacement() {
        host.showSheet(SheetDestination.Start)
        val lowerId = assertNotNull(host.sheetEntryId)
        host.showSheet(SheetDestination.Timer)
        val previousTopId = assertNotNull(host.sheetEntryId)

        host.replaceSheet(SheetDestination.Equalizer)

        val replacementId = assertNotNull(host.sheetEntryId)
        assertNotEquals(previousTopId, replacementId)
        assertNotEquals(lowerId, replacementId)
        assertEquals(
            listOf(SheetDestination.Start, SheetDestination.Equalizer),
            sheets.map { it.route },
        )

        assertTrue(host.popSheet())
        assertEquals(SheetDestination.Start, sheets.lastOrNull()?.route)
        assertEquals(lowerId, host.sheetEntryId)
    }

    @Test
    fun replaceSheetOnAnEmptyStackPushesItsOnlyEntry() {
        host.replaceSheet(SheetDestination.Equalizer)
        assertEquals(SheetDestination.Equalizer, sheets.lastOrNull()?.route)
        assertEquals(1, sheets.size)
        assertNotNull(host.sheetEntryId)
    }

    @Test
    fun sheetEntryIdsAreStableAndDistinct() {
        host.showSheet(SheetDestination.MediaLibMenu)
        val first = assertNotNull(host.sheetEntryId)
        host.showSheet(SheetDestination.Timer)
        val second = assertNotNull(host.sheetEntryId)
        assertNotEquals(first, second)
        host.popSheet()
        assertEquals(first, host.sheetEntryId)
    }
}
