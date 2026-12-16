package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.ui.selection.SelectionManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 媒体库页面组件的状态与返回处理：选择模式、滚动位置与释放失效。/ Media-library page component: selection, scroll position, and release inertness. */
class MediaLibComponentTest {

    @Test
    fun backExitsSelectionBeforePageNavigation() {
        val component = MediaLibComponent(SelectionManager())

        // 没有选择时组件不消费返回，交给页面历史。/ With no selection the component declines, leaving back to page history.
        assertFalse(component.backHandler.dispatch())

        component.selection.start(component.selectionScope, "song-key", 2)
        assertTrue(component.selectionActive)
        assertEquals(1, component.selectedCount)

        assertTrue(component.backHandler.dispatch())
        assertFalse(component.selectionActive)
        assertEquals(0, component.selectedCount)

        assertFalse(component.backHandler.dispatch())
    }

    @Test
    fun theSameComponentKeepsItsScrollPosition() {
        val component = MediaLibComponent(SelectionManager())
        component.listState.requestScrollToItem(7, 24)
        assertEquals(7, component.listState.firstVisibleItemIndex)
        assertEquals(24, component.listState.firstVisibleItemScrollOffset)

        // 选择模式等操作不重建列表状态。/ Operations such as selection never rebuild the list state.
        component.selection.start(component.selectionScope, song("/music/a.flac").selectionKeyForTest(), 0)
        component.selection.clear()
        assertSame(component.listState, component.listState)
        assertEquals(7, component.listState.firstVisibleItemIndex)
        assertEquals(24, component.listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun releasedPageComponentNoLongerHandlesBack() {
        val component = MediaLibComponent(SelectionManager())
        component.selection.start(component.selectionScope, "song-key", 0)
        val handler = component.backHandler

        component.dispose()

        assertFalse(handler.dispatch())
        assertFalse(component.backHandler.dispatch())
    }

    @Test
    fun componentImplementsThePageComponentContract() {
        val component = MediaLibComponent(SelectionManager())
        assertFalse(component.dispatchBack())
    }

    private fun song(path: String) = SongBean(
        coverUrl = null,
        albumName = null,
        artistName = null,
        duration = null,
        data = path,
        dateModified = 0L,
        songName = path,
        size = 0L,
        id = null,
        bitrate = null,
        samplingRate = null,
        lyric = null,
        channels = 2,
        encoder = null,
        genre = null,
        bitDepth = null,
    )

    private fun SongBean.selectionKeyForTest(): String =
        "${sourceId ?: com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID}\u0000$data"
}
