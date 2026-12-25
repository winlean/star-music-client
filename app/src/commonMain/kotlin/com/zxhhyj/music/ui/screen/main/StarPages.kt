package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.music.di.starInject
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.ui.feature.StarLabSettingRows
import com.zxhhyj.music.ui.feature.StarSettingsLinks
import com.zxhhyj.music.ui.feature.mediaSourceActions
import com.zxhhyj.music.ui.feature.personalizeSections
import com.zxhhyj.music.ui.feature.platformExtraPersonalizeSections
import com.zxhhyj.music.ui.feature.platformExtraPlaybackRows
import com.zxhhyj.music.ui.feature.playbackSettingRows
import com.zxhhyj.music.feature.browse.impl.AlbumListViewModel
import com.zxhhyj.music.feature.playlist.impl.PlaylistListViewModel
import com.zxhhyj.music.ui.presentation.personalize.PersonalizeOutput
import com.zxhhyj.music.feature.search.impl.SearchViewModel
import com.zxhhyj.music.ui.presentation.settings.SettingsOutput
import com.zxhhyj.music.ui.presentation.tagedit.SongTagEditOutput
import com.zxhhyj.music.feature.browse.impl.ArtistListViewModel
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.screen.about.AboutScreen
import com.zxhhyj.music.ui.screen.account.AccountScreen
import com.zxhhyj.music.ui.screen.album.AlbumScreen
import com.zxhhyj.music.feature.browse.impl.AlbumDetailViewModel
import com.zxhhyj.music.ui.screen.albumcnt.AlbumCntScreen
import com.zxhhyj.music.ui.screen.hidesong.HiddenSongScreen
import com.zxhhyj.music.ui.screen.lab.LabScreen
import com.zxhhyj.music.ui.screen.lyricconfig.LyricConfigScreen
import com.zxhhyj.music.feature.medialibrary.impl.MediaLibraryViewModel
import com.zxhhyj.music.ui.screen.medialib.MediaLibScreen
import com.zxhhyj.music.ui.screen.medialib.MediaLibrarySettingsScreen
import com.zxhhyj.music.feature.medialibrary.impl.MediaLibrarySettingsViewModel
import com.zxhhyj.music.feature.medialibrary.impl.MediaSourceViewModel
import com.zxhhyj.music.ui.screen.medialib.MediaSourceScreen
import com.zxhhyj.music.ui.screen.misc.MiscScreen
import com.zxhhyj.music.ui.screen.more.MoreScreen
import com.zxhhyj.music.ui.screen.personalize.PersonalizeScreen
import com.zxhhyj.music.ui.screen.playlist.PlayListScreen
import com.zxhhyj.music.feature.playlist.impl.PlaylistDetailViewModel
import com.zxhhyj.music.ui.screen.playlistcnt.PlayListCntScreen
import com.zxhhyj.music.ui.screen.search.SearchScreen
import com.zxhhyj.music.ui.screen.singer.SingerScreen
import com.zxhhyj.music.feature.browse.impl.ArtistDetailViewModel
import com.zxhhyj.music.ui.screen.singercnt.SingerCntScreen
import com.zxhhyj.music.ui.screen.downloads.DownloadsScreen
import com.zxhhyj.music.ui.screen.audio.AudioOutputScreen
import com.zxhhyj.music.ui.screen.audio.AudioScreen
import com.zxhhyj.music.ui.screen.stats.StatsScreen
import com.zxhhyj.music.ui.screen.tagedit.SongTagEditScreen
import com.zxhhyj.music.ui.screen.theme.ThemeScreen
import org.koin.core.parameter.parametersOf

/** 按路由渲染内置页面；首页路由会拆成页签。/ Renders built-in pages by route; the home route splits into tabs. */
@Composable
internal fun StarPage(route: ScreenDestination, shell: MainNavigationShell) {
    when (route) {
        ScreenDestination.MediaLibraryKey, ScreenDestination.Main -> MediaLibRoute(shell)
        ScreenDestination.MoreKey -> MoreScreen(
            links = StarSettingsLinks,
            onOpenPage = { shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(it)) },
        )
        ScreenDestination.SearchKey -> SearchRoute(shell, SearchScreenTabs.Single)
        is ScreenDestination.Search -> SearchRoute(shell, route.start)
        ScreenDestination.MediaLibrarySettings -> MediaLibrarySettingsPage(shell)
        ScreenDestination.LocalMediaLib -> MediaLibrarySettingsPage(shell)
        is ScreenDestination.MediaSource -> MediaSourceRoute(shell, route.sourceId)
        ScreenDestination.HiddenSong -> HiddenSongScreen()
        ScreenDestination.Album -> AlbumListRoute(shell)
        is ScreenDestination.AlbumCnt -> AlbumDetailRoute(shell, route.albumName)
        ScreenDestination.Singer -> ArtistListRoute(shell)
        is ScreenDestination.SingerCnt -> ArtistDetailRoute(shell, route.artistName)
        is ScreenDestination.SongTagEdit -> SongTagEditScreen(
            songBean = route.songBean,
            onClose = { shell.coordinator.onSongTagEditOutput(SongTagEditOutput.Close) },
        )
        ScreenDestination.PlayList -> PlaylistListRoute(shell)
        is ScreenDestination.PlayListCnt -> PlaylistDetailRoute(shell, route.id)
        ScreenDestination.Setting -> SettingsPage(shell)
        ScreenDestination.Lyric -> LyricConfigScreen()
        ScreenDestination.Misc -> MiscScreen(
            rows = playbackSettingRows(
                supportsCrossfade = false,
                supportsSpatial = false,
                extra = platformExtraPlaybackRows(),
            ),
        )
        ScreenDestination.Personalize -> PersonalizeScreen(
            sections = personalizeSections(platformExtraPersonalizeSections()),
            onOpenLyricSettings = { shell.coordinator.onPersonalizeOutput(PersonalizeOutput.OpenLyricSettings) },
            onOpenTheme = { shell.coordinator.onPersonalizeOutput(PersonalizeOutput.OpenTheme) },
        )
        ScreenDestination.Theme -> ThemeScreen()
        ScreenDestination.Lab -> LabScreen(
            rows = StarLabSettingRows,
        )
        ScreenDestination.Account -> AccountScreen()
        ScreenDestination.About -> AboutScreen()
        ScreenDestination.Stats -> StatsScreen()
        ScreenDestination.Downloads -> DownloadsScreen()
        ScreenDestination.Audio -> AudioScreen(
            onOpenOutputInfo = {
                shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(ScreenDestination.AudioOutput))
            },
        )
        ScreenDestination.AudioOutput -> AudioOutputScreen()
    }
}

/** 首页路由的页签宿主。/ Tab host of the home route. */
@Composable
private fun PlaylistListRoute(shell: MainNavigationShell) {
    val viewModel: PlaylistListViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<PlaylistListViewModel>() }
        },
    )
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onPlaylistListOutput(it) }
    }
    PlayListScreen(
        state = state,
        onRetryLoad = viewModel::retryLoad,
        onCreatePlaylist = viewModel::createPlaylist,
        onOpenPlaylistMenu = viewModel::openPlaylistMenu,
        onOpenPlaylist = viewModel::openPlaylist,
    )
}

@Composable
private fun MediaLibrarySettingsPage(shell: MainNavigationShell) {
    MediaLibrarySettingsRoute(shell)
}

@Composable
private fun SettingsPage(shell: MainNavigationShell) {
    MoreScreen(
        links = StarSettingsLinks,
        onOpenPage = { shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(it)) },
    )
}

/** 专辑列表路由；ViewModel 由 nav3 的按条目 store 持有。/ Album-list route; the ViewModel is owned by nav3's per-entry store. */
@Composable
private fun AlbumListRoute(shell: MainNavigationShell) {
    val viewModel: AlbumListViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<AlbumListViewModel>() }
        },
    )
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onAlbumListOutput(it) }
    }
    AlbumScreen(
        state = state,
        onRetryLoad = viewModel::retryLoad,
        onOpenSearch = viewModel::openSearch,
        onOpenAlbum = viewModel::openAlbum,
    )
}

/** 歌手列表路由；ViewModel 由 nav3 的按条目 store 持有。/ Artist-list route; the ViewModel is owned by nav3's per-entry store. */
@Composable
private fun ArtistListRoute(shell: MainNavigationShell) {
    val viewModel: ArtistListViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<ArtistListViewModel>() }
        },
    )
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onArtistListOutput(it) }
    }
    SingerScreen(
        state = state,
        onRetryLoad = viewModel::retryLoad,
        onOpenSearch = viewModel::openSearch,
        onOpenArtist = viewModel::openArtist,
    )
}

/** 设置路由；ViewModel 由 nav3 的按条目 store 持有。/ Settings route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun MediaLibrarySettingsRoute(shell: MainNavigationShell) {
    val viewModel: MediaLibrarySettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<MediaLibrarySettingsViewModel>() }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onMediaLibrarySettingsOutput(it) }
    }
    MediaLibrarySettingsScreen(
        viewModel = viewModel,
        sourceActions = remember { mediaSourceActions(SaeRuntime.sourceDescriptors()) },
    )
}

/** 搜索路由；ViewModel 由 nav3 的按条目 store 持有。/ Search route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun SearchRoute(shell: MainNavigationShell, start: SearchScreenTabs) {
    val viewModel: SearchViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<SearchViewModel>() }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onSearchOutput(it) }
    }
    SearchScreen(
        viewModel = viewModel,
        start = start,
        autoFocus = PlatformInfo.platformName == "web",
    )
}

/** 媒体库路由；ViewModel 由 nav3 的按条目 store 持有。/ Media-library route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun MediaLibRoute(shell: MainNavigationShell) {
    val viewModel: MediaLibraryViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<MediaLibraryViewModel>() }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onMediaLibraryOutput(it) }
    }
    MediaLibScreen(component = shell.mediaLib, viewModel = viewModel)
}

/** 专辑详情路由；ViewModel 由 nav3 的按条目 store 持有。/ Album-detail route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun AlbumDetailRoute(shell: MainNavigationShell, albumName: String) {
    val viewModel: AlbumDetailViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<AlbumDetailViewModel> { parametersOf(albumName) } }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onAlbumDetailOutput(it) }
    }
    AlbumCntScreen(viewModel = viewModel, albumName = albumName)
}

/** 歌手详情路由；ViewModel 由 nav3 的按条目 store 持有。/ Artist-detail route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun ArtistDetailRoute(shell: MainNavigationShell, artistName: String) {
    val viewModel: ArtistDetailViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<ArtistDetailViewModel> { parametersOf(artistName) } }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onArtistDetailOutput(it) }
    }
    SingerCntScreen(viewModel = viewModel, artistName = artistName)
}

/** 歌单详情路由；ViewModel 由 nav3 的按条目 store 持有。/ Playlist-detail route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun PlaylistDetailRoute(shell: MainNavigationShell, id: String) {
    val viewModel: PlaylistDetailViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<PlaylistDetailViewModel> { parametersOf(id) } }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onPlaylistDetailOutput(it) }
    }
    PlayListCntScreen(viewModel = viewModel, id = id)
}

/** 媒体源路由；ViewModel 由 nav3 的按条目 store 持有。/ Media-source route; ViewModel owned by nav3's per-entry store. */
@Composable
private fun MediaSourceRoute(shell: MainNavigationShell, sourceId: String) {
    val viewModel: MediaSourceViewModel = viewModel(
        factory = viewModelFactory {
            initializer { starInject<MediaSourceViewModel> { parametersOf(sourceId) } }
        },
    )
    LaunchedEffect(viewModel) {
        viewModel.outputs.collect { shell.coordinator.onMediaSourceOutput(it) }
    }
    MediaSourceScreen(
        viewModel = viewModel,
        sourceId = sourceId,
        sourceActions = remember { mediaSourceActions(SaeRuntime.sourceDescriptors()) },
    )
}
