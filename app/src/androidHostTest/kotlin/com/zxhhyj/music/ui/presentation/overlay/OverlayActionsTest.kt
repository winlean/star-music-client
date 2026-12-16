package com.zxhhyj.music.ui.presentation.overlay

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.overlay.OverlayHost
import kotlin.test.Test
import kotlin.test.assertEquals

/** 浮层动作层：类型化意图映射为现有 Dialog 槽位与 Sheet 栈操作。/ Overlay actions: typed intents map to the existing dialog slot and sheet stack. */
class OverlayActionsTest {

    private class RecordingOverlay : OverlayHost {
        override var dialogEntryId: String? = "dialog-7"
        override var sheetEntryId: String? = "sheet-9"
        val dialogs = mutableListOf<DialogDestination>()
        val sheets = mutableListOf<SheetDestination>()
        val replacedSheets = mutableListOf<SheetDestination>()
        var dismissDialogId: String? = null
        var dismissAll: Int = 0
        var dismissSheetCount: Int = 0
        var popSheetCount: Int = 0

        override fun showDialog(config: DialogDestination) {
            dialogs += config
        }

        override fun dismissDialog(entryId: String?): Boolean {
            dismissDialogId = entryId
            return true
        }

        override fun dismissAllDialogs() {
            dismissAll++
        }

        override fun showSheet(config: SheetDestination) {
            sheets += config
        }

        override fun replaceSheet(config: SheetDestination) {
            replacedSheets += config
        }

        override fun dismissSheet() {
            dismissSheetCount++
        }

        override fun popSheet(): Boolean {
            popSheetCount++
            return true
        }
    }

    private val song = SongBean(
        coverUrl = null,
        albumName = null,
        artistName = null,
        duration = null,
        data = "/music/a.flac",
        dateModified = 0L,
        songName = "a",
        size = 0L,
        id = null,
        bitrate = null,
        samplingRate = null,
        lyric = null,
        channels = 2,
        encoder = null,
        genre = null,
        bitDepth = null,
    )

    @Test
    fun sheetIntentsMapToDestinations() {
        val overlay = RecordingOverlay()
        val actions = CoordinatorOverlayActions(overlay)
        val playList = PlayListBean("uuid-1", "鏀惰棌", emptyList())

        actions.showSongMenu(song)
        actions.showAddToPlayList(song)
        actions.showSongParameters(song)
        actions.showPlaylistMenu(playList)
        actions.showMediaLibMenu()
        actions.showTimer()
        actions.showSongPanel(song)
        actions.showStart()

        assertEquals(
            listOf(
                SheetDestination.SongMenu(song),
                SheetDestination.AddToPlayList(song),
                SheetDestination.SongParameters(song),
                SheetDestination.PlaylistMenu(playList),
                SheetDestination.MediaLibMenu,
                SheetDestination.Timer,
                SheetDestination.SongPanel(song),
                SheetDestination.Start,
            ),
            overlay.sheets,
        )
    }

    @Test
    fun genericSheetAndReplacementIntentsForwardTheRoute() {
        val overlay = RecordingOverlay()
        val actions = CoordinatorOverlayActions(overlay)

        actions.showSheet(SheetDestination.Equalizer)
        actions.replaceSheet(SheetDestination.Equalizer)

        val expected: List<SheetDestination> = listOf(SheetDestination.Equalizer)
        assertEquals(expected, overlay.sheets)
        assertEquals(expected, overlay.replacedSheets)
        assertEquals(0, overlay.popSheetCount)
    }

    @Test
    fun dialogIntentsMapToDestinations() {
        val overlay = RecordingOverlay()
        val actions = CoordinatorOverlayActions(overlay)
        val playList = PlayListBean("uuid-1", "鏀惰棌", emptyList())

        actions.showCreatePlayList()
        actions.showEditPlayListTitle(playList)
        actions.showDeleteSong(song)
        actions.showDeleteSongs(listOf(song))
        actions.showRefreshLocalMediaLib()
        actions.showCustomTimer()
        actions.showMediaLibsEmpty()

        assertEquals(
            listOf(
                DialogDestination.CreatePlayList,
                DialogDestination.EditPlayListTitle(playList),
                DialogDestination.DeleteSong(song),
                DialogDestination.DeleteSongs(listOf(song)),
                DialogDestination.RefreshLocalMediaLib,
                DialogDestination.CustomTimer,
                DialogDestination.MediaLibsEmpty,
            ),
            overlay.dialogs,
        )
    }

    @Test
    fun dismissalAndEntryIdsDelegateToTheOverlayHost() {
        val overlay = RecordingOverlay()
        val actions = CoordinatorOverlayActions(overlay)

        assertEquals("dialog-7", actions.dialogEntryId)
        assertEquals("sheet-9", actions.sheetEntryId)

        actions.dismissDialog("dialog-7")
        actions.dismissAllDialogs()
        actions.dismissSheet()
        actions.popSheet()

        assertEquals("dialog-7", overlay.dismissDialogId)
        assertEquals(1, overlay.dismissAll)
        assertEquals(1, overlay.dismissSheetCount)
        assertEquals(1, overlay.popSheetCount)
    }
}
