package com.zxhhyj.music.di

import com.zxhhyj.music.ui.navigation.AppBackDispatcher
import com.zxhhyj.music.ui.navigation.PageNavigationBlocker
import com.zxhhyj.music.ui.presentation.SelectionGateway
import com.zxhhyj.music.ui.selection.SelectionManager
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * 核心层 Koin 模块：与 feature 无关的根级状态对象。 * Core Koin module: feature-independent root state objects.
 */
internal val coreModule: Module = module {
    single { SelectionManager() }
    single<SelectionGateway> { get<SelectionManager>() }
    single { AppBackDispatcher() }
    single { PageNavigationBlocker() }
}
