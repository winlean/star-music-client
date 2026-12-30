package com.zxhhyj.music.domain.settings

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@Serializable
enum class LibraryShortcut { Albums, Artists, Playlists, Sources }

@OptIn(ExperimentalSerializationApi::class)
@Serializable
enum class ShortcutStyle {
    // Preserve other home preferences saved by the short-lived icon layout.
    @JsonNames("Icons") List,
    Hidden,
}

@Serializable
enum class LibraryView { Songs, Albums, Artists, LargeSongs }

/** Only presentation is stored here. Hiding an entry never disables a source or filters the catalog. */
@Serializable
data class LibraryHomeLayout(
    val shortcutStyle: ShortcutStyle = ShortcutStyle.List,
    val hiddenShortcuts: Set<LibraryShortcut> = emptySet(),
    val view: LibraryView = LibraryView.Songs,
    val showContent: Boolean = true,
) {
    val visibleShortcuts: List<LibraryShortcut>
        get() = if (shortcutStyle == ShortcutStyle.Hidden) emptyList()
        else LibraryShortcut.entries.filterNot { it in hiddenShortcuts }

    fun withShortcut(entry: LibraryShortcut, visible: Boolean) = copy(
        hiddenShortcuts = if (visible) hiddenShortcuts - entry else hiddenShortcuts + entry,
    )
}
