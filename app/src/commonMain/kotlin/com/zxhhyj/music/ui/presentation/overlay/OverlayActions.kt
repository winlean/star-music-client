package com.zxhhyj.music.ui.presentation.overlay

import androidx.compose.runtime.staticCompositionLocalOf
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.overlay.OverlayHost

/**
 * 条目、对话框与 Sheet 共用的类型化浮层意图；组件不再直接接触 OverlayHost 或目的地类型。
 * Typed overlay intents shared by items, dialogs, and sheets; components no longer touch OverlayHost or destination
 * types directly.
 */
interface OverlayActions {

    val dialogEntryId: String?

    val sheetEntryId: String?

    fun showSongMenu(song: SongBean)

    fun showSongPanel(song: SongBean)

    fun showSongParameters(song: SongBean)

    fun showAddToPlayList(song: SongBean)

    fun showPlaylistMenu(playList: PlayListBean)

    fun showMediaLibMenu()

    fun showTimer()

    fun showSheet(route: SheetDestination)

    fun replaceSheet(route: SheetDestination)

    fun showStart()

    fun showCreatePlayList()

    fun showEditPlayListTitle(playList: PlayListBean)

    fun showDeleteSong(song: SongBean)

    fun showDeleteSongs(songs: List<SongBean>)

    fun showRefreshLocalMediaLib()

    fun showCustomTimer()

    fun showMediaLibsEmpty()

    fun dismissDialog(entryId: String?): Boolean

    fun dismissAllDialogs()

    fun dismissSheet()

    fun popSheet(): Boolean
}

/**
 * 根实现：把类型化意图翻译成现有的 Dialog 槽位与 Sheet 栈操作。
 * Root implementation: translates typed intents into the existing dialog slot and sheet stack operations.
 */
class CoordinatorOverlayActions(
    private val overlay: OverlayHost,
) : OverlayActions {

    override val dialogEntryId: String? get() = overlay.dialogEntryId

    override val sheetEntryId: String? get() = overlay.sheetEntryId

    override fun showSongMenu(song: SongBean) = overlay.showSheet(SheetDestination.SongMenu(song))

    override fun showSongPanel(song: SongBean) = overlay.showSheet(SheetDestination.SongPanel(song))

    override fun showSongParameters(song: SongBean) = overlay.showSheet(SheetDestination.SongParameters(song))

    override fun showAddToPlayList(song: SongBean) = overlay.showSheet(SheetDestination.AddToPlayList(song))

    override fun showPlaylistMenu(playList: PlayListBean) =
        overlay.showSheet(SheetDestination.PlaylistMenu(playList))

    override fun showMediaLibMenu() = overlay.showSheet(SheetDestination.MediaLibMenu)

    override fun showTimer() = overlay.showSheet(SheetDestination.Timer)

    override fun showSheet(route: SheetDestination) = overlay.showSheet(route)

    override fun replaceSheet(route: SheetDestination) = overlay.replaceSheet(route)

    override fun showStart() = overlay.showSheet(SheetDestination.Start)

    override fun showCreatePlayList() = overlay.showDialog(DialogDestination.CreatePlayList)

    override fun showEditPlayListTitle(playList: PlayListBean) =
        overlay.showDialog(DialogDestination.EditPlayListTitle(playList))

    override fun showDeleteSong(song: SongBean) = overlay.showDialog(DialogDestination.DeleteSong(song))

    override fun showDeleteSongs(songs: List<SongBean>) = overlay.showDialog(DialogDestination.DeleteSongs(songs))

    override fun showRefreshLocalMediaLib() = overlay.showDialog(DialogDestination.RefreshLocalMediaLib)

    override fun showCustomTimer() = overlay.showDialog(DialogDestination.CustomTimer)

    override fun showMediaLibsEmpty() = overlay.showDialog(DialogDestination.MediaLibsEmpty)

    override fun dismissDialog(entryId: String?): Boolean = overlay.dismissDialog(entryId)

    override fun dismissAllDialogs() = overlay.dismissAllDialogs()

    override fun dismissSheet() = overlay.dismissSheet()

    override fun popSheet(): Boolean = overlay.popSheet()
}

val LocalOverlayActions = staticCompositionLocalOf<OverlayActions> {
    error("OverlayActions is not provided; wrap the UI with LocalOverlayActions")
}
