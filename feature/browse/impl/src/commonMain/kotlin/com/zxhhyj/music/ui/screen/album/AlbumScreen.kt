package com.zxhhyj.music.ui.screen.album

import androidx.compose.runtime.Composable
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.albums_empty
import com.zxhhyj.music.resources.ic_material_album
import com.zxhhyj.music.ui.item.AlbumItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.screen.BrowseGrid
import org.jetbrains.compose.resources.stringResource

/**
 * 专辑列表页：无状态渲染，动作由调用方（Route/ViewModel）提供。
 * Album list screen: stateless rendering; actions come from the caller (route/ViewModel).
 */
@Composable
fun AlbumScreen(
    state: UiState<List<String>>,
    onRetryLoad: () -> Unit,
    onManageLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAlbum: (String) -> Unit,
) {
    BrowseGrid(
        title = stringResource(Res.string.album),
        emptyTitle = stringResource(Res.string.albums_empty),
        icon = Res.drawable.ic_material_album,
        state = state,
        onRetry = onRetryLoad,
        onSearch = onOpenSearch,
        onManageLibrary = onManageLibrary,
    ) { name ->
        AlbumItem(name) { onOpenAlbum(name) }
    }
}
