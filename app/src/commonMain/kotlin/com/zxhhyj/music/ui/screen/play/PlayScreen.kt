package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextAlign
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

    // 用普通列表保存页签栈：只关心当前页签与回到上一级，不需要 Navigation 3 的返回栈。
    // Plain lists hold the tab stacks: only the current tab and returning one level matter, not a Navigation 3 back stack.
    private var compactTabs by mutableStateOf(listOf(if (initialWide) PlaybackTab.Lyric else PlaybackTab.Player))
    private var detailTabs by mutableStateOf(listOf(PlaybackTab.Lyric))

    internal val compactTab: PlaybackTab get() = compactTabs.last()
    internal val detailTab: PlaybackTab get() = detailTabs.last()

    internal fun select(tab: PlaybackTab) {
        if (compactTab != tab) {
            compactTabs = compactTabs.popTo(PlaybackTab.Player).pushTab(tab)
        }
        if (tab != PlaybackTab.Player && detailTab != tab) {
            detailTabs = detailTabs.popTo(PlaybackTab.Lyric).pushTab(tab)
        }
    }

    internal fun back(): Boolean {
        if (detailTab != PlaybackTab.Lyric && detailTabs.size > 1) {
            detailTabs = detailTabs.dropLast(1)
            return true
        }
        if (compactTab != PlaybackTab.Player && compactTabs.size > 1) {
            compactTabs = compactTabs.dropLast(1)
            return true
        }
        return false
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
                    compactTabs = compact.toTabStack(root = PlaybackTab.Player)
                    detailTabs = detail.toTabStack(root = PlaybackTab.Lyric)
                }
            },
        )
    }
}

/** 把目标页签放到 root 之上；root 自身只保留一层。 / Put the target tab above the root; the root itself stays single. */
private fun PlaybackTab.toTabStack(root: PlaybackTab): List<PlaybackTab> =
    if (this == root) listOf(root) else listOf(root, this)

/** 弹出到 root 之上；栈里没有 root 时从空栈重新开始（宽屏初始页签是歌词）。 / Pop down to above the root; restart from empty when the root is absent (wide layouts start on lyrics). */
private fun List<PlaybackTab>.popTo(root: PlaybackTab): List<PlaybackTab> {
    val index = indexOfLast { it == root }
    return if (index < 0) emptyList() else take(index + 1)
}

/** 追加页签；已经位于栈顶时不重复追加。 / Append a tab; never duplicate it when it is already on top. */
private fun List<PlaybackTab>.pushTab(tab: PlaybackTab): List<PlaybackTab> =
    if (lastOrNull() == tab) this else this + tab

/** 初始档位只用于首次创建；窗口变化和历史返回不会重置页签。 / Initial size only seeds state, never resetting tabs on resize or history navigation. */
@Composable
fun rememberPlaybackPageState(initialWide: Boolean = false): PlaybackPageState = rememberSaveable(
    saver = PlaybackPageState.StateSaver,
) { PlaybackPageState(initialWide) }

@Composable
fun PlayScreen(

    panelController: PanelController,
    onOpenLibrary: () -> Unit = {},
    state: PlaybackPageState = rememberPlaybackPageState(),
) {
    val song by PlayerManager.currentSong.collectAsState()
    val queue by PlayerManager.playlist.collectAsState()
    val index by PlayerManager.index.collectAsState()
    val progress by PlayerManager.progress.collectAsState()
    val duration by PlayerManager.duration.collectAsState()
    val paused by PlayerManager.pause.collectAsState()
    val playback = PlaybackSnapshot(song, queue.orEmpty(), index, progress, duration, paused)
    val active = panelController.panelState == PanelState.EXPANDED
    val globalColors = StarTheme.colors
    val artworkColors = remember(globalColors) {
        starDarkColorScheme(primary = globalColors.primary).copy(
            onSurface = globalColors.onArtwork,
            onSurfaceVariant = globalColors.onArtworkSecondary,
        )
    }

    // 各端共用独立播放层；局部封面主题不改变下层页面或页面历史。
    // Every target shares an independent player layer; its local artwork theme does not change underlying pages or their history.
    StarTheme(colorScheme = artworkColors) {
        // 背景与封面模糊铺满整个窗口（含状态栏 / 刘海区域），内容再用 systemBarsPadding 让位；
        // 否则播放层会从状态栏下方才开始绘制，状态栏区域透出下层页面的浅色背景。
        // Paint the background and album blur edge-to-edge (including the status bar / cutout area) and
        // inset only the content; otherwise the player starts below the status bar and the light page
        // background shows through that strip.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StarTheme.colors.background)
        ) {
            if (song != null && !SettingsController.EnableLinkUI) {
                // 折叠时也保持背景在组合中并预加载，展开时直接复用，避免每次展开重新解码/模糊。
                // Keep the backdrop composed while collapsed so expansion reuses it instead of decoding/blurring again.
                AlbumMotionBlur(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (active) 1f else 0f),
                    albumUrl = song?.coverUrl,
                    whiteObscuration = StarTheme.colors.scrim.copy(alpha = PlaybackGeometry.backdropScrimAlpha),
                    blackObscuration = StarTheme.colors.scrim.copy(alpha = PlaybackGeometry.backdropScrimAlpha),
                    paused = !active || paused,
                )
            }
            AppScaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding().displayCutoutPadding(),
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
        }
    }
}

@Composable
private fun PlaybackEmptyState(onOpenLibrary: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(StarTheme.spacing.xxl),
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
