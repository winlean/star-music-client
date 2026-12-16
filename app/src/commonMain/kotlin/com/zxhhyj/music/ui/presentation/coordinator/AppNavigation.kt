package com.zxhhyj.music.ui.presentation.coordinator

import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination

/**
 * 协调器需要的导航能力：打开页面、显示对话框、压入 Sheet。
 * Navigation capabilities the coordinator needs: open pages, show dialogs, push sheets.
 *
 * 生产实现由 MainNavigator 与 OverlayHost 组合；测试实现只记录调用。
 * Production composes MainNavigator and OverlayHost; test implementations just record calls.
 */
interface AppNavigation {

    /** 压入页面栈。 / Push a page onto the main stack. */
    fun openPage(page: ScreenDestination)

    /** 先回到根页再打开模块入口。 / Return to the root page before opening a module entry. */
    fun showScreen(page: ScreenDestination)

    /** 返回上一页；窄屏栈不能弹时退回浏览历史。 / Go back, falling back to history when the stack cannot pop. */
    fun goBack()

    /** 显示单槽对话框。 / Show a dialog in the single slot. */
    fun showDialog(dialog: DialogDestination)

    /** 压入底部 Sheet。 / Push a bottom sheet. */
    fun showSheet(sheet: SheetDestination)

    /** 弹出到指定页面（保留该页自身）。 / Pop up to the given page, keeping it in the stack. */
    fun popUpTo(page: ScreenDestination)

    /** 弹出当前页（根页不弹）。 / Pop the current page without popping the root. */
    fun popPage()
}
