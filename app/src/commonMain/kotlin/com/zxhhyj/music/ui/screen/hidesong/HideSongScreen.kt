package com.zxhhyj.music.ui.screen.hidesong

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.hidden_songs
import com.zxhhyj.music.resources.hidden_songs_empty
import com.zxhhyj.music.resources.ic_material_hide_source
import com.zxhhyj.music.resources.ic_material_remove
import com.zxhhyj.music.ui.component.EmptyContent
import com.zxhhyj.music.ui.component.LibraryPage
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.ui.presentation.library.readPage
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.roundColumn
import com.zxhhyj.ui.theme.LocalContentColor
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun HiddenSongScreen() {
    val state = MediaLibraryController.currentState.readPage { MediaLibraryController.currentCatalog.hiddenSongs }
    LibraryPage(
        title = stringResource(Res.string.hidden_songs),
        state = state,
        onRetry = MediaLibraryController::retryLoad,
    ) { songs, insets ->
        if (songs.isEmpty()) {
            EmptyContent(
                modifier = Modifier.fillMaxSize().padding(insets),
                title = stringResource(Res.string.hidden_songs_empty),
                icon = Res.drawable.ic_material_hide_source,
            )
            return@LibraryPage
        }
        MusicLazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = insets) {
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
