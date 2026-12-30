package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.zxhhyj.music.domain.library.PlaylistController
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.create
import com.zxhhyj.music.resources.create_playlist
import com.zxhhyj.music.resources.edit_playlist_title
import com.zxhhyj.music.resources.new_title
import com.zxhhyj.music.resources.title
import com.zxhhyj.music.resources.yes
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.ui.basic.AppTextField
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import org.jetbrains.compose.resources.stringResource

internal const val PLAYLIST_NAME_LIMIT = 16

internal fun validPlaylistName(value: String): Boolean =
    value.isNotBlank() && value.length <= PLAYLIST_NAME_LIMIT

@Composable
internal fun PlaylistNameDialog(playlist: PlayListBean? = null) {
    val actions = LocalOverlayActions.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var input by rememberComponentState("title") {
        val name = playlist?.name.orEmpty()
        TextFieldValue(name, TextRange(name.length))
    }
    val creating = playlist == null
    MusicDialog(
        onDismissRequest = actions::dismissAllDialogs,
        title = stringResource(if (creating) Res.string.create_playlist else Res.string.edit_playlist_title),
        positive = {
            TextButton(
                enabled = validPlaylistName(input.text),
                onClick = {
                    if (playlist == null) PlaylistController.create(input.text)
                    else PlaylistController.rename(playlist, input.text)
                    actions.dismissAllDialogs()
                },
            ) {
                Text(stringResource(if (creating) Res.string.create else Res.string.yes))
            }
        },
        negative = {
            TextButton(onClick = actions::dismissAllDialogs) { Text(stringResource(Res.string.cancel)) }
        },
    ) {
        AppTextField(
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            singleLine = true,
            value = input,
            onValueChange = {
                if (it.text.length <= PLAYLIST_NAME_LIMIT || it.text.length < input.text.length) input = it
            },
            placeholder = { Text(stringResource(if (creating) Res.string.title else Res.string.new_title)) },
        )
        DisposableEffect(Unit) {
            focus.requestFocus()
            keyboard?.show()
            onDispose { keyboard?.hide() }
        }
    }
}
