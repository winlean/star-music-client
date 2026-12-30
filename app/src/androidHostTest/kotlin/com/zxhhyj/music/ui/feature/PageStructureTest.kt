package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.ui.dialog.validPlaylistName
import com.zxhhyj.music.ui.navigation.ScreenDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageStructureTest {
    @Test
    fun settingsKeepOneEntryPerGroupAndRespectOptionalFeatures() {
        val base = settingsLinks(supportsDownloads = false, showLab = false).map { it.route }
        assertEquals(
            listOf(
                ScreenDestination.Account, ScreenDestination.Stats, ScreenDestination.Audio,
                ScreenDestination.Personalize, ScreenDestination.MediaLibrarySettings, ScreenDestination.About,
            ),
            base,
        )
        val optional = settingsLinks(supportsDownloads = true, showLab = true).map { it.route }
        assertEquals(listOf(ScreenDestination.Downloads, ScreenDestination.Lab), optional - base.toSet())
    }

    @Test
    fun audioPathAndEqMenuEntriesAreOptional() {
        val browser = playerMenuActions(equalizerAvailable = false, audioPathAvailable = false)
        assertTrue(browser.none { it.id.startsWith("audio.") })
        val pure = playerMenuActions(equalizerAvailable = false, audioPathAvailable = true)
        assertEquals(ScreenDestination.AudioOutput, (pure.single { it.id == "audio.path" }.target as PlayerMenuTarget.OpenPage).route)
        assertTrue(pure.none { it.id == "audio.equalizer" })
        val normal = playerMenuActions(equalizerAvailable = true, audioPathAvailable = true)
        assertTrue(normal.any { it.id == "audio.equalizer" })
    }

    @Test
    fun devicePlaybackRowsDoNotDuplicateEffects() {
        val common = playbackSettingRows().map { it.id }
        assertEquals(listOf("playback.auto-play", "playback.memory"), common)
        val native = playbackSettingRows(listOf(AllowConcurrentPlaybackSettingRow)).map { it.id }
        assertEquals(common + "playback.audio-focus", native)
        val combined = native + audioEffectSettingRows(true, true).map { it.id }
        assertEquals(combined.distinct(), combined)
        assertTrue(audioEffectSettingRows(false, false).isEmpty())
    }

    @Test
    fun personalizationKeepsTheLabelSwitchAndOptionalDeviceSettingsWithoutPreview() {
        assertEquals(listOf("home-layout", "sound-quality-label", "lyric-settings"), personalizeSections().map { it.id })
        val extra = PersonalizeSection("device", 20, "appearance") { }
        val sorted = personalizeSections(listOf(extra)).sortedBy { it.order }
        assertEquals(listOf("home-layout", "sound-quality-label", "device", "lyric-settings"), sorted.map { it.id })
    }

    @Test
    fun bothPlaylistActionsUseTheSameNameLimit() {
        assertFalse(validPlaylistName("  "))
        assertTrue(validPlaylistName("声".repeat(16)))
        assertFalse(validPlaylistName("声".repeat(17)))
    }
}
