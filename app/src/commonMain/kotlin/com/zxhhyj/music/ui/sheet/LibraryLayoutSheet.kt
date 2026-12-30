package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.settings.LibraryHomeLayout
import com.zxhhyj.music.domain.settings.LibraryShortcut
import com.zxhhyj.music.domain.settings.LibraryView
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.domain.settings.ShortcutStyle
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.ic_material_album
import com.zxhhyj.music.resources.ic_material_format_list_bulleted
import com.zxhhyj.music.resources.ic_material_library_music
import com.zxhhyj.music.resources.ic_material_mic
import com.zxhhyj.music.resources.library_home_layout
import com.zxhhyj.music.resources.library_large_songs
import com.zxhhyj.music.resources.library_shortcuts
import com.zxhhyj.music.resources.library_show_content
import com.zxhhyj.music.resources.settings_reset_defaults
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.resources.single
import com.zxhhyj.music.ui.screen.medialib.icon
import com.zxhhyj.music.ui.screen.medialib.title
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSwitcher
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun LibraryLayoutSheet() {
    val layout = SettingsController.HomeLayout
    MusicMenuList(
        title = stringResource(Res.string.library_home_layout),
        trailing = {
            Text(
                stringResource(Res.string.settings_reset_defaults),
                modifier = Modifier.clickable(role = Role.Button) { SettingsController.HomeLayout = LibraryHomeLayout() }
                    .padding(vertical = StarTheme.spacing.md, horizontal = StarTheme.spacing.xs),
                color = StarTheme.colors.primary,
                style = StarTheme.typography.label,
            )
        },
    ) {
        item {
            RoundColumn {
                ItemSwitcher(
                    text = { Text(stringResource(Res.string.library_show_content)) },
                    subText = {},
                    checked = layout.showContent,
                    onCheckedChange = { SettingsController.HomeLayout = layout.copy(showContent = it) },
                )
                if (layout.showContent) {
                    LibraryViewPicker(layout.view) { SettingsController.HomeLayout = layout.copy(view = it) }
                }
            }
        }
        item {
            ItemSpacer()
            RoundColumn {
                ItemSwitcher(
                    text = { Text(stringResource(Res.string.library_shortcuts)) },
                    subText = {},
                    checked = layout.shortcutStyle == ShortcutStyle.List,
                    onCheckedChange = { visible ->
                        SettingsController.HomeLayout = layout.copy(
                            shortcutStyle = if (visible) ShortcutStyle.List else ShortcutStyle.Hidden,
                        )
                    },
                )
                if (layout.shortcutStyle == ShortcutStyle.List) {
                    LibraryShortcut.entries.forEach { entry ->
                        ItemDivider()
                        ItemSwitcher(
                            icon = { Icon(vectorResource(entry.icon), contentDescription = null) },
                            text = { Text(stringResource(entry.title)) },
                            subText = {},
                            checked = entry !in layout.hiddenShortcuts,
                            onCheckedChange = { SettingsController.HomeLayout = layout.withShortcut(entry, it) },
                        )
                    }
                }
            }
            ItemSpacer()
        }
    }
}

@Composable
private fun LibraryViewPicker(view: LibraryView, onSelect: (LibraryView) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectableGroup()
            .padding(horizontal = StarTheme.spacing.sm).padding(bottom = StarTheme.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
    ) {
        LibraryView.entries.forEach { option ->
            val (icon, title) = when (option) {
                LibraryView.Songs -> Res.drawable.ic_material_format_list_bulleted to Res.string.single
                LibraryView.Albums -> Res.drawable.ic_material_album to Res.string.album
                LibraryView.Artists -> Res.drawable.ic_material_mic to Res.string.singer
                LibraryView.LargeSongs -> Res.drawable.ic_material_library_music to Res.string.library_large_songs
            }
            val active = option == view
            val tint = if (active) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(StarTheme.shapes.card)
                    .background(if (active) tint.copy(alpha = 0.1f) else Color.Transparent)
                    .selectable(active, role = Role.Tab) { onSelect(option) }
                    .heightIn(min = 64.dp).padding(vertical = StarTheme.spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs, Alignment.CenterVertically),
            ) {
                Icon(vectorResource(icon), null, modifier = Modifier.size(24.dp), tint = tint)
                Text(stringResource(title), color = tint, style = StarTheme.typography.label, textAlign = TextAlign.Center)
            }
        }
    }
}
