package com.zxhhyj.music.ui.overlay

import androidx.compose.runtime.snapshots.SnapshotStateList
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.SheetDestination

/**
 * 全局弹窗/抽屉请求接口：根协调器持有，组件通过类型化 OverlayActions 表达意图。
 * Global overlay request boundary owned by the root coordinator; components express intents through typed
 * OverlayActions instead of touching this interface.
 */
interface OverlayHost {

    /** 当前最上层弹窗的条目 ID；没有弹窗时为 null。 / Top dialog entry id, or null when no dialog is open. */
    val dialogEntryId: String?

    /** 当前最上层 Sheet 的条目 ID；没有 Sheet 时为 null。 / Top sheet entry id, or null when no sheet is open. */
    val sheetEntryId: String?

    fun showDialog(config: DialogDestination)

    /** 只关闭指定条目，旧回调不会关掉后开的弹窗。 / Dismiss only the given entry so stale callbacks cannot close a newer dialog. */
    fun dismissDialog(entryId: String?): Boolean

    fun dismissAllDialogs()

    fun showSheet(config: SheetDestination)

    /** 关闭当前 Sheet 并打开目标 Sheet（保持单层）。 / Replace the current sheet, keeping a single layer. */
    fun replaceSheet(config: SheetDestination)

    fun dismissSheet()

    /** 关闭当前 Sheet，回到上一个 Sheet（如果存在）。 / Pop the current sheet back to the previous one when present. */
    fun popSheet(): Boolean
}

/**
 * 浮层列表中的一个条目：稳定实例 [id] + 路由 [route]。
 * One entry in an overlay list: stable instance [id] plus the [route].
 *
 * 同一个路由可以被连续打开多次；[id] 区分这些实例，并作为可保存状态与「旧回调是否已过期」的键。
 * The same route may be opened repeatedly; [id] distinguishes those instances and keys saveable state and
 * "is this stale callback still current" checks.
 */
class OverlayEntry<T>(val id: String, val route: T)

/**
 * 根级实现：对话框是单槽位列表（同时只有一个），Sheet 是叠层列表（保留前一个菜单）。
 * Root implementation: dialogs use a single-slot list (one at a time), and sheets use a stacked list
 * that preserves the previous menu.
 *
 * 两个列表都是 Compose `SnapshotStateList`，由根协调器持有并交给 `DialogSlotHost`/`SheetHost` 渲染；
 * 不再依赖 Decompose，写入即触发重组。
 * Both lists are Compose `SnapshotStateList`s owned by the root coordinator and rendered by
 * `DialogSlotHost`/`SheetHost`; there is no Decompose dependency and writes trigger recomposition directly.
 */
class SlotOverlayHost(
    private val dialogs: SnapshotStateList<OverlayEntry<DialogDestination>>,
    private val sheets: SnapshotStateList<OverlayEntry<SheetDestination>>,
) : OverlayHost {

    /** 单调递增的实例 ID；对话框与 Sheet 共用一个序列，因此两层的 ID 也不会互相冲突。 / Monotonic instance id shared across both layers. */
    private var nextId = 0L

    private fun newId(): String = (nextId++).toString()

    override val dialogEntryId: String?
        get() = dialogs.lastOrNull()?.id

    override val sheetEntryId: String?
        get() = sheets.lastOrNull()?.id

    override fun showDialog(config: DialogDestination) {
        // 单槽位：清空后放入新条目，旧条目 ID 随旧列表项一起失效。 / Single slot: clear then add so the old entry id becomes stale.
        dialogs.clear()
        dialogs.add(OverlayEntry(newId(), config))
    }

    override fun dismissDialog(entryId: String?): Boolean {
        if (entryId == null) return false
        val index = dialogs.indexOfFirst { it.id == entryId }
        if (index < 0) return false
        dialogs.removeAt(index)
        return true
    }

    override fun dismissAllDialogs() {
        dialogs.clear()
    }

    override fun showSheet(config: SheetDestination) {
        sheets.add(OverlayEntry(newId(), config))
    }

    override fun replaceSheet(config: SheetDestination) {
        // 新 Sheet 需要独立条目 ID，不复用旧菜单状态。 / Give the new sheet its own entry ID instead of reusing menu state.
        sheets.removeLastOrNull()
        sheets.add(OverlayEntry(newId(), config))
    }

    override fun dismissSheet() {
        sheets.clear()
    }

    override fun popSheet(): Boolean = sheets.removeLastOrNull() != null
}
