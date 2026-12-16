package com.zxhhyj.music.domain.library

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import kotlinx.coroutines.flow.Flow

/** 媒体目录的加载状态（领域层抽象，不依赖 UI/应用层状态类型）。 / Catalog load state owned by the domain layer. */
sealed interface CatalogLoadState {
    data object Loading : CatalogLoadState
    data object Ready : CatalogLoadState
    data class Failed(val detail: String?) : CatalogLoadState
}

/**
 * 媒体目录 + 歌单的只读仓库契约（NiA 风格：UI 只依赖领域接口，实现在 DI 模块里绑定）。
 * Read-only repository contract for the media catalog and playlists (Now in Android-style: UI depends on the domain
 * interface, the implementation is bound in the DI module).
 */
interface LibraryCatalogRepository {

    /** 媒体目录加载状态；可观察。 / Observable media catalog load state. */
    val catalog: Flow<CatalogLoadState>

    /** 当前歌单快照。 / Current playlist snapshot. */
    fun playlists(): List<PlayListBean>

    /** 重新加载媒体库。 / Retry loading the media library. */
    fun retryLoad()
}
