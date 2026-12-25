package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavBackStack
import com.zxhhyj.music.navigation.StarNavigationState
import com.zxhhyj.music.ui.component.PageSheetState
import com.zxhhyj.music.ui.feature.PrimaryNavEntry
import com.zxhhyj.music.ui.feature.StarPrimaryNavigation
import com.zxhhyj.music.ui.navigation.AppBackDispatcher
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.ui.navigation.NavigationHistory
import com.zxhhyj.music.ui.navigation.PageNavigationBlocker
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.overlay.OverlayEntry
import com.zxhhyj.music.ui.overlay.OverlayHost
import com.zxhhyj.music.ui.overlay.SlotOverlayHost
import com.zxhhyj.music.ui.presentation.coordinator.AppNavigation
import com.zxhhyj.music.ui.presentation.coordinator.MainCoordinator
import com.zxhhyj.music.ui.presentation.overlay.CoordinatorOverlayActions
import com.zxhhyj.music.ui.presentation.overlay.OverlayActions
import com.zxhhyj.music.ui.selection.SelectionManager
import com.zxhhyj.music.ui.screen.medialib.MediaLibComponent
import com.zxhhyj.music.ui.screen.play.PlaybackComponent
import com.zxhhyj.ui.basic.PanelState

/**
 * 主导航外壳：主界面的唯一装配点，汇总页面栈、选择模式、播放组件、浮层与协调器。
 *
 * 顶层栈承载一级页签，每个页签有独立的子栈；对话框与面板是普通的 [SnapshotStateList]，
 * 由浮层宿主渲染，不进入页面历史。
 */
@Stable
internal class MainNavigationShell(
    /** 一级页签清单，默认取 StarPrimaryNavigation。 */
    val primaryNavigation: List<PrimaryNavEntry> = StarPrimaryNavigation,
    /** 选择器、返回分发器与页面导航拦截器；测试可注入。 */
    selection: SelectionManager = SelectionManager(),
    backDispatcher: AppBackDispatcher = AppBackDispatcher(),
    pageNavigationBlocker: PageNavigationBlocker = PageNavigationBlocker(),
) {
    /**
     * 页面导航状态：顶层栈 + 每个一级页签的子栈，详情页只进入当前子栈。
     */
    val navigationState: StarNavigationState = StarNavigationState(
        startKey = ScreenDestination.MediaLibraryKey,
        topLevelStack = NavBackStack(
            mutableStateListOf<ScreenDestination>(ScreenDestination.MediaLibraryKey),
        ),
        subStacks = listOf<ScreenDestination>(
            ScreenDestination.MediaLibraryKey,
            ScreenDestination.MoreKey,
            ScreenDestination.SearchKey,
            ScreenDestination.PlayList,
        ).associateWith { key -> NavBackStack(mutableStateListOf<ScreenDestination>(key)) },
    )

    /** 页面历史：记录页面栈的进出，供返回与外壳收起判断使用。 */
    val history: NavigationHistory = NavigationHistory(navigationState)

    /** 导航器：页面栈的唯一变更入口，变更后通知页面监听者。 */
    val navigator: MainNavigator = MainNavigator(navigationState, history, ::notifyPagesChanged)

    /**
     * 选择器；先于协调器构造，方便各组件在构造期直接使用。
     */
    val selection: SelectionManager = selection

    /** 媒体库组件：拥有选择模式与列表状态。 */
    val mediaLib: MediaLibComponent = MediaLibComponent(selection)

    /** 播放组件：播放面板与展开页签。 */
    val playback: PlaybackComponent = PlaybackComponent()

    /** 对话框浮层条目。 */
    val dialogs: SnapshotStateList<OverlayEntry<DialogDestination>> = mutableStateListOf()

    /** 面板浮层条目。 */
    val sheets: SnapshotStateList<OverlayEntry<SheetDestination>> = mutableStateListOf()
    val pageSheets = PageSheetState()

    val overlay: OverlayHost = SlotOverlayHost(dialogs, sheets)
    val overlayActions: OverlayActions = CoordinatorOverlayActions(overlay)
    val backDispatcher: AppBackDispatcher = backDispatcher
    internal val pageNavigationBlocker: PageNavigationBlocker = pageNavigationBlocker

    /**
     * 主协调器：把协调器发出的页面与浮层意图映射到导航器与浮层宿主。
     */
    val coordinator: MainCoordinator = MainCoordinator(
        navigation = object : AppNavigation {
            override fun openPage(page: ScreenDestination) = navigator.push(page)
            override fun showScreen(page: ScreenDestination) = navigator.showScreen(page)
            override fun goBack() {
                if (!navigator.pop()) navigator.historyBack()
            }
            override fun showDialog(dialog: DialogDestination) = overlay.showDialog(dialog)
            override fun showSheet(sheet: SheetDestination) = overlay.showSheet(sheet)
            override fun popUpTo(page: ScreenDestination) {
                navigator.popUpTo { it == page }
            }
            override fun popPage() {
                navigator.pop()
            }
        },
    )

    private val pageChangedListeners = mutableListOf<() -> Unit>()
    private var disposed = false

    /** 页面变化监听者：页面栈变化后按顺序通知。 */
    fun addPageChangedListener(listener: () -> Unit) {
        pageChangedListeners += listener
    }

    fun removePageChangedListener(listener: () -> Unit) {
        pageChangedListeners -= listener
    }

    private fun notifyPagesChanged() {
        pageChangedListeners.toList().forEach { it() }
    }

    /** 顶栏、系统手势和历史键使用同一组阻塞条件，回调执行时再读取实时状态。 */
    val pageBackBlocked: Boolean
        get() = dialogs.isNotEmpty() || sheets.isNotEmpty() || pageSheets.visible ||
            playback.panelController.panelState == PanelState.EXPANDED ||
            backDispatcher.hasHandlers || pageNavigationBlocker.blocked || mediaLib.selectionActive

    // 外壳直接检查当前可见层，backDispatcher 只保留页面临时注册的处理者。
    // A permanent shell registration would swallow system back even at the root.
    fun dispatchBack(
        compact: Boolean,
        widePlayback: Boolean,
        hasSong: Boolean,
        privacyAgreed: Boolean,
        onPrivacyExit: () -> Unit,
    ): Boolean {
        if (disposed) return false
        // 原生 Dialog 通常自行接收返回。事件交到宿主时也不能关闭它下面的菜单。
        dialogs.lastOrNull()?.let { dialog ->
            if (!pageNavigationBlocker.blocked && dialog.route != DialogDestination.RefreshLocalMediaLib) {
                overlay.dismissDialog(dialog.id)
            }
            return true
        }
        sheets.lastOrNull()?.let { sheet ->
            if (sheet.route == SheetDestination.Start) onPrivacyExit() else overlay.popSheet()
            return true
        }
        if (pageSheets.dismissTop()) return true
        if (playback.panelController.panelState == PanelState.EXPANDED) {
            if (!playback.dispatchBack(widePlayback, hasSong)) {
                playback.panelController.swipeTo(PanelState.COLLAPSED)
            }
            return true
        }
        if (backDispatcher.dispatch() || pageNavigationBlocker.blocked) return true
        return privacyAgreed && dispatchPageBack(compact)
    }

    /**
     * 处理返回：先由媒体库消费，其次弹当前页，最后回到首页历史。
     */
    fun dispatchPageBack(compact: Boolean): Boolean {
        if (mediaLib.dispatchBack()) return true
        return when {
            !compact -> navigator.historyBack()
            navigator.canPop -> navigator.popForBack()
            else -> navigator.historyBackFromHome()
        }
    }

    /** 释放监听、历史、组件与浮层条目。 */
    fun dispose() {
        if (disposed) return
        disposed = true
        pageChangedListeners.clear()
        history.close()
        backDispatcher.clear()
        playback.dispose()
        mediaLib.dispose()
        dialogs.clear()
        sheets.clear()
        pageSheets.clear()
    }
}
