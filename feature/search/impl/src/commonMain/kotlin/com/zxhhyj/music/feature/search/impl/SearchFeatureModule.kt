package com.zxhhyj.music.feature.search.impl

import org.koin.core.module.Module
import org.koin.dsl.module

/** 搜索 feature 的 Koin 模块。 / Koin module of the search feature. */
val searchFeatureModule: Module = module {
    factory { SearchViewModel(get(), get(), get()) }
}
