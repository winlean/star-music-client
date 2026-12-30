package com.zxhhyj.music.ui.screen

import androidx.compose.runtime.Composable
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.browse_library_hint
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.resources.media_library_settings
import com.zxhhyj.music.resources.search
import com.zxhhyj.music.ui.component.EmptyContent
import com.zxhhyj.music.ui.component.MusicGridPage
import com.zxhhyj.music.ui.item.LocalMediaCatalog
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun BrowseGrid(
    title: String,
    emptyTitle: String,
    icon: DrawableResource,
    state: UiState<List<String>>,
    onRetry: () -> Unit,
    onSearch: () -> Unit,
    onManageLibrary: () -> Unit,
    card: @Composable (String) -> Unit,
) {
    MusicGridPage(
        title = title,
        state = state,
        onRetry = onRetry,
        actions = {
            AppIconButton(onClick = onSearch) {
                Icon(vectorResource(Res.drawable.ic_material_search), stringResource(Res.string.search))
            }
        },
        empty = {
            val emptyLibrary = LocalMediaCatalog.current?.songs?.isEmpty() == true
            EmptyContent(
                title = emptyTitle,
                icon = icon,
                message = if (emptyLibrary) stringResource(Res.string.browse_library_hint) else null,
                action = if (!emptyLibrary) null else {
                    { AppButton(onClick = onManageLibrary, text = { Text(stringResource(Res.string.media_library_settings)) }) }
                },
            )
        },
        key = { it },
        card = card,
    )
}
