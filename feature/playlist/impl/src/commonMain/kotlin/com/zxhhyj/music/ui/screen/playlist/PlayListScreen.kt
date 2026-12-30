package com.zxhhyj.music.ui.screen.playlist

import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.create_playlist
import com.zxhhyj.music.resources.create_playlist_hint
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_material_playlist_play
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.play_list
import com.zxhhyj.music.resources.playlists_empty
import com.zxhhyj.music.ui.component.EmptyContent
import com.zxhhyj.music.ui.component.MusicGridPage
import com.zxhhyj.music.ui.item.PlayListItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.Icon
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 歌单列表页：无状态渲染，动作全部由调用方（Route/ViewModel）提供。 * Playlist list screen: stateless rendering; all actions come from the caller (route/ViewModel).
 */
@Composable
fun PlayListScreen(
    state: UiState<List<PlayListBean>>,
    onRetryLoad: () -> Unit,
    hasPlaylistSidebar: Boolean,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylistMenu: (PlayListBean) -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    MusicGridPage(
        title = stringResource(Res.string.play_list),
        state = state,
        onRetry = onRetryLoad,
        actions = {
            if (!hasPlaylistSidebar) {
                AppIconButton(onClick = onCreatePlaylist) {
                    Icon(vectorResource(Res.drawable.ic_material_add), stringResource(Res.string.create_playlist))
                }
            }
        },
        empty = {
            EmptyContent(
                title = stringResource(Res.string.playlists_empty),
                message = stringResource(Res.string.create_playlist_hint),
                icon = Res.drawable.ic_material_playlist_play,
            )
        },
        key = { it.uuid },
    ) { playlist ->
        PlayListItem(
            playListBean = playlist,
            actions = {
                AppIconButton(onClick = { onOpenPlaylistMenu(playlist) }) {
                    Icon(vectorResource(Res.drawable.ic_material_more_vert), stringResource(Res.string.more))
                }
            },
            onClick = { onOpenPlaylist(playlist.uuid) },
        )
    }
}
