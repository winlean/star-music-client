package com.zxhhyj.music.ui.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import com.zxhhyj.ui.basic.StarTopBarScrollBehavior
import com.zxhhyj.ui.basic.StarTopBarState
import kotlin.test.Test
import kotlin.test.assertEquals

/** 折叠标题栏滚动行为的消费规则，与 Material3 TopAppBarScrollBehavior 对齐。 / Consumption rules of the collapsing top bar behavior, aligned with Material3's TopAppBarScrollBehavior. */
class StarTopBarScrollBehaviorTest {

    private fun behavior(
        expandedHeight: Int,
        collapsedHeight: Int,
        enterAlways: Boolean = false,
    ): StarTopBarScrollBehavior = StarTopBarScrollBehavior(
        state = StarTopBarState().apply {
            this.expandedHeight = expandedHeight
            this.collapsedHeight = collapsedHeight
        },
        enterAlways = enterAlways,
    )

    private val drag = NestedScrollSource.UserInput

    @Test
    fun upwardScrollCollapsesBarBeforeListScrolls() {
        val behavior = behavior(expandedHeight = 240, collapsedHeight = 64)
        assertEquals(176f, behavior.state.collapseRange)

        // 第一段上滑全部用于折叠，列表还没开始滚。 / The first drag only collapses the bar.
        assertEquals(-100f, behavior.onPreScroll(Offset(0f, -100f), drag).y)
        assertEquals(-100f, behavior.state.heightOffset)

        // 第二段最多消费剩余折叠距离，多出来的交还列表。 / The remainder only covers the rest of the range.
        assertEquals(-76f, behavior.onPreScroll(Offset(0f, -200f), drag).y)
        assertEquals(-176f, behavior.state.heightOffset)
        assertEquals(0f, behavior.onPreScroll(Offset(0f, -10f), drag).y)
    }

    @Test
    fun downwardScrollExpandsOnlyAfterListReachesTop() {
        val behavior = behavior(expandedHeight = 240, collapsedHeight = 64)
        behavior.state.heightOffset = -176f

        // 列表未到顶时，下拉由列表消费，标题栏不动。 / While the list can still scroll, the bar stays collapsed.
        assertEquals(0f, behavior.onPreScroll(Offset(0f, 50f), drag).y)
        assertEquals(-176f, behavior.state.heightOffset)

        // 列表到顶后，剩余下拉用来展开。 / Leftover drag at the top expands the bar.
        assertEquals(50f, behavior.onPostScroll(Offset.Zero, Offset(0f, 50f), drag).y)
        assertEquals(-126f, behavior.state.heightOffset)
        assertEquals(114, behavior.state.currentHeight)
    }

    @Test
    fun enterAlwaysExpandsOnDownwardDragWithoutWaitingForTop() {
        val behavior = behavior(expandedHeight = 240, collapsedHeight = 64, enterAlways = true)
        behavior.state.heightOffset = -176f
        assertEquals(100f, behavior.onPreScroll(Offset(0f, 100f), drag).y)
        assertEquals(-76f, behavior.state.heightOffset)
    }

    @Test
    fun fixedBarHasNoCollapseRangeAndNeverConsumesScroll() {
        val behavior = behavior(expandedHeight = 64, collapsedHeight = 64)
        assertEquals(0f, behavior.state.collapseRange)
        assertEquals(0f, behavior.onPreScroll(Offset(0f, -100f), drag).y)
        assertEquals(0f, behavior.onPostScroll(Offset.Zero, Offset(0f, 100f), drag).y)
        assertEquals(0f, behavior.state.heightOffset)
        assertEquals(64, behavior.state.currentHeight)
    }
}
