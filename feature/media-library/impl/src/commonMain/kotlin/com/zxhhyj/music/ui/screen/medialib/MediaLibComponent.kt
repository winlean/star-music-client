package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.zxhhyj.music.domain.settings.LibraryHomeLayout
import com.zxhhyj.music.domain.settings.LibraryView
import androidx.compose.runtime.Stable
import com.zxhhyj.music.ui.navigation.AppBackHandler
import com.zxhhyj.music.ui.selection.MediaSelectionScope
import com.zxhhyj.music.ui.selection.SelectionManager

/**
 * 媒体库页面组件：持有列表滚动位置、选择作用域与返回处理。 * Media-library page component: owns the list scroll position, selection scope, and back handling; selection and page
 * actions now belong to MediaLibraryPresenter.
 *
 * 组件实例由导航外壳持有（首页页签的子组件）；选择与页面状态不随重建丢失。 * The navigation shell owns the component instance (the home-tab Decompose child), so Android rotation/window
 * recreation keeps the scroll position; back handling goes inert when the shell releases the component.
 */
@Stable
class MediaLibComponent(
    val selection: SelectionManager,
) {

    /** 列表滚动位置；由组件持有，Composable 不再自己 remember。/ List scroll position owned by the component, no longer remembered by the composable. */
    val listState: LazyListState = LazyListState()
    internal var lastLayout: LibraryHomeLayout? = null
    private val grids = mutableMapOf<LibraryView, LazyGridState>()

    internal fun gridState(view: LibraryView): LazyGridState =
        grids.getOrPut(view) { LazyGridState() }

    /** 选择模式作用域：同一时间只有当前列表可以处于选择模式。/ Selection scope: at most one list is in selection mode at a time. */
    val selectionScope: String = SelectionScope

    /** 媒体库是否处于选择模式。/ Whether the media library is in selection mode. */
    val selectionActive: Boolean get() = selection.isActiveIn(selectionScope)

    /** 当前选中的歌曲数。/ Number of selected songs. */
    val selectedCount: Int get() = selection.count

    val backHandler: AppBackHandler = AppBackHandler()

    /** 询问组件是否消费返回事件。/ Ask the component whether it consumes a back event. */
    fun dispatchBack(): Boolean = backHandler.dispatch()

    init {
        // 选择模式下返回先退出选择，不触发页面导航；组件释放时回调随之清空。        // In selection mode back exits selection before page navigation; callbacks are cleared with the component.
        backHandler.register {
            if (selectionActive) {
                selection.clear()
                true
            } else {
                false
            }
        }
    }

    /** 滚动到列表顶部。/ Scroll the list to the top. */
    suspend fun scrollToTop(view: LibraryView = LibraryView.Songs) {
        if (view == LibraryView.Songs) listState.scrollToItem(0) else gridState(view).scrollToItem(0)
    }

    /** 释放组件；宿主销毁时调用。/ Release the component; invoked when the host is disposed. */
    fun dispose() {
        backHandler.clear()
    }

    companion object {
        /** 媒体库选择作用域；Presenter 与页面组件共用同一常量。/ Scope shared by the presenter and the page component. */
        const val SelectionScope: String = MediaSelectionScope.MediaLibrary
    }
}
