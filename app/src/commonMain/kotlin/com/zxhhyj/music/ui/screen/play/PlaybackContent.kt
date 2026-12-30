package com.zxhhyj.music.ui.screen.play

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.KeepScreenOn
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.playback_queue
import com.zxhhyj.music.resources.playback_tab_player
import com.zxhhyj.music.ui.media.Lyric
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.WindowHeightSizeClass
import com.zxhhyj.ui.theme.WindowSizeClass
import com.zxhhyj.ui.theme.WindowWidthSizeClass
import com.zxhhyj.ui.theme.calculateWindowSizeClass
import org.jetbrains.compose.resources.stringResource

// 横屏手机和中等宽度的窗口仍然显示单栏播放页，返回也要使用同一判断。
internal val WindowSizeClass.usesWidePlayback: Boolean
    get() = widthSizeClass == WindowWidthSizeClass.Expanded && heightSizeClass != WindowHeightSizeClass.Compact

@Composable
internal fun PlaybackContent(
    playback: PlaybackSnapshot,
    state: PlaybackPageState,
    active: Boolean,
) {
    val windowSizeClass = calculateWindowSizeClass()
    val wide = windowSizeClass.usesWidePlayback
    val regularHeight = windowSizeClass.heightSizeClass != WindowHeightSizeClass.Compact
    val gutter = if (wide) StarTheme.layout.gutterExpanded else StarTheme.layout.gutterCompact
    val lyricVisible = if (wide) state.detailTab == PlaybackTab.Lyric else state.compactTab == PlaybackTab.Lyric
    KeepScreenOn(enable = active && lyricVisible && !playback.paused && playback.song != null)

    Box(
        modifier = Modifier.fillMaxSize().padding(vertical = StarTheme.spacing.md),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (wide) {
            Row(
                modifier = Modifier.padding(horizontal = gutter).widthIn(max = StarTheme.layout.contentMaxWidth).fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxxl),
            ) {
                PlaybackController(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    playback = playback,
                    active = active,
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
            MobilePlaybackContent(
                playback = playback,
                state = state,
                active = active,
                gutter = gutter,
                regularHeight = regularHeight,
            )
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
    val gap = StarTheme.spacing.xs
    val selectedIndex = tabs.indexOf(selected).coerceAtLeast(0)
    BoxWithConstraints(
        modifier = Modifier
            .widthIn(max = StarTheme.layout.segmentsMaxWidth)
            .fillMaxWidth()
            .clip(StarTheme.shapes.segmentTrack)
            .background(colors.onArtwork.copy(alpha = 0.10f))
            .padding(gap),
    ) {
        val count = tabs.size.coerceAtLeast(1)
        val totalGap = gap * (count - 1)
        val tabWidth = ((maxWidth - totalGap) / count).coerceAtLeast(0.dp)
        val indicatorOffset by animateDpAsState(
            targetValue = (tabWidth + gap) * selectedIndex,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "playback_tab_indicator",
        )
        Box(
            modifier = Modifier
                .matchParentSize(),
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(StarTheme.shapes.segment)
                    .background(colors.onArtwork.copy(alpha = 0.20f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            tabs.forEach { tab ->
                val isSelected = selected == tab
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                    animationSpec = tween(200),
                    label = "playback_tab_label_color",
                )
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
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab) })
                        .heightIn(min = StarTheme.sizes.buttonMinHeight)
                        .padding(horizontal = StarTheme.spacing.sm, vertical = StarTheme.spacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = labelColor,
                        style = if (isSelected) StarTheme.typography.labelStrong else StarTheme.typography.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
    val naturalEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    AnimatedContent(
        targetState = tab,
        modifier = modifier.clipToBounds(),
        transitionSpec = {
            val forward = targetState.ordinal >= initialState.ordinal
            val shift: (Int) -> Int = { width -> (width / 10) * if (forward) 1 else -1 }
            val exitShift: (Int) -> Int = { width -> (width / 14) * if (forward) -1 else 1 }
            (fadeIn(tween(150, easing = naturalEase)) +
                slideInHorizontally(tween(180, easing = naturalEase), shift)) togetherWith
                (fadeOut(tween(100, easing = naturalEase)) +
                    slideOutHorizontally(tween(150, easing = naturalEase), exitShift))
        },
        label = "playback_details_tab",
    ) { targetTab ->
        when (targetTab) {
            PlaybackTab.Queue -> PlaybackQueue(Modifier.fillMaxSize(), playback, active)
            PlaybackTab.Lyric -> {
                if (playback.lyrics == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (active) CircularProgressIndicator()
                    }
                } else key(playback.song?.playbackKey) {
                    Lyric(
                        modifier = Modifier.fillMaxSize(),
                        lyricItemModifier = Modifier.padding(
                            horizontal = StarTheme.spacing.lg,
                            vertical = StarTheme.spacing.md,
                        ),
                        document = playback.lyrics,
                        liveTime = playback.progress,
                        translation = SettingsController.EnableLyricsTranslation,
                        paused = !active || playback.paused,
                    ) { position ->
                        if (active && playback.song != null && playback.duration > 0) {
                            PlayerManager.seekTo(position.coerceIn(0, playback.duration))
                            PlayerManager.start()
                        }
                    }
                }
            }
            PlaybackTab.Player -> Box(Modifier.fillMaxSize())
        }
    }
}
