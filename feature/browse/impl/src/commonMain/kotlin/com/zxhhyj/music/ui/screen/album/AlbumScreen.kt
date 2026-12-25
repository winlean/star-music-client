package com.zxhhyj.music.ui.screen.album

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.ui.component.MusicAdaptiveGrid
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.item.AlbumItem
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
 * 专辑列表页：无状态渲染，动作由调用方（Route/ViewModel）提供。
 * Album list screen: stateless rendering; actions come from the caller (route/ViewModel).
 */
@Composable
fun AlbumScreen(
    state: UiState<List<String>>,
    onRetryLoad: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAlbum: (String) -> Unit,
) {
    if (state !is UiState.Content) {
        LibraryReadStatus(state, onRetryLoad)
        return
    }

    val albums = state.data
    val horizontalPadding = adaptiveContentHorizontalPadding
    val layoutDirection = LocalLayoutDirection.current
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(
                title = { Text(text = stringResource(Res.string.album)) },
                trailingActions = {
                    AppIconButton(onClick = onOpenSearch) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_search),
                            contentDescription = null
                        )
                    }
                }
            )
        }) { insets ->
        val gridContentPadding = PaddingValues(
            start = insets.calculateLeftPadding(layoutDirection) + horizontalPadding,
            top = insets.calculateTopPadding(),
            end = insets.calculateRightPadding(layoutDirection) + horizontalPadding,
            bottom = insets.calculateBottomPadding()
        )
        MusicAdaptiveGrid(
            modifier = Modifier.fillMaxSize(),
            contentPadding = gridContentPadding,
        ) {
            items(
                items = albums,
                key = { albumName -> albumName }
            ) { albumName ->
                AlbumItem(
                    albumName = albumName
                ) {
                    onOpenAlbum(albumName)
                }
            }
        }
    }
}
