package com.zxhhyj.music.ui.screen.main

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** 主导航始终单选，同名歌单按 UUID 区分。 / Primary navigation is exclusive, and same-name playlists are distinguished by UUID. */
class MainNavigationTest {
    private val playlists = listOf(
        PlayListBean(
            uuid = "00000000-0000-4000-8000-000000000001",
            name = "Shared playlist name",
            songDataList = emptyList(),
        ),
        PlayListBean(
            uuid = "00000000-0000-4000-8000-000000000002",
            name = "Shared playlist name",
            songDataList = emptyList(),
        ),
    )

    @Test
    fun primaryNavigationContainsBrowsingSections() {
        assertEquals(
            listOf(
                MainNavigationItem.Library,
                MainNavigationItem.Search,
                MainNavigationItem.Playlists,
                MainNavigationItem.More,
            ),
            MainNavigationItem.entries.toList(),
        )
    }

    @Test
    fun homeTabsSelectExactlyOnePrimaryItem() {
        val cases = listOf(
            HomeNavigationDestination.MediaLib to MainNavigationItem.Library,
            HomeNavigationDestination.More to MainNavigationItem.More,
        )
        for ((home, expected) in cases) {
            assertEquals(
                listOf(expected),
                selected(ScreenDestination.Main, home),
                "screen=Main, home=$home",
            )
        }
    }

    @Test
    fun destinationsSelectExactlyOneParentCategoryWithoutHomeTabFallback() {
        for (home in HomeNavigationDestination.entries) {
            for ((screen, expected) in destinationCases()) {
                assertEquals(
                    listOf(expected),
                    selected(screen, home),
                    "screen=$screen, home=$home",
                )
            }
        }
    }

    @Test
    fun sameNamePlaylistDetailsSelectOnlyTheirMatchingUuid() {
        assertEquals(playlists[0].name, playlists[1].name)
        assertNotEquals(playlists[0].uuid, playlists[1].uuid)

        val cases = playlists.map { playlist ->
            ScreenDestination.PlayListCnt(playlist.uuid) to listOf(playlist.uuid)
        } + listOf(
            ScreenDestination.PlayListCnt("00000000-0000-4000-8000-000000000003") to emptyList(),
            ScreenDestination.PlayListCnt(playlists[0].name) to emptyList(),
            ScreenDestination.PlayListCnt("") to emptyList(),
        )
        for ((screen, expected) in cases) {
            assertEquals(expected, selectedPlaylistIds(screen), "screen=$screen")
        }
    }

    @Test
    fun playlistIndexAndOtherScreensNeverSelectAnIndividualPlaylist() {
        val screens = listOf(ScreenDestination.Main) + destinationCases().map { it.first }
        for (screen in screens.filterNot { it is ScreenDestination.PlayListCnt }) {
            assertEquals(emptyList(), selectedPlaylistIds(screen), "screen=$screen")
        }
    }

    /** 每类路由都覆盖索引与详情，设置和来源统一归入「更多」。 / Cover category indexes and details, with settings and sources grouped under More. */
    private fun destinationCases(): List<Pair<ScreenDestination, MainNavigationItem>> = listOf(
        ScreenDestination.Album to MainNavigationItem.Library,
        ScreenDestination.AlbumCnt("Fixture album") to MainNavigationItem.Library,
        ScreenDestination.Singer to MainNavigationItem.Library,
        ScreenDestination.SingerCnt("Fixture artist") to MainNavigationItem.Library,
        ScreenDestination.PlayList to MainNavigationItem.Playlists,
        ScreenDestination.PlayListCnt(playlists[0].uuid) to MainNavigationItem.Playlists,
        ScreenDestination.PlayListCnt(playlists[1].uuid) to MainNavigationItem.Playlists,
        ScreenDestination.MediaLibrarySettings to MainNavigationItem.More,
        ScreenDestination.LocalMediaLib to MainNavigationItem.More,
        ScreenDestination.MediaSource("local") to MainNavigationItem.More,
        ScreenDestination.MediaSource("cloud") to MainNavigationItem.More,
        ScreenDestination.MediaSource("unknown-source") to MainNavigationItem.More,
        ScreenDestination.Lyric to MainNavigationItem.More,
        ScreenDestination.HiddenSong to MainNavigationItem.More,
        ScreenDestination.Setting to MainNavigationItem.More,
        ScreenDestination.About to MainNavigationItem.More,
        ScreenDestination.Lab to MainNavigationItem.More,
        ScreenDestination.Misc to MainNavigationItem.More,
        ScreenDestination.Personalize to MainNavigationItem.More,
        ScreenDestination.Theme to MainNavigationItem.More,
        ScreenDestination.Account to MainNavigationItem.More,
        ScreenDestination.Stats to MainNavigationItem.More,
        ScreenDestination.Downloads to MainNavigationItem.More,
        ScreenDestination.Audio to MainNavigationItem.More,
        ScreenDestination.AudioOutput to MainNavigationItem.More,
    ) + SearchScreenTabs.entries.map { tab ->
        ScreenDestination.Search(tab) to MainNavigationItem.Search
    }

    private fun selected(screen: ScreenDestination, home: HomeNavigationDestination) =
        MainNavigationItem.entries.filter { it.isSelected(screen, home) }

    private fun selectedPlaylistIds(screen: ScreenDestination) =
        playlists.filter { isPlaylistSelected(screen, it.uuid) }.map { it.uuid }
}
