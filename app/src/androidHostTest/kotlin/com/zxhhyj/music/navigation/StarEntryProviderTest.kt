package com.zxhhyj.music.navigation

import com.zxhhyj.music.ui.navigation.ScreenDestination
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StarEntryProviderTest {
    private val topLevelKeys: Set<ScreenDestination> = setOf(
        ScreenDestination.MediaLibraryKey,
        ScreenDestination.MoreKey,
        ScreenDestination.SearchKey,
        ScreenDestination.PlayList,
    )

    @Test
    fun compactRootScreensHideTopBarBackButton() {
        assertFalse(
            shouldShowEntryBackButton(
                isCompact = true,
                route = ScreenDestination.MediaLibraryKey,
                topLevelKeys = topLevelKeys,
                activeSubStack = listOf(ScreenDestination.MediaLibraryKey),
            ),
        )
        assertFalse(
            shouldShowEntryBackButton(
                isCompact = true,
                route = ScreenDestination.MoreKey,
                topLevelKeys = topLevelKeys,
                activeSubStack = listOf(ScreenDestination.MoreKey),
            ),
        )
        assertFalse(
            shouldShowEntryBackButton(
                isCompact = true,
                route = ScreenDestination.PlayList,
                topLevelKeys = topLevelKeys,
                activeSubStack = listOf(ScreenDestination.PlayList),
            ),
        )
    }

    @Test
    fun compactPushedPagesAndPushedPlaylistsShowTopBarBackButton() {
        assertTrue(
            shouldShowEntryBackButton(
                isCompact = true,
                route = ScreenDestination.Audio,
                topLevelKeys = topLevelKeys,
                activeSubStack = listOf(ScreenDestination.MoreKey, ScreenDestination.Audio),
            ),
        )
        assertTrue(
            shouldShowEntryBackButton(
                isCompact = true,
                route = ScreenDestination.PlayList,
                topLevelKeys = topLevelKeys,
                activeSubStack = listOf(ScreenDestination.MediaLibraryKey, ScreenDestination.PlayList),
            ),
        )
    }

    @Test
    fun wideScreenNeverUsesEntryBackButton() {
        assertFalse(
            shouldShowEntryBackButton(
                isCompact = false,
                route = ScreenDestination.Audio,
                topLevelKeys = topLevelKeys,
                activeSubStack = listOf(ScreenDestination.MoreKey, ScreenDestination.Audio),
            ),
        )
    }
}
