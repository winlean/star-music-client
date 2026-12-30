package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.ui.dialog.CustomTimerDialog
import com.zxhhyj.music.ui.dialog.DeleteSongDialog
import com.zxhhyj.music.ui.dialog.DeleteSongsDialog
import com.zxhhyj.music.ui.dialog.MediaLibsEmptyDialog
import com.zxhhyj.music.ui.dialog.PlaylistNameDialog
import com.zxhhyj.music.ui.dialog.RefreshLocalMediaLibDialog
import com.zxhhyj.music.ui.feature.PlayerMenuAction
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.sheet.AddToPlayListSheet
import com.zxhhyj.music.ui.sheet.EqualizerSheet
import com.zxhhyj.music.ui.sheet.KeyboardShortcutsSheet
import com.zxhhyj.music.ui.sheet.LibraryLayoutSheet
import com.zxhhyj.music.ui.sheet.MediaLibMenuSheet
import com.zxhhyj.music.ui.sheet.OutputSampleRateSheet
import com.zxhhyj.music.ui.sheet.PlaylistMenuSheet
import com.zxhhyj.music.ui.sheet.ResamplerQualitySheet
import com.zxhhyj.music.ui.sheet.SongMenuSheet
import com.zxhhyj.music.ui.sheet.SongPanelSheet
import com.zxhhyj.music.ui.sheet.SongParametersSheet
import com.zxhhyj.music.ui.sheet.StartSheet
import com.zxhhyj.music.ui.sheet.TimerSheet

/** 按路由渲染内置对话框。 / Renders built-in dialogs by route. */
@Composable
internal fun StarDialog(route: DialogDestination, navigator: MainNavigator) {
    when (route) {
        DialogDestination.MediaLibsEmpty -> MediaLibsEmptyDialog(mainNavigation = navigator)
        DialogDestination.CreatePlayList -> PlaylistNameDialog()
        is DialogDestination.EditPlayListTitle -> PlaylistNameDialog(route.model)
        is DialogDestination.DeleteSong -> DeleteSongDialog(songBean = route.songBean)
        is DialogDestination.DeleteSongs -> DeleteSongsDialog(songs = route.songs)
        DialogDestination.CustomTimer -> CustomTimerDialog()
        DialogDestination.RefreshLocalMediaLib -> RefreshLocalMediaLibDialog()
    }
}

/** 按路由渲染内置底部浮层。 / Renders built-in bottom sheets by route. */
@Composable
internal fun StarSheet(
    route: SheetDestination,
    navigator: MainNavigator,
    playerMenuActions: List<PlayerMenuAction>,
) {
    when (route) {
        is SheetDestination.SongMenu -> SongMenuSheet(mainNavigation = navigator, songBean = route.songBean)
        is SheetDestination.SongParameters -> SongParametersSheet(song = route.songBean)
        is SheetDestination.AddToPlayList -> AddToPlayListSheet(songBean = route.songBean)
        is SheetDestination.PlaylistMenu -> PlaylistMenuSheet(playListBean = route.playListBean)
        SheetDestination.MediaLibMenu -> MediaLibMenuSheet(mainNavigation = navigator)
        SheetDestination.LibraryLayout -> LibraryLayoutSheet()
        is SheetDestination.SongPanel -> SongPanelSheet(
            mainNavigation = navigator,
            songBean = route.songBean,
            playerMenuActions = playerMenuActions,
        )
        SheetDestination.Timer -> TimerSheet()
        SheetDestination.Start -> StartSheet()
        SheetDestination.Equalizer -> PlayerManager.equalizer?.let { EqualizerSheet(it) }
        SheetDestination.OutputSampleRate -> OutputSampleRateSheet()
        SheetDestination.ResamplerQuality -> ResamplerQualitySheet()
        SheetDestination.KeyboardShortcuts -> KeyboardShortcutsSheet()
    }
}
