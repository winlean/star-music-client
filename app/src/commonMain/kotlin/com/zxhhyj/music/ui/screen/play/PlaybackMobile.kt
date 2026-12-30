package com.zxhhyj.music.ui.screen.play

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.abs
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.domain.playback.lyrics.LyricsDocument
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_format_list_bulleted
import com.zxhhyj.music.resources.ic_material_lyrics
import com.zxhhyj.music.resources.img_nothing_cover_translucent
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.playback_queue
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.media.PlaybackGeometry
import com.zxhhyj.music.ui.media.displayLine
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.WindowWidthSizeClass
import com.zxhhyj.ui.theme.calculateWindowSizeClass
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 手机/窄屏播放页：以播放器为根页面，底部只有「歌词 / 队列」两个入口；不再顶部放 Player/Lyric/Queue 三页签。
 *
 * 竖屏（[regularHeight] = true）采用单一封面实例在「大封面播放器」与「顶部小封面摘要」之间直接插值联动，
 * 参考 Apple Music 的阻尼弹簧物理与圆角/投影过渡，避免双图切换闪烁或生硬跳变。
 */
@Composable
internal fun MobilePlaybackContent(
    playback: PlaybackSnapshot,
    state: PlaybackPageState,
    active: Boolean,
    gutter: Dp,
    regularHeight: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (regularHeight) {
            MobileArtworkLinkedStage(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                playback = playback,
                state = state,
                active = active,
                gutter = gutter,
            )
        } else {
            // 矮窗口横向并排展示封面和控制区，窄窗口优先保留按钮。
            val naturalEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
            AnimatedContent(
                targetState = state.compactTab == PlaybackTab.Player,
                contentAlignment = Alignment.Center,
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                transitionSpec = {
                    val toPlayer = targetState
                    (fadeIn(tween(150, easing = naturalEase)) +
                        slideInVertically(tween(180, easing = naturalEase)) { h -> (h / 14) * if (toPlayer) -1 else 1 }) togetherWith
                        (fadeOut(tween(180, easing = naturalEase)) +
                            slideOutVertically(tween(160, easing = naturalEase)) { h -> (h / 16) * if (toPlayer) 1 else -1 })
                },
                label = "playback_mobile_compact_height",
            ) { isPlayer ->
                if (isPlayer) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = StarTheme.layout.playbackTwoPaneMinWidth)
                            .fillMaxSize()
                            .padding(horizontal = gutter, vertical = StarTheme.spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xl),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (calculateWindowSizeClass().widthSizeClass != WindowWidthSizeClass.Compact) {
                            Box(Modifier.weight(PlaybackGeometry.minor), contentAlignment = Alignment.Center) {
                                AppAsyncImage(
                                    modifier = Modifier.aspectRatio(1f).clip(StarTheme.shapes.input),
                                    data = playback.song?.coverUrl,
                                    placeholder = painterResource(Res.drawable.img_nothing_cover_translucent),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(PlaybackGeometry.major),
                            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                        ) {
                            MobileSongMetadata(playback.song)
                            PlaybackProgress(playback, active)
                            PlaybackControls(playback, active)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = gutter * 2, vertical = StarTheme.spacing.sm),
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
        }
        MobilePlaybackNavigation(
            selected = state.compactTab,
            onSelect = { tab -> state.select(tab) },
            gutter = gutter,
        )
    }
}

/**
 * 封面到封面的单实例联动舞台：
 * - progress = 0f：大封面居中 + 底部标题/进度/控制栏
 * - progress = 1f：小封面收起至左上角 + 右侧标题 + 下方歌词/队列
 * 退出详情页时保留 [lastDetailTab]，保证淡出期间内容不会突然变空。
 */
@Composable
private fun MobileArtworkLinkedStage(
    modifier: Modifier,
    playback: PlaybackSnapshot,
    state: PlaybackPageState,
    active: Boolean,
    gutter: Dp,
) {
    val isPlayer = state.compactTab == PlaybackTab.Player
    var lastDetailTab by remember { mutableStateOf(PlaybackTab.Lyric) }
    if (!isPlayer) {
        lastDetailTab = state.compactTab
    }
    val progress by animateFloatAsState(
        targetValue = if (isPlayer) 0f else 1f,
        animationSpec = tween(230, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "mobile_artwork_link_progress",
    )
    val playScale by animateFloatAsState(
        targetValue = if (playback.paused) PlaybackGeometry.pausedScale else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "mobile_artwork_play_scale",
    )
    val largeElevation by animateDpAsState(
        targetValue = if (playback.paused) 6.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 260f),
        label = "mobile_artwork_play_elevation",
    )
    val verticalPadding = StarTheme.spacing.sm
    val sectionGap = StarTheme.spacing.md
    val smallSize = StarTheme.sizes.detailBadge
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val detailsVisible by remember { derivedStateOf { progress > 0.01f } }
    val controlsVisible by remember { derivedStateOf { progress < 0.99f } }
    var controlsHeightPx by remember { mutableIntStateOf(0) }
    val controlsHeight = if (controlsHeightPx > 0) with(density) { controlsHeightPx.toDp() } else 216.dp

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val contentWidth = (maxWidth - gutter * 2).coerceAtLeast(0.dp)
        val contentHeight = (maxHeight - verticalPadding * 2).coerceAtLeast(0.dp)
        val largeAreaHeight = (contentHeight - controlsHeight).coerceAtLeast(smallSize)
        val largeSize = PlaybackGeometry.artworkSize(contentWidth, contentHeight, largeAreaHeight - sectionGap)
            .coerceAtLeast(smallSize)
        val inlineLyrics = (playback.lyrics as? LyricsDocument.Timed)?.takeIf {
            PlaybackGeometry.hasRoomForLyrics(contentWidth, contentHeight, density.fontScale)
        }

        val largeX = (maxWidth - largeSize) / 2f
        val largeY = verticalPadding + (largeAreaHeight - largeSize).coerceAtLeast(0.dp) / 2f
        val smallX = gutter * 2
        val detailWidth = (maxWidth - smallX * 2).coerceAtLeast(0.dp)
        val smallY = verticalPadding

        val arcDrop = minOf(28.dp, abs((largeY - smallY).value).dp * 0.22f)
        val largeRadius = StarTheme.shapes.cornerRadius

        val detailsTop = verticalPadding + smallSize + sectionGap
        val detailsHeight = (contentHeight - smallSize - sectionGap).coerceAtLeast(0.dp)

        // 详情页头部标题（位于小封面右侧）
        if (!isPlayer || detailsVisible) {
            Box(
                modifier = Modifier
                    .offset(x = smallX + smallSize + sectionGap, y = verticalPadding)
                    .size(
                        width = (detailWidth - smallSize - sectionGap).coerceAtLeast(0.dp),
                        height = smallSize,
                    )
                    .graphicsLayer {
                        val t = progress.coerceIn(0f, 1f)
                        alpha = ((t - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        translationY = 14.dp.toPx() * (1f - t)
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                MobileSongMetadata(playback.song)
            }
            // 歌词 / 队列内容区；内部仍保留左右滑动切换动画
            PlaybackDetails(
                modifier = Modifier
                    .offset(x = smallX, y = detailsTop)
                    .size(width = detailWidth, height = detailsHeight)
                    .graphicsLayer {
                        val t = progress.coerceIn(0f, 1f)
                        alpha = t
                        translationY = 12.dp.toPx() * (1f - t)
                    },
                tab = if (!isPlayer) state.compactTab else lastDetailTab,
                playback = playback,
                active = active,
            )
        }

        // 播放器底部信息、进度条与控制栏
        if (isPlayer || controlsVisible) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = gutter, vertical = verticalPadding)
                    .onSizeChanged { controlsHeightPx = it.height }
                    .graphicsLayer {
                        val t = progress.coerceIn(0f, 1f)
                        alpha = (1f - t * 1.8f).coerceIn(0f, 1f)
                        translationY = 22.dp.toPx() * t
                    },
                verticalArrangement = Arrangement.spacedBy(if (contentHeight >= 680.dp) StarTheme.spacing.xl else sectionGap),
            ) {
                PlaybackSongMetadata(playback.song)
                if (inlineLyrics != null) {
                    CurrentLyrics(playback, inlineLyrics, paused = !active || playback.paused) {
                        state.select(PlaybackTab.Lyric)
                    }
                }
                PlaybackProgress(playback, active)
                PlaybackControls(playback, active)
            }
        }

        // 保持封面测量尺寸和 Coil 请求不变。图层绕中心缩放，按视觉尺寸补偿位置、圆角与阴影。
        AppAsyncImage(
            modifier = Modifier
                .size(largeSize)
                .graphicsLayer {
                    val t = progress.coerceIn(0f, 1f)
                    val side = lerp(largeSize, smallSize, t)
                    val ratio = side / largeSize
                    val centerShift = (side - largeSize) / 2f
                    val x = lerp(largeX, smallX, t) + centerShift
                    val y = lerp(largeY, smallY, t) + centerShift + arcDrop * (4f * t * (1f - t))
                    translationX = if (layoutDirection == LayoutDirection.Ltr) x.toPx() else -x.toPx()
                    translationY = y.toPx()
                    scaleX = ratio * (playScale + (1f - playScale) * t)
                    scaleY = scaleX
                    shape = RoundedRectangle(lerp(largeRadius, 10.dp, t) / ratio)
                    shadowElevation = lerp(largeElevation, 4.dp, t).toPx() / ratio
                    ambientShadowColor = Color.Black.copy(alpha = 0.45f)
                    spotShadowColor = Color.Black.copy(alpha = 0.55f)
                    clip = true
                },
            data = playback.song?.coverUrl,
            placeholder = painterResource(Res.drawable.img_nothing_cover_translucent),
            onClick = if (!isPlayer) {
                { state.select(PlaybackTab.Player) }
            } else {
                null
            },
        )
    }
}

@Composable
private fun CurrentLyrics(
    playback: PlaybackSnapshot,
    document: LyricsDocument.Timed,
    paused: Boolean,
    onOpen: () -> Unit,
) {
    val line by remember(document, playback.progress, paused) {
        derivedStateOf { document.displayLine(playback.progress.value, paused) }
    }
    val label = stringResource(Res.string.lyric)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(StarTheme.shapes.input)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onOpen)
            .heightIn(min = StarTheme.sizes.detailBadge),
        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs, Alignment.CenterVertically),
    ) {
        Text(
            text = document.lines[line].text,
            style = StarTheme.typography.bodyMedium,
            color = StarTheme.colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        document.lines.getOrNull(line + 1)?.let { next ->
            Text(
                text = next.text,
                style = StarTheme.typography.body,
                color = StarTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MobilePlaybackNavigation(
    selected: PlaybackTab,
    onSelect: (PlaybackTab) -> Unit,
    gutter: Dp,
) {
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
            label = stringResource(Res.string.lyric),
            onClick = {
                if (selected == PlaybackTab.Lyric) onSelect(PlaybackTab.Player) else onSelect(PlaybackTab.Lyric)
            },
        )
        MobilePlaybackTab(
            modifier = Modifier.weight(1f),
            selected = selected == PlaybackTab.Queue,
            icon = Res.drawable.ic_material_format_list_bulleted,
            label = stringResource(Res.string.playback_queue),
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
    label: String,
    onClick: () -> Unit,
) {
    val colors = StarTheme.colors
    val iconTint by animateColorAsState(
        targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
        animationSpec = tween(200),
        label = "mobile_playback_tab_tint",
    )
    // 整个页签是圆角矩形热区：ripple 铺满页签，只是四个角带圆角，不缩成圆形。
    // Each tab is a rounded-rect hit area: the ripple fills the tab, only its corners are rounded.
    Row(
        modifier = modifier
            .heightIn(min = StarTheme.sizes.toolbarCompact)
            .clip(StarTheme.shapes.navigationItem)
            .background(if (selected) colors.onArtwork.copy(alpha = 0.10f) else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = vectorResource(icon),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(StarTheme.sizes.iconDefault),
        )
        Text(
            text = label,
            color = iconTint,
            style = StarTheme.typography.labelStrong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 移动端歌曲摘要：小封面 + 标题/歌手 + 更多菜单（矮窗口歌词 / 队列页顶部）。 */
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
                .clip(RoundedRectangle(10.dp)),
            data = song?.coverUrl,
            placeholder = painterResource(Res.drawable.img_nothing_cover_translucent),
        )
        MobileSongMetadata(song, Modifier.weight(1f))
    }
}

/** 标题/歌手 + 更多菜单；播放器页直接使用（大封面之上不再重复小封面）。 */
@Composable
private fun MobileSongMetadata(song: SongBean?, modifier: Modifier = Modifier) {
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
                    text = song.artistName.orEmpty(),
                    color = StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PlaybackMenuButton(song)
    }
}
