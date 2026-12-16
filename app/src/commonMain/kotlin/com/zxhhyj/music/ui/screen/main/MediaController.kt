package com.zxhhyj.music.ui.screen.main

import com.zxhhyj.music.domain.settings.SettingsController

import com.zxhhyj.ui.basic.silentClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_format_list_bulleted
import com.zxhhyj.music.resources.ic_pause
import com.zxhhyj.music.resources.ic_play
import com.zxhhyj.music.resources.ic_skip_next
import com.zxhhyj.music.resources.ic_skip_previous
import com.zxhhyj.music.resources.now_playing
import com.zxhhyj.music.resources.pause
import com.zxhhyj.music.resources.play
import com.zxhhyj.music.resources.playback_seek
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.ui.media.AlbumMotionBlur
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.basic.PanelController
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.music.ui.screen.play.playbackKey
import com.zxhhyj.music.ui.screen.play.playbackScrubTrack
import com.zxhhyj.music.ui.screen.play.rememberPlaybackScrub
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.AppDivider
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppSliderColors
import com.zxhhyj.ui.theme.StarOpacity
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 根据窗口档位显示迷你播放条或完整宽屏控制栏。 / Shows a compact mini-player or an expanded playback bar for large windows. */
@Composable
fun AdaptiveMediaController(
    compact: Boolean,
    panelController: PanelController,
) {
    val onOpenPlayer = { panelController.swipeTo(PanelState.EXPANDED) }
    val currentSong by PlayerManager.currentSong.collectAsState()
    val song = currentSong ?: return
    if (compact) {
        CompactMediaController(
            coverUrl = song.coverUrl,
            title = song.songName,
            onExpand = onOpenPlayer,
        )
    } else {
        ExpandedMediaController(
            coverUrl = song.coverUrl,
            title = song.songName,
            artist = song.artistName.orEmpty(),
            onExpand = onOpenPlayer,
        )
    }
}

@Composable
private fun CompactMediaController(
    coverUrl: String?,
    title: String,
    onExpand: () -> Unit,
) {
    val controlBarHeight = 56.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .height(controlBarHeight)
    ) {
        AppCard(
            modifier = Modifier
                .fillMaxSize()
                // 整条都响应展开，按钮自己消费点击；不再只让封面/文字区域可点。
                // The whole bar expands the player; buttons consume their own taps.
                .silentClickable(onClick = onExpand),
            shape = RoundedRectangle(14.dp),
            backgroundColor = Color.DarkGray,
            elevation = 4.dp,
        ) {
            if (SettingsController.EnableLinkUI) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.DarkGray)
                )
            } else {
                AlbumMotionBlur(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.DarkGray),
                    albumUrl = coverUrl,
                    paused = true,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppAsyncImage(
                    modifier = Modifier.size(42.dp),
                    data = coverUrl,
                    onClick = onExpand,
                )
                Text(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .weight(1f),
                    text = title,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                PlayPauseButton(color = Color.White, iconSize = 30.dp)
                AppIconButton(
                    onClick = { PlayerManager.skipToNext() },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_skip_next),
                        tint = Color.White,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedMediaController(
    coverUrl: String?,
    title: String,
    artist: String,
    onExpand: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().background(StarTheme.colors.surface)) {
        AppDivider(modifier = Modifier.fillMaxWidth())
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val showProgress = maxWidth >= 1080.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp)
                    // 整条播放栏都响应展开，按钮与进度滑杆自己消费点击；空白处不再无反应。
                    // The whole bar expands the player; buttons and the slider consume their own taps.
                    .silentClickable(onClick = onExpand)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 340.dp)
                        .clip(RoundedRectangle(10.dp))
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppAsyncImage(
                        modifier = Modifier.size(52.dp),
                        data = coverUrl,
                        onClick = onExpand,
                    )
                    Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(
                            text = title,
                            color = StarTheme.colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (artist.isNotEmpty()) {
                            Text(
                                text = artist,
                                color = StarTheme.colors.onSurfaceVariant,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val index by PlayerManager.index.collectAsState()
                    val playlist by PlayerManager.playlist.collectAsState()
                    AppIconButton(
                        onClick = { PlayerManager.skipToPrevious() },
                        enabled = index > 0,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_skip_previous),
                            contentDescription = null,
                            tint = if (index > 0) StarTheme.colors.onSurface else StarTheme.colors.onSurfaceDisabled,
                            modifier = Modifier.size(25.dp),
                        )
                    }
                    PlayPauseButton(color = StarTheme.colors.onSurface, iconSize = 32.dp)
                    AppIconButton(
                        onClick = { PlayerManager.skipToNext() },
                        enabled = index < (playlist?.lastIndex ?: -1),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_skip_next),
                            contentDescription = null,
                            tint = if (index < (playlist?.lastIndex ?: -1)) StarTheme.colors.onSurface else StarTheme.colors.onSurfaceDisabled,
                            modifier = Modifier.size(25.dp),
                        )
                    }
                }
                if (showProgress) {
                    PlaybackProgress(modifier = Modifier.weight(1f).widthIn(max = 440.dp))
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                    AppIconButton(
                        onClick = onExpand,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_format_list_bulleted),
                            contentDescription = stringResource(Res.string.now_playing),
                            tint = StarTheme.colors.onSurfaceVariant,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayPauseButton(
    color: Color,
    iconSize: androidx.compose.ui.unit.Dp,
) {
    val paused by PlayerManager.pause.collectAsState()
    AppIconButton(
        onClick = {
            if (paused) PlayerManager.start() else PlayerManager.pause()
        },
        modifier = Modifier.size(44.dp),
    ) {
        Icon(
            imageVector = vectorResource(if (paused) Res.drawable.ic_play else Res.drawable.ic_pause),
            tint = color,
            contentDescription = stringResource(if (paused) Res.string.play else Res.string.pause),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun PlaybackProgress(modifier: Modifier = Modifier) {
    val song by PlayerManager.currentSong.collectAsState()
    val index by PlayerManager.index.collectAsState()
    val progress by PlayerManager.progress.collectAsState()
    val duration by PlayerManager.duration.collectAsState()
    val scrub = rememberPlaybackScrub(playbackScrubTrack(song?.playbackKey, index), progress, duration)
    val progressText = scrub.positionMs.toTimeString()
    val durationText = scrub.durationMs.toTimeString()
    val seekLabel = stringResource(Res.string.playback_seek)
    val colors = StarTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = progressText,
            color = colors.onSurfaceVariant,
            fontSize = 11.sp,
        )
        scrub.Slider(
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp).semantics {
                contentDescription = seekLabel
                stateDescription = "$progressText / $durationText"
            },
            colors = AppSliderColors(
                thumb = colors.primary,
                activeTrack = colors.primary,
                inactiveTrack = colors.outline,
                disabledThumb = colors.onSurface.copy(alpha = StarOpacity.disabled).compositeOver(colors.surface),
                disabledActiveTrack = colors.onSurface.copy(alpha = 0.32f),
                disabledInactiveTrack = colors.onSurface.copy(alpha = 0.12f),
            ),
        )
        Text(
            text = durationText,
            color = StarTheme.colors.onSurfaceVariant,
            fontSize = 11.sp,
        )
    }
}
