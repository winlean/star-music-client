package com.zxhhyj.music.ui.screen.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.feature.search.impl.RemoteSearchState
import com.zxhhyj.music.feature.search.impl.SearchViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.ic_material_clear
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.resources.retry
import com.zxhhyj.music.resources.search
import com.zxhhyj.music.resources.search_clear
import com.zxhhyj.music.resources.search_library_empty
import com.zxhhyj.music.resources.search_no_results
import com.zxhhyj.music.resources.search_no_results_hint
import com.zxhhyj.music.resources.search_placeholder
import com.zxhhyj.music.resources.search_recent_clear
import com.zxhhyj.music.resources.search_recent_remove
import com.zxhhyj.music.resources.search_recent_title
import com.zxhhyj.music.resources.search_remote_failed
import com.zxhhyj.music.resources.search_remote_loading
import com.zxhhyj.music.resources.search_remote_section
import com.zxhhyj.music.resources.search_start_hint
import com.zxhhyj.music.resources.search_tab_all
import com.zxhhyj.music.resources.search_view_all
import com.zxhhyj.music.resources.single
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.ui.component.MusicScrollableColumn
import com.zxhhyj.music.ui.component.MusicAdaptiveGrid
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.item.AlbumItem
import com.zxhhyj.music.ui.item.AlbumSectionRow
import com.zxhhyj.music.ui.item.ArtistItem
import com.zxhhyj.music.ui.item.ArtistSectionRow
import com.zxhhyj.music.ui.item.LocalMediaCatalog
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppSearchTextField
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.StarSegmentedControl
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.groupedRoundColumn
import com.zxhhyj.ui.theme.LocalAppWindowSize
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.sae.domain.model.song.SongBean
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 搜索页签：默认「全部」汇总三类结果，其他页签分别是完整列表。 / Tabs: default All summarizes every kind; the others are full lists. */
private enum class SearchResultTab { All, Single, Album, Singer }

private const val ALL_TAB_PREVIEW_COUNT = 3

private fun SearchScreenTabs.initialResultTab(): SearchResultTab = when (this) {
    // 默认入口（单曲）打开综合结果；从专辑/歌手列表进入搜索时保留对应分类。
    SearchScreenTabs.Single -> SearchResultTab.All
    SearchScreenTabs.Album -> SearchResultTab.Album
    SearchScreenTabs.Singer -> SearchResultTab.Singer
}

/** 统一搜索，不嵌套导航。 / Unified search without nested navigation. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    start: SearchScreenTabs,
    autoFocus: Boolean = false,
) {
    var searchKey by rememberSaveable { mutableStateOf("") }
    var selectedTab by rememberSaveable(start) { mutableStateOf(start.initialResultTab()) }
    val query = searchKey.trim()
    LaunchedEffect(query) { viewModel.onQueryChange(query) }
    val state = viewModel.uiState.collectAsState().value
    val remoteState = viewModel.remoteSearch.collectAsState().value
    val recentQueries = viewModel.recentQueries.collectAsState().value

    if (state !is UiState.Content) {
        LibraryReadStatus(state, viewModel::retryLoad)
        return
    }

    val isCompact = LocalAppWindowSize.current.isCompact
    val horizontalPadding = adaptiveContentHorizontalPadding
    val layoutDirection = LocalLayoutDirection.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val results = state.data

    val remoteForQuery = remoteState.takeIf { it.query == query }
    val remoteSongs = (remoteForQuery as? RemoteSearchState.Success)?.songs.orEmpty()
    val localKeys = remember(results.songs) { results.songs.mapTo(HashSet()) { it.storageKey() } }
    val remoteOnlySongs = remember(remoteSongs, localKeys) {
        remoteSongs.filterNot { it.storageKey() in localKeys }.distinctBy { it.storageKey() }
    }
    val songs = remember(results.songs, remoteOnlySongs) { results.songs + remoteOnlySongs }
    val albums = results.albums
    val artists = results.artists
    val remotePending = query.isNotEmpty() && (remoteForQuery == null || remoteForQuery is RemoteSearchState.Loading)
    val remoteFailed = remoteForQuery is RemoteSearchState.Failed

    val keyboardSongs = when (selectedTab) {
        SearchResultTab.All -> if (query.isNotEmpty()) songs.take(ALL_TAB_PREVIEW_COUNT) else emptyList()
        SearchResultTab.Single -> songs
        else -> emptyList()
    }
    var highlightedIndex by remember(query, selectedTab) { mutableIntStateOf(-1) }

    val catalog = LocalMediaCatalog.current

    fun recordSearch() = viewModel.recordSearchHistory(searchKey)

    fun playAt(globalIndex: Int) {
        if (globalIndex !in songs.indices) return
        recordSearch()
        if (globalIndex < results.songs.size) {
            viewModel.play(results.songs, globalIndex)
        } else {
            viewModel.play(remoteOnlySongs, globalIndex - results.songs.size)
        }
    }

    fun playList(list: List<SongBean>) {
        if (list.isEmpty()) return
        recordSearch()
        viewModel.play(list, 0)
    }

    fun openAlbum(name: String) {
        recordSearch()
        viewModel.openAlbum(name)
    }

    fun openArtist(name: String) {
        recordSearch()
        viewModel.openArtist(name)
    }

    fun submitFromKeyboard() {
        if (highlightedIndex in keyboardSongs.indices) {
            playAt(highlightedIndex)
        } else if (query.isNotEmpty()) {
            recordSearch()
        }
        if (isCompact) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    val keyHandler: (KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else when {
            (event.isCtrlPressed || event.isMetaPressed) && (event.key == Key.K || event.key == Key.F) -> {
                focusRequester.requestFocus()
                true
            }

            event.key == Key.DirectionDown && keyboardSongs.isNotEmpty() -> {
                highlightedIndex = if (highlightedIndex < keyboardSongs.lastIndex) highlightedIndex + 1 else 0
                true
            }

            event.key == Key.DirectionUp && keyboardSongs.isNotEmpty() -> {
                highlightedIndex = if (highlightedIndex > 0) highlightedIndex - 1 else keyboardSongs.lastIndex
                true
            }

            event.key == Key.Enter -> {
                val handled = highlightedIndex in keyboardSongs.indices || query.isNotEmpty()
                if (handled) submitFromKeyboard()
                handled
            }

            event.key == Key.Escape && searchKey.isNotEmpty() -> {
                searchKey = ""
                true
            }

            else -> false
        }
    }

    // 仅 Web 宽屏进入搜索页时自动聚焦，避免 Android / OHOS 平板误弹软键盘。
    LaunchedEffect(isCompact, autoFocus) {
        if (autoFocus && !isCompact) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
                // 页面尚未附上焦点目标时忽略，用户仍可点击输入框。 / The field may not be attached yet; tap still works.
            }
        }
    }

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.search)) })
        },
    ) { insets ->
        val listPadding = PaddingValues(
            start = insets.calculateLeftPadding(layoutDirection) + horizontalPadding,
            top = StarTheme.spacing.xs,
            end = insets.calculateRightPadding(layoutDirection) + horizontalPadding,
            bottom = insets.calculateBottomPadding(),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding())
                .onPreviewKeyEvent(keyHandler),
        ) {
            AppSearchTextField(
                value = searchKey,
                onValueChange = { searchKey = it },
                modifier = Modifier
                    .widthIn(max = StarTheme.layout.searchMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .focusRequester(focusRequester)
                    .align(Alignment.CenterHorizontally),
                placeholder = stringResource(Res.string.search_placeholder),
                keyboardActions = KeyboardActions(onSearch = { submitFromKeyboard() }),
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
                                // 桌面端保留焦点，便于继续输入或使用 Ctrl/Cmd+K；手机端收起键盘。
                                if (isCompact) {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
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

            if (query.isEmpty()) {
                SearchLanding(
                    recentQueries = recentQueries,
                    libraryEmpty = results.songs.isEmpty(),
                    onUseRecent = { searchKey = it },
                    onRemoveRecent = viewModel::removeRecentQuery,
                    onClearRecent = viewModel::clearRecentQueries,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                val counts = mapOf(
                    SearchResultTab.All to songs.size + albums.size + artists.size,
                    SearchResultTab.Single to songs.size,
                    SearchResultTab.Album to albums.size,
                    SearchResultTab.Singer to artists.size,
                )
                SearchCategoryTabs(
                    selectedTab = selectedTab,
                    counts = counts,
                    onSelect = { tab ->
                        selectedTab = tab
                        if (isCompact) {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    },
                    modifier = Modifier
                        .widthIn(max = StarTheme.layout.segmentsMaxWidth)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = StarTheme.spacing.md)
                        .align(Alignment.CenterHorizontally),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when (selectedTab) {
                        SearchResultTab.All -> {
                            when {
                                songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && remotePending ->
                                    RemoteSearchLoading(Modifier.fillMaxSize(), centered = true)

                                songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && remoteFailed ->
                                    RemoteSearchFailed(onRetry = viewModel::retryRemoteSearch, modifier = Modifier.fillMaxSize(), centered = true)

                                songs.isEmpty() && albums.isEmpty() && artists.isEmpty() ->
                                    SearchEmptyState()

                                else -> MusicLazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = listPadding,
                                ) {
                                    if (songs.isNotEmpty()) {
                                        item(key = "all-songs-header") {
                                            SearchSectionHeader(
                                                title = stringResource(Res.string.single),
                                                count = songs.size,
                                                onShowAll = { selectedTab = SearchResultTab.Single },
                                            )
                                        }
                                        groupedRoundColumn(
                                            songs.take(ALL_TAB_PREVIEW_COUNT),
                                            key = { "all-song-${it.storageKey()}" },
                                        ) { index, song ->
                                            SongItem(
                                                songBean = song,
                                                selected = highlightedIndex == index,
                                                onClick = { playAt(index) },
                                            )
                                        }
                                    }
                                    if (albums.isNotEmpty()) {
                                        item(key = "all-albums-header") {
                                            SearchSectionHeader(
                                                title = stringResource(Res.string.album),
                                                count = albums.size,
                                                onShowAll = { selectedTab = SearchResultTab.Album },
                                            )
                                        }
                                        groupedRoundColumn(
                                            albums.take(ALL_TAB_PREVIEW_COUNT),
                                            key = { "all-album-$it" },
                                        ) { _, albumName ->
                                            val albumSongs = catalog?.album(albumName).orEmpty()
                                            AlbumSectionRow(
                                                albumName = albumName,
                                                coverUrl = albumSongs.firstOrNull()?.coverUrl,
                                                songCount = albumSongs.size,
                                                onOpen = { openAlbum(albumName) },
                                                onPlay = { playList(albumSongs) },
                                            )
                                        }
                                    }
                                    if (artists.isNotEmpty()) {
                                        item(key = "all-artists-header") {
                                            SearchSectionHeader(
                                                title = stringResource(Res.string.singer),
                                                count = artists.size,
                                                onShowAll = { selectedTab = SearchResultTab.Singer },
                                            )
                                        }
                                        groupedRoundColumn(
                                            artists.take(ALL_TAB_PREVIEW_COUNT),
                                            key = { "all-artist-$it" },
                                        ) { _, artistName ->
                                            val artistSongs = catalog?.artist(artistName).orEmpty()
                                            ArtistSectionRow(
                                                name = artistName,
                                                coverUrl = artistSongs.firstOrNull()?.coverUrl,
                                                songCount = artistSongs.size,
                                                onOpen = { openArtist(artistName) },
                                                onPlay = { playList(artistSongs) },
                                            )
                                        }
                                    }
                                    if (remotePending) {
                                        item(key = "all-remote-loading") {
                                            RemoteSearchLoading()
                                        }
                                    }
                                    if (remoteFailed) {
                                        item(key = "all-remote-failed") {
                                            RemoteSearchFailed(onRetry = viewModel::retryRemoteSearch)
                                        }
                                    }
                                }
                            }
                        }

                        SearchResultTab.Single -> when {
                            songs.isEmpty() && remotePending ->
                                RemoteSearchLoading(Modifier.fillMaxSize(), centered = true)

                            songs.isEmpty() && remoteFailed ->
                                RemoteSearchFailed(onRetry = viewModel::retryRemoteSearch, modifier = Modifier.fillMaxSize(), centered = true)

                            songs.isEmpty() -> SearchEmptyState()

                            else -> MusicLazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = listPadding,
                            ) {
                                groupedRoundColumn(
                                    results.songs,
                                    key = { "local-song-${it.storageKey()}" },
                                ) { index, song ->
                                    SongItem(
                                        songBean = song,
                                        selected = highlightedIndex == index,
                                        onClick = { playAt(index) },
                                    )
                                }
                                if (remoteOnlySongs.isNotEmpty()) {
                                    item(key = "remote-header") {
                                        Text(
                                            text = stringResource(Res.string.search_remote_section),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.xs),
                                            color = StarTheme.colors.onSurfaceVariant,
                                            style = StarTheme.typography.caption,
                                        )
                                    }
                                    groupedRoundColumn(
                                        remoteOnlySongs,
                                        key = { "remote-song-${it.storageKey()}" },
                                    ) { index, song ->
                                        val globalIndex = results.songs.size + index
                                        SongItem(
                                            songBean = song,
                                            selected = highlightedIndex == globalIndex,
                                            onClick = { playAt(globalIndex) },
                                        )
                                    }
                                }
                                if (remotePending) {
                                    item(key = "remote-loading") {
                                        RemoteSearchLoading()
                                    }
                                }
                                if (remoteFailed) {
                                    item(key = "remote-failed") {
                                        RemoteSearchFailed(onRetry = viewModel::retryRemoteSearch)
                                    }
                                }
                            }
                        }

                        SearchResultTab.Album -> if (albums.isEmpty()) {
                            SearchEmptyState()
                        } else {
                            MusicAdaptiveGrid(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = listPadding,
                            ) {
                                items(items = albums, key = { "album-$it" }) { albumName ->
                                    AlbumItem(albumName = albumName) { openAlbum(albumName) }
                                }
                            }
                        }

                        SearchResultTab.Singer -> if (artists.isEmpty()) {
                            SearchEmptyState()
                        } else {
                            MusicAdaptiveGrid(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = listPadding,
                            ) {
                                items(items = artists, key = { "artist-$it" }) { artistName ->
                                    ArtistItem(artistName = artistName) { openArtist(artistName) }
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
    selectedTab: SearchResultTab,
    counts: Map<SearchResultTab, Int>,
    onSelect: (SearchResultTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    StarSegmentedControl(
        items = SearchResultTab.entries,
        selected = selectedTab,
        onSelect = onSelect,
        modifier = modifier,
        label = { tab ->
            val title = stringResource(
                when (tab) {
                    SearchResultTab.All -> Res.string.search_tab_all
                    SearchResultTab.Single -> Res.string.single
                    SearchResultTab.Album -> Res.string.album
                    SearchResultTab.Singer -> Res.string.singer
                }
            )
            "$title ${counts[tab] ?: 0}"
        },
    )
}

@Composable
private fun SearchSectionHeader(
    title: String,
    count: Int,
    onShowAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.xs))
        Text(
            text = count.toString(),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        Spacer(modifier = Modifier.weight(1f))
        if (onShowAll != null) {
            Text(
                text = stringResource(Res.string.search_view_all),
                modifier = Modifier
                    .clip(StarTheme.shapes.pill)
                    .clickable(onClick = onShowAll)
                    .padding(horizontal = StarTheme.spacing.sm, vertical = StarTheme.spacing.xs),
                color = StarTheme.colors.primary,
                style = StarTheme.typography.caption,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchLanding(
    recentQueries: List<String>,
    libraryEmpty: Boolean,
    onUseRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MusicScrollableColumn(
        modifier = modifier,
        scrollable = recentQueries.isNotEmpty(),
        contentPadding = PaddingValues(horizontal = adaptiveContentHorizontalPadding),
    ) {
        if (recentQueries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = StarTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.search_recent_title),
                    color = StarTheme.colors.onSurface,
                    style = StarTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(Res.string.search_recent_clear),
                    modifier = Modifier
                        .clip(StarTheme.shapes.pill)
                        .clickable(onClick = onClearRecent)
                        .padding(horizontal = StarTheme.spacing.sm, vertical = StarTheme.spacing.xs),
                    color = StarTheme.colors.primary,
                    style = StarTheme.typography.caption,
                )
            }
            Spacer(modifier = Modifier.height(StarTheme.spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
            ) {
                recentQueries.forEach { keyword ->
                    RecentQueryChip(
                        text = keyword,
                        onUse = { onUseRecent(keyword) },
                        onRemove = { onRemoveRecent(keyword) },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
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
                        if (libraryEmpty) Res.string.search_library_empty else Res.string.search_start_hint
                    ),
                    modifier = Modifier.padding(top = StarTheme.spacing.lg),
                    color = StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.body,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun RecentQueryChip(
    text: String,
    onUse: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(StarTheme.shapes.pill)
            .background(StarTheme.colors.surface)
            .border(1.dp, StarTheme.colors.outline.copy(alpha = 0.24f), StarTheme.shapes.pill),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier
                .clip(StarTheme.shapes.pill)
                .clickable(onClick = onUse)
                .padding(start = StarTheme.spacing.md, top = StarTheme.spacing.sm, bottom = StarTheme.spacing.sm),
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AppIconButton(
            onClick = onRemove,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_clear),
                contentDescription = stringResource(Res.string.search_recent_remove, text),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun SearchEmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = adaptiveContentHorizontalPadding),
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
            text = stringResource(Res.string.search_no_results),
            modifier = Modifier.padding(top = StarTheme.spacing.lg),
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.emptyTitleStrong,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(Res.string.search_no_results_hint),
            modifier = Modifier.padding(top = StarTheme.sizes.rowSubtitleGap),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RemoteSearchLoading(
    modifier: Modifier = Modifier,
    centered: Boolean = false,
) {
    Row(
        modifier = if (centered) {
            modifier.padding(horizontal = adaptiveContentHorizontalPadding)
        } else {
            modifier.fillMaxWidth().padding(vertical = StarTheme.spacing.md)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.sm))
        Text(
            text = stringResource(Res.string.search_remote_loading),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
    }
}

@Composable
private fun RemoteSearchFailed(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
) {
    Row(
        modifier = if (centered) {
            modifier.padding(horizontal = adaptiveContentHorizontalPadding)
        } else {
            modifier.fillMaxWidth().padding(vertical = StarTheme.spacing.md)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
    ) {
        Text(
            text = stringResource(Res.string.search_remote_failed),
            color = StarTheme.colors.error,
            style = StarTheme.typography.caption,
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.sm))
        Text(
            text = stringResource(Res.string.retry),
            modifier = Modifier
                .clip(StarTheme.shapes.pill)
                .clickable(onClick = onRetry)
                .padding(horizontal = StarTheme.spacing.sm, vertical = StarTheme.spacing.xs),
            color = StarTheme.colors.primary,
            style = StarTheme.typography.caption,
        )
    }
}
