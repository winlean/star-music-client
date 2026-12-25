package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.platform.usesMacShortcutSymbols
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.shortcuts_action_back_forward
import com.zxhhyj.music.resources.shortcuts_action_close
import com.zxhhyj.music.resources.shortcuts_action_help
import com.zxhhyj.music.resources.shortcuts_action_mute
import com.zxhhyj.music.resources.shortcuts_action_nav_tabs
import com.zxhhyj.music.resources.shortcuts_action_play_mode
import com.zxhhyj.music.resources.shortcuts_action_play_pause
import com.zxhhyj.music.resources.shortcuts_action_prev_next
import com.zxhhyj.music.resources.shortcuts_action_queue
import com.zxhhyj.music.resources.shortcuts_action_search
import com.zxhhyj.music.resources.shortcuts_action_seek_long
import com.zxhhyj.music.resources.shortcuts_action_seek_short
import com.zxhhyj.music.resources.shortcuts_action_settings
import com.zxhhyj.music.resources.shortcuts_action_volume
import com.zxhhyj.music.resources.shortcuts_section_navigation
import com.zxhhyj.music.resources.shortcuts_section_playback
import com.zxhhyj.music.resources.shortcuts_title
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private data class ShortcutLegendRow(
    val action: StringResource,
    val keys: String,
)

private fun playbackLegendRows(primaryKey: String) = listOf(
    ShortcutLegendRow(Res.string.shortcuts_action_play_pause, "Space"),
    ShortcutLegendRow(Res.string.shortcuts_action_prev_next, "$primaryKey + ← / → · [ / ]"),
    ShortcutLegendRow(Res.string.shortcuts_action_seek_short, "← / →"),
    ShortcutLegendRow(Res.string.shortcuts_action_seek_long, "J / L"),
    ShortcutLegendRow(Res.string.shortcuts_action_play_mode, "R"),
    ShortcutLegendRow(Res.string.shortcuts_action_queue, "Q"),
    ShortcutLegendRow(Res.string.shortcuts_action_volume, "↑ / ↓"),
    ShortcutLegendRow(Res.string.shortcuts_action_mute, "M"),
)

private fun navigationLegendRows(primaryKey: String, altKey: String) = listOf(
    ShortcutLegendRow(Res.string.shortcuts_action_search, "$primaryKey + K / F · /"),
    ShortcutLegendRow(Res.string.shortcuts_action_nav_tabs, "$primaryKey + 1–4"),
    ShortcutLegendRow(Res.string.shortcuts_action_settings, "$primaryKey + ,"),
    ShortcutLegendRow(Res.string.shortcuts_action_back_forward, "$altKey + ← / →"),
    ShortcutLegendRow(Res.string.shortcuts_action_close, "Esc"),
    ShortcutLegendRow(Res.string.shortcuts_action_help, "F1 · $primaryKey + / · ?"),
)

@Composable
internal fun KeyboardShortcutsSheet() {
    val primaryKey = if (usesMacShortcutSymbols) "⌘" else "Ctrl"
    val altKey = if (usesMacShortcutSymbols) "⌥" else "Alt"
    val playbackRows = playbackLegendRows(primaryKey)
    val navigationRows = navigationLegendRows(primaryKey, altKey)
    MusicLazyColumn(modifier = Modifier.fillMaxWidth()) {
        item(key = "title") {
            Text(
                text = stringResource(Res.string.shortcuts_title),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = adaptiveContentHorizontalPadding)
                    .padding(horizontal = StarTheme.spacing.lg)
                    .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.sm),
                color = StarTheme.colors.onSurface,
                style = StarTheme.typography.sectionTitle,
            )
        }
        item(key = "playback-title") {
            ShortcutSectionTitle(stringResource(Res.string.shortcuts_section_playback))
        }
        item(key = "playback-rows") {
            ShortcutSectionCard(playbackRows)
        }
        item(key = "section-gap") { ItemSpacer() }
        item(key = "navigation-title") {
            ShortcutSectionTitle(stringResource(Res.string.shortcuts_section_navigation))
        }
        item(key = "navigation-rows") {
            ShortcutSectionCard(navigationRows)
        }
    }
}

@Composable
private fun ShortcutSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(horizontal = StarTheme.spacing.lg)
            .padding(top = StarTheme.spacing.md, bottom = StarTheme.spacing.sm),
        color = StarTheme.colors.onSurfaceVariant,
        style = StarTheme.typography.caption,
    )
}

@Composable
private fun ShortcutSectionCard(rows: List<ShortcutLegendRow>) {
    RoundColumn {
        rows.forEachIndexed { index, row ->
            if (index > 0) ItemDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.sizes.itemVerticalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(row.action),
                    color = StarTheme.colors.onSurface,
                    style = StarTheme.typography.body,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(StarTheme.spacing.md))
                Text(
                    text = row.keys,
                    color = StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
                )
            }
        }
    }
}
