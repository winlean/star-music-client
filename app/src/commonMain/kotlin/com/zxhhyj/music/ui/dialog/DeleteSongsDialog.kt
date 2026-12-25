package com.zxhhyj.music.ui.dialog

import com.zxhhyj.music.domain.library.MediaLibraryController

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import com.zxhhyj.ui.basic.ButtonDefaults
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zxhhyj.music.resources.delete_song_failed
import com.zxhhyj.music.ui.state.rememberComponentState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.delete_from_media_library
import com.zxhhyj.music.resources.remove_songs_message
import com.zxhhyj.music.resources.remove_songs_title
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive
import com.zxhhyj.music.ui.selection.LocalSelectionManager
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.YesNoDialog
import org.jetbrains.compose.resources.stringResource

/** 批量从媒体库移除，不删除原文件；完成后清空选择。 / Batch removal without deleting files; clears selection afterward. */
@Composable
fun DeleteSongsDialog(songs: List<SongBean>) {
    val actions = LocalOverlayActions.current
    val selection = LocalSelectionManager.current
    val colors = StarTheme.colors
    val scope = rememberCoroutineScope()
    var removing by rememberComponentState("removing") { false }
    var failed by rememberComponentState("failed") { false }
    if (removing) BlockPageNavigationWhileActive()

    YesNoDialog(
        onDismissRequest = { if (!removing) actions.dismissAllDialogs() },
        title = stringResource(Res.string.remove_songs_title),
        positive = {},
        negative = {
            TextButton(
                onClick = { actions.dismissAllDialogs() },
                enabled = !removing,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
            ) {
                Text(stringResource(Res.string.cancel))
            }
        },
    ) {
        Text(
            text = stringResource(Res.string.remove_songs_message, songs.size),
            color = colors.onSurface,
        )
        TextButton(
            onClick = {
                if (!removing) {
                    removing = true
                    failed = false
                    scope.launch {
                        try {
                            MediaLibraryController.removeSongs(songs)
                            selection.clear()
                            actions.dismissAllDialogs()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            removing = false
                        }
                    }
                }
            },
            enabled = !removing,
            modifier = Modifier.fillMaxWidth().heightIn(min = StarTheme.sizes.buttonMinHeight),
            colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
        ) {
            Text(stringResource(Res.string.delete_from_media_library))
        }
        if (failed) Text(stringResource(Res.string.delete_song_failed), color = colors.error)
    }
}
