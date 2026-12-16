package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import com.zxhhyj.music.ui.navigation.ScreenDestination
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** 插件声明的设置入口；分组布局由设置外壳负责。 / A feature's settings link; the settings shell renders its group. */
internal class SettingsLink(
    val id: String,
    val route: ScreenDestination,
    val group: Int,
    val order: Int,
    val title: StringResource,
    val icon: DrawableResource,
    val summary: @Composable () -> String,
)
