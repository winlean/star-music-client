package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.domain.playback.PlayerTimerManager
import com.zxhhyj.ui.basic.AppTextField
import com.zxhhyj.ui.basic.YesNoDialog
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.custom_timer
import com.zxhhyj.music.resources.minute_number
import com.zxhhyj.music.resources.yes
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun CustomTimerDialog() {
    val actions = LocalOverlayActions.current
    val timerEntryId = remember { actions.dialogEntryId }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var minutes by rememberComponentState<Int?>("minutes") { null }
    YesNoDialog(
        onDismissRequest = {
            actions.dismissDialog(timerEntryId)
        },
        title = stringResource(Res.string.custom_timer),
        positive = {
            Text(text = stringResource(Res.string.yes), modifier = Modifier.clickable {
                minutes?.let {
                    PlayerTimerManager.startCustomTimer(it * 60 * 1000)
                    actions.dismissDialog(timerEntryId)
                }
            })
        },
        negative = {
            Text(
                text = stringResource(Res.string.cancel),
                modifier = Modifier.clickable { actions.dismissDialog(timerEntryId) })
        }) {
        AppTextField(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            singleLine = true,
            value = "${minutes ?: ""}",
            onValueChange = {
                minutes = it.toIntOrNull()
            },
            placeholder = {
                Text(text = stringResource(Res.string.minute_number))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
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
