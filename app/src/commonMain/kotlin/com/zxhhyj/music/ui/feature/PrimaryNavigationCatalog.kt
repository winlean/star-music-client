package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_miscellaneous_services
import com.zxhhyj.music.resources.ic_material_more_horiz
import com.zxhhyj.music.resources.ic_material_playlist_play
import com.zxhhyj.music.resources.ic_material_search
import com.zxhhyj.music.resources.ic_material_source
import com.zxhhyj.music.resources.media_lib
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.play_list
import com.zxhhyj.music.resources.search
import com.zxhhyj.music.resources.settings
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.screen.main.MainNavigationItem
import com.zxhhyj.music.ui.screen.main.isSelected

/** 共享主导航的四个固定入口。 / The four fixed entries of the shared primary navigation. */
internal val StarPrimaryNavigation: List<PrimaryNavEntry> = listOf(
    PrimaryNavEntry(
        id = "library",
        target = PrimaryNavTarget.Home(HomeNavigationDestination.MediaLib),
        appearance = PrimaryNavAppearance(
            Res.string.media_lib,
            Res.drawable.ic_material_source,
            HomeNavigationDestination.MediaLib.name,
        ),
        compactOrder = 0,
        isSelected = { screen, home -> MainNavigationItem.Library.isSelected(screen, home) },
    ),
    PrimaryNavEntry(
        id = "search",
        target = PrimaryNavTarget.Screen(ScreenDestination.Search(SearchScreenTabs.Single)),
        appearance = PrimaryNavAppearance(Res.string.search, Res.drawable.ic_material_search),
        isSelected = { screen, home -> MainNavigationItem.Search.isSelected(screen, home) },
    ),
    PrimaryNavEntry(
        id = "playlists",
        target = PrimaryNavTarget.Screen(ScreenDestination.PlayList),
        appearance = PrimaryNavAppearance(Res.string.play_list, Res.drawable.ic_material_playlist_play),
        section = PrimaryNavSection.Playlists,
        isSelected = { screen, home -> MainNavigationItem.Playlists.isSelected(screen, home) },
    ),
    PrimaryNavEntry(
        id = "settings",
        target = PrimaryNavTarget.Home(HomeNavigationDestination.More),
        appearance = PrimaryNavAppearance(
            Res.string.settings,
            Res.drawable.ic_material_miscellaneous_services,
        ),
        compactOrder = 2,
        compactAppearance = PrimaryNavAppearance(
            Res.string.more,
            Res.drawable.ic_material_more_horiz,
            HomeNavigationDestination.More.name,
        ),
        section = PrimaryNavSection.Footer,
        isSelected = { screen, home -> MainNavigationItem.More.isSelected(screen, home) },
    ),
)
