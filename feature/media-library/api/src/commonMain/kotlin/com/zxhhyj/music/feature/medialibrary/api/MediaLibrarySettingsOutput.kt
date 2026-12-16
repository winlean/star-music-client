package com.zxhhyj.music.feature.medialibrary.api

/** 媒体库设置页向父协调器表达的意图。 / Intents the media-library settings page emits to the parent coordinator. */
sealed interface MediaLibrarySettingsOutput {

    data class OpenMediaSource(val id: String) : MediaLibrarySettingsOutput

    data object OpenHiddenSongs : MediaLibrarySettingsOutput

    data object OpenAccount : MediaLibrarySettingsOutput

    data object ShowRefreshLocalDialog : MediaLibrarySettingsOutput
}
