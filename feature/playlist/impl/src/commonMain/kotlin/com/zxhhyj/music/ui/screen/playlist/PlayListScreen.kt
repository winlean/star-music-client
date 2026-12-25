package com.zxhhyj.music.ui.screen.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.play_list
import com.zxhhyj.music.ui.component.MusicAdaptiveGrid
import com.zxhhyj.music.ui.component.EmptyStateBox
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.item.PlayListItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.LocalAppWindowSize
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 歌单列表页：无状态渲染，动作全部由调用方（Route/ViewModel）提供。 * Playlist list screen: stateless rendering; all actions come from the caller (route/ViewModel).
 */
@Composable
fun PlayListScreen(
    state: UiState<List<com.zxhhyj.music.domain.model.playlist.PlayListBean>>,
    onRetryLoad: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylistMenu: (com.zxhhyj.music.domain.model.playlist.PlayListBean) -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    if (state !is UiState.Content) {
        LibraryReadStatus(state, onRetryLoad)
        return
    }

    val playlists = state.data
    val horizontalPadding = adaptiveContentHorizontalPadding
    val layoutDirection = LocalLayoutDirection.current
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(
                title = { Text(text = stringResource(Res.string.play_list)) },
                trailingActions = {
                    AppIconButton(onClick = onCreatePlaylist) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_add),
                            contentDescription = null,
                        )
                    }
                })
        }) { insets ->
        val gridContentPadding = PaddingValues(
            start = insets.calculateLeftPadding(layoutDirection) + horizontalPadding,
            top = insets.calculateTopPadding(),
            end = insets.calculateRightPadding(layoutDirection) + horizontalPadding,
            bottom = insets.calculateBottomPadding()
        )
        EmptyStateBox(empty = playlists.isEmpty()) {
            MusicAdaptiveGrid(
                modifier = Modifier.fillMaxSize(),
                contentPadding = gridContentPadding,
            ) {
                items(
                    items = playlists,
                    key = { playList -> playList.uuid }
                ) { playList ->
                    PlayListItem(
                        playListBean = playList,
                        actions = {
                            AppIconButton(onClick = { onOpenPlaylistMenu(playList) }) {
                                Icon(
                                    imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                                    contentDescription = null,
                                )
                            }
                        },
                        onClick = { onOpenPlaylist(playList.uuid) })
                }
            }
        }
    }
}
