package com.zxhhyj.music.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** 未进入路由栈的模态窗口也要阻止底层页面导航。/ Modals outside the route stack must also block background page navigation. */
@Stable
class PageNavigationBlocker {
    private var count by mutableIntStateOf(0)
    val blocked: Boolean get() = count > 0

    fun acquire(): () -> Unit {
        count++
        var released = false
        return {
            if (!released) {
                released = true
                count--
            }
        }
    }
}

val LocalPageNavigationBlocker = compositionLocalOf { PageNavigationBlocker() }

/** 在局部模态窗口的整个生命周期内屏蔽页面历史操作。/ Blocks page-history actions for the lifetime of a local modal. */
@Composable
fun BlockPageNavigationWhileActive() {
    val blocker = LocalPageNavigationBlocker.current
    DisposableEffect(blocker) {
        val release = blocker.acquire()
        onDispose { release() }
    }
}
