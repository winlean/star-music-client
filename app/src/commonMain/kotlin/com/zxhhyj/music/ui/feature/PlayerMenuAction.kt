package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** 菜单目标声明入栈方式，菜单宿主不认识具体功能。 / Targets declare their stack behavior without making the menu host know individual features. */
internal sealed interface PlayerMenuTarget {
    data class OpenSheet(val route: SheetDestination) : PlayerMenuTarget
    data class OpenPage(val route: ScreenDestination) : PlayerMenuTarget

    /** 先关掉当前 Sheet 再打开目标 Sheet（保持单层语义）。 / Replace the current sheet while keeping a single layer. */
    data class ReplaceWithSheet(val route: SheetDestination) : PlayerMenuTarget
}

/** 播放菜单条目同时适用于内置与可选功能。 / Player menu entries work for both built-in and optional features. */
internal class PlayerMenuAction(
    val id: String,
    val target: PlayerMenuTarget,
    val group: Int,
    val title: StringResource,
    val icon: DrawableResource,
    val summary: @Composable () -> String? = { null },
)
