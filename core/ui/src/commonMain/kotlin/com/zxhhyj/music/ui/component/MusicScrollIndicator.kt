package com.zxhhyj.music.ui.component

import androidx.compose.foundation.ScrollIndicatorState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Star UI 的 AppVerticalScrollBar 仅支持 LazyListState。网格和普通滚动区使用相同的尺寸和颜色。 */
@Composable
internal fun MusicScrollIndicator(state: ScrollableState, modifier: Modifier, hovered: Boolean) {
    val indicator = state.scrollIndicatorState ?: return
    if (!state.canScrollForward && !state.canScrollBackward) return
    var dragging by remember(state) { mutableStateOf(false) }
    var visible by remember(state) { mutableStateOf(false) }
    val active = hovered || dragging || state.isScrollInProgress
    LaunchedEffect(state, active) {
        if (active) {
            visible = true
        } else if (visible) {
            delay(1100)
            visible = false
        }
    }
    if (!visible && !active) return

    val scope = rememberCoroutineScope()
    val minHeight = with(LocalDensity.current) { StarTheme.sizes.scrollbarMinThumbHeight.toPx() }
    val thumbWidth = StarTheme.sizes.scrollbarWidth
    val inset = StarTheme.spacing.xs
    val color = StarTheme.colors.onSurfaceVariant.copy(alpha = if (dragging) 0.72f else 0.45f)
    Box(
        modifier.fillMaxHeight().width(StarTheme.sizes.scrollbarHitWidth)
            .pointerInput(state, minHeight) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val thumb = state.thumb(indicator, size.height.toFloat(), minHeight)
                    val grab = (down.position.y - thumb.top).takeIf { it in 0f..thumb.height }
                    fun seek(y: Float) {
                        val current = state.thumb(indicator, size.height.toFloat(), minHeight)
                        val progress = current.progressAt(y, grab ?: current.height / 2)
                        scope.launch { state.seek(indicator, progress) }
                    }
                    dragging = true
                    down.consume()
                    try {
                        if (grab == null) seek(down.position.y)
                        drag(down.id) { change ->
                            change.consume()
                            seek(change.position.y)
                        }
                    } finally {
                        dragging = false
                    }
                }
            }
            .drawBehind {
                val thumb = state.thumb(indicator, size.height, minHeight)
                val width = thumbWidth.toPx()
                val left = if (layoutDirection == LayoutDirection.Ltr) size.width - inset.toPx() - width else inset.toPx()
                drawRoundRect(color, Offset(left, thumb.top), Size(width, thumb.height), CornerRadius(width / 2))
            },
    )
}

internal data class ScrollThumb(val top: Float, val height: Float, val travel: Float) {
    fun progressAt(y: Float, grab: Float): Float = when {
        travel <= 0f || y <= 0f -> 0f
        y >= height + travel - 1f -> 1f
        else -> ((y - grab) / travel).coerceIn(0f, 1f)
    }
}

internal fun ScrollableState.thumb(indicator: ScrollIndicatorState, track: Float, minimum: Float): ScrollThumb {
    val range = (indicator.contentSize - indicator.viewportSize).coerceAtLeast(1)
    // 轨道已扣除覆盖在内容上的标题栏。短窗口也要留出可拖动的行程。
    val height = (track * track / (track + range))
        .coerceIn(minOf(minimum, track / 2), track - minOf(1f, track / 2))
    val travel = track - height
    val progress = when {
        !canScrollBackward -> 0f
        !canScrollForward -> 1f
        else -> (indicator.scrollOffset.toFloat() / range).coerceIn(0f, 1f)
    }
    return ScrollThumb(travel * progress, height, travel)
}

private suspend fun ScrollableState.seek(indicator: ScrollIndicatorState, progress: Float) {
    if (this is ScrollState) {
        scrollTo((maxValue * progress).roundToInt())
    } else if (this is LazyGridState) {
        val info = layoutInfo
        val count = info.totalItemsCount
        if (count == 0) return
        if (progress == 1f) {
            scrollToItem(count - 1)
            // 矮窗口的最后一行可能比可见区域还高。
            val end = layoutInfo
            val last = end.visibleItemsInfo.lastOrNull() ?: return
            val remaining = last.offset.y + last.size.height + end.afterContentPadding - end.viewportEndOffset
            if (remaining > 0) scrollBy(remaining.toFloat())
            return
        }
        // 按行跳转，长网格无需组合沿途的所有卡片。
        val columns = info.maxSpan.coerceAtLeast(1)
        val rows = (count - 1) / columns + 1
        val extent = ((indicator.contentSize - info.beforeContentPadding - info.afterContentPadding +
            info.mainAxisItemSpacing) / rows).coerceAtLeast(1)
        val target = ((indicator.contentSize - indicator.viewportSize).coerceAtLeast(0) * progress).roundToInt()
        scrollToItem((target / extent).coerceAtMost(rows - 1) * columns, target % extent)
    }
}
