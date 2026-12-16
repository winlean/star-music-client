package com.zxhhyj.music.ui.presentation.library

import com.zxhhyj.music.domain.library.MediaCatalogState
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState

/**
 * 把媒体目录状态映射为页面读取状态；已就绪时执行只读投影。
 * Maps catalog state to a page read state; runs the read-only projection once ready.
 */
fun <T> MediaCatalogState.readPage(block: () -> T): UiState<T> = when (this) {
    MediaCatalogState.Loading -> UiState.Loading

    is MediaCatalogState.Failed -> UiState.Error(ErrorKind.Storage, cause.message)

    is MediaCatalogState.Ready -> UiState.Content(block())
}
