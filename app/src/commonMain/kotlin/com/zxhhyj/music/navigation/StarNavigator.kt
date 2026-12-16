package com.zxhhyj.music.navigation

import androidx.compose.runtime.Stable
import com.zxhhyj.music.ui.navigation.ScreenDestination

/**
 * 页面导航入口：对页面只暴露压栈 / 弹栈 / 顶层切换，不暴露原始栈 API。
 * Page navigation entry point: screens only see push/pop/top-level switching, never the raw stack API.
 *
 * 顶层语义：顶层根 key 由 [navigate] / [showScreen] / [goToTopLevel] 切换，切换时子栈原样保留（标签状态不丢）；
 * 其余 key 压入当前顶层 key 的子栈，同值路由先去重。
 * Top-level semantics: root keys are switched by [navigate] / [showScreen] / [goToTopLevel] and their sub-stacks are
 * kept as-is (tab state survives); any other key is pushed onto the current sub-stack with equal routes de-duplicated.
 */
@Stable
class StarNavigator(val state: StarNavigationState) {

    /** 当前页面路由；子栈永不为空。 / Current page route; the sub-stack is never empty. */
    val currentScreen: ScreenDestination get() = state.currentKey

    /** 当前顶层 key。 / Current top-level key. */
    val currentTopLevelKey: ScreenDestination get() = state.currentTopLevelKey

    /** 当前子栈是否还能退回上一层。 / Whether the current sub-stack can pop to a parent page. */
    val canPop: Boolean get() = state.currentSubStack.size > 1

    /** 当前子栈深度。 / Depth of the current sub-stack. */
    val pageCount: Int get() = state.currentSubStack.size

    /**
     * 通用导航：当前顶层 key 回根页，其它顶层 key 切顶层，普通页面压当前子栈。
     * Generic navigation: the current top-level key returns to its root, another top-level key switches top level,
     * and a regular page is pushed onto the current sub-stack.
     */
    fun navigate(key: ScreenDestination) {
        when {
            key == state.currentTopLevelKey -> popToTopLevelRoot()
            key in state.topLevelKeys -> switchTopLevel(key)
            else -> pushToCurrentSubStack(key)
        }
    }

    /** 返回一层：只退当前子栈；停在顶层根页时返回 false，由浏览历史接管。 / Go back within the current sub-stack; false at the top-level root so history takes over. */
    fun goBack(): Boolean {
        val stack = state.currentSubStack
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** 侧栏 / 底部导航切换顶层；再次点击当前顶层 key 退回其根页。 / Switch top level from primary navigation; re-clicking the active key pops it to its root. */
    fun showScreen(key: ScreenDestination) {
        when {
            key !in state.topLevelKeys -> navigate(key)
            key == state.currentTopLevelKey -> popToTopLevelRoot()
            else -> switchTopLevel(key)
        }
    }

    /** 页面内跳转：压入当前子栈，同值路由先去重（移到栈顶）。 / In-page navigation: push onto the current sub-stack, moving an equal route to the top instead of duplicating it. */
    fun openPage(key: ScreenDestination) {
        pushToCurrentSubStack(key)
    }

    /**
     * 弹到最后一个匹配页面（保留它）；没有匹配时弹一层，已在栈顶时返回 false。
     * Pop to the last matching page, keeping it; without a match pop one layer; false when already on top.
     */
    fun popUpTo(predicate: (ScreenDestination) -> Boolean): Boolean {
        val stack = state.currentSubStack
        val index = stack.indexOfLast(predicate)
        if (index < 0) return goBack()
        if (index == stack.lastIndex) return false
        while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)
        return true
    }

    /**
     * 用新路由替换栈顶页面：先去掉栈内同值路由，再直接替换栈顶，不产生空栈中间态。
     * Replace the top page with a new route: drop an equal route already in the stack first, then overwrite the top
     * entry so the sub-stack never becomes empty mid-mutation.
     */
    fun replaceCurrent(key: ScreenDestination) {
        val stack = state.currentSubStack
        if (stack.last() == key) return
        stack.remove(key)
        stack[stack.lastIndex] = key
    }

    /** 把已在子栈中的页面移到栈顶；不存在或已在栈顶返回 false。 / Move an existing page to the top; false when absent or already on top. */
    fun bringToFront(key: ScreenDestination): Boolean {
        val stack = state.currentSubStack
        val index = stack.indexOf(key)
        if (index < 0 || index == stack.lastIndex) return false
        stack.removeAt(index)
        stack.add(key)
        return true
    }

    /** 切到指定顶层 key；非顶层 key 走通用导航。 / Switch to a top-level key; a non-top-level key falls back to [navigate]. */
    fun goToTopLevel(key: ScreenDestination) {
        when {
            key !in state.topLevelKeys -> navigate(key)
            key == state.currentTopLevelKey -> popToTopLevelRoot()
            else -> switchTopLevel(key)
        }
    }

    /**
     * 切换顶层：目标 key 移到顶层栈顶，子栈保持原样。
     * Switch top level: move the target key to the top of the top-level stack, keeping its sub-stack untouched.
     */
    private fun switchTopLevel(key: ScreenDestination) {
        state.topLevelStack.remove(key)
        state.topLevelStack.add(key)
    }

    /** 顶层根页：清掉当前子栈里根以上的页面。 / Top-level root: drop every page above the current sub-stack's root. */
    private fun popToTopLevelRoot() {
        val stack = state.currentSubStack
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** 压入当前子栈：同值先去重；压的是根页时只做回根。 / Push onto the current sub-stack: de-duplicate first; pushing its root only returns to the root. */
    private fun pushToCurrentSubStack(key: ScreenDestination) {
        val stack = state.currentSubStack
        if (key == stack.first()) {
            popToTopLevelRoot()
            return
        }
        if (stack.last() == key) return
        stack.remove(key)
        stack.add(key)
    }
}
