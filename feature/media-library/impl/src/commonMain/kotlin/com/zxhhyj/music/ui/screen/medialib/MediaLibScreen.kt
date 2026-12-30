package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.clickable
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.settings.LibraryShortcut
import com.zxhhyj.music.domain.settings.LibraryView
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.feature.medialibrary.impl.MediaLibraryViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.albums_empty
import com.zxhhyj.music.resources.artists_empty
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.hidden_songs
import com.zxhhyj.music.resources.ic_library_layout
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_hide_source
import com.zxhhyj.music.resources.ic_material_library_music
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.resources.library_edit_home
import com.zxhhyj.music.resources.library_empty_hint
import com.zxhhyj.music.resources.library_empty_title
import com.zxhhyj.music.resources.library_home_hidden
import com.zxhhyj.music.resources.library_home_layout
import com.zxhhyj.music.resources.media_lib
import com.zxhhyj.music.resources.media_library_settings
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.search
import com.zxhhyj.music.resources.select_all
import com.zxhhyj.music.resources.selected_songs_count
import com.zxhhyj.music.resources.single
import com.zxhhyj.music.ui.component.EmptyContent
import com.zxhhyj.music.ui.component.LibraryLoadingList
import com.zxhhyj.music.ui.component.LibraryLoadingTile
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.component.MusicAdaptiveGrid
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.item.AlbumItem
import com.zxhhyj.music.ui.item.ArtistItem
import com.zxhhyj.music.ui.item.LargeSongItem
import com.zxhhyj.music.ui.item.LocalMediaCatalog
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.selection.selectionKey
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppTopBar
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.StarTopBarScrollBehavior
import com.zxhhyj.ui.basic.StarTopBarState
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.roundColumn
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 媒体库首页：渲染 presenter 状态并只上报动作；导航与浮层归父级。 * Media-library home: renders presenter state and reports actions only; navigation and overlays belong to the parent
 * coordinator.
 */
@Composable
fun MediaLibScreen(
    component: MediaLibComponent,
    viewModel: MediaLibraryViewModel,
    hasSidebar: Boolean,
) {
    val state = viewModel.uiState.collectAsState().value
    val layout = SettingsController.HomeLayout
    val entries = remember(layout) { layout.visibleShortcuts }
    val grid = if (layout.showContent && layout.view != LibraryView.Songs) component.gridState(layout.view) else null
    // A lazy list otherwise anchors the first song and pushes newly enabled shortcuts offscreen.
    LaunchedEffect(component, layout) {
        if (component.lastLayout != null && component.lastLayout != layout) {
            if (grid == null) component.listState.requestScrollToItem(0) else grid.requestScrollToItem(0)
        }
        component.lastLayout = layout
    }
    val scrollBehavior = remember(component, grid) {
        if (grid == null) StarTopBarScrollBehavior.followingList(component.listState)
        else StarTopBarScrollBehavior(StarTopBarState {
            if (grid.firstVisibleItemIndex == 0) grid.firstVisibleItemScrollOffset.toFloat()
            else Float.POSITIVE_INFINITY
        })
    }
    val scope = rememberCoroutineScope()
    val canSelect = layout.showContent && (layout.view == LibraryView.Songs || layout.view == LibraryView.LargeSongs)
    val selectionActive = canSelect && viewModel.selectionActive
    LaunchedEffect(canSelect) {
        if (!canSelect && viewModel.selectionActive) viewModel.clearSelection()
    }
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        scrollBehavior = scrollBehavior,
        topBar = {
            if (state is UiState.Error) {
                AppTopBar(title = { Text(stringResource(Res.string.media_lib)) })
            } else if (selectionActive) {
                AppTopBar(
                    title = { Text(stringResource(Res.string.selected_songs_count, viewModel.selectedCount)) },
                    trailingActions = {
                        Text(
                            text = stringResource(Res.string.select_all),
                            color = StarTheme.colors.primary,
                            modifier = Modifier
                                .clickable { viewModel.selectAll() }
                                .padding(horizontal = StarTheme.spacing.sm),
                        )
                        AppIconButton(
                            modifier = Modifier.size(StarTheme.sizes.actionLarge),
                            onClick = viewModel::hideSelected,
                        ) {
                            Icon(vectorResource(Res.drawable.ic_material_hide_source), stringResource(Res.string.hidden_songs))
                        }
                        AppIconButton(
                            modifier = Modifier.size(StarTheme.sizes.actionLarge),
                            onClick = viewModel::requestDeleteSelected,
                        ) {
                            Icon(vectorResource(Res.drawable.ic_material_delete), stringResource(Res.string.delete))
                        }
                        Text(
                            text = stringResource(Res.string.cancel),
                            color = StarTheme.colors.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { viewModel.clearSelection() }
                                .padding(horizontal = StarTheme.spacing.sm),
                        )
                    },
                )
            } else {
                AppTopBar(
                    title = {
                        Text(
                            text = stringResource(Res.string.media_lib),
                            modifier = Modifier.clickable {
                                scope.launch { component.scrollToTop(if (grid == null) LibraryView.Songs else layout.view) }
                            },
                        )
                    },
                    trailingActions = {
                        if (!hasSidebar) {
                            AppIconButton(
                                modifier = Modifier.size(StarTheme.sizes.actionLarge),
                                onClick = viewModel::openSearch,
                            ) {
                                Icon(vectorResource(Res.drawable.ic_material_search), stringResource(Res.string.search))
                            }
                        }
                        AppIconButton(
                            modifier = Modifier.size(StarTheme.sizes.actionLarge),
                            onClick = viewModel::openHomeLayout,
                        ) {
                            Icon(vectorResource(Res.drawable.ic_library_layout), stringResource(Res.string.library_home_layout))
                        }
                        AppIconButton(
                            modifier = Modifier.size(StarTheme.sizes.actionLarge),
                            onClick = viewModel::openLibraryMenu,
                        ) {
                            Icon(vectorResource(Res.drawable.ic_material_more_vert), stringResource(Res.string.more))
                        }
                    },
                )
            }
        },
    ) { insets ->
        if (state is UiState.Error) {
            Box(Modifier.fillMaxSize().padding(insets)) { LibraryReadStatus(state, viewModel::retryLoad) }
            return@AppScaffold
        }
        // Shortcuts come from preferences. Only the content below them needs the media index.
        val songs = (state as? UiState.Content)?.data
        val margin = adaptiveContentHorizontalPadding
        val open: (LibraryShortcut) -> Unit = { entry ->
            when (entry) {
                LibraryShortcut.Albums -> viewModel.openAlbums()
                LibraryShortcut.Artists -> viewModel.openSingers()
                LibraryShortcut.Playlists -> viewModel.openPlaylists()
                LibraryShortcut.Sources -> viewModel.openLibrarySettings()
            }
        }
        if (!layout.showContent && entries.isEmpty()) {
            EmptyContent(
                modifier = Modifier.fillMaxSize().padding(insets),
                title = stringResource(Res.string.library_home_hidden),
                icon = Res.drawable.ic_library_layout,
                action = {
                    AppButton(
                        onClick = { viewModel.openHomeLayout() },
                        text = { Text(stringResource(Res.string.library_edit_home)) },
                    )
                },
            )
        } else if (grid != null) {
            val catalog = LocalMediaCatalog.current
            val names = remember(catalog, layout.view) {
                when (layout.view) {
                    LibraryView.Albums -> catalog?.albums
                    LibraryView.Artists -> catalog?.artists
                    else -> null
                }.orEmpty().filterNotNull().filterNot { it.isBlank() }
            }
            MusicAdaptiveGrid(
                modifier = Modifier.fillMaxSize().then(if (songs == null) Modifier.progressSemantics() else Modifier),
                state = grid,
                contentPadding = PaddingValues(
                    start = margin, end = margin,
                    top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding(),
                ),
            ) {
                if (entries.isNotEmpty()) {
                    item(key = "categories", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryShortcuts(entries, onOpen = open)
                    }
                }
                when {
                    songs == null -> items(count = 12, contentType = { "loading" }) { index ->
                        LibraryLoadingTile(index, artist = layout.view == LibraryView.Artists)
                    }
                    songs.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryEmptyState { viewModel.openLibrarySettings() }
                    }
                    layout.view == LibraryView.LargeSongs -> items(
                        count = songs.size,
                        key = { songs[it].homeKey() },
                    ) { index ->
                        val song = songs[index]
                        LargeSongItem(
                            songBean = song,
                            selected = viewModel.isSelected(song),
                            selectionMode = selectionActive,
                            onLongClick = { viewModel.songLongClick(index) },
                            onClick = { viewModel.songClick(index) },
                        )
                    }
                    names.isEmpty() -> item(key = "empty-group", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyContent(
                            modifier = Modifier.fillMaxWidth().padding(vertical = StarTheme.spacing.huge),
                            title = stringResource(
                                if (layout.view == LibraryView.Albums) Res.string.albums_empty else Res.string.artists_empty,
                            ),
                            action = {
                                AppButton(
                                    onClick = { SettingsController.HomeLayout = layout.copy(view = LibraryView.Songs) },
                                    text = { Text(stringResource(Res.string.single)) },
                                )
                            },
                        )
                    }
                    else -> items(names, key = { "group:$it" }) { name ->
                        if (layout.view == LibraryView.Albums) AlbumItem(name) { viewModel.openAlbum(name) }
                        else ArtistItem(name) { viewModel.openArtist(name) }
                    }
                }
            }
        } else {
            MusicLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = component.listState,
                contentPadding = PaddingValues(
                    top = insets.calculateTopPadding(),
                    bottom = insets.calculateBottomPadding(),
                ),
            ) {
                if (entries.isNotEmpty()) {
                    item(key = "categories") {
                        LibraryShortcuts(
                            entries,
                            modifier = Modifier.padding(horizontal = margin),
                            onOpen = open,
                        )
                        Spacer(Modifier.height(StarTheme.spacing.md))
                    }
                }
                if (!layout.showContent) return@MusicLazyColumn
                if (songs == null) {
                    item(key = "loading") { LibraryLoadingList() }
                } else if (songs.isEmpty()) {
                    item(key = "empty") { LibraryEmptyState { viewModel.openLibrarySettings() } }
                } else {
                    roundColumn {
                        items(
                            count = songs.size,
                            key = { songs[it].homeKey() },
                            contentType = { "song" },
                        ) { index ->
                            val song = songs[index]
                            SongItem(
                                songBean = song,
                                selected = viewModel.isSelected(song),
                                selectionMode = selectionActive,
                                onLongClick = { viewModel.songLongClick(index) },
                            ) { viewModel.songClick(index) }
                        }
                    }
                }
            }
        }
    }
}

private fun SongBean.homeKey() = "song:${selectionKey()}"

@Composable
private fun LibraryEmptyState(onManageLibrary: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(
            horizontal = adaptiveContentHorizontalPadding,
            vertical = StarTheme.spacing.huge,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
    ) {
        Icon(
            imageVector = vectorResource(Res.drawable.ic_material_library_music),
            contentDescription = null,
            tint = StarTheme.colors.onSurfaceVariant,
            modifier = Modifier.size(StarTheme.sizes.emptyIcon),
        )
        Text(stringResource(Res.string.library_empty_title), color = StarTheme.colors.onSurface, style = StarTheme.typography.emptyTitle)
        Text(
            text = stringResource(Res.string.library_empty_hint),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
            textAlign = TextAlign.Center,
        )
        AppButton(onClick = onManageLibrary, text = { Text(stringResource(Res.string.media_library_settings)) })
    }
}
