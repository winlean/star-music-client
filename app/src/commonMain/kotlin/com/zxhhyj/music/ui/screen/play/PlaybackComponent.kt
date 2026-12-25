package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import com.zxhhyj.music.ui.navigation.AppBackHandler
import com.zxhhyj.ui.basic.PanelController
import com.zxhhyj.ui.basic.PanelState

/**
 * 播放层组件：面板开合、展开页签与展开层返回顺序由组件拥有。
 * Playback component: owns panel visibility, expanded tabs, and the expanded-layer back order.
 *
 * 不持有播放器或队列；播放仍由全局 PlayerManager 驱动。作为独立浮层它不是页面栈条目，但同样实现 [PageComponent]，
 * 因此返回事件先经过页签栈再允许外壳收起。
 * It owns no player or queue; playback remains driven by the global PlayerManager. It is a floating layer rather than
 * a back-stack entry, yet it implements [PageComponent], so back events first walk the tab stacks before the shell
 * may collapse the panel.
 */
@Stable
class PlaybackComponent {

    val panelController: PanelController = PanelController(mutableStateOf(PanelState.COLLAPSED))

    val pageState = PlaybackPageState(initialWide = false)

    val backHandler: AppBackHandler = AppBackHandler()
    private var disposed = false

    /**
     * 展开层返回：先退展开页签，再交给外壳收起面板。
     * Expanded-layer back: first walk the expanded tab stacks, then let the shell collapse the panel.
     */
    fun dispatchBack(wide: Boolean, hasSong: Boolean = true): Boolean =
        !disposed && (backHandler.dispatch() || (hasSong && pageState.back(wide)))

    /** 释放注册；宿主销毁时调用。 / Release registrations; invoked when the host is disposed. */
    fun dispose() {
        disposed = true
        backHandler.clear()
    }
}
