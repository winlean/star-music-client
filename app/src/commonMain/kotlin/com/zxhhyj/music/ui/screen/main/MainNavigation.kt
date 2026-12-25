package com.zxhhyj.music.ui.screen.main

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.library.PlaylistController

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_app_logo
import com.zxhhyj.music.resources.app_name
import com.zxhhyj.music.resources.create_playlist
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_playlist_play
import com.zxhhyj.music.resources.sidebar_all_playlists
import com.zxhhyj.music.resources.sidebar_playlists_empty
import com.zxhhyj.music.resources.sidebar_playlist_description
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.ui.feature.PrimaryNavEntry
import com.zxhhyj.music.ui.feature.PrimaryNavSection
import com.zxhhyj.music.ui.feature.PrimaryNavTarget
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppCard
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

internal enum class MainNavigationItem {
    Library,
    Search,
    Playlists,
    More,
}

/** 宽屏与 Pad 的持久导航，在导航轨和完整侧栏之间切换。 / Persistent wide-screen and Pad navigation with rail and sidebar presentations. */
@Composable
internal fun AdaptiveMainNavigation(
    expanded: Boolean,
    currentScreen: ScreenDestination,
    currentHome: HomeNavigationDestination,
    onHomeClick: (HomeNavigationDestination) -> Unit,
    onScreenClick: (ScreenDestination) -> Unit,
    onCreatePlaylist: () -> Unit,
    entries: List<PrimaryNavEntry>,
    enabled: Boolean = true,
) {
    val items = entries.filter { it.isVisible() }.map { entry ->
        NavigationItemModel(
            entry = entry,
            label = stringResource(entry.appearance.title),
            icon = vectorResource(entry.appearance.icon),
        )
    }
    val onClick: (PrimaryNavTarget) -> Unit = { target ->
        when (target) {
            is PrimaryNavTarget.Screen -> onScreenClick(target.route)
            is PrimaryNavTarget.Home -> onHomeClick(target.route)
        }
    }
    if (expanded) {
        MainSidebar(
            items = items,
            currentScreen = currentScreen,
            currentHome = currentHome,
            onClick = onClick,
            onPlaylistClick = { onScreenClick(ScreenDestination.PlayListCnt(it)) },
            onCreatePlaylist = onCreatePlaylist,
            enabled = enabled,
        )
    } else {
        MainNavigationRail(
            items = items,
            currentScreen = currentScreen,
            currentHome = currentHome,
            onClick = onClick,
            enabled = enabled,
        )
    }
}

private data class NavigationItemModel(
    val entry: PrimaryNavEntry,
    val label: String,
    val icon: ImageVector,
)

@Composable
private fun MainSidebar(
    items: List<NavigationItemModel>,
    currentScreen: ScreenDestination,
    currentHome: HomeNavigationDestination,
    onClick: (PrimaryNavTarget) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    enabled: Boolean,
) {
    val mainItems = items.filter { it.entry.section == PrimaryNavSection.Main }
    val playlistSection = items.firstOrNull { it.entry.section == PrimaryNavSection.Playlists }
    val footerItems = items.filter { it.entry.section == PrimaryNavSection.Footer }
    // 只在声明了歌单区时观察歌单状态，不解析媒体库或封面。 / Observe stored playlists only when the section is installed, without resolving library entries or artwork.
    val playlists = if (enabled && playlistSection != null) PlaylistController.playList else emptyList()
    Column(
        modifier = Modifier
            .width(StarTheme.layout.sidebarWidth)
            .fillMaxHeight()
            .background(StarTheme.colors.surface)
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.xl)
            .selectableGroup(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppBrand()
            Spacer(modifier = Modifier.width(StarTheme.spacing.md))
            Text(
                text = stringResource(Res.string.app_name),
                color = StarTheme.colors.onSurface,
                style = StarTheme.typography.brand,
            )
        }
        Spacer(modifier = Modifier.height(StarTheme.spacing.xxl))
        // 主导航与歌单共用滚动区，短窗口也不会挤走固定的设置入口。 / Share one scroll area so short windows retain the fixed settings footer.
        MusicLazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
        ) {
            items(
                items = mainItems,
                key = { "navigation-${it.entry.id}" },
                contentType = { "navigation" },
            ) { model ->
                SidebarNavigationItem(
                    model = model,
                    selected = model.entry.isSelected(currentScreen, currentHome),
                    onClick = { onClick(model.entry.target) },
                    enabled = enabled,
                )
            }
            if (playlistSection != null) {
                item(key = "playlist-header", contentType = "playlist-header") {
                    PlaylistSectionHeader(
                        model = playlistSection,
                        selected = when (val target = playlistSection.entry.target) {
                            is PrimaryNavTarget.Screen -> currentScreen == target.route
                            is PrimaryNavTarget.Home -> currentScreen == ScreenDestination.Main && currentHome == target.route
                        },
                        onClick = { onClick(playlistSection.entry.target) },
                        onCreatePlaylist = onCreatePlaylist,
                        enabled = enabled,
                    )
                }
                if (enabled && playlists.isEmpty()) {
                    item(key = "playlists-empty", contentType = "playlists-empty") {
                        Text(
                            text = stringResource(Res.string.sidebar_playlists_empty),
                            color = StarTheme.colors.onSurfaceVariant,
                            style = StarTheme.typography.caption,
                            modifier = Modifier.padding(
                                horizontal = StarTheme.spacing.md,
                                vertical = StarTheme.spacing.sm,
                            ),
                        )
                    }
                } else {
                    items(
                        items = playlists,
                        key = { "playlist-${it.uuid}" },
                        contentType = { "playlist" },
                    ) { playlist ->
                        SidebarPlaylistItem(
                            playlist = playlist,
                            selected = isPlaylistSelected(currentScreen, playlist.uuid),
                            onClick = { onPlaylistClick(playlist.uuid) },
                        )
                    }
                }
            }
        }
        if (footerItems.isNotEmpty()) {
            Spacer(modifier = Modifier.height(StarTheme.spacing.md))
            for (model in footerItems) {
                SidebarNavigationItem(
                    model = model,
                    selected = model.entry.isSelected(currentScreen, currentHome),
                    onClick = { onClick(model.entry.target) },
                    enabled = enabled,
                )
            }
        }
    }
}

@Composable
private fun PlaylistSectionHeader(
    model: NavigationItemModel,
    selected: Boolean,
    onClick: () -> Unit,
    onCreatePlaylist: () -> Unit,
    enabled: Boolean,
) {
    val allPlaylistsLabel = model.entry.appearance.contentDescription ?: stringResource(Res.string.sidebar_all_playlists)
    val createPlaylistLabel = stringResource(Res.string.create_playlist)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = StarTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(StarTheme.sizes.sidebarItemHeight)
                .clip(StarTheme.shapes.navigationItem)
                .background(if (selected) StarTheme.colors.selectedContainer else StarTheme.colors.surface)
                .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = allPlaylistsLabel }
                .padding(horizontal = StarTheme.spacing.md),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = model.label,
                color = if (selected) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.labelStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Box(
            modifier = Modifier
                .size(StarTheme.sizes.actionCompact)
                .clip(StarTheme.shapes.navigationItem)
                .clickable(enabled = enabled, role = Role.Button, onClick = onCreatePlaylist),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_add),
                contentDescription = createPlaylistLabel,
                tint = StarTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(StarTheme.sizes.icon),
            )
        }
    }
}

@Composable
private fun SidebarPlaylistItem(
    playlist: PlayListBean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val contentColor = if (selected) StarTheme.colors.primary else StarTheme.colors.onSurface
    val songCount = pluralStringResource(
        Res.plurals.song_count,
        playlist.songDataList.size,
        playlist.songDataList.size,
    )
    val description = stringResource(Res.string.sidebar_playlist_description, playlist.name, songCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(StarTheme.sizes.sidebarPlaylistHeight)
            .clip(StarTheme.shapes.navigationItem)
            .background(if (selected) StarTheme.colors.selectedContainer else StarTheme.colors.surface)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            // 视觉省略不截断无障碍名称，歌曲数保留本地化文本。 / Keep the full accessible name and localized count despite visual ellipsis.
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = StarTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(StarTheme.sizes.sidebarPlaylistIcon)
                .clip(StarTheme.shapes.card)
                .background(StarTheme.colors.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_playlist_play),
                contentDescription = null,
                tint = if (selected) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(StarTheme.sizes.navigationIcon),
            )
        }
        Spacer(modifier = Modifier.width(StarTheme.spacing.md))
        Column(
            modifier = Modifier
                .weight(1f)
                .clearAndSetSemantics { },
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs),
        ) {
            Text(
                text = playlist.name,
                color = contentColor,
                style = StarTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = songCount,
                color = StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MainNavigationRail(
    items: List<NavigationItemModel>,
    currentScreen: ScreenDestination,
    currentHome: HomeNavigationDestination,
    onClick: (PrimaryNavTarget) -> Unit,
    enabled: Boolean,
) {
    val mainItems = items.filter { it.entry.section != PrimaryNavSection.Footer }
    val footerItems = items.filter { it.entry.section == PrimaryNavSection.Footer }
    Column(
        modifier = Modifier
            .width(StarTheme.layout.railWidth)
            .fillMaxHeight()
            .background(StarTheme.colors.surface)
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(horizontal = StarTheme.spacing.sm, vertical = StarTheme.spacing.lg)
            .selectableGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppBrand()
        Spacer(modifier = Modifier.height(StarTheme.spacing.xl))
        MusicLazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(items = mainItems, key = { it.entry.id }) { model ->
                RailNavigationItem(
                    model = model,
                    selected = model.entry.isSelected(currentScreen, currentHome),
                    onClick = { onClick(model.entry.target) },
                    enabled = enabled,
                )
            }
        }
        if (footerItems.isNotEmpty()) {
            Spacer(modifier = Modifier.height(StarTheme.spacing.md))
            for (model in footerItems) {
                RailNavigationItem(
                    model = model,
                    selected = model.entry.isSelected(currentScreen, currentHome),
                    onClick = { onClick(model.entry.target) },
                    enabled = enabled,
                )
            }
        }
    }
}

@Composable
private fun AppBrand() {
    AppCard(
        modifier = Modifier.size(StarTheme.sizes.brand),
        shape = StarTheme.shapes.brand,
        backgroundColor = StarTheme.colors.primary,
    ) {
        Image(
            painter = painterResource(Res.drawable.ic_app_logo),
            contentDescription = stringResource(Res.string.app_name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun SidebarNavigationItem(
    model: NavigationItemModel,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    val contentColor = if (selected) StarTheme.colors.primary else StarTheme.colors.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(StarTheme.sizes.sidebarItemHeight)
            .clip(StarTheme.shapes.navigationItem)
            .background(if (selected) StarTheme.colors.selectedContainer else StarTheme.colors.surface)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = StarTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = model.icon,
            contentDescription = model.entry.appearance.contentDescription,
            tint = if (selected) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
            modifier = Modifier.size(StarTheme.sizes.navigationIcon),
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.md))
        Text(
            text = model.label,
            color = contentColor,
            style = StarTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailNavigationItem(
    model: NavigationItemModel,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    val contentColor = if (selected) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant
    Column(
        modifier = Modifier
            .width(StarTheme.sizes.railItemWidth)
            .height(StarTheme.sizes.railItemHeight)
            .clip(StarTheme.shapes.navigationRailItem)
            .background(if (selected) StarTheme.colors.selectedContainer else StarTheme.colors.surface)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = model.icon,
            contentDescription = model.entry.appearance.contentDescription,
            tint = contentColor,
            modifier = Modifier.size(StarTheme.sizes.railIcon),
        )
        Spacer(modifier = Modifier.height(StarTheme.spacing.xs))
        Text(
            text = model.label,
            color = contentColor,
            style = StarTheme.typography.navigationRailLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun MainNavigationItem.isSelected(
    screen: ScreenDestination,
    home: HomeNavigationDestination,
): Boolean = when (this) {
    MainNavigationItem.Library -> when (screen) {
        ScreenDestination.Main -> home == HomeNavigationDestination.MediaLib
        ScreenDestination.Album, is ScreenDestination.AlbumCnt,
        ScreenDestination.Singer, is ScreenDestination.SingerCnt -> true
        else -> false
    }
    MainNavigationItem.Search -> screen is ScreenDestination.Search
    MainNavigationItem.Playlists -> screen == ScreenDestination.PlayList || screen is ScreenDestination.PlayListCnt
    MainNavigationItem.More -> when (screen) {
        ScreenDestination.Main -> home == HomeNavigationDestination.More
        is ScreenDestination.Search, ScreenDestination.PlayList, is ScreenDestination.PlayListCnt,
        ScreenDestination.Album, is ScreenDestination.AlbumCnt, ScreenDestination.Singer,
        is ScreenDestination.SingerCnt -> false
        else -> true
    }
}

internal fun isPlaylistSelected(screen: ScreenDestination, playlistId: String): Boolean =
    screen is ScreenDestination.PlayListCnt && screen.id == playlistId
