package com.zxhhyj.music.ui.media

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.playback.lyrics.LyricsDocument
import com.zxhhyj.music.domain.playback.lyrics.LyricsParser
import com.zxhhyj.music.domain.playback.lyrics.TimedLyricLine
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.no_lyrics
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

const val AnimDurationMillis = 1000

private val LyricNaturalEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val DefaultLyricScrollSpring: AnimationSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 190f)
private val DefaultLyricScaleSpring: AnimationSpec<Float> = spring(dampingRatio = 0.84f, stiffness = 260f)
internal const val LYRIC_SEEK_MATCH_TOLERANCE_MS = 150L
internal const val LYRIC_SEEK_HOLD_TIMEOUT_MS = 1_500L

/**
 * 点击歌词跳转后短暂锁住目标行与目标时间，避免异步 seek 生效前
 * 列表先回弹到旧播放位置再跳回目标行，同时避免逐字高亮闪回旧进度。
 */
internal class LyricSeekHold {
    var targetIndex by mutableStateOf<Int?>(null)
        private set
    var targetTimeMs by mutableStateOf<Long?>(null)
        private set
    var generation by mutableIntStateOf(0)
        private set
    private var initialPlaybackIndex: Int = -1

    fun request(index: Int, timeMs: Long, currentPlaybackIndex: Int) {
        targetIndex = index
        targetTimeMs = timeMs.coerceAtLeast(0L)
        initialPlaybackIndex = currentPlaybackIndex
        generation++
    }

    fun clear() {
        targetIndex = null
        targetTimeMs = null
        initialPlaybackIndex = -1
    }

    fun resolveDisplayIndex(playbackIndex: Int): Int = targetIndex ?: playbackIndex

    fun resolveDisplayTimeMs(playbackTimeMs: Long): Long = targetTimeMs ?: playbackTimeMs

    fun isSettled(playbackIndex: Int, playbackTimeMs: Long): Boolean {
        val targetIdx = targetIndex ?: return true
        val targetMs = targetTimeMs ?: return true
        if (abs(playbackTimeMs - targetMs) <= LYRIC_SEEK_MATCH_TOLERANCE_MS) return true
        return playbackIndex == targetIdx && initialPlaybackIndex != targetIdx
    }
}

/**
 * 计算单行歌词的目标透明度：自动跟随时按与当前句的距离形成柔和景深阶梯；
 * 用户手动滚动浏览时统一提亮，便于阅读与点选。
 */
internal fun lyricLineTargetAlpha(distance: Int, active: Boolean, browsing: Boolean): Float = when {
    browsing -> if (active) 1f else 0.78f
    active || distance == 0 -> 1f
    distance == 1 -> 0.56f
    distance == 2 -> 0.38f
    else -> 0.24f
}

/**
 * 计算单行歌词的目标缩放：当前句轻微放大突出重心，远行轻度收拢增强纵深感。
 */
internal fun lyricLineTargetScale(distance: Int, active: Boolean, browsing: Boolean): Float = when {
    browsing -> if (active) 1.03f else 1f
    active || distance == 0 -> 1.05f
    distance == 1 -> 1f
    else -> 0.97f
}

/**
 * 渲染纯文本或随播放同步的歌词。 / Renders plain lyrics or lyrics synchronized with playback.
 * 部分实现参考 https://juejin.cn/post/7046235192616779784，感谢 Kyant。
 * Parts are based on https://juejin.cn/post/7046235192616779784; thanks to Kyant.
 */
@Composable
fun Lyric(
    modifier: Modifier = Modifier,
    lyricItemModifier: Modifier,
    lyric: String?,
    liveTime: State<Int>,
    lyricAnimDuration: Int = AnimDurationMillis,
    translation: Boolean,
    lyricScrollAnimationSpec: AnimationSpec<Float> = DefaultLyricScrollSpring,
    fontSize: TextUnit = SettingsController.LyricFontSize.sp,
    fontLineHeight: TextUnit = SettingsController.LyricFontLineHeight.sp,
    fontBold: Boolean = SettingsController.LyricFontBold,
    paused: Boolean = true,
    onClick: (Int) -> Unit
) {
    val document = remember(lyric) { LyricsParser.parse(lyric) }
    val alphaDuration = minOf(lyricAnimDuration, 420).coerceAtLeast(120)
    val fontWeight = if (fontBold) FontWeight.Bold else null

    @Composable
    fun LyricItem(
        modifier: Modifier,
        source: String,
        target: String?,
        active: Boolean,
        distance: Int,
        browsing: Boolean,
        itemLiveTimeMs: () -> Long = { 0L },
        itemPaused: Boolean = paused,
        timedLine: TimedLyricLine? = null,
        nextLineStartMs: Long? = null,
    ) {
        val textAlpha by animateFloatAsState(
            targetValue = lyricLineTargetAlpha(distance = distance, active = active, browsing = browsing),
            animationSpec = tween(durationMillis = alphaDuration, easing = LyricNaturalEase),
            label = "lyric_text_alpha",
        )
        val textScale by animateFloatAsState(
            targetValue = lyricLineTargetScale(distance = distance, active = active, browsing = browsing),
            animationSpec = DefaultLyricScaleSpring,
            label = "lyric_text_scale",
        )
        val textColor = Color.White
        val translationColor = Color.White.copy(alpha = 0.78f)
        val itemLayoutModifier = modifier
            .then(lyricItemModifier)
            .graphicsLayer {
                scaleX = textScale
                scaleY = textScale
                alpha = textAlpha.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
        val resolvedSegments = remember(timedLine, nextLineStartMs) {
            timedLine?.resolveSegmentTimings(nextLineStartMs).orEmpty()
        }

        if (resolvedSegments.isNotEmpty()) {
            Column(modifier = itemLayoutModifier) {
                if (active) {
                    WordSweepLyricText(
                        modifier = Modifier.fillMaxWidth(),
                        text = source,
                        segments = resolvedSegments,
                        liveTimeMs = itemLiveTimeMs,
                        paused = itemPaused,
                        fontSize = fontSize,
                        lineHeight = fontLineHeight,
                        fontWeight = fontWeight,
                    )
                } else {
                    Text(
                        modifier = Modifier.fillMaxWidth(),
                        text = source,
                        lineHeight = fontLineHeight,
                        color = textColor,
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        textAlign = TextAlign.Left,
                    )
                }
                if (translation && target != null) {
                    Text(
                        modifier = Modifier.fillMaxWidth(),
                        text = target,
                        lineHeight = fontLineHeight,
                        color = translationColor,
                        fontSize = fontSize * 0.8f,
                        fontWeight = fontWeight,
                        textAlign = TextAlign.Left,
                    )
                }
            }
            return
        }

        Text(
            modifier = itemLayoutModifier,
            text = buildAnnotatedString {
                append(source)
                if (translation && target != null) {
                    withStyle(
                        style = SpanStyle(
                            color = translationColor,
                            fontSize = fontSize * 0.8f,
                        )
                    ) {
                        append("\n${target}")
                    }
                }
            },
            lineHeight = fontLineHeight,
            color = textColor,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = TextAlign.Left
        )
    }

    key(lyric) {
        when (document) {
            LyricsDocument.Empty -> Box(modifier, contentAlignment = Alignment.Center) {
                LyricItem(Modifier, stringResource(Res.string.no_lyrics), null, active = false, distance = 1, browsing = true)
            }
            is LyricsDocument.Plain -> MusicLazyColumn(modifier.fillMaxSize()) {
                items(document.lines) { line ->
                    LyricItem(Modifier.fillMaxWidth(), line, null, active = false, distance = 1, browsing = true)
                }
            }
            is LyricsDocument.Timed -> {
                // 同一句内的进度变化只驱动逐字高亮，不重新组合列表及所有可见行。
                val position by remember(document, liveTime, lyricAnimDuration) {
                    derivedStateOf {
                        document.activeLineIndex(liveTime.value.coerceAtLeast(0).toLong() + minOf(lyricAnimDuration / 10, 120))
                    }
                }
                TimedLyricList(
                    modifier = modifier,
                    lines = document.lines,
                    playbackPosition = position,
                    playbackTime = liveTime,
                    scrollAnimationSpec = lyricScrollAnimationSpec,
                    onClick = onClick,
                ) { itemModifier, line, nextLineStartMs, active, distance, browsing, displayTimeMs, holdingSeek ->
                    LyricItem(
                        modifier = itemModifier,
                        source = line.text,
                        target = line.translation,
                        active = active,
                        distance = distance,
                        browsing = browsing,
                        itemLiveTimeMs = displayTimeMs,
                        itemPaused = paused || holdingSeek,
                        timedLine = line,
                        nextLineStartMs = nextLineStartMs,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimedLyricList(
    modifier: Modifier,
    lines: List<TimedLyricLine>,
    playbackPosition: Int,
    playbackTime: State<Int>,
    scrollAnimationSpec: AnimationSpec<Float>,
    onClick: (Int) -> Unit,
    lyricItem: @Composable (Modifier, TimedLyricLine, Long?, Boolean, Int, Boolean, () -> Long, Boolean) -> Unit,
) {
    val lazyListState = rememberLazyListState()
    val seekHold = remember { LyricSeekHold() }
    var followPlayback by remember { mutableStateOf(true) }
    var initialScroll by remember { mutableStateOf(true) }
    var holdingScrollbar by remember { mutableStateOf(false) }
    val latestPlaybackPosition by rememberUpdatedState(playbackPosition)
    val position = seekHold.resolveDisplayIndex(playbackPosition)
    val displayTimeMs = remember(seekHold, playbackTime) {
        { seekHold.resolveDisplayTimeMs(playbackTime.value.toLong()) }
    }
    val holdingSeek = seekHold.targetIndex != null

    LaunchedEffect(seekHold.generation, playbackTime) {
        if (seekHold.targetIndex == null) return@LaunchedEffect
        withTimeoutOrNull(LYRIC_SEEK_HOLD_TIMEOUT_MS) {
            snapshotFlow { seekHold.isSettled(latestPlaybackPosition, playbackTime.value.toLong()) }.first { it }
        }
        seekHold.clear()
    }

    // 拖动滑块会直接定位，不经过嵌套滚动。松手并结束惯性后才开始计时。
    if (!followPlayback && !holdingScrollbar && !lazyListState.isScrollInProgress) {
        LaunchedEffect(Unit) {
            delay(1500)
            followPlayback = true
        }
    }

    val manualScroll = remember(seekHold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    seekHold.clear()
                    followPlayback = false
                }
                return Offset.Zero
            }
        }
    }

    BoxWithConstraints(modifier) {
        val halfHeight = maxHeight / 2
        val lyricHeightPx = with(LocalDensity.current) { maxHeight.roundToPx() }
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(manualScroll),
            state = lazyListState,
            autoScrolling = followPlayback,
            scrollbarModifier = Modifier.pointerInput(seekHold) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    holdingScrollbar = true
                    seekHold.clear()
                    followPlayback = false
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        holdingScrollbar = false
                    }
                }
            },
            contentModifier = Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val mask = Brush.verticalGradient(
                        0f to Color.Transparent, 0.125f to Color.Black,
                        0.875f to Color.Black, 1f to Color.Transparent,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = mask, blendMode = BlendMode.DstIn)
                    }
                },
        ) {
            item(key = "lyric-top-spacer") {
                Spacer(modifier = Modifier.height(halfHeight))
            }
            itemsIndexed(
                items = lines,
                // 换歌词时外层 key 会重建整份列表，行内索引在这份文档中固定。
                key = { index, _ -> index },
            ) { index, line ->
                val active = index == position
                val distance = if (position >= 0) abs(index - position) else 1
                lyricItem(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedRectangle(StarTheme.shapes.cornerRadius))
                        .clickable {
                            seekHold.request(
                                index = index,
                                timeMs = line.startMs,
                                currentPlaybackIndex = latestPlaybackPosition,
                            )
                            followPlayback = true
                            onClick(line.startMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
                        },
                    line,
                    lines.getOrNull(index + 1)?.startMs,
                    active,
                    distance,
                    !followPlayback,
                    displayTimeMs,
                    holdingSeek,
                )
            }
            item(key = "lyric-bottom-spacer") {
                Spacer(modifier = Modifier.height(halfHeight))
            }
        }

        LaunchedEffect(position, followPlayback, lyricHeightPx) {
            if (!followPlayback) return@LaunchedEffect

            val index = position + 1
            val isVisible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == index }
            if (!isVisible) {
                val offset = -lyricHeightPx / 2
                if (initialScroll) {
                    lazyListState.scrollToItem(index, offset)
                } else {
                    lazyListState.animateScrollToItem(index, offset)
                }
            }

            val layout = lazyListState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (item != null) {
                val centerOffset = (lyricHeightPx - item.size) / 2
                val distance = item.offset - layout.viewportStartOffset - centerOffset
                if (distance != 0) {
                    if (isVisible && !initialScroll) {
                        lazyListState.animateScrollBy(distance.toFloat(), animationSpec = scrollAnimationSpec)
                    } else {
                        lazyListState.scrollBy(distance.toFloat())
                    }
                }
            }
            initialScroll = false
        }
    }
}
