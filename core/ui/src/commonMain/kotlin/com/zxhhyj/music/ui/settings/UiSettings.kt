package com.zxhhyj.music.ui.settings

import androidx.compose.runtime.compositionLocalOf

/** UI 需要读取的少量设置快照；由 app 提供，避免共享组件直接依赖 SettingsController。 / UI settings snapshot provided by the host app. */
data class UiSettings(
    val showSoundQualityLabel: Boolean = true,
)

/** 共享 UI 组件读取设置的入口。 / Entry point for shared components to read settings. */
val LocalUiSettings = compositionLocalOf { UiSettings() }
