package com.zxhhyj.music.ui.navigation

import androidx.compose.runtime.compositionLocalOf

/**
 * 当前被渲染页面所在子栈能否后退。
 * Whether the sub-stack of the page currently being rendered can go back.
 *
 * 转场期间 `NavDisplay` 会同时组合进入页与退出页；页面应读取本值决定标题栏是否显示返回键。
 * During a transition `NavDisplay` composes both entering and exiting pages; pages read this value for their toolbar.
 */
val LocalAppPageCanGoBack = compositionLocalOf { false }
