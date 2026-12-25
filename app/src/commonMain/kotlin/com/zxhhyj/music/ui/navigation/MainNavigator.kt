package com.zxhhyj.music.ui.navigation

import androidx.compose.runtime.Stable
import com.zxhhyj.music.navigation.StarNavigationState
import com.zxhhyj.ui.basic.captureAppTopBarProgress

/**
 * 页面导航入口：对页面只暴露压栈 / 弹栈 / 顶层切换，不暴露 nav3 栈细节。
 * Page navigation entry point: screens only see push/pop/top-level switching, never the raw nav3 stack API.
 *
 * 页面栈由 [StarNavigationState] 持有（每个顶层 key 一条 `NavBackStack`）；本类只发命令、维护顶层切换与浏览历史。
 * The page stacks live in [StarNavigationState] (one `NavBackStack` per top-level key); this class only issues
 * commands and keeps top-level switching plus browsing history.
 *
 * 每次真实变化后同步记录浏览历史并通知宿主（播放面板收起、选择模式清理）。
 * Every real change records browsing history synchronously and notifies the host (collapse the player panel, clear
 * selection).
 */
@Stable
class MainNavigator(
    private val state: StarNavigationState,
    private val history: NavigationHistory,
    private val onPagesChanged: () -> Unit = {},
) {

    /**
     * 当前页面路由：顶层首页 key 映射回旧首页路由，搜索根映射回默认搜索页。
     * Current page route: home top-level keys map back to the legacy home route, and the search root maps to the
     * default search page.
     */
    val currentScreen: ScreenDestination
        get() = when (val key = state.currentKey) {
            ScreenDestination.MediaLibraryKey, ScreenDestination.MoreKey -> ScreenDestination.Main
            ScreenDestination.SearchKey -> ScreenDestination.Search(SearchScreenTabs.Single)
            else -> key
        }

    /** 当前首页标签：只有 More 顶层算“更多”，其余（含搜索/歌单）沿用媒体库。 / Current home tab. */
    val currentHome: HomeNavigationDestination
        get() = if (state.currentTopLevelKey == ScreenDestination.MoreKey) {
            HomeNavigationDestination.More
        } else {
            HomeNavigationDestination.MediaLib
        }

    /** 当前子栈深度（顶层根算一层）。 / Current sub-stack depth, counting the top-level root. */
    val pageCount: Int get() = state.currentSubStack.size

    /** 窄屏是否还能退回上一页（顶层根不可退）。 / Whether a compact layout can return to a parent page (the root cannot). */
    val canPop: Boolean get() = state.currentSubStack.size > 1

    fun push(destination: ScreenDestination) {
        captureAppTopBarProgress()
        val stack = state.currentSubStack
        // 已在栈顶时无需重排，避免 remove/add 暴露空栈中间态。
        // Nothing to reorder when already on top; this also avoids exposing an empty-stack intermediate state.
        if (stack.lastOrNull() != destination) {
            // 同值路由去重：已在子栈中则移到栈顶，nav3 的 contentKey 由 key 派生，不允许重复。
            // Dedupe equal routes: reuse the entry by moving it to the top; nav3 derives contentKey from the key.
            stack.remove(destination)
            stack.add(destination)
        }
        notifyPagesChanged()
    }

    fun pop(): Boolean {
        if (!canPop) return false
        captureAppTopBarProgress()
        popCurrent()
        // 页面内的关闭 / 返回按钮同样是一次回退：对齐历史，而不是把回退后的页面记成新访问。
        // An in-page close/back is also a backward step: align history instead of recording the result as a new visit.
        history.recordBack()
        onPagesChanged()
        return true
    }

    /** 窄屏层级返回不创建新访问。 / Compact hierarchical back does not create a visit. */
    internal fun popForBack(): Boolean {
        if (!canPop) return false
        captureAppTopBarProgress()
        popCurrent()
        history.recordBack()
        onPagesChanged()
        return true
    }

    /** 窄屏首页只退到前一个首页访问，不恢复已离开的子页。 / Compact home back skips all detail visits. */
    internal fun historyBackFromHome(): Boolean {
        val restored = history.backFromHome()
        if (restored) onPagesChanged()
        return restored
    }

    /** 弹到最后一个匹配条目（保留它）；没有匹配时弹一层。 / Pop to the last match, keeping it; otherwise pop one. */
    fun popUpTo(predicate: (ScreenDestination) -> Boolean): Boolean {
        captureAppTopBarProgress()
        val stack = state.currentSubStack
        val index = stack.indexOfLast(predicate)
        val changed = when {
            index < 0 -> popCurrent()
            index >= stack.lastIndex -> false
            else -> {
                while (stack.size > index + 1) stack.removeAt(stack.lastIndex)
                true
            }
        }
        if (changed) {
            // 弹出多页也是回退，不能追加一条历史访问（否则宽屏顶栏的「后退」会回到已退出页面）。
            // Popping multiple pages is still a backward step; appending a visit would make the wide top-bar
            // Back button return to the page that was just exited.
            history.recordBack()
            onPagesChanged()
        }
        return changed
    }

    /**
     * 替换栈顶路由；顶层根保留不动（根被替换会让该顶层无法再回到根页）。
     * Replace the top route; the top-level root is never replaced (that would make the root unreachable).
     */
    fun replaceCurrent(destination: ScreenDestination) {
        captureAppTopBarProgress()
        val stack = state.currentSubStack
        if (stack.size <= 1) {
            stack.add(destination)
        } else {
            stack[stack.lastIndex] = destination
        }
        notifyPagesChanged()
    }

    /** 把当前子栈里最后一个匹配条目移到栈顶；不存在或已在栈顶返回 false。 / Move the last match to the top; false when absent or already active. */
    fun bringToFront(predicate: (ScreenDestination) -> Boolean): Boolean {
        val stack = state.currentSubStack
        if (stack.isNotEmpty() && predicate(stack.last())) return true
        val index = stack.indexOfLast(predicate)
        if (index < 0) return false
        captureAppTopBarProgress()
        val destination = stack.removeAt(index)
        stack.add(destination)
        notifyPagesChanged()
        return true
    }

    /**
     * 侧栏切换：搜索 / 歌单等顶层入口切换到对应顶层栈，其余目的地压入当前子栈。
     * Sidebar switch: top-level entries such as search/playlists switch to their own stack, everything else is pushed
     * onto the current sub-stack.
     *
     * 顶层入口始终回到它的根页：从其他页签切回、或再次点击当前页签，都不会停留在上次的二级页面。
     * A top-level entry always returns to its root: switching back from another tab or clicking the current tab
     * never reopens the secondary page that was left there.
     */
    fun showScreen(destination: ScreenDestination) {
        val target = topLevelKeyOf(destination)
        if (target == null) {
            push(destination)
            return
        }
        captureAppTopBarProgress()
        var changed = false
        if (state.currentTopLevelKey != target) {
            changed = switchTopLevel(target)
        }
        if (popCurrentToRoot()) changed = true
        if (changed) notifyPagesChanged()
    }

    /** 首页标签切换：切到对应顶层栈并回到根页，不保留它的二级页面。 / Home-tab switch: select the stack and return to its root. */
    fun showHome(destination: HomeNavigationDestination) {
        val target = topLevelKeyOf(destination)
        captureAppTopBarProgress()
        var changed = false
        if (state.currentTopLevelKey != target) {
            changed = switchTopLevel(target)
        }
        if (popCurrentToRoot()) changed = true
        if (changed) notifyPagesChanged()
    }

    /** 历史后退；恢复全部子栈后通知宿主。 / History back; notify the host after all sub-stacks are restored. */
    fun historyBack(): Boolean {
        captureAppTopBarProgress()
        val restored = history.back()
        if (restored) onPagesChanged()
        return restored
    }

    /** 历史前进；恢复全部子栈后通知宿主。 / History forward; notify the host after all sub-stacks are restored. */
    fun historyForward(): Boolean {
        captureAppTopBarProgress()
        val restored = history.forward()
        if (restored) onPagesChanged()
        return restored
    }

    /** 按访问 ID 跳转历史；恢复全部子栈后通知宿主。 / Jump to a history visit; notify the host after restoration. */
    fun goToHistory(entryId: Long): Boolean {
        captureAppTopBarProgress()
        val restored = history.goTo(entryId)
        if (restored) onPagesChanged()
        return restored
    }

    private fun popCurrent(): Boolean {
        val stack = state.currentSubStack
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    private fun popCurrentToRoot(): Boolean {
        val stack = state.currentSubStack
        if (stack.size <= 1) return false
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        return true
    }

    /**
     * 切换顶层：把目标 key 移到顶层栈顶（与 NiA 的 `goToKey` 一致），各子栈内容原样保留。
     * Switch top level by moving the target key to the top of the top-level stack (matching NiA's `goToKey`); every
     * sub-stack keeps its content as-is.
     */
    private fun switchTopLevel(target: ScreenDestination): Boolean {
        val stack = state.topLevelStack
        val before = stack.toList()
        stack.remove(target)
        stack.add(target)
        return stack.toList() != before
    }

    /** 目标目的地的顶层 key；不是顶层入口时返回 null（应当压栈）。 / Top-level key of the destination, or null when it should be pushed. */
    private fun topLevelKeyOf(destination: ScreenDestination): ScreenDestination? = when (destination) {
        ScreenDestination.MediaLibraryKey,
        ScreenDestination.MoreKey,
        ScreenDestination.SearchKey,
        ScreenDestination.PlayList -> destination
        is ScreenDestination.Search -> ScreenDestination.SearchKey
        else -> null
    }

    private fun topLevelKeyOf(destination: HomeNavigationDestination): ScreenDestination = when (destination) {
        HomeNavigationDestination.MediaLib -> ScreenDestination.MediaLibraryKey
        HomeNavigationDestination.More -> ScreenDestination.MoreKey
    }

    private fun notifyPagesChanged() {
        history.record()
        onPagesChanged()
    }
}
