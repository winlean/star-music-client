package com.zxhhyj.music.domain.library

import kotlinx.coroutines.flow.Flow

/**
 * 目录名称列表（专辑 / 歌手）的只读仓库契约；具体列表由实现提供。
 * Read-only repository contract for catalog name lists (albums / artists); the implementation supplies the list.
 */
interface CatalogNamesRepository {

    /** 媒体目录加载状态；可观察。 / Observable media catalog load state. */
    val catalog: Flow<CatalogLoadState>

    /** 当前名称快照。 / Current name snapshot. */
    fun names(): List<String>

    /** 重新加载媒体库。 / Retry loading the media library. */
    fun retryLoad()
}

/** 专辑名列表仓库。 / Album-name repository. */
interface AlbumCatalogRepository : CatalogNamesRepository

/** 歌手名列表仓库。 / Artist-name repository. */
interface ArtistCatalogRepository : CatalogNamesRepository
