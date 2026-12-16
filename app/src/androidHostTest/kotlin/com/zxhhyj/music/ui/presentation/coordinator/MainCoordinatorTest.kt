package com.zxhhyj.music.ui.presentation.coordinator

import com.zxhhyj.music.feature.browse.api.AlbumDetailOutput
import com.zxhhyj.music.feature.browse.api.AlbumListOutput
import com.zxhhyj.music.feature.browse.api.ArtistDetailOutput
import com.zxhhyj.music.feature.browse.api.ArtistListOutput

import com.zxhhyj.music.feature.medialibrary.api.MediaLibraryOutput
import com.zxhhyj.music.feature.medialibrary.api.MediaLibrarySettingsOutput
import com.zxhhyj.music.feature.medialibrary.api.MediaSourceOutput
import com.zxhhyj.music.ui.presentation.personalize.PersonalizeOutput
import com.zxhhyj.music.feature.playlist.api.PlaylistDetailOutput
import com.zxhhyj.music.feature.playlist.api.PlaylistListOutput
import com.zxhhyj.music.feature.search.api.SearchOutput
import com.zxhhyj.music.ui.presentation.settings.SettingsOutput
import com.zxhhyj.music.ui.presentation.tagedit.SongTagEditOutput

import com.zxhhyj.music.domain.library.MediaCatalog
import com.zxhhyj.music.domain.library.MediaCatalogState
import com.zxhhyj.music.domain.library.MediaReference
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.selection.selectionKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals

/** 根协调器：每个输出都落到预期的页面、对话框或面板上。/ Root coordinator: every output lands on the expected page, dialog, or sheet without Compose. */
class MainCoordinatorTest {

    private class RecordingNavigation : AppNavigation {
        val pages = mutableListOf<ScreenDestination>()
        val dialogs = mutableListOf<DialogDestination>()
        val sheets = mutableListOf<SheetDestination>()
        val popUpTargets = mutableListOf<ScreenDestination>()
        val shownScreens = mutableListOf<ScreenDestination>()
        var popCount: Int = 0
        var goBackCount: Int = 0

        override fun openPage(page: ScreenDestination) {
            pages += page
        }

        override fun showScreen(page: ScreenDestination) {
            shownScreens += page
        }

        override fun goBack() {
            goBackCount++
        }

        override fun showDialog(dialog: DialogDestination) {
            dialogs += dialog
        }

        override fun showSheet(sheet: SheetDestination) {
            sheets += sheet
        }

        override fun popUpTo(page: ScreenDestination) {
            popUpTargets += page
        }

        override fun popPage() {
            popCount++
        }
    }





    private class Fixture(
        val songs: List<SongBean> = listOf(song("/music/a.flac")),
    ) {
        val navigation = RecordingNavigation()
        val coordinator = MainCoordinator(
            navigation = navigation,
        )
    }

    @Test
    fun mediaLibraryIntentsMapToPagesAndSheets() {
        val f = Fixture()
        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenSearch)
        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenPlaylists)
        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenAlbums)
        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenSingers)
        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenLibrarySettings)
        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.OpenLibraryMenu)

        assertEquals(
            listOf(
                ScreenDestination.Search(SearchScreenTabs.Single),
                ScreenDestination.PlayList,
                ScreenDestination.Album,
                ScreenDestination.Singer,
                ScreenDestination.MediaLibrarySettings,
            ),
            f.navigation.pages,
        )
        assertEquals(listOf<SheetDestination>(SheetDestination.MediaLibMenu), f.navigation.sheets.toList())
    }

    @Test
    fun mediaLibraryDeleteRequestOpensTheDeleteDialog() {
        val f = Fixture()


        f.coordinator.onMediaLibraryOutput(MediaLibraryOutput.RequestDeleteSongs(f.songs))

        assertEquals(
            listOf<DialogDestination>(DialogDestination.DeleteSongs(f.songs)),
            f.navigation.dialogs.toList(),
        )
    }

    @Test
    fun settingsIntentsMapToPages() {
        val f = Fixture()

        val routes = listOf(
            ScreenDestination.Account,
            ScreenDestination.Stats,
            ScreenDestination.Personalize,
            ScreenDestination.MediaLibrarySettings,
            ScreenDestination.Lab,
            ScreenDestination.Misc,
            ScreenDestination.About,
        )
        routes.forEach { f.coordinator.onSettingsOutput(SettingsOutput.OpenPage(it)) }

        assertEquals(routes, f.navigation.pages)
    }

    @Test
    fun playlistIntentsMapToDialogSheetAndPage() {
        val f = Fixture()
        val playList = PlayListBean(uuid = "uuid-1", name = "playlist", songDataList = emptyList())

        f.coordinator.onPlaylistListOutput(PlaylistListOutput.OpenCreatePlaylist)
        f.coordinator.onPlaylistListOutput(PlaylistListOutput.OpenPlaylistMenu(playList))
        f.coordinator.onPlaylistListOutput(PlaylistListOutput.OpenPlaylistDetail("uuid-1"))

        assertEquals(listOf<DialogDestination>(DialogDestination.CreatePlayList), f.navigation.dialogs.toList())
        assertEquals(listOf<SheetDestination>(SheetDestination.PlaylistMenu(playList)), f.navigation.sheets.toList())
        assertEquals(listOf<ScreenDestination>(ScreenDestination.PlayListCnt("uuid-1")), f.navigation.pages.toList())
    }

    @Test
    fun personalizeIntentsMapToPages() {
        val f = Fixture()

        f.coordinator.onPersonalizeOutput(PersonalizeOutput.OpenLyricSettings)
        f.coordinator.onPersonalizeOutput(PersonalizeOutput.OpenTheme)

        assertEquals(
            listOf<ScreenDestination>(ScreenDestination.Lyric, ScreenDestination.Theme),
            f.navigation.pages.toList(),
        )
    }

    @Test
    fun detailPresentersMapCrossLinksMenuAndBack() {
        val f = Fixture()

        f.coordinator.onAlbumDetailOutput(AlbumDetailOutput.OpenArtist("artist-a"))
        f.coordinator.onArtistDetailOutput(ArtistDetailOutput.OpenAlbum("album-a"))
        f.coordinator.onPlaylistDetailOutput(PlaylistDetailOutput.OpenMenu(PlayListBean("uuid-1", "playlist", emptyList())))
        f.coordinator.onPlaylistDetailOutput(PlaylistDetailOutput.BackToPlaylistList)

        assertEquals(
            listOf<ScreenDestination>(
                ScreenDestination.SingerCnt("artist-a"),
                ScreenDestination.AlbumCnt("album-a"),
            ),
            f.navigation.pages.toList(),
        )
        assertEquals(
            listOf<SheetDestination>(SheetDestination.PlaylistMenu(PlayListBean("uuid-1", "playlist", emptyList()))),
            f.navigation.sheets.toList(),
        )
        assertEquals(listOf<ScreenDestination>(ScreenDestination.PlayList), f.navigation.popUpTargets.toList())
    }

    @Test
    fun searchIntentsMapToDetailPages() {
        val f = Fixture()

        f.coordinator.onSearchOutput(SearchOutput.OpenAlbum("album-a"))
        f.coordinator.onSearchOutput(SearchOutput.OpenArtist("artist-a"))

        assertEquals(
            listOf<ScreenDestination>(
                ScreenDestination.AlbumCnt("album-a"),
                ScreenDestination.SingerCnt("artist-a"),
            ),
            f.navigation.pages.toList(),
        )
    }

    @Test
    fun tagEditClosePopsTheCurrentPage() {
        val f = Fixture()

        f.coordinator.onSongTagEditOutput(SongTagEditOutput.Close)

        assertEquals(1, f.navigation.popCount)
    }

    @Test
    fun mediaSourceAndSettingsIntentsMapToNavigationAndDialog() {
        val f = Fixture()

        f.coordinator.onMediaSourceOutput(MediaSourceOutput.SourceMissing)
        f.coordinator.onMediaLibrarySettingsOutput(MediaLibrarySettingsOutput.OpenMediaSource("source-2"))
        f.coordinator.onMediaLibrarySettingsOutput(MediaLibrarySettingsOutput.OpenHiddenSongs)
        f.coordinator.onMediaLibrarySettingsOutput(MediaLibrarySettingsOutput.ShowRefreshLocalDialog)

        assertEquals(1, f.navigation.popCount)
        assertEquals(
            listOf<ScreenDestination>(
                ScreenDestination.MediaSource("source-2"),
                ScreenDestination.HiddenSong,
            ),
            f.navigation.pages.toList(),
        )
        assertEquals(
            listOf<DialogDestination>(DialogDestination.RefreshLocalMediaLib),
            f.navigation.dialogs.toList(),
        )
    }

    @Test
    fun albumAndArtistIntentsMapToSearchAndDetailPages() {        val f = Fixture()

        f.coordinator.onAlbumListOutput(AlbumListOutput.OpenAlbumSearch)
        f.coordinator.onAlbumListOutput(AlbumListOutput.OpenAlbum("album-a"))
        f.coordinator.onArtistListOutput(ArtistListOutput.OpenArtistSearch)
        f.coordinator.onArtistListOutput(ArtistListOutput.OpenArtist("artist-a"))

        assertEquals(
            listOf(
                ScreenDestination.Search(SearchScreenTabs.Album),
                ScreenDestination.AlbumCnt("album-a"),
                ScreenDestination.Search(SearchScreenTabs.Singer),
                ScreenDestination.SingerCnt("artist-a"),
            ),
            f.navigation.pages,
        )
    }

    private companion object {
        fun song(path: String) = SongBean(
            coverUrl = null,
            albumName = null,
            artistName = null,
            duration = null,
            data = path,
            dateModified = 0L,
            songName = path,
            size = 0L,
            id = null,
            bitrate = null,
            samplingRate = null,
            lyric = null,
            channels = 2,
            encoder = null,
            genre = null,
            bitDepth = null,
        )
    }
}