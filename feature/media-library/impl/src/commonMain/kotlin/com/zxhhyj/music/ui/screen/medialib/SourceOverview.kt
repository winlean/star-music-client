package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.MediaSourceContent
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_play_arrow
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_visibility
import com.zxhhyj.music.resources.local_import_working
import com.zxhhyj.music.resources.local_source_empty_hint
import com.zxhhyj.music.resources.play_all
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.resources.source_action_rescan
import com.zxhhyj.music.resources.source_action_sync
import com.zxhhyj.music.resources.source_disabled_hint
import com.zxhhyj.music.resources.source_empty_hint
import com.zxhhyj.music.resources.source_empty_title
import com.zxhhyj.music.resources.source_reenable
import com.zxhhyj.music.resources.source_status_disabled
import com.zxhhyj.music.resources.stats_duration_hours_minutes
import com.zxhhyj.music.resources.stats_duration_minutes
import com.zxhhyj.music.resources.stats_songs
import com.zxhhyj.music.ui.dialog.SourceIconTile
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.ButtonDefaults
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun SourceOverview(
    content: MediaSourceContent.Available,
    controls: SourceDetailControls,
    onScan: () -> Unit,
    onEnable: () -> Unit,
) {
    val source = content.source
    val spacing = StarTheme.spacing
    val hasAction = !source.enabled || controls.canScan
    RoundColumn(modifier = Modifier.padding(vertical = spacing.md)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(spacing.lg)) {
            // Keep the action intact with large type and in narrow split-screen windows.
            val stacked = maxWidth < 292.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    SourceIconTile(
                        icon = providerIcon(source),
                        tint = if (source.enabled) providerTint(source.providerType) else StarTheme.colors.onSurfaceVariant,
                        size = 48.dp,
                    )
                    SourceSummary(content, controls, modifier = Modifier.weight(1f))
                    if (hasAction && !stacked) {
                        SourceUpdateButton(source.enabled, controls, onScan, onEnable)
                    }
                }
                if (hasAction && stacked) {
                    SourceUpdateButton(source.enabled, controls, onScan, onEnable, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SourceSummary(
    content: MediaSourceContent.Available,
    controls: SourceDetailControls,
    modifier: Modifier,
) {
    val (source, state, songs) = content
    val title = when {
        !source.enabled -> stringResource(Res.string.source_status_disabled)
        songs.isEmpty() -> stringResource(Res.string.source_empty_title)
        else -> pluralStringResource(Res.plurals.song_count, songs.size, songs.size)
    }
    val error = source.enabled && !controls.busy && state?.status == MediaLibraryController.STATUS_ERROR
    val activity = sourceActivityText(source, state)
    val description = when {
        !source.enabled -> stringResource(Res.string.source_disabled_hint)
        controls.importing -> stringResource(Res.string.local_import_working)
        error || state?.status == MediaLibraryController.STATUS_SYNCING -> activity
        songs.isEmpty() && controls.showImports -> stringResource(Res.string.local_source_empty_hint)
        songs.isEmpty() -> activity ?: if (controls.canScan) stringResource(Res.string.source_empty_hint) else null
        else -> {
            val duration = remember(songs) { libraryDurationMillis(songs) }
            listOfNotNull(libraryDuration(duration), activity).joinToString(" · ")
        }
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs)) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = StarTheme.typography.emptyTitleStrong,
        )
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                style = StarTheme.typography.caption,
                color = if (error) StarTheme.colors.error else StarTheme.colors.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// The catalog adapter exposes SongBean.duration in whole seconds.
internal fun libraryDurationMillis(songs: List<SongBean>): Long =
    songs.sumOf { (it.duration ?: 0L).coerceAtLeast(0L) } * 1_000L

@Composable
private fun libraryDuration(millis: Long): String? {
    val minutes = millis / 60_000L
    return when {
        millis <= 0 -> null
        minutes == 0L -> millis.toTimeString()
        minutes < 60 -> stringResource(Res.string.stats_duration_minutes, minutes.toInt())
        else -> stringResource(Res.string.stats_duration_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    }
}

@Composable
private fun SourceUpdateButton(
    sourceEnabled: Boolean,
    controls: SourceDetailControls,
    onScan: () -> Unit,
    onEnable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when {
        !sourceEnabled -> Res.string.source_reenable
        controls.isLocal -> Res.string.source_action_rescan
        else -> Res.string.source_action_sync
    }
    val colors = StarTheme.colors
    Button(
        onClick = if (sourceEnabled) onScan else onEnable,
        enabled = !controls.busy,
        modifier = modifier.heightIn(min = 44.dp),
        contentPadding = PaddingValues(horizontal = StarTheme.spacing.md, vertical = StarTheme.spacing.sm),
        colors = ButtonDefaults.buttonColors(
            backgroundColor = colors.surfaceContainer,
            contentColor = colors.onSurface,
        ),
    ) {
        val iconSize = StarTheme.sizes.iconSmall
        if (controls.busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(iconSize),
                strokeWidth = StarTheme.spacing.xxs,
                color = colors.onSurfaceVariant,
            )
        } else {
            val icon = if (sourceEnabled) Res.drawable.ic_material_refresh else Res.drawable.ic_material_visibility
            Icon(vectorResource(icon), contentDescription = null, modifier = Modifier.size(iconSize))
        }
        Spacer(Modifier.width(StarTheme.spacing.xs))
        Text(stringResource(label), style = StarTheme.typography.labelStrong)
    }
}

@Composable
internal fun SourceSongsHeading(onPlay: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding, vertical = StarTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
    ) {
        Text(
            text = stringResource(Res.string.stats_songs),
            modifier = Modifier.weight(1f).semantics { heading() },
            style = StarTheme.typography.emptyTitleStrong,
        )
        Button(
            onClick = onPlay,
            modifier = Modifier.heightIn(min = 44.dp),
            contentPadding = PaddingValues(horizontal = StarTheme.spacing.md, vertical = StarTheme.spacing.sm),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_play_arrow),
                contentDescription = null,
                modifier = Modifier.size(StarTheme.sizes.icon),
            )
            Spacer(Modifier.width(StarTheme.spacing.xs))
            Text(stringResource(Res.string.play_all), style = StarTheme.typography.labelStrong)
        }
    }
}
