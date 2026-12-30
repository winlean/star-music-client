package com.zxhhyj.music.ui.screen.singer

import androidx.compose.runtime.Composable
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.artists_empty
import com.zxhhyj.music.resources.ic_material_mic
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.ui.item.ArtistItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.screen.BrowseGrid
import org.jetbrains.compose.resources.stringResource

/**
 * 歌手列表页：无状态渲染，动作由调用方（Route/ViewModel）提供。
 * Artist list screen: stateless rendering; actions come from the caller (route/ViewModel).
 */
@Composable
fun SingerScreen(
    state: UiState<List<String>>,
    onRetryLoad: () -> Unit,
    onManageLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    BrowseGrid(
        title = stringResource(Res.string.singer),
        emptyTitle = stringResource(Res.string.artists_empty),
        icon = Res.drawable.ic_material_mic,
        state = state,
        onRetry = onRetryLoad,
        onSearch = onOpenSearch,
        onManageLibrary = onManageLibrary,
    ) { name ->
        ArtistItem(name) { onOpenArtist(name) }
    }
}
