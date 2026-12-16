package com.zxhhyj.sae.domain.model.media

/** 云端/远程歌曲的本地缓存状态。 / Local cache state of a cloud/remote song. */
sealed interface DownloadState {

    /** 未下载。 / Not cached yet. */
    data object NotCached : DownloadState

    /** 下载中；[fraction] 为 0..1，未知时 null。 / Downloading; fraction is 0..1 or null when unknown. */
    data class Downloading(val fraction: Float? = null) : DownloadState

    /** 已下载到本地缓存。 / Cached locally. */
    data object Cached : DownloadState

    /** 下载失败。 / Download failed. */
    data class Failed(val message: String? = null) : DownloadState
}
