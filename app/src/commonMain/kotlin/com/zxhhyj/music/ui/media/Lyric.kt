package com.zxhhyj.music.ui.media

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.domain.playback.lyrics.LyricsDocument
import com.zxhhyj.music.domain.playback.lyrics.LyricsParser
import com.zxhhyj.music.domain.playback.lyrics.TimedLyricLine
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.no_lyrics
import com.zxhhyj.music.ui.theme.translucentWhiteColor
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

const val AnimDurationMillis = 1000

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
    liveTime: Int,
    lyricAnimDuration: Int = AnimDurationMillis,
    translation: Boolean,
    lyricScrollAnimationSpec: AnimationSpec<Float> = tween(AnimDurationMillis),
    fontSize: TextUnit = SettingsController.LyricFontSize.sp,
    fontLineHeight: TextUnit = SettingsController.LyricFontLineHeight.sp,
    fontBold: Boolean = SettingsController.LyricFontBold,
    onClick: (Int) -> Unit
) {
    val document = remember(lyric) { LyricsParser.parse(lyric) }

    @Composable
    fun LyricItem(modifier: Modifier, source: String, target: String?, light: Boolean) {
        val textColor by animateColorAsState(
            targetValue = if (light) Color.White else translucentWhiteColor,
            label = "lyric_text_color",
            animationSpec = tween(lyricAnimDuration)
        )
        val textScale by animateFloatAsState(
            targetValue = if (light) 1.05f else 1f,
            label = "lyric_text_scale",
            animationSpec = tween(lyricAnimDuration)
        )
        Text(
            modifier = modifier
                .then(lyricItemModifier)
                .graphicsLayer {
                    scaleX = textScale
                    scaleY = textScale
                    transformOrigin = TransformOrigin(0f, 0f)
                },
            text = buildAnnotatedString {
                append(source)
                if (translation && target != null) {
                    withStyle(
                        style = SpanStyle(
                            color = translucentWhiteColor, fontSize = fontSize * 0.8f
                        )
                    ) {
                        append("\n${target}")
                    }
                }
            },
            lineHeight = fontLineHeight,
            color = textColor,
            fontSize = fontSize,
            fontWeight = if (fontBold) FontWeight.Bold else null,
            textAlign = TextAlign.Left
        )
    }

    key(lyric) {
        when (document) {
            LyricsDocument.Empty -> Box(modifier, contentAlignment = Alignment.Center) {
                LyricItem(Modifier, stringResource(Res.string.no_lyrics), null, false)
            }
            is LyricsDocument.Plain -> LazyColumn(modifier.fillMaxSize()) {
                items(document.lines) { line ->
                    LyricItem(Modifier.fillMaxWidth(), line, null, false)
                }
            }
            is LyricsDocument.Timed -> TimedLyricList(
                modifier = modifier,
                lines = document.lines,
                position = document.activeLineIndex(liveTime.toLong() + lyricAnimDuration / 10),
                scrollAnimationSpec = lyricScrollAnimationSpec,
                onClick = onClick,
            ) { itemModifier, line, active ->
                LyricItem(itemModifier, line.text, line.translation, active)
            }
        }
    }
}

@Composable
private fun TimedLyricList(
    modifier: Modifier,
    lines: List<TimedLyricLine>,
    position: Int,
    scrollAnimationSpec: AnimationSpec<Float>,
    onClick: (Int) -> Unit,
    lyricItem: @Composable (Modifier, TimedLyricLine, Boolean) -> Unit,
) {
    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var followPlayback by remember { mutableStateOf(true) }
    var initialScroll by remember { mutableStateOf(true) }
    var resumeFollowJob by remember { mutableStateOf<Job?>(null) }
    val manualScroll = remember(coroutineScope) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    followPlayback = false
                    resumeFollowJob?.cancel()
                    resumeFollowJob = coroutineScope.launch {
                        delay(1500)
                        followPlayback = true
                    }
                }
                return Offset.Zero
            }
        }
    }

    BoxWithConstraints(modifier) {
        val halfHeight = maxHeight / 2
        val lyricHeightPx = with(LocalDensity.current) { maxHeight.roundToPx() }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 0.99F }
                .drawWithContent {
                    val colors = listOf(
                        Color.Transparent,
                        Color.Black,
                        Color.Black,
                        Color.Black,
                        Color.Black,
                        Color.Black,
                        Color.Black,
                        Color.Black,
                        Color.Transparent
                    )
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(colors), blendMode = BlendMode.DstIn
                    )
                }
                .nestedScroll(manualScroll),
            state = lazyListState,
        ) {
            item {
                Spacer(modifier = Modifier.height(halfHeight))
            }
            itemsIndexed(lines) { index, line ->
                lyricItem(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedRectangle(StarTheme.shapes.cornerRadius))
                        .clickable {
                            resumeFollowJob?.cancel()
                            followPlayback = true
                            onClick(line.startMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
                        },
                    line,
                    index == position,
                )
            }
            item {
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
