package com.zxhhyj.music.ui.component

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zxhhyj.ui.basic.AppVerticalScrollBar
import com.zxhhyj.ui.basic.LocalStarTopBarScrollBehavior
import com.zxhhyj.ui.theme.currentAdaptiveLayout

@Composable
fun MusicLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    scrollbarInsets: PaddingValues = contentPadding,
    contentModifier: Modifier = Modifier,
    scrollbarModifier: Modifier = Modifier,
    autoScrolling: Boolean = false,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) {
    MusicScrollContainer(modifier, state, scrollbarInsets, scrollbarModifier, autoScrolling) { fling ->
        LazyColumn(
            modifier = contentModifier,
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            flingBehavior = fling,
            content = content,
        )
    }
}

@Composable
fun MusicAdaptiveGrid(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    state: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit,
) {
    // 保持 StarAdaptiveGrid 的自适应列宽与间距，同时让网格使用与列表相同的 fling。
    val layout = currentAdaptiveLayout
    val gap = Arrangement.spacedBy(layout.gridGap.dp)
    MusicScrollContainer(modifier, state, contentPadding) { fling ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(layout.gridMinWidth.dp),
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = gap,
            verticalArrangement = gap,
            flingBehavior = fling,
            content = content,
        )
    }
}

@Composable
fun MusicScrollableColumn(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!scrollable) {
        Column(modifier.padding(contentPadding), verticalArrangement, horizontalAlignment, content)
        return
    }
    val state = rememberScrollState()
    MusicScrollContainer(modifier, state, PaddingValues()) { fling ->
        Column(
            Modifier.verticalScroll(state, flingBehavior = fling).padding(contentPadding),
            verticalArrangement,
            horizontalAlignment,
            content,
        )
    }
}

@Composable
private fun MusicScrollContainer(
    modifier: Modifier,
    state: ScrollableState,
    insets: PaddingValues,
    scrollbarModifier: Modifier = Modifier,
    autoScrolling: Boolean = false,
    content: @Composable (FlingBehavior) -> Unit,
) {
    val platform = ScrollableDefaults.flingBehavior()
    val density = LocalDensity.current.density
    val fling = remember(platform, density) { MusicFlingBehavior(platform, density) }
    var hovered by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.pointerInput(fling) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    fling.observe(event.type, change.scrollDelta.y)
                    if (change.type == PointerType.Mouse) {
                        when (event.type) {
                            PointerEventType.Enter -> hovered = true
                            PointerEventType.Exit -> hovered = false
                        }
                    }
                }
            }
        },
        propagateMinConstraints = true,
    ) {
        content(fling)
        // 歌词自动跟随时，只有鼠标悬停才显示滚动条，避免每行都闪一次。
        if (autoScrolling && !hovered) return@Box
        // 只在内容测量后叠加轨道，避免把原本包裹内容的弹层撑至全高。
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            val bar = LocalStarTopBarScrollBehavior.current.state
            val metrics = LocalDensity.current
            // padding 在测量阶段读取高度，折叠标题时不用逐帧重组整个滚动容器。
            val trackInsets = remember(insets, bar, metrics) {
                object : PaddingValues by PaddingValues() {
                    override fun calculateTopPadding(): Dp = with(metrics) {
                        val top = insets.calculateTopPadding()
                        if (top == 0.dp) top
                        else (top - (bar.expandedHeight - bar.currentHeight).toDp()).coerceAtLeast(0.dp)
                    }

                    override fun calculateBottomPadding(): Dp = insets.calculateBottomPadding()
                }
            }
            // 滚动条和内容是兄弟节点，指针位于轨道上时也要将滚轮交给同一滚动状态。
            val track = scrollbarModifier
                .padding(trackInsets)
                .scrollable(
                    state = state,
                    orientation = Orientation.Vertical,
                    enabled = hovered,
                    reverseDirection = true,
                    flingBehavior = fling,
                )
            if (state is LazyListState) {
                AppVerticalScrollBar(state, track, alwaysVisible = hovered)
            } else {
                MusicScrollIndicator(state, track, hovered)
            }
        }
    }
}
