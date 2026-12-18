package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_pause
import com.zxhhyj.music.resources.ic_play
import com.zxhhyj.music.resources.ic_skip_next
import com.zxhhyj.music.resources.ic_skip_previous
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.next_track
import com.zxhhyj.music.resources.pause
import com.zxhhyj.music.resources.play
import com.zxhhyj.music.resources.playback_seek
import com.zxhhyj.music.resources.previous_track
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppSliderColors
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun PlaybackController(
    modifier: Modifier,
    playback: PlaybackSnapshot,
    active: Boolean,
    scrollable: Boolean = true,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val artworkSize = minOf(maxWidth, PlaybackGeometry.artworkMaxSize,
            maxHeight * PlaybackGeometry.artworkHeightFraction)
        Column(
            modifier = Modifier
                .widthIn(max = StarTheme.layout.segmentsMaxWidth)
                .fillMaxSize()
                // 宽屏左栏内容固定展示，不参与滚动；滚动只保留给窄/矮窗口和右栏内容。
                // The wide-layout left pane is fixed; scrolling is reserved for narrow/short layouts
                // and the right-hand detail pane.
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(vertical = StarTheme.spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.lg, Alignment.CenterVertically),
        ) {
            if (artworkSize >= StarTheme.sizes.emptyIcon) {
                AppAsyncImage(
                    modifier = Modifier.size(artworkSize).clip(StarTheme.shapes.input),
                    data = playback.song?.coverUrl,
                )
            }
            PlaybackSongMetadata(playback.song)
            PlaybackProgress(playback, active)
            PlaybackControls(playback, active)
        }
    }
}

@Composable
internal fun PlaybackSongSummary(
    song: SongBean?,

) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
    ) {
        AppAsyncImage(modifier = Modifier.size(StarTheme.sizes.detailBadge), data = song?.coverUrl)
        PlaybackSongMetadata(song, Modifier.weight(1f))
    }
}

@Composable
internal fun PlaybackSongMetadata(
    song: SongBean?,
    modifier: Modifier = Modifier,
) {
    val actions = LocalOverlayActions.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
        ) {
            Text(
                text = song?.songName.orEmpty(),
                color = StarTheme.colors.onSurface,
                style = StarTheme.typography.detailTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!song?.artistName.isNullOrBlank()) {
                Text(
                    text = song?.artistName.orEmpty(),
                    color = StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AppIconButton(
            onClick = { song?.let { actions.showSongPanel(it) } },
            enabled = song != null,
            modifier = Modifier.size(StarTheme.sizes.actionLarge),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                contentDescription = stringResource(Res.string.more),
                tint = StarTheme.colors.onSurface,
                modifier = Modifier.size(StarTheme.sizes.iconDefault),
            )
        }
    }
}

@Composable
internal fun PlaybackProgress(playback: PlaybackSnapshot, active: Boolean) {
    val scrub = rememberPlaybackScrub(
        track = playbackScrubTrack(playback.song?.playbackKey, playback.index),
        progressMs = playback.progress,
        durationMs = playback.duration,
        active = active,
    )
    val progressText = scrub.positionMs.toTimeString()
    val durationText = scrub.durationMs.toTimeString()
    val seekLabel = stringResource(Res.string.playback_seek)
    val colors = StarTheme.colors
    Column(Modifier.fillMaxWidth()) {
        scrub.Slider(
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = seekLabel
                stateDescription = "$progressText / $durationText"
            },
            colors = AppSliderColors(
                thumb = colors.onArtwork,
                activeTrack = colors.onArtwork,
                inactiveTrack = colors.onArtwork.copy(alpha = 0.2f),
                disabledThumb = colors.onArtwork,
                disabledActiveTrack = colors.onArtwork.copy(alpha = 0.2f),
                disabledInactiveTrack = colors.onArtwork.copy(alpha = 0.2f),
            ),
            legacyArtwork = true,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(progressText, color = colors.onSurfaceVariant, style = StarTheme.typography.caption)
            Text(durationText, color = colors.onSurfaceVariant, style = StarTheme.typography.caption)
        }
    }
}

@Composable
internal fun PlaybackControls(playback: PlaybackSnapshot, active: Boolean, compact: Boolean = false) {
    val enabled = active && playback.song != null && playback.index in playback.queue.indices
    val buttonSize = 64.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconButton(
            onClick = PlayerManager::skipToPrevious,
            enabled = enabled && playback.index > 0,
            modifier = Modifier.size(buttonSize),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_skip_previous),
                contentDescription = stringResource(Res.string.previous_track),
                modifier = Modifier.fillMaxSize().scale(0.8f),
            )
        }
        AppIconButton(
            onClick = { if (playback.paused) PlayerManager.start() else PlayerManager.pause() },
            enabled = enabled,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .size(buttonSize)
                .scale(1.2f),
        ) {
            Icon(
                imageVector = vectorResource(if (playback.paused) Res.drawable.ic_play else Res.drawable.ic_pause),
                contentDescription = stringResource(if (playback.paused) Res.string.play else Res.string.pause),
                modifier = Modifier.fillMaxSize(),
            )
        }
        AppIconButton(
            onClick = PlayerManager::skipToNext,
            enabled = enabled && playback.index < playback.queue.lastIndex,
            modifier = Modifier.size(buttonSize),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_skip_next),
                contentDescription = stringResource(Res.string.next_track),
                modifier = Modifier.fillMaxSize().scale(0.8f),
            )
        }
    }
}
