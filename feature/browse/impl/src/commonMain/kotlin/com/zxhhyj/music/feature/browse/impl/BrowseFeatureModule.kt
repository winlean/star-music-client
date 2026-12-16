package com.zxhhyj.music.feature.browse.impl

import org.koin.core.module.Module
import org.koin.dsl.module

/** 专辑/歌手浏览 feature 的 Koin 模块。 / Koin module of the album/artist browse feature. */
val browseFeatureModule: Module = module {
    factory { AlbumListViewModel(get()) }
    factory { (albumName: String) -> AlbumDetailViewModel(albumName, get(), get()) }
    factory { ArtistListViewModel(get()) }
    factory { (artistName: String) -> ArtistDetailViewModel(artistName, get(), get()) }
}
