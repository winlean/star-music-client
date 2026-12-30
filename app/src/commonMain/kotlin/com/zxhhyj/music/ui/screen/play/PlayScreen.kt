package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.component.MusicScrollableColumn
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_play
import com.zxhhyj.music.resources.open_media_library
import com.zxhhyj.music.resources.playback_empty_hint
import com.zxhhyj.music.resources.playback_empty_title
import com.zxhhyj.ui.basic.PanelController
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.music.ui.media.AlbumMotionBlur
import com.zxhhyj.music.ui.media.PlaybackFallbackBackdrop
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.starDarkColorScheme
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.AppScaffold
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

internal enum class PlaybackTab { Player, Lyric, Queue }

/** 外壳与展开层共享展示状态，不持有播放器或队列。 / Shared presentation state without owning a player or queue. */
@Stable
class PlaybackPageState internal constructor(initialWide: Boolean) {

    // 两种布局独立保留所选页签，返回只改变当前可见的一侧。
    internal var compactTab by mutableStateOf(if (initialWide) PlaybackTab.Lyric else PlaybackTab.Player)
        private set
    internal var detailTab by mutableStateOf(PlaybackTab.Lyric)
        private set

    internal fun select(tab: PlaybackTab) {
        compactTab = tab
        if (tab != PlaybackTab.Player) detailTab = tab
    }

    internal fun back(wide: Boolean): Boolean {
        if (wide) {
            if (detailTab == PlaybackTab.Lyric) return false
            detailTab = PlaybackTab.Lyric
        } else {
            if (compactTab == PlaybackTab.Player) return false
            compactTab = PlaybackTab.Player
        }
        return true
    }

    internal companion object {
        val StateSaver = Saver<PlaybackPageState, List<String>>(
            save = { listOf(it.compactTab.name, it.detailTab.name) },
            restore = { saved ->
                val compact = PlaybackTab.entries.firstOrNull { it.name == saved.getOrNull(0) } ?: PlaybackTab.Player
                val detail = PlaybackTab.entries.firstOrNull {
                    it != PlaybackTab.Player && it.name == saved.getOrNull(1)
                } ?: PlaybackTab.Lyric
                PlaybackPageState(initialWide = false).apply {
                    compactTab = compact
                    detailTab = detail
                }
            },
        )
    }
}

/** 初始档位只用于首次创建；窗口变化和历史返回不会重置页签。 / Initial size only seeds state, never resetting tabs on resize or history navigation. */
@Composable
fun rememberPlaybackPageState(initialWide: Boolean = false): PlaybackPageState = rememberSaveable(
    saver = PlaybackPageState.StateSaver,
) { PlaybackPageState(initialWide) }

/** 全屏播放页和宽屏底栏会同时留在组合中，只有当前可见的那一侧需要持续更新进度。 */
@Composable
internal fun rememberPlaybackProgress(active: Boolean, track: PlaybackSongKey?, index: Int): State<Int> {
    if (active) return PlayerManager.progress.collectAsState()
    return remember(track, index) { mutableIntStateOf(PlayerManager.progress.value) }
}

@Composable
fun PlayScreen(
    panelController: PanelController,
    onOpenLibrary: () -> Unit = {},
    state: PlaybackPageState = rememberPlaybackPageState(),
    coveredBySheet: Boolean = false,
) {
    val song by PlayerManager.currentSong.collectAsState()
    val queue by PlayerManager.playlist.collectAsState()
    val index by PlayerManager.index.collectAsState()
    val duration by PlayerManager.duration.collectAsState()
    val paused by PlayerManager.pause.collectAsState()
    val active = panelController.panelState == PanelState.EXPANDED
    val progress = rememberPlaybackProgress(active && !coveredBySheet, song?.playbackKey, index)
    val lyrics = rememberPlaybackLyrics(
        song = song,
        enabled = SettingsController.AgreePrivacyPolicy && (active || !paused),
    )
    val playback = PlaybackSnapshot(song, queue.orEmpty(), index, progress, duration, paused, lyrics)
    val globalColors = StarTheme.colors
    val artworkColors = remember(globalColors) {
        starDarkColorScheme(primary = globalColors.primary).copy(
            onSurface = globalColors.onArtwork,
            onSurfaceVariant = globalColors.onArtworkSecondary,
            outline = globalColors.onArtwork.copy(alpha = 0.16f),
        )
    }

    // 各端共用独立播放层；局部封面主题不改变下层页面或页面历史。
    // Every target shares an independent player layer; its local artwork theme does not change underlying pages or their history.
    StarTheme(colorScheme = artworkColors) {
        // 背景与封面模糊铺满整个窗口（含状态栏 / 刘海区域），内容再用 safeDrawingPadding 让位；
        // 否则播放层会从状态栏下方才开始绘制，状态栏区域透出下层页面的浅色背景。
        // Paint the background and album blur edge-to-edge (including the status bar / cutout area) and
        // inset only the content; otherwise the player starts below the status bar and the light page
        // background shows through that strip.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StarTheme.colors.background)
        ) {
            if (song == null) {
                PlaybackFallbackBackdrop(modifier = Modifier.fillMaxSize())
            } else {
                // 收起动画开始前 active 就会变为 false，暂停动效时保留背景，让它随面板滑出。
                // The panel becomes inactive before it slides out. Pause the motion and keep the backdrop visible.
                AlbumMotionBlur(
                    modifier = Modifier.fillMaxSize(),
                    albumUrl = song?.coverUrl,
                    paused = !active || coveredBySheet,
                )
            }
            AppScaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (coveredBySheet) Modifier.blur(10.dp) else Modifier)
                    .safeDrawingPadding(),
                adaptiveContent = false,
            ) { padding ->
                Box(
                    Modifier.fillMaxSize().padding(padding).clipToBounds()
                ) {
                    if (song == null) {
                        PlaybackEmptyState(onOpenLibrary = onOpenLibrary)
                    } else {
                        PlaybackContent(
                            playback = playback,
                            state = state,
                            active = active,
                        )
                    }
                }
            }
            // 顶部安全区对应 2in1 的系统标题栏（AceAppBar）拖拽热区；消费该区域的按下与拖动事件，
            // 防止拖动窗口位置时漏出的事件被外层 SlidingPanel 识别为下拉播放面板。
            // Consume press/drag events in the top safe-drawing strip so events leaking from the
            // system title bar (AceAppBar) while moving the window cannot drag the outer SlidingPanel.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.safeDrawing)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { change ->
                                    if (change.pressed || change.previousPressed) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun PlaybackEmptyState(onOpenLibrary: () -> Unit) {
    MusicScrollableColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(StarTheme.spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.lg, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = vectorResource(Res.drawable.ic_play),
            contentDescription = null,
            tint = StarTheme.colors.onSurfaceVariant,
            modifier = Modifier.size(StarTheme.sizes.emptyBadge),
        )
        Text(
            text = stringResource(Res.string.playback_empty_title),
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.emptyTitleStrong,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(Res.string.playback_empty_hint),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.body,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = StarTheme.layout.segmentsMaxWidth),
        )
        AppButton(
            onClick = onOpenLibrary,
            modifier = Modifier.heightIn(min = StarTheme.sizes.buttonMinHeight),
            text = { Text(stringResource(Res.string.open_media_library), style = StarTheme.typography.labelStrong) },
        )
    }
}
