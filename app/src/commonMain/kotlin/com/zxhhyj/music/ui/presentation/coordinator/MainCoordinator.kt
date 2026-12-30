package com.zxhhyj.music.ui.presentation.coordinator

import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.feature.browse.api.AlbumListOutput
import com.zxhhyj.music.feature.browse.api.AlbumDetailOutput
import com.zxhhyj.music.feature.medialibrary.api.MediaLibraryOutput
import com.zxhhyj.music.feature.medialibrary.api.MediaLibrarySettingsOutput
import com.zxhhyj.music.feature.medialibrary.api.MediaSourceOutput
import com.zxhhyj.music.ui.presentation.personalize.PersonalizeOutput
import com.zxhhyj.music.feature.playlist.api.PlaylistListOutput
import com.zxhhyj.music.feature.playlist.api.PlaylistDetailOutput
import com.zxhhyj.music.ui.presentation.settings.SettingsOutput
import com.zxhhyj.music.feature.search.api.SearchOutput
import com.zxhhyj.music.feature.browse.api.ArtistListOutput
import com.zxhhyj.music.feature.browse.api.ArtistDetailOutput
import com.zxhhyj.music.ui.presentation.tagedit.SongTagEditOutput

/**
 * 主协调器：持有各页面的 presenter，并把类型化的输出映射成页面栈与浮层操作。
 *
 * 只依赖 AppNavigation 与各 gateway，不依赖 Compose、Navigation 3 和外壳，
 * 因此映射逻辑可以单独测试。
 */
class MainCoordinator(
    private val navigation: AppNavigation,
) {


    /**
     * 媒体库输出：打开对应页面，或弹出浮层、对话框。
     */
    fun onMediaLibraryOutput(output: MediaLibraryOutput) {
        when (output) {
            MediaLibraryOutput.OpenSearch -> navigation.openPage(ScreenDestination.Search(SearchScreenTabs.Single))
            MediaLibraryOutput.OpenPlaylists -> navigation.openPage(ScreenDestination.PlayList)
            MediaLibraryOutput.OpenAlbums -> navigation.openPage(ScreenDestination.Album)
            MediaLibraryOutput.OpenSingers -> navigation.openPage(ScreenDestination.Singer)
            is MediaLibraryOutput.OpenAlbum -> navigation.openPage(ScreenDestination.AlbumCnt(output.name))
            is MediaLibraryOutput.OpenArtist -> navigation.openPage(ScreenDestination.SingerCnt(output.name))
            MediaLibraryOutput.OpenHomeLayout -> navigation.showSheet(SheetDestination.LibraryLayout)
            MediaLibraryOutput.OpenLibrarySettings -> navigation.openPage(ScreenDestination.MediaLibrarySettings)
            MediaLibraryOutput.OpenLibraryMenu -> navigation.showSheet(SheetDestination.MediaLibMenu)
            is MediaLibraryOutput.RequestDeleteSongs ->
                navigation.showDialog(DialogDestination.DeleteSongs(output.songs))
        }
    }

    fun onSettingsOutput(output: SettingsOutput) {
        when (output) {
            is SettingsOutput.OpenPage -> navigation.openPage(output.route)
        }
    }

    fun onPlaylistListOutput(output: PlaylistListOutput) {
        when (output) {
            PlaylistListOutput.OpenCreatePlaylist -> navigation.showDialog(DialogDestination.CreatePlayList)
            is PlaylistListOutput.OpenPlaylistMenu -> navigation.showSheet(SheetDestination.PlaylistMenu(output.playList))
            is PlaylistListOutput.OpenPlaylistDetail -> navigation.openPage(ScreenDestination.PlayListCnt(output.id))
        }
    }

    fun onAlbumListOutput(output: AlbumListOutput) {
        when (output) {
            AlbumListOutput.OpenAlbumSearch -> navigation.openPage(ScreenDestination.Search(SearchScreenTabs.Album))
            is AlbumListOutput.OpenAlbum -> navigation.openPage(ScreenDestination.AlbumCnt(output.name))
        }
    }

    fun onArtistListOutput(output: ArtistListOutput) {
        when (output) {
            ArtistListOutput.OpenArtistSearch -> navigation.openPage(ScreenDestination.Search(SearchScreenTabs.Singer))
            is ArtistListOutput.OpenArtist -> navigation.openPage(ScreenDestination.SingerCnt(output.name))
        }
    }

    fun onPersonalizeOutput(output: PersonalizeOutput) {
        when (output) {
            PersonalizeOutput.OpenHomeLayout -> navigation.showSheet(SheetDestination.LibraryLayout)
            PersonalizeOutput.OpenLyricSettings -> navigation.openPage(ScreenDestination.Lyric)
        }
    }

    fun onAlbumDetailOutput(output: AlbumDetailOutput) {
        when (output) {
            is AlbumDetailOutput.OpenArtist -> navigation.openPage(ScreenDestination.SingerCnt(output.name))
        }
    }

    fun onArtistDetailOutput(output: ArtistDetailOutput) {
        when (output) {
            is ArtistDetailOutput.OpenAlbum -> navigation.openPage(ScreenDestination.AlbumCnt(output.name))
        }
    }

    fun onPlaylistDetailOutput(output: PlaylistDetailOutput) {
        when (output) {
            is PlaylistDetailOutput.OpenMenu -> navigation.showSheet(SheetDestination.PlaylistMenu(output.playList))
            PlaylistDetailOutput.BackToPlaylistList -> navigation.popUpTo(ScreenDestination.PlayList)
        }
    }

    fun onSearchOutput(output: SearchOutput) {
        when (output) {
            is SearchOutput.OpenAlbum -> navigation.openPage(ScreenDestination.AlbumCnt(output.name))
            is SearchOutput.OpenArtist -> navigation.openPage(ScreenDestination.SingerCnt(output.name))
        }
    }

    fun onSongTagEditOutput(output: SongTagEditOutput) {
        when (output) {
            SongTagEditOutput.Close -> navigation.popPage()
        }
    }

    fun onMediaSourceOutput(output: MediaSourceOutput) {
        when (output) {
            MediaSourceOutput.SourceMissing -> navigation.popPage()
            MediaSourceOutput.OpenAccount -> navigation.openPage(ScreenDestination.Account)
        }
    }

    fun onMediaLibrarySettingsOutput(output: MediaLibrarySettingsOutput) {
        when (output) {
            is MediaLibrarySettingsOutput.OpenMediaSource -> navigation.openPage(ScreenDestination.MediaSource(output.id))
            MediaLibrarySettingsOutput.OpenHiddenSongs -> navigation.openPage(ScreenDestination.HiddenSong)
            MediaLibrarySettingsOutput.OpenAccount -> navigation.openPage(ScreenDestination.Account)
            MediaLibrarySettingsOutput.ShowRefreshLocalDialog ->
                navigation.showDialog(DialogDestination.RefreshLocalMediaLib)
        }
    }
}
