package com.zxhhyj.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator

/**
 * 通用导航状态：一条顶层栈 + 每个顶层 key 一条子栈（Now in Android `NavigationState` 的同构实现）。
 * Generic navigation state: one top-level stack plus one sub-stack per top-level key (NiA-shaped `NavigationState`).
 *
 * 顶层栈只放顶层根 key，子栈保存各自页面历史；已访问的顶层 key 按访问顺序累积、最近访问的在栈顶，
 * 因此 [toEntries] 能同时保留所有标签页的 saveable / ViewModel 状态。
 * The top-level stack holds root keys only while each sub-stack keeps its page history; visited top-level keys
 * accumulate in visit order with the newest on top, so [toEntries] keeps every tab's state alive at once.
 */
@Stable
class NavigationState<K : NavKey>(
    /** 起始顶层 key。 / Start top-level key. */
    val startKey: K,
    /** 顶层 key 栈；永不为空。 / Stack of top-level keys; never empty. */
    val topLevelStack: NavBackStack<K>,
    /** 每个顶层 key 的子栈；每条子栈至少包含自己的根 key。 / Sub-stack per top-level key; each holds at least its root key. */
    val subStacks: Map<K, NavBackStack<K>>,
) {

    /** 所有顶层 key。 / Every top-level key. */
    val topLevelKeys: Set<K> get() = subStacks.keys

    /** 当前顶层 key；顶层栈永不为空。 / Current top-level key; the top-level stack is never empty. */
    val currentTopLevelKey: K by derivedStateOf { topLevelStack.last() }

    /** 当前顶层 key 对应的子栈；子栈永不为空。 / Sub-stack of the current top-level key; never empty. */
    val currentSubStack: NavBackStack<K> get() = subStacks.getValue(currentTopLevelKey)

    /** 当前页面 key；子栈永不为空。 / Current page key; sub-stacks are never empty. */
    val currentKey: K by derivedStateOf { currentSubStack.last() }

    /** 是否停留在当前顶层根页。 / Whether the current sub-stack rests on its root page. */
    val isAtTopLevel: Boolean by derivedStateOf { currentSubStack.size == 1 }
}

/**
 * 把导航状态转成 `NavDisplay` 可直接渲染的扁平 entries 列表。
 * Flattens the navigation state into the entry list that `NavDisplay` renders.
 *
 * 顶层栈里的**每条**子栈都单独调用一次 [rememberDecoratedNavEntries]（各自一套 saveable / ViewModel decorator），
 * 再按顶层顺序拼接；`key(topKey)` 保证顶层栈重排时 remember 槽位跟随顶层 key。
 * **Every** sub-stack gets its own [rememberDecoratedNavEntries] call with its own decorators, then the results are
 * concatenated in top-level order; `key(topKey)` keeps remember slots bound to the top-level key on reorder.
 */
@Composable
fun <K : NavKey> NavigationState<K>.toEntries(
    provider: (K) -> NavEntry<K>,
): SnapshotStateList<NavEntry<K>> {
    val entries = mutableListOf<NavEntry<K>>()
    for (topKey in topLevelStack) {
        val decorated = key(topKey) {
            rememberDecoratedNavEntries(
                backStack = subStacks.getValue(topKey),
                entryDecorators = listOf<NavEntryDecorator<K>>(
                    rememberSaveableStateHolderNavEntryDecorator<K>(),
                    rememberViewModelStoreNavEntryDecorator<K>(),
                ),
                entryProvider = provider,
            )
        }
        entries += decorated
    }
    return entries.toMutableStateList()
}
