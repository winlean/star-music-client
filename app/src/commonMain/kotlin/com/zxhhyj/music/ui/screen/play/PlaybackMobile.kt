package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_format_list_bulleted
import com.zxhhyj.music.resources.ic_material_lyrics
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.playback_queue
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.resources.more
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppIconButton
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 手机/窄屏播放页：以播放器为根页面，底部只有「歌词 / 队列」两个入口；不再顶部放 Player/Lyric/Queue 三页签。
 *
 * 参考 Android 原版播放页：大封面 + 歌曲信息（含更多菜单）+ 进度条 + 大号播放控制，歌词/队列作为
 * 第二层页面，选中当前入口再点一次回到播放器。
 * Compact playback page: the player is the root, with only Lyric/Queue entries at the bottom instead of
 * the wide-screen style top tabs. Artwork + metadata (with overflow) + progress + large transport controls;
 * lyric/queue are second-level pages, tapping the active entry returns to the player.
 */
@Composable
internal fun MobilePlaybackContent(
    playback: PlaybackSnapshot,
    state: PlaybackPageState,
    active: Boolean,
    gutter: Dp,
    showArtwork: Boolean,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.compactTab) {
                PlaybackTab.Player -> MobilePlayerPage(
                    playback = playback,
                    active = active,
                    gutter = gutter,
                    showArtwork = showArtwork,
                )

                PlaybackTab.Lyric, PlaybackTab.Queue -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = gutter, vertical = StarTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                ) {
                    MobileSongHeader(playback.song)
                    PlaybackDetails(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        tab = state.compactTab,
                        playback = playback,
                        active = active,
                    )
                }
            }
        }
        MobilePlaybackNavigation(
            selected = state.compactTab,
            onSelect = { tab -> state.select(tab) },
            gutter = gutter,
        )
    }
}

@Composable
private fun MobilePlayerPage(
    playback: PlaybackSnapshot,
    active: Boolean,
    gutter: Dp,
    showArtwork: Boolean,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // 横屏等矮窗口（窗口高度档位 Compact）省略封面，把高度留给信息与控件。
        // Compact window height (landscape) drops the artwork to keep room for metadata and controls.
        val artworkSize = minOf(maxWidth, maxHeight * 0.52f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = gutter, vertical = StarTheme.spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (showArtwork) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            if (showArtwork) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    AppAsyncImage(
                        modifier = Modifier
                            .size(artworkSize)
                            .clip(RoundedRectangle(StarTheme.shapes.cornerRadius)),
                        data = playback.song?.coverUrl,
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
            ) {
                MobileSongMetadata(playback.song)
                PlaybackProgress(playback, active)
                PlaybackControls(playback, active)
            }
        }
    }
}

@Composable
private fun MobilePlaybackNavigation(
    selected: PlaybackTab,
    onSelect: (PlaybackTab) -> Unit,
    gutter: Dp,
) {
    val colors = StarTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        MobilePlaybackTab(
            modifier = Modifier.weight(1f),
            selected = selected == PlaybackTab.Lyric,
            icon = Res.drawable.ic_material_lyrics,
            contentDescription = stringResource(Res.string.lyric),
            onClick = {
                if (selected == PlaybackTab.Lyric) onSelect(PlaybackTab.Player) else onSelect(PlaybackTab.Lyric)
            },
        )
        MobilePlaybackTab(
            modifier = Modifier.weight(1f),
            selected = selected == PlaybackTab.Queue,
            icon = Res.drawable.ic_material_format_list_bulleted,
            contentDescription = stringResource(Res.string.playback_queue),
            onClick = {
                if (selected == PlaybackTab.Queue) onSelect(PlaybackTab.Player) else onSelect(PlaybackTab.Queue)
            },
        )
    }
}

@Composable
private fun MobilePlaybackTab(
    modifier: Modifier,
    selected: Boolean,
    icon: org.jetbrains.compose.resources.DrawableResource,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = StarTheme.colors
    // 整个页签是圆角矩形热区：ripple 铺满页签，只是四个角带圆角，不缩成圆形。
    // Each tab is a rounded-rect hit area: the ripple fills the tab, only its corners are rounded.
    Row(
        modifier = modifier
            .heightIn(min = StarTheme.sizes.toolbarCompact)
            .clip(StarTheme.shapes.navigationItem)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = vectorResource(icon),
            contentDescription = contentDescription,
            tint = if (selected) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.size(StarTheme.sizes.iconDefault),
        )
    }
}

/** 移动端歌曲摘要：小封面 + 标题/歌手 + 更多菜单（歌词 / 队列页顶部）。 */
@Composable
private fun MobileSongHeader(song: SongBean?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
    ) {
        AppAsyncImage(
            modifier = Modifier
                .size(StarTheme.sizes.detailBadge)
                .clip(RoundedRectangle(StarTheme.shapes.cornerRadius)),
            data = song?.coverUrl,
        )
        MobileSongMetadata(song, Modifier.weight(1f))
    }
}

/** 标题/歌手 + 更多菜单；播放器页直接使用（大封面之上不再重复小封面）。 */
@Composable
private fun MobileSongMetadata(song: SongBean?, modifier: Modifier = Modifier) {
    val actions = LocalOverlayActions.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs),
        ) {
            Text(
                text = song?.songName.orEmpty(),
                color = StarTheme.colors.onSurface,
                style = StarTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!song?.artistName.isNullOrBlank()) {
                Text(
                    text = song?.artistName.orEmpty(),
                    color = StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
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
