package com.zxhhyj.music.domain.settings

import com.zxhhyj.music.data.settings.settingsJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryHomeLayoutTest {
    @Test
    fun missingPreferencesShowAllShortcutsAndTheOriginalSongList() {
        val layout = settingsJson.decodeFromString(LibraryHomeLayout.serializer(), "{}")
        assertEquals(ShortcutStyle.List, layout.shortcutStyle)
        assertEquals(LibraryView.Songs, layout.view)
        assertTrue(layout.showContent)
        assertEquals(
            listOf(LibraryShortcut.Albums, LibraryShortcut.Artists, LibraryShortcut.Playlists, LibraryShortcut.Sources),
            layout.visibleShortcuts,
        )
    }

    @Test
    fun previouslySavedIconLayoutOpensAsAListAndKeepsCustomChoices() {
        val old = """{"shortcutStyle":"Icons","hiddenShortcuts":["Artists"],"view":"LargeSongs"}"""
        val layout = settingsJson.decodeFromString(LibraryHomeLayout.serializer(), old)
        assertEquals(ShortcutStyle.List, layout.shortcutStyle)
        assertEquals(LibraryView.LargeSongs, layout.view)
        assertEquals(setOf(LibraryShortcut.Artists), layout.hiddenShortcuts)
        assertEquals(layout, settingsJson.decodeFromString(LibraryHomeLayout.serializer(), old.replace("Icons", "List")))
    }

    @Test
    fun hidingTheListPreservesIndividualChoicesAndOrder() {
        val layout = LibraryHomeLayout()
            .withShortcut(LibraryShortcut.Albums, false)
            .withShortcut(LibraryShortcut.Sources, false)
        val hidden = layout.copy(shortcutStyle = ShortcutStyle.Hidden)
        assertTrue(hidden.visibleShortcuts.isEmpty())
        val restored = hidden.copy(shortcutStyle = ShortcutStyle.List).withShortcut(LibraryShortcut.Sources, true)
        assertEquals(
            listOf(LibraryShortcut.Artists, LibraryShortcut.Playlists, LibraryShortcut.Sources),
            restored.visibleShortcuts,
        )
        assertEquals(layout.copy(shortcutStyle = ShortcutStyle.List), restored.withShortcut(LibraryShortcut.Sources, false))
    }

    @Test
    fun everyContentModeSurvivesHidingBothSectionsAndReloadingPreferences() {
        LibraryView.entries.forEach { mode ->
            val original = LibraryHomeLayout(
                shortcutStyle = ShortcutStyle.List,
                hiddenShortcuts = LibraryShortcut.entries.toSet(),
                view = mode,
                showContent = false,
            )
            val json = settingsJson.encodeToString(LibraryHomeLayout.serializer(), original)
            val saved = settingsJson.decodeFromString(LibraryHomeLayout.serializer(), json)
            assertEquals(original, saved)
            assertTrue(saved.visibleShortcuts.isEmpty())
            assertEquals(mode, saved.copy(showContent = true).view)
        }
    }
}
