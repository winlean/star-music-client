package com.zxhhyj.sae.domain.model.media

/** 索引可读性与来源扫描进度相互独立。 / Index availability is separate from per-source scanning progress. */
sealed interface MediaIndexState {
    data object Loading : MediaIndexState
    data object Ready : MediaIndexState
    data class Failed(val cause: Throwable) : MediaIndexState
}
