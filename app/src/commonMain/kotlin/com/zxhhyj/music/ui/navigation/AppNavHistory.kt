package com.zxhhyj.music.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 会话级浏览历史，保存应用自定义的快照（通常是多个返回栈的组合）。
 * Session-level browsing history over an app-defined snapshot, usually a combination of several back stacks.
 *
 * 历史不持久化；它只记录真实导航，恢复历史本身不会产生新访问。截断前进分支或超出容量时，
 * 通过 [onDiscard] 通知应用释放对应的保存状态。
 * History is not persisted. It records real navigation only, and restoring a visit never creates a new visit. When the
 * forward branch is truncated or the capacity is exceeded, [onDiscard] lets the app release the matching saveable state.
 *
 * 线程模型与 UI 一致：只在导航线程调用。快照由 Decompose 栈的路由列表组成，
 * 因此相等性只看路由、不看每次入栈生成的实例 ID，历史跳转后不会误记新访问。
 * Threading model matches the UI: call it on the navigation thread only. Snapshots are made of Decompose stack route
 * lists, so equality is based on routes rather than on the per-push instance ids — traversing history never records a
 * spurious new visit.
 */
class AppNavHistory<S : Any>(
    initial: S,
    private val capture: () -> S,
    private val restore: (S) -> Unit,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {

    init {
        require(maxEntries >= 2) { "maxEntries must be at least 2" }
    }

    /** 以当前状态作为第一条访问创建历史。 / Create history with the current state as the first visit. */
    constructor(
        capture: () -> S,
        restore: (S) -> Unit,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
    ) : this(initial = capture(), capture = capture, restore = restore, maxEntries = maxEntries)

    /** 一次访问：独立 ID + 当时的状态快照。 / One visit: independent id plus the state snapshot at that time. */
    data class Visit<S : Any>(val id: Long, val snapshot: S)

    /** 历史快照：按访问顺序排列的条目与当前游标。 / History snapshot: visits in order plus the current cursor. */
    data class HistoryState<S : Any>(
        val visits: List<Visit<S>>,
        val index: Int,
    ) {
        val current: Visit<S> get() = visits[index]
        val canGoBack: Boolean get() = index > 0
        val canGoForward: Boolean get() = index < visits.lastIndex
    }

    private val mutableState = MutableStateFlow(
        HistoryState(visits = listOf(Visit(FIRST_VISIT_ID, initial)), index = 0)
    )

    /** 当前历史状态；观察它即可刷新前进/后退按钮。 / Current history state; observe it to refresh back/forward controls. */
    val state: StateFlow<HistoryState<S>> = mutableState.asStateFlow()

    /** 是否可后退。 / Whether a previous visit exists. */
    val canGoBack: Boolean get() = !isClosed && state.value.canGoBack

    /** 是否可前进。 / Whether a next visit exists. */
    val canGoForward: Boolean get() = !isClosed && state.value.canGoForward

    /** 按浏览顺序排列的访问 ID。 / Visit ids in browsing order. */
    val entryIds: List<Long> get() = state.value.visits.map { it.id }

    /** 当前访问 ID；后退/前进不会重新分配。 / Current visit id; traversal never reallocates it. */
    val currentEntryId: Long get() = state.value.current.id

    /** 当前访问列表。 / Current visit list. */
    val visits: List<Visit<S>> get() = state.value.visits

    /** 当前游标。 / Current cursor. */
    val currentIndex: Int get() = state.value.index

    /** 历史是否已关闭。 / Whether history is closed. */
    var isClosed: Boolean = false
        private set

    /**
     * 被丢弃快照的回调：截断前进分支、容量淘汰时触发。
     * Callback for discarded snapshots: fired when the forward branch is truncated or capacity evicts old visits.
     */
    var onDiscard: ((List<S>) -> Unit)? = null

    private var nextVisitId: Long = FIRST_VISIT_ID + 1
    private var restoring: Boolean = false
    private var transactionDepth: Int = 0

    /**
     * 记录当前快照；没有变化、事务内、恢复中或关闭后不记录。
     * Record the current snapshot; no-op when unchanged, inside a transaction, during restoration, or after closing.
     */
    fun record(): Boolean {
        if (isClosed || restoring || transactionDepth > 0) return false
        val snapshot = capture()
        val previous = state.value
        if (snapshot == previous.current.snapshot) return false

        val truncated = previous.visits.drop(previous.index + 1)
        var visits = previous.visits.take(previous.index + 1) + Visit(nextVisitId++, snapshot)
        var index = visits.lastIndex
        val discarded = truncated.toMutableList()
        if (visits.size > maxEntries) {
            val overflow = visits.size - maxEntries
            discarded += visits.take(overflow)
            visits = visits.drop(overflow)
            index -= overflow
        }
        mutableState.value = HistoryState(visits, index)
        if (discarded.isNotEmpty()) onDiscard?.invoke(discarded.map { it.snapshot })
        return true
    }

    /**
     * 把已弹栈的状态对齐到之前的访问；若祖先未被记录，就更新当前访问而不是追加。
     * Reconcile an already-popped stack with an earlier visit, or update the current visit if its parent was never recorded.
     */
    fun recordBack(): Boolean {
        if (isClosed || restoring || transactionDepth > 0) return false
        val snapshot = capture()
        val previous = state.value
        if (snapshot == previous.current.snapshot) return false

        val matchingIndex = previous.visits.subList(0, previous.index).indexOfLast { it.snapshot == snapshot }
        if (matchingIndex >= 0) {
            mutableState.value = previous.copy(index = matchingIndex)
        } else {
            val visits = previous.visits.toMutableList()
            visits[previous.index] = previous.current.copy(snapshot = snapshot)
            mutableState.value = previous.copy(visits = visits)
            onDiscard?.invoke(listOf(previous.current.snapshot))
        }
        return true
    }

    /** 恢复上一条访问。 / Restore the previous visit. */
    fun back(): Boolean = restoreAt(state.value.index - 1)

    /** 恢复下一条访问。 / Restore the next visit. */
    fun forward(): Boolean = restoreAt(state.value.index + 1)

    /** 按访问 ID 跳转；未知 ID 与当前 ID 都是无变化操作。 / Jump by visit id; unknown and current ids are no-ops. */
    fun goTo(entryId: Long): Boolean =
        restoreAt(state.value.visits.indexOfFirst { it.id == entryId })

    /**
     * 合并多步导航，嵌套时只在最外层结束时记录一次；中途不产生历史。
     * Combine multiple navigation steps, recording once when the outermost transaction finishes; no intermediate visits.
     *
     * 抛出异常时仍记录已经发生的最终状态，不回滚导航，也不吞异常。
     * If the block throws, the final state is still recorded without rolling back navigation or swallowing the error.
     */
    fun transaction(block: () -> Unit) {
        transactionDepth++
        try {
            block()
        } finally {
            transactionDepth--
            if (transactionDepth == 0) record()
        }
    }

    /** 冻结历史；重复调用安全。 / Freeze history; repeated calls are safe. */
    fun close() {
        isClosed = true
    }

    private fun restoreAt(index: Int): Boolean {
        val previous = state.value
        if (isClosed || restoring || transactionDepth > 0 || index !in previous.visits.indices || index == previous.index) {
            return false
        }
        val target = previous.visits[index]
        restoring = true
        try {
            restore(target.snapshot)
        } finally {
            restoring = false
        }
        mutableState.value = previous.copy(index = index)
        return true
    }

    companion object {
        /** 默认最多保留的访问数。 / Default maximum number of visits. */
        const val DEFAULT_MAX_ENTRIES: Int = 100

        private const val FIRST_VISIT_ID: Long = 1L
    }
}
