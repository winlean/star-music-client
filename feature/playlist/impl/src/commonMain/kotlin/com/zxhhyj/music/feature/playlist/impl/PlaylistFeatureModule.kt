package com.zxhhyj.music.feature.playlist.impl

import org.koin.core.module.Module
import org.koin.dsl.module

/** 歌单 feature 的 Koin 模块（api 契约 + impl ViewModel）。 / Playlist feature Koin module. */
val playlistFeatureModule: Module = module {
    factory { PlaylistListViewModel(get()) }
    factory { (id: String) -> PlaylistDetailViewModel(id, get(), get()) }
}
