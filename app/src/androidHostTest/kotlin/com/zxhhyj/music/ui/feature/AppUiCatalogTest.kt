package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.navigation.SheetDestination
import kotlin.test.Test
import kotlin.test.assertEquals

/** 共享 UI 目录的装配行为。 / Assembly behavior of the shared UI catalogs. */
class AppUiCatalogTest {

    @Test
    fun primaryNavigationKeepsItsIdsTargetsAndCompactOrder() {
        val entries = StarPrimaryNavigation

        assertEquals(listOf("library", "search", "playlists", "settings"), entries.map { it.id })
        assertEquals(
            listOf("library", "settings"),
            entries.filter { it.compactOrder != null }.sortedBy { it.compactOrder }.map { it.id },
        )
        assertEquals(
            listOf(
                PrimaryNavTarget.Home(HomeNavigationDestination.MediaLib),
                PrimaryNavTarget.Screen(ScreenDestination.Search(SearchScreenTabs.Single)),
                PrimaryNavTarget.Screen(ScreenDestination.PlayList),
                PrimaryNavTarget.Home(HomeNavigationDestination.More),
            ),
            entries.map { it.target },
        )
    }

    @Test
    fun settingsLinksKeepTheSharedGroupsAndOrder() {
        val ids = StarSettingsLinks
            .sortedWith(compareBy({ it.group }, { it.order }))
            .map { it.id }

        assertEquals(
            listOf("account", "stats", "downloads", "audio", "personalize", "media-library", "misc", "about"),
            ids,
        )
    }

    @Test
    fun settingsLinksHideUnsupportedDownloadsAndEmptyLab() {
        assertEquals(
            listOf("account", "stats", "audio", "personalize", "media-library", "misc", "about"),
            settingsLinks(supportsDownloads = false, showLab = false)
                .sortedWith(compareBy({ it.group }, { it.order }))
                .map { it.id },
        )
        assertEquals(
            listOf("account", "stats", "downloads", "audio", "personalize", "media-library", "lab", "misc", "about"),
            settingsLinks(supportsDownloads = true, showLab = true)
                .sortedWith(compareBy({ it.group }, { it.order }))
                .map { it.id },
        )
    }

    @Test
    fun labSettingsAreEmptyAfterRemovingEInkMode() {
        assertEquals(emptyList(), StarLabSettingRows)
    }

    @Test
    fun playbackRowsOnlyAddBackendCapabilityRows() {
        assertEquals(listOf(0, 50), playbackSettingRows(false, false).map { it.order })
        assertEquals(listOf(0, 20, 21, 50), playbackSettingRows(true, false).map { it.order })
        assertEquals(listOf(0, 20, 21, 30, 31, 50), playbackSettingRows(true, true).map { it.order })
        assertEquals(
            listOf(0, 10, 20, 21, 30, 31, 50),
            playbackSettingRows(true, true, extra = listOf(SettingsRow("test.extra", 10) {})).map { it.order },
        )
    }

    @Test
    fun audioEffectRowsAreOnlyExposedForSupportedBackends() {
        assertEquals(emptyList(), audioEffectSettingRows(supportsCrossfade = false, supportsSpatial = false))
        assertEquals(listOf(20, 21), audioEffectSettingRows(supportsCrossfade = true, supportsSpatial = false).map { it.order })
        assertEquals(
            listOf(20, 21, 30, 31),
            audioEffectSettingRows(supportsCrossfade = true, supportsSpatial = true).map { it.order },
        )
    }

    @Test
    fun personalizeSectionsMergeSharedAndPlatformExtras() {
        assertEquals(listOf(10, 30, 40, 50), personalizeSections().map { it.order })
        // 宿主按 order 渲染；目录本身只负责合并。 / The host renders by order; the catalog only merges.
        assertEquals(
            listOf(10, 20, 30, 40, 50),
            personalizeSections(listOf(PersonalizeSection("extra", 20, "appearance") {}))
                .sortedBy { it.order }
                .map { it.order },
        )
    }

    @Test
    fun playerMenuOnlyAddsTheEqualizerWhenThePlayerProvidesIt() {
        assertEquals(listOf("playback.timer", "playback.lyrics"), playerMenuActions(false).map { it.id })

        val withEqualizer = playerMenuActions(true)
        assertEquals(listOf("playback.timer", "playback.lyrics", "audio.equalizer"), withEqualizer.map { it.id })
        assertEquals(
            PlayerMenuTarget.ReplaceWithSheet(SheetDestination.Equalizer),
            withEqualizer.single { it.id == "audio.equalizer" }.target,
        )
    }
}
