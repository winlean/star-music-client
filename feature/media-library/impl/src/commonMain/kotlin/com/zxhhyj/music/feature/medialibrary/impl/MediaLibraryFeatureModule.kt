package com.zxhhyj.music.feature.medialibrary.impl

import org.koin.core.module.Module
import org.koin.dsl.module

/** 媒体库 feature 的 Koin 模块（媒体库首页 / 设置 / 媒体源详情）。 / Koin module of the media-library feature. */
val mediaLibraryFeatureModule: Module = module {
    factory { MediaLibraryViewModel(get(), get(), get()) }
    factory { MediaLibrarySettingsViewModel(get()) }
    factory { (sourceId: String) -> MediaSourceViewModel(sourceId, get(), get()) }
}
