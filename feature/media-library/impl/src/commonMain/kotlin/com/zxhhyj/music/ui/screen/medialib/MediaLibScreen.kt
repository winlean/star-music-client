package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.model.UiState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.ic_material_album
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_hide_source
import com.zxhhyj.music.resources.ic_material_keyboard_arrow_right
import com.zxhhyj.music.resources.ic_material_library_music
import com.zxhhyj.music.resources.ic_material_mic
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_material_playlist_play
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.resources.hidden_songs
import com.zxhhyj.music.resources.library_empty_hint
import com.zxhhyj.music.resources.library_empty_title
import com.zxhhyj.music.resources.media_lib
import com.zxhhyj.music.resources.media_library_settings
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.play_list
import com.zxhhyj.music.resources.search
import com.zxhhyj.music.resources.select_all
import com.zxhhyj.music.resources.selected_songs_count
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.feature.medialibrary.impl.MediaLibraryViewModel
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppTopBar
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.StarTopBarScrollBehavior
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.roundColumn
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
) {
    val state = viewModel.uiState.collectAsState().value
    if (state !is UiState.Content) {
        AppScaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = { AppTopBar(title = { Text(stringResource(Res.string.media_lib)) }) },
        ) { insets ->
            Box(Modifier.fillMaxSize().padding(insets)) {
                if (state is UiState.Error) {
                    LibraryReadStatus(state, viewModel::retryLoad)
                }
                // Loading/Idle：保持空白的页面壳，避免加载完成前闪一下转圈。
            }
        }
        return
    }

    val listState = component.listState
    // 分类区块比收起阈值更高；即使滚动到底也保持展开时的内边距。    // The category block is taller than the collapse range; even programmatic list jumps must move the title.
    val scrollBehavior = remember(listState) { StarTopBarScrollBehavior.followingList(listState) }
    val scope = rememberCoroutineScope()
    val songs = state.data
    val selectionActive = viewModel.selectionActive
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        scrollBehavior = scrollBehavior,
        topBar = {
            if (selectionActive) {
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
                                scope.launch { component.scrollToTop() }
                            },
                        )
                    },
                    trailingActions = {
                        AppIconButton(
                            modifier = Modifier.size(StarTheme.sizes.actionLarge),
                            onClick = viewModel::openSearch,
                        ) {
                            Icon(vectorResource(Res.drawable.ic_material_search), stringResource(Res.string.search))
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
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                top = insets.calculateTopPadding(),
                bottom = insets.calculateBottomPadding(),
            ),
        ) {
            item(key = "categories") {
                RoundColumn {
                    MediaLibraryCategoryRow(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_album),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = StarTheme.colors.primary,
                            )
                        },
                        title = stringResource(Res.string.album),
                    ) { viewModel.openAlbums() }
                    ItemDivider()
                    MediaLibraryCategoryRow(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_mic),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = StarTheme.colors.primary,
                            )
                        },
                        title = stringResource(Res.string.singer),
                    ) { viewModel.openSingers() }
                    ItemDivider()
                    MediaLibraryCategoryRow(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_playlist_play),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = StarTheme.colors.primary,
                            )
                        },
                        title = stringResource(Res.string.play_list),
                    ) { viewModel.openPlaylists() }
                }
            }
            // 分类卡与歌曲卡是两组内容，间距用组间距而不是行内间距，否则两张卡看起来像贴在一起。
            // Categories and songs are separate groups; use the section gap, not the in-row padding.
            item(key = "category-spacing") {
                Spacer(Modifier.height(StarTheme.spacing.md))
            }
            if (songs.isEmpty()) {
                item(key = "empty") { LibraryEmptyState { viewModel.openLibrarySettings() } }
            } else {
                roundColumn {
                    items(
                        count = songs.size,
                        key = { index ->
                            val song = songs[index]
                            "song:${song.sourceId ?: LOCAL_MEDIA_SOURCE_ID}\u0000${song.data}"
                        },
                        contentType = { "song" },
                    ) { index ->
                        val song = songs[index]
                        SongItem(
                            songBean = song,
                            selected = viewModel.isSelected(song),
                            selectionMode = selectionActive,
                            onLongClick = { viewModel.songLongClick(index) },
                        ) {
                            viewModel.songClick(index)
                        }
                    }
                }
            }
        }
    }
}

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

/** 媒体库顶部固定分类入口：明确 45dp 行高，避免 22sp 箭头文本在 Web 字体下撑高。 */
@Composable
private fun MediaLibraryCategoryRow(
    icon: @Composable () -> Unit,
    title: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(45.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = StarTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(modifier = Modifier.width(StarTheme.sizes.itemVerticalPadding))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.body,
        )
        Icon(
            imageVector = vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = StarTheme.colors.onSurfaceVariant,
        )
    }
}
