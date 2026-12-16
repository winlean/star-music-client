package com.zxhhyj.music.ui.screen.search

import com.zxhhyj.ui.basic.groupedRoundColumn
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.model.UiState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import com.zxhhyj.ui.basic.StarAdaptiveGrid
import com.zxhhyj.ui.basic.StarSegmentedControl
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.ic_material_clear
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.resources.search_remote_section
import com.zxhhyj.music.resources.search
import com.zxhhyj.music.resources.search_album_count
import com.zxhhyj.music.resources.search_artist_count
import com.zxhhyj.music.resources.search_clear
import com.zxhhyj.music.resources.search_library_empty
import com.zxhhyj.music.resources.search_no_results
import com.zxhhyj.music.resources.search_no_results_hint
import com.zxhhyj.music.resources.search_placeholder
import com.zxhhyj.music.resources.search_summary_all_albums
import com.zxhhyj.music.resources.search_summary_all_artists
import com.zxhhyj.music.resources.search_summary_all_songs
import com.zxhhyj.music.resources.search_summary_query_albums
import com.zxhhyj.music.resources.search_summary_query_artists
import com.zxhhyj.music.resources.search_summary_query_songs
import com.zxhhyj.music.resources.single
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.feature.search.impl.SearchViewModel
import com.zxhhyj.music.ui.item.AlbumItem
import com.zxhhyj.music.ui.item.ArtistItem
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.ui.theme.LocalAppWindowSize
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppSearchTextField
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

val SearchScreenTabs.tabName: String
    @Composable get() = when (this) {
        SearchScreenTabs.Single -> stringResource(Res.string.single)
        SearchScreenTabs.Album -> stringResource(Res.string.album)
        SearchScreenTabs.Singer -> stringResource(Res.string.singer)
    }

/** 统一搜索，不嵌套导航。/ Unified search without nested navigation. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    start: SearchScreenTabs,
) {
    var searchKey by rememberSaveable { mutableStateOf("") }
    var selectedTab by rememberSaveable(start) { mutableStateOf(start) }
    val query = searchKey.trim()
    LaunchedEffect(query) { viewModel.onQueryChange(query) }
    val state = viewModel.uiState.collectAsState().value
    if (state !is UiState.Content) {
        LibraryReadStatus(state, viewModel::retryLoad)
        return
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isCompact = LocalAppWindowSize.current.isCompact
    val horizontalPadding = adaptiveContentHorizontalPadding
    val layoutDirection = LocalLayoutDirection.current
    val results = state.data
    val remoteSongs by viewModel.remoteSongs.collectAsState()
    val songs = results.songs
    val albums = results.albums
    val artists = results.artists
    val resultCount = when (selectedTab) {
        SearchScreenTabs.Single -> songs.size + remoteSongs.size
        SearchScreenTabs.Album -> albums.size
        SearchScreenTabs.Singer -> artists.size
    }

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.search)) })
        },
    ) { insets ->
    val gridContentPadding = PaddingValues(
        start = insets.calculateLeftPadding(layoutDirection) + horizontalPadding,
        top = insets.calculateTopPadding(),
        end = insets.calculateRightPadding(layoutDirection) + horizontalPadding,
        bottom = insets.calculateBottomPadding(),
    )
        Column(modifier = Modifier.fillMaxSize()) {
            AppSearchTextField(
                value = searchKey,
                onValueChange = { searchKey = it },
                modifier = Modifier
                    .widthIn(max = StarTheme.layout.searchMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .align(Alignment.CenterHorizontally),
                placeholder = stringResource(Res.string.search_placeholder),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }),
                leadingIcon = {
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_material_search),
                        contentDescription = null,
                    )
                },
                trailingIcon = {
                    if (searchKey.isNotEmpty()) {
                        AppIconButton(
                            modifier = Modifier.size(StarTheme.sizes.actionCompact),
                            onClick = {
                                searchKey = ""
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                        ) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_clear),
                                contentDescription = stringResource(Res.string.search_clear),
                            )
                        }
                    }
                },
            )
            SearchCategoryTabs(
                selectedTab = selectedTab,
                onSelect = { tab ->
                    selectedTab = tab
                    focusManager.clearFocus()
                    keyboardController?.hide()
                },
                modifier = Modifier
                    .widthIn(max = StarTheme.layout.segmentsMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = StarTheme.spacing.md)
                    .align(Alignment.CenterHorizontally),
            )
            SearchResultSummary(
                tab = selectedTab,
                query = query,
                count = resultCount,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Press) {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                            }
                        }
                    },
            ) {
                if (resultCount == 0) {
                    SearchEmptyState(
                        query = query,
                        bottomPadding = insets.calculateBottomPadding(),
                    )
                } else {
                    when (selectedTab) {
                        SearchScreenTabs.Single -> LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = insets,
                        ) {
                            groupedRoundColumn(songs, key = { it.data }) { index, song ->
                                SongItem(
                                    songBean = song,
                                ) {
                                    viewModel.play(songs, index)
                                }
                            }
                            // 服务端结果单独成组：它们可能还没进本地索引。 / Server hits form their own group.
                            if (remoteSongs.isNotEmpty()) {
                                item(key = "remote-header") {
                                    Text(
                                        text = stringResource(Res.string.search_remote_section),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                horizontal = adaptiveContentHorizontalPadding,
                                                vertical = StarTheme.spacing.sm,
                                            )
                                            .padding(top = StarTheme.spacing.lg),
                                        color = StarTheme.colors.onSurfaceVariant,
                                        style = StarTheme.typography.caption,
                                    )
                                }
                                groupedRoundColumn(remoteSongs, key = { it.storageKey() }) { index, song ->
                                    SongItem(songBean = song) {
                                        viewModel.play(remoteSongs, index)
                                    }
                                }
                            }
                        }

                        SearchScreenTabs.Album -> StarAdaptiveGrid(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = gridContentPadding,
                        ) {
                            items(items = albums, key = { it }) { albumName ->
                                AlbumItem(albumName = albumName) {
                                    viewModel.openAlbum(albumName)
                                }
                            }
                        }

                        SearchScreenTabs.Singer -> StarAdaptiveGrid(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = gridContentPadding,
                        ) {
                            items(items = artists, key = { it }) { artistName ->
                                ArtistItem(artistName = artistName) {
                                    viewModel.openArtist(artistName)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchCategoryTabs(
    selectedTab: SearchScreenTabs,
    onSelect: (SearchScreenTabs) -> Unit,
    modifier: Modifier = Modifier,
) {
    StarSegmentedControl(
        items = SearchScreenTabs.entries,
        selected = selectedTab,
        onSelect = onSelect,
        modifier = modifier,
        label = { it.tabName },
    )
}

@Composable
private fun SearchResultSummary(
    tab: SearchScreenTabs,
    query: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val summary = if (query.isEmpty()) {
        stringResource(
            when (tab) {
                SearchScreenTabs.Single -> Res.string.search_summary_all_songs
                SearchScreenTabs.Album -> Res.string.search_summary_all_albums
                SearchScreenTabs.Singer -> Res.string.search_summary_all_artists
            }
        )
    } else {
        stringResource(
            when (tab) {
                SearchScreenTabs.Single -> Res.string.search_summary_query_songs
                SearchScreenTabs.Album -> Res.string.search_summary_query_albums
                SearchScreenTabs.Singer -> Res.string.search_summary_query_artists
            },
            query,
        )
    }
    val countText = pluralStringResource(
        when (tab) {
            SearchScreenTabs.Single -> Res.plurals.song_count
            SearchScreenTabs.Album -> Res.plurals.search_album_count
            SearchScreenTabs.Singer -> Res.plurals.search_artist_count
        },
        count,
        count,
    )
    Row(
        modifier = modifier.padding(bottom = StarTheme.spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = summary,
            modifier = Modifier.weight(1f).padding(end = StarTheme.spacing.md),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = countText,
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
            maxLines = 1,
        )
    }
}

@Composable
private fun SearchEmptyState(
    query: String,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = vectorResource(Res.drawable.ic_material_search),
            contentDescription = null,
            modifier = Modifier.size(StarTheme.sizes.emptyIcon),
            tint = StarTheme.colors.onSurfaceDisabled,
        )
        Text(
            text = stringResource(
                if (query.isEmpty()) Res.string.search_library_empty else Res.string.search_no_results
            ),
            modifier = Modifier.padding(top = StarTheme.spacing.lg),
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.emptyTitleStrong,
            textAlign = TextAlign.Center,
        )
        if (query.isNotEmpty()) {
            Text(
                text = stringResource(Res.string.search_no_results_hint),
                modifier = Modifier.padding(top = StarTheme.sizes.rowSubtitleGap),
                color = StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
                textAlign = TextAlign.Center,
            )
        }
    }
}
