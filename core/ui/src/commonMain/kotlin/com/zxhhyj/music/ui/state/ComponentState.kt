package com.zxhhyj.music.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * 条目级 Compose 状态：由 Navigation 3 的 SaveableStateHolder 装饰器按条目 contentKey 隔离，
 * 条目在返回栈中不可见时保存、恢复时还原；条目真正被移除后不再回显。
 * Entry-scoped Compose state: isolated by the Navigation 3 SaveableStateHolder decorator under the entry contentKey.
 * It is saved while the entry is invisible in the back stack and restored when the entry becomes visible again.
 *
 * 没有 Entry 上下文时退化为普通 rememberSaveable，便于预览与独立测试。
 * Falls back to plain rememberSaveable without an entry context, for previews and isolated tests.
 */
@Composable
fun <T> rememberComponentState(
    key: String,
    initial: () -> T,
): MutableState<T> = rememberSaveable(key) { mutableStateOf(initial()) }
