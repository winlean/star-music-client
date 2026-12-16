package com.zxhhyj.music.ui.screen.play

import com.zxhhyj.ui.basic.PanelState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 播放面板与展开页签由组件拥有，返回先走页签栈再允许外壳收起。/ The player panel and expanded tabs are component-owned; back walks the tab stacks before the shell may collapse. */
class PlaybackComponentTest {

    @Test
    fun defaultsAreCollapsedAndPlayerTab() {
        val component = PlaybackComponent()

        assertEquals(PanelState.COLLAPSED, component.panelController.panelState)
        assertEquals(PlaybackTab.Player, component.pageState.compactTab)
        assertEquals(PlaybackTab.Lyric, component.pageState.detailTab)
    }

    @Test
    fun freshComponentDoesNotInheritAnotherComponentsState() {
        val first = PlaybackComponent()
        first.panelController.swipeTo(PanelState.EXPANDED)

        val second = PlaybackComponent()

        assertEquals(PanelState.COLLAPSED, second.panelController.panelState)
    }

    @Test
    fun expandedLayerConsumesBackThroughItsComponent() {
        val component = PlaybackComponent()
        assertFalse(component.backHandler.dispatch())

        component.pageState.select(PlaybackTab.Queue)

        // 展开页签先消费返回，不直接收起面板。/ The expanded tabs consume back before the shell collapses the panel.
        assertTrue(component.dispatchBack())
        assertEquals(PlaybackTab.Queue, component.pageState.compactTab)
        assertEquals(PlaybackTab.Lyric, component.pageState.detailTab)

        assertTrue(component.dispatchBack())
        assertEquals(PlaybackTab.Player, component.pageState.compactTab)

        // 页签栈见底后返回 false，外壳才会收起。/ Once the tab stacks are exhausted it returns false so the shell may collapse.
        assertFalse(component.dispatchBack())
    }

    @Test
    fun disposedPlaybackComponentNoLongerHandlesBack() {
        val component = PlaybackComponent()
        component.pageState.select(PlaybackTab.Queue)
        component.dispose()

        assertFalse(component.dispatchBack())
    }

    @Test
    fun disposeCanBeCalledRepeatedly() {
        val component = PlaybackComponent()
        component.dispose()
        component.dispose()
    }
}
