package com.zxhhyj.music.ui.presentation.settings

import com.zxhhyj.music.ui.navigation.ScreenDestination

/** 设置页向父协调器表达的导航意图；页面本身不持有 Navigator。 / A typed navigation intent from the settings page to its parent coordinator. */
sealed interface SettingsOutput {
    data class OpenPage(val route: ScreenDestination) : SettingsOutput
}
