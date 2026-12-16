package com.zxhhyj.music.ui.dialog

import com.zxhhyj.music.domain.library.PlaylistController
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.ui.basic.AppTextField
import com.zxhhyj.ui.basic.YesNoDialog
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.edit_playlist_title
import com.zxhhyj.music.resources.new_title
import com.zxhhyj.music.resources.yes
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun EditPlayListTitleDialog(
    playListBean: PlayListBean
) {
    val actions = LocalOverlayActions.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var titleValue by rememberComponentState("title") {
        TextFieldValue(playListBean.name, TextRange(playListBean.name.length))
    }
    YesNoDialog(
        onDismissRequest = { actions.dismissAllDialogs() },
        title = stringResource(Res.string.edit_playlist_title),
        positive = {
            Text(
                stringResource(Res.string.yes),
                modifier = Modifier.clickable {
                    if (titleValue.text.isNotBlank()) {
                        PlaylistController.rename(playListBean, titleValue.text)
                        actions.dismissAllDialogs()
                    }
                })
        },
        negative = {
            Text(
                stringResource(Res.string.cancel),
                modifier = Modifier.clickable { actions.dismissAllDialogs() })
        }) {
        AppTextField(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            singleLine = true,
            value = titleValue,
            onValueChange = {
                if (it.text.length <= 16) {
                    titleValue = it
                }
            },
            placeholder = {
                Text(text = stringResource(Res.string.new_title))
            }
        )
        DisposableEffect(Unit) {
            focusRequester.requestFocus()
            keyboardController?.show()
            onDispose {
                keyboardController?.hide()
            }
        }
    }
}
