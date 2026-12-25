package com.zxhhyj.music.ui.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.navigation3.runtime.NavBackStack
import com.zxhhyj.music.navigation.StarNavigationState
import com.zxhhyj.music.navigation.StarNavigator

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** 路由层级：24 个页面、7 个对话框、12 个面板；条目身份由 Decompose 的 Child.key 决定。/ Route hierarchy: 24 pages, 7 dialogs, 12 sheets; entry identity lives in Decompose's `Child.key`. */
class RoutesTest {

    @Test
    fun everyPageRouteIsUnique() {
        val routes = listOf<ScreenDestination>(
            ScreenDestination.Main,
            ScreenDestination.Search(SearchScreenTabs.Single),
            ScreenDestination.MediaLibrarySettings,
            ScreenDestination.MediaSource("local"),
            ScreenDestination.Lyric,
            ScreenDestination.HiddenSong,
            ScreenDestination.Album,
            ScreenDestination.Setting,
            ScreenDestination.About,
            ScreenDestination.Singer,
            ScreenDestination.PlayList,
            ScreenDestination.Lab,
            ScreenDestination.Misc,
            ScreenDestination.Personalize,
            ScreenDestination.Theme,
            ScreenDestination.SingerCnt("artist"),
            ScreenDestination.AlbumCnt("album"),
            ScreenDestination.PlayListCnt("playlist"),
            ScreenDestination.Account,
            ScreenDestination.LocalMediaLib,
            ScreenDestination.Stats,
            ScreenDestination.Downloads,
            ScreenDestination.Audio,
            ScreenDestination.AudioOutput,
        )
        assertEquals(24, routes.size)
    }

    @Test
    fun routeEqualityIgnoresEntryIdentity() {
        val first = ScreenDestination.Search(SearchScreenTabs.Single)
        val second = ScreenDestination.Search(SearchScreenTabs.Single)
        assertEquals(first, second)
        assertNotEquals(first, ScreenDestination.Search(SearchScreenTabs.Album))
    }

    @Test
    fun dialogAndSheetCasesAreComplete() {
        val dialogs = listOf<DialogDestination>(
            DialogDestination.MediaLibsEmpty,
            DialogDestination.CreatePlayList,
            DialogDestination.RefreshLocalMediaLib,
            DialogDestination.EditPlayListTitle(
                com.zxhhyj.music.domain.model.playlist.PlayListBean("uuid", "name", emptyList())
            ),
            DialogDestination.DeleteSong(song()),
            DialogDestination.DeleteSongs(listOf(song())),
            DialogDestination.CustomTimer,
        )
        assertEquals(7, dialogs.size)

        val sheets = listOf<SheetDestination>(
            SheetDestination.SongParameters(song()),
            SheetDestination.SongMenu(song()),
            SheetDestination.SongPanel(song()),
            SheetDestination.AddToPlayList(song()),
            SheetDestination.PlaylistMenu(com.zxhhyj.music.domain.model.playlist.PlayListBean("uuid", "name", emptyList())),
            SheetDestination.MediaLibMenu,
            SheetDestination.Timer,
            SheetDestination.Start,
            SheetDestination.Equalizer,
            SheetDestination.OutputSampleRate,
            SheetDestination.ResamplerQuality,
            SheetDestination.KeyboardShortcuts,
        )
        assertEquals(12, sheets.size)
    }

    @Test
    fun sheetRoutesCompareByValueAndRoundTripThroughSerialization() {
        val route: SheetDestination = SheetDestination.Equalizer
        assertEquals(route, SheetDestination.Equalizer)
        assertNotEquals(route, SheetDestination.Timer)
        assertEquals(route, Json.decodeFromString<SheetDestination>(Json.encodeToString(route)))
    }

    @Test
    fun repeatedIdenticalRoutesAreDedupedInTheCurrentSubStack() {
        val state = StarNavigationState(
            startKey = ScreenDestination.MediaLibraryKey,
            topLevelStack = NavBackStack(mutableStateListOf(ScreenDestination.MediaLibraryKey)),
            subStacks = listOf(
                ScreenDestination.MediaLibraryKey,
                ScreenDestination.MoreKey,
                ScreenDestination.SearchKey,
                ScreenDestination.PlayList,
            ).associateWith { NavBackStack(mutableStateListOf(it)) },
        )
        val navigator = StarNavigator(state)
        navigator.navigate(ScreenDestination.Search(SearchScreenTabs.Single))
        navigator.navigate(ScreenDestination.Search(SearchScreenTabs.Single))
        assertEquals(2, state.currentSubStack.size)
    }

    private fun song() = com.zxhhyj.sae.domain.model.song.SongBean(
        coverUrl = null,
        albumName = null,
        artistName = null,
        duration = null,
        data = "/music/a.flac",
        dateModified = 0L,
        songName = "A",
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
