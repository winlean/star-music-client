package com.zxhhyj.music.ui.screen.hidesong

import com.zxhhyj.music.domain.library.MediaLibraryController

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.presentation.library.readPage
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.theme.LocalContentColor
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.hidden_songs
import com.zxhhyj.music.resources.ic_material_remove
import com.zxhhyj.music.ui.component.EmptyStateBox
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.roundColumn
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun HiddenSongScreen() {
    val state = MediaLibraryController.currentState.readPage { MediaLibraryController.currentCatalog.hiddenSongs }
    if (state !is UiState.Content) {
        LibraryReadStatus(state, MediaLibraryController::retryLoad)
        return
    }

    val songs = state.data
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.hidden_songs)) })
        }) { insets ->
        EmptyStateBox(empty = songs.isEmpty()) {
            MusicLazyColumn(
                modifier = Modifier.fillMaxSize(), contentPadding = insets) {
                roundColumn {
                    items(songs) {
                        SongItem(songBean = it, actions = {
                            CompositionLocalProvider(LocalContentColor provides StarTheme.colors.onSurfaceVariant) {
                                AppIconButton(onClick = {
                                    MediaLibraryController.unHideSong(it)
                                }) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.ic_material_remove),
                                        contentDescription = null
                                    )
                                }
                            }
                        }) {}
                    }
                }
            }
        }
    }
}
