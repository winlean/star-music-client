package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.settings.LibraryShortcut
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.ic_material_album
import com.zxhhyj.music.resources.ic_material_keyboard_arrow_right
import com.zxhhyj.music.resources.ic_material_mic
import com.zxhhyj.music.resources.ic_material_playlist_play
import com.zxhhyj.music.resources.ic_material_source
import com.zxhhyj.music.resources.library_playlists
import com.zxhhyj.music.resources.media_section_sources
import com.zxhhyj.music.resources.singer
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

val LibraryShortcut.title
    get() = when (this) {
        LibraryShortcut.Albums -> Res.string.album
        LibraryShortcut.Artists -> Res.string.singer
        LibraryShortcut.Playlists -> Res.string.library_playlists
        LibraryShortcut.Sources -> Res.string.media_section_sources
    }

val LibraryShortcut.icon
    get() = when (this) {
        LibraryShortcut.Albums -> Res.drawable.ic_material_album
        LibraryShortcut.Artists -> Res.drawable.ic_material_mic
        LibraryShortcut.Playlists -> Res.drawable.ic_material_playlist_play
        LibraryShortcut.Sources -> Res.drawable.ic_material_source
    }

@Composable
internal fun LibraryShortcuts(
    entries: List<LibraryShortcut>,
    modifier: Modifier = Modifier,
    onOpen: (LibraryShortcut) -> Unit,
) {
    AppCard(modifier = modifier.fillMaxWidth(), backgroundColor = StarTheme.colors.surface) {
        Column {
            entries.forEachIndexed { index, entry ->
                if (index > 0) ItemDivider()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onOpen(entry) }
                        .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                ) {
                    ShortcutIcon(entry)
                    Text(stringResource(entry.title), modifier = Modifier.weight(1f), style = StarTheme.typography.body)
                    Icon(
                        vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
                        contentDescription = null,
                        tint = StarTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortcutIcon(entry: LibraryShortcut) {
    Icon(
        vectorResource(entry.icon),
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        tint = StarTheme.colors.primary,
    )
}
