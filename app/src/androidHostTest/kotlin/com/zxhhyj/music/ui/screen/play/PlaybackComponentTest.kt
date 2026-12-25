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
    fun phoneReturnsToControlsInOneStepWithoutChangingTheHiddenPane() {
        val component = PlaybackComponent()
        for (tab in listOf(PlaybackTab.Queue, PlaybackTab.Lyric)) {
            component.pageState.select(tab)
            assertTrue(component.dispatchBack(wide = false))
            assertEquals(PlaybackTab.Player, component.pageState.compactTab)
            assertEquals(tab, component.pageState.detailTab)
            assertFalse(component.dispatchBack(wide = false))
        }
    }

    @Test
    fun widePlayerOnlyReturnsFromQueueToLyrics() {
        val component = PlaybackComponent()
        component.pageState.select(PlaybackTab.Queue)
        assertTrue(component.dispatchBack(wide = true))
        assertEquals(PlaybackTab.Queue, component.pageState.compactTab)
        assertEquals(PlaybackTab.Lyric, component.pageState.detailTab)
        assertFalse(component.dispatchBack(wide = true))
    }

    @Test
    fun disposedPlaybackComponentNoLongerHandlesBack() {
        val component = PlaybackComponent()
        component.pageState.select(PlaybackTab.Queue)
        component.dispose()

        assertFalse(component.dispatchBack(wide = false))
    }

    @Test
    fun disposeCanBeCalledRepeatedly() {
        val component = PlaybackComponent()
        component.dispose()
        component.dispose()
    }
}
