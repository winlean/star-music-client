package com.zxhhyj.music.domain.library

import com.zxhhyj.music.domain.settings.SettingsController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 来源扫描由媒体库负责；这里只管理曲库显示选项。 / MediaLibrary owns scans; this controller changes display options. */
object MediaLibrarySettingsController {
    private val _state = MutableStateFlow(MediaLibrarySettingsState())
    val state: StateFlow<MediaLibrarySettingsState> = _state.asStateFlow()

    suspend fun setExcludeShortSongs(enabled: Boolean) {
        if (!_state.compareAndSet(MediaLibrarySettingsState(), MediaLibrarySettingsState(reloadingIndex = true))) return
        try {
            SettingsController.EnableExcludeSongsUnderOneMinute = enabled
            MediaLibraryController.refreshCatalog()
        } finally {
            _state.value = MediaLibrarySettingsState()
        }
    }

    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) =
        MediaLibraryController.setSourceEnabled(sourceId, enabled)
}
