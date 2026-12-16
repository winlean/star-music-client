package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.clickable
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.library_empty_hint
import com.zxhhyj.music.resources.media_library_settings
import com.zxhhyj.music.resources.yes
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.YesNoDialog
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun MediaLibsEmptyDialog(
    mainNavigation: MainNavigator,
) {
    val actions = LocalOverlayActions.current
    YesNoDialog(
        onDismissRequest = { actions.dismissAllDialogs() },
        title = stringResource(Res.string.media_library_settings),
        positive = {
            Text(stringResource(Res.string.yes), modifier = Modifier.clickable {
                actions.dismissAllDialogs()
                mainNavigation.push(ScreenDestination.MediaLibrarySettings)
            })
        },
        negative = {
            Text(stringResource(Res.string.cancel), modifier = Modifier.clickable { actions.dismissAllDialogs() })
        },
    ) {
        Text(stringResource(Res.string.library_empty_hint), color = StarTheme.colors.onSurface)
    }
}
