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
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.ui.basic.AppTextField
import com.zxhhyj.ui.basic.YesNoDialog
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.create
import com.zxhhyj.music.resources.create_playlist
import com.zxhhyj.music.resources.title
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun CreatePlayListDialog() {
    val actions = LocalOverlayActions.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var title by rememberComponentState("title") { "" }
    YesNoDialog(
        onDismissRequest = { actions.dismissAllDialogs() },
        title = stringResource(Res.string.create_playlist),
        positive = {
            Text(text = stringResource(Res.string.create), modifier = Modifier.clickable {
                if (title.isNotBlank()) {
                    PlaylistController.create(title)
                    actions.dismissAllDialogs()
                }
            })
        },
        negative = {
            Text(
                text = stringResource(Res.string.cancel),
                modifier = Modifier.clickable { actions.dismissAllDialogs() })
        }) {
        AppTextField(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            singleLine = true,
            value = title,
            onValueChange = {
                if (it.length <= 16) {
                    title = it
                }
            },
            placeholder = {
                Text(stringResource(Res.string.title))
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
