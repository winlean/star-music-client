package com.zxhhyj.music.ui.navigation

import com.zxhhyj.music.navigation.StarNavigationState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 供界面观察的历史控件状态，不公开完整路由快照。 / Observable history controls without exposing full route snapshots. */
internal data class NavigationHistoryState(
    val canGoBack: Boolean,
    val canGoBackFromHome: Boolean,
    val canGoForward: Boolean,
    val entryIds: List<Long>,
    val currentEntryId: Long,
)

/**
 * 会话浏览历史：把 nav3 的顶层栈与每条子栈作为同一个快照交给通用 [AppNavHistory]。
 * Session browsing history: the nav3 top-level stack plus every sub-stack form one snapshot handled by
 * [AppNavHistory].
 *
 * 快照保存的是各 `NavBackStack` 的路由列表，恢复时用 `clear() + addAll()` 写回；对话框和 Sheet 不参与历史。
 * The snapshot holds the route lists of the `NavBackStack`s and is written back with `clear() + addAll()`. Dialogs and
 * sheets are excluded from history.
 */
class NavigationHistory(
    private val state: StarNavigationState,
) {

    /** 顶层栈与子栈的联合快照。 / Combined snapshot of the top-level stack and the sub-stacks. */
    private data class PageSnapshot(
        val topLevel: List<ScreenDestination>,
        val stacks: Map<ScreenDestination, List<ScreenDestination>>,
    )

    private val history: AppNavHistory<PageSnapshot> = AppNavHistory(
        capture = {
            PageSnapshot(
                topLevel = state.topLevelStack.toList(),
                stacks = state.subStacks.mapValues { (_, stack) -> stack.toList() },
            )
        },
        restore = { snapshot ->
            // 先写子栈、最后写顶层栈，且顶层栈始终补回 startKey：读取方不会看到空栈。
            // Write sub-stacks first and the top-level stack last, always restoring startKey, so readers never see an
            // empty stack.
            state.subStacks.forEach { (key, stack) ->
                stack.clear()
                stack.addAll(snapshot.stacks[key].orEmpty().ifEmpty { listOf(key) })
            }
            state.topLevelStack.clear()
            state.topLevelStack.addAll(snapshot.topLevel.ifEmpty { listOf(state.startKey) })
        },
    )

    internal val uiState: Flow<NavigationHistoryState> = history.state.map { it.toUiState() }.distinctUntilChanged()
    internal val currentUiState: NavigationHistoryState get() = history.state.value.toUiState()

    private fun AppNavHistory.HistoryState<PageSnapshot>.toUiState() = NavigationHistoryState(
        canGoBack = canGoBack,
        canGoBackFromHome = previousHomeVisit() != null,
        canGoForward = canGoForward,
        entryIds = visits.map { it.id },
        currentEntryId = current.id,
    )

    /**
     * 上一条“停在家中根页”的访问：顶层为媒体库/更多且子栈停在根页，并且与当前首页顶层不同。
     * The previous visit resting on a home root: its top level is the library or more tab, its sub-stack sits on that
     * root, and it differs from the current home top level.
     *
     * 当前顶层不是首页时（搜索/歌单根），任何一条首页根访问都是合法目标。
     * When the current top level is not a home tab (search/playlist root), any home-root visit is a valid target.
     */
    private fun AppNavHistory.HistoryState<PageSnapshot>.previousHomeVisit(): AppNavHistory.Visit<PageSnapshot>? {
        val currentHome = current.snapshot.homeRootTopLevel()
        return visits.subList(0, index).lastOrNull { visit ->
            val visitHome = visit.snapshot.homeRootTopLevel()
            visitHome != null && (currentHome == null || visitHome != currentHome)
        }
    }

    /** 快照停在家中根页时返回该顶层 key，否则返回 null。 / The home top-level key when the snapshot rests on a home root, otherwise null. */
    private fun PageSnapshot.homeRootTopLevel(): ScreenDestination? {
        val top = topLevel.lastOrNull() ?: return null
        if (top != ScreenDestination.MediaLibraryKey && top != ScreenDestination.MoreKey) return null
        // 只有停在根页的访问才算首页访问，详情页不能成为窄屏首页返回目标。
        // Only visits resting on the root count; a detail page must not become a compact home target.
        val stack = stacks[top] ?: return top
        return if (stack.lastOrNull() == top) top else null
    }

    /** 是否有上一条访问。 / Whether a previous visit exists. */
    val canGoBack: Boolean get() = history.canGoBack

    /** 是否有下一条访问。 / Whether a next visit exists. */
    val canGoForward: Boolean get() = history.canGoForward

    /** 按浏览顺序排列的访问 ID。 / Visit ids in browsing order. */
    val entryIds: List<Long> get() = history.entryIds

    /** 当前访问 ID。 / Current visit id. */
    val currentEntryId: Long get() = history.currentEntryId

    /** 记录当前全部栈快照。 / Record the current snapshot of every stack. */
    fun record(): Boolean = history.record()

    /** 窄屏退栈后对齐历史，不把返回视为一次新访问。 / Align history after compact pop without adding a new visit. */
    internal fun recordBack(): Boolean = history.recordBack()

    /** 窄屏首页退到前一个首页访问。 / Restore the previous home visit from compact home. */
    internal fun backFromHome(): Boolean =
        history.state.value.previousHomeVisit()?.let { history.goTo(it.id) } ?: false

    /** 恢复上一条访问。 / Restore the previous visit. */
    fun back(): Boolean = history.back()

    /** 恢复下一条访问。 / Restore the next visit. */
    fun forward(): Boolean = history.forward()

    /** 按访问 ID 跳转。 / Jump to a visit id. */
    fun goTo(entryId: Long): Boolean = history.goTo(entryId)

    /** 合并多步导航为一次访问。 / Merge multiple navigation steps into one visit. */
    fun transaction(block: () -> Unit) = history.transaction(block)

    /** 冻结历史。 / Freeze history. */
    fun close() = history.close()
}
