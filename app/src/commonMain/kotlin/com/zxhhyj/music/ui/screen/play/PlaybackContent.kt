package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.KeepScreenOn
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.playback_queue
import com.zxhhyj.music.resources.playback_tab_player
import com.zxhhyj.music.ui.media.Lyric
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.WindowHeightSizeClass
import com.zxhhyj.ui.theme.WindowWidthSizeClass
import com.zxhhyj.ui.theme.calculateWindowSizeClass
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlaybackContent(
    playback: PlaybackSnapshot,
    state: PlaybackPageState,
    active: Boolean,

) {
    val windowSizeClass = calculateWindowSizeClass()
    val widthClass = windowSizeClass.widthSizeClass
    val heightClass = windowSizeClass.heightSizeClass
    // 所有平台统一按 WindowSizeClass 决定播放页形态，不再按平台强制手机布局：
    // 窄窗口（手机竖屏）或矮窗口（手机横屏）用移动播放页；宽度 Expanded 且高度非 Compact
    // （平板 / 车机 / 宽屏）用左右两栏；其余（Medium 宽度）用中等单列布局。
    // Every platform decides from WindowSizeClass, with no per-platform mobile override:
    // narrow or short windows use the mobile player; expanded width with non-compact height uses the
    // two-pane layout; medium width keeps the single-column layout.
    val mobile = widthClass == WindowWidthSizeClass.Compact ||
        heightClass == WindowHeightSizeClass.Compact
    val wide = widthClass == WindowWidthSizeClass.Expanded &&
        heightClass != WindowHeightSizeClass.Compact
    val regularHeight = heightClass != WindowHeightSizeClass.Compact
    val gutter = if (wide) StarTheme.layout.gutterExpanded else StarTheme.layout.gutterCompact
    val lyricVisible = when {
        mobile -> state.compactTab == PlaybackTab.Lyric
        wide -> state.detailTab == PlaybackTab.Lyric
        else -> state.compactTab == PlaybackTab.Lyric
    }
    KeepScreenOn(enable = active && lyricVisible && !playback.paused && playback.song != null)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = gutter, vertical = StarTheme.spacing.md),
        contentAlignment = Alignment.TopCenter,
    ) {
            if (mobile) {
                MobilePlaybackContent(
                    playback = playback,
                    state = state,
                    active = active,
                    gutter = gutter,
                    showArtwork = regularHeight,
                )
            } else if (wide) {
                Row(
                    modifier = Modifier.widthIn(max = StarTheme.layout.contentMaxWidth).fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxxl),
                ) {
                    PlaybackController(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        playback = playback,
                        active = active,
                        scrollable = false,
                    )
                    Column(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                    ) {
                        PlaybackTabs(
                            tabs = listOf(PlaybackTab.Lyric, PlaybackTab.Queue),
                            selected = state.detailTab,
                            onSelect = state::select,
                        )
                        PlaybackDetails(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            tab = state.detailTab,
                            playback = playback,
                            active = active,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.widthIn(max = StarTheme.layout.searchMaxWidth).fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                ) {
                    PlaybackTabs(
                        tabs = PlaybackTab.entries,
                        selected = state.compactTab,
                        onSelect = state::select,
                    )
                    if (state.compactTab == PlaybackTab.Player) {
                        PlaybackController(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            playback = playback,
                            active = active,

                        )
                    } else {
                        // 矮窗口省略重复歌曲摘要，把有限高度留给可滚动歌词或队列。
                        // Short windows omit the duplicate song summary to keep lyrics and queue usable.
                        if (regularHeight) {
                            PlaybackSongSummary(playback.song)
                        }
                        PlaybackDetails(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            tab = state.compactTab,
                            playback = playback,
                            active = active,
                        )
                        Column(
                            modifier = Modifier.widthIn(max = StarTheme.layout.segmentsMaxWidth).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                        ) {
                            if (regularHeight) {
                                PlaybackProgress(playback, active)
                            }
                            PlaybackControls(playback, active, compact = true)
                        }
                    }
                }
            }
    }
}

@Composable
internal fun PlaybackTabs(
    tabs: List<PlaybackTab>,
    selected: PlaybackTab,
    onSelect: (PlaybackTab) -> Unit,
) {
    val colors = StarTheme.colors
    Row(
        modifier = Modifier
            .widthIn(max = StarTheme.layout.segmentsMaxWidth)
            .fillMaxWidth()
            .clip(StarTheme.shapes.segmentTrack)
            .background(colors.onArtwork.copy(alpha = 0.10f))
            .selectableGroup()
            .padding(StarTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
    ) {
        tabs.forEach { tab ->
            val isSelected = selected == tab
            val label = stringResource(
                when (tab) {
                    PlaybackTab.Player -> Res.string.playback_tab_player
                    PlaybackTab.Lyric -> Res.string.lyric
                    PlaybackTab.Queue -> Res.string.playback_queue
                }
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(StarTheme.shapes.segment)
                    .background(
                        if (isSelected) colors.onArtwork.copy(alpha = 0.20f) else Color.Transparent
                    )
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab) })
                    .heightIn(min = StarTheme.sizes.buttonMinHeight)
                    .padding(horizontal = StarTheme.spacing.sm, vertical = StarTheme.spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                    style = if (isSelected) StarTheme.typography.labelStrong else StarTheme.typography.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun PlaybackDetails(
    modifier: Modifier,
    tab: PlaybackTab,
    playback: PlaybackSnapshot,
    active: Boolean,
) {
    when (tab) {
        PlaybackTab.Queue -> PlaybackQueue(modifier, playback, active)
        PlaybackTab.Lyric -> {
            val fetchedLyrics = rememberFetchedLyrics(playback.song)
            key(playback.song?.playbackKey, playback.song?.lyric, fetchedLyrics) {
            Lyric(
                modifier = modifier,
                lyricItemModifier = Modifier.padding(
                    horizontal = StarTheme.spacing.lg,
                    vertical = StarTheme.spacing.md,
                ),
                lyric = playback.song?.lyric?.takeIf { it.isNotBlank() } ?: fetchedLyrics,
                liveTime = playback.progress.coerceAtLeast(0),
                translation = SettingsController.EnableLyricsTranslation,
            ) { position ->
                if (active && playback.song != null && playback.duration > 0) {
                    PlayerManager.seekTo(position.coerceIn(0, playback.duration))
                    PlayerManager.start()
                }
            }
            }
        }
        PlaybackTab.Player -> Unit
    }
}
