package com.zxhhyj.music.ui.model

/** 页面读取状态；已读取的空集合也是内容。 / Page read state; an empty loaded collection is still content. */
sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Content<T>(val data: T) : UiState<T>
    data class Error(val kind: ErrorKind, val detail: String? = null) : UiState<Nothing>
}

/** 页面据此选择本地化文案。 / Lets pages choose localized copy. */
enum class ErrorKind { Storage, Unknown }
