package com.zxhhyj.music.di

import com.zxhhyj.music.feature.browse.impl.browseFeatureModule
import com.zxhhyj.music.feature.medialibrary.impl.mediaLibraryFeatureModule
import com.zxhhyj.music.feature.search.impl.searchFeatureModule
import com.zxhhyj.music.feature.playlist.impl.playlistFeatureModule
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.core.parameter.ParametersDefinition

/**
 * 应用的全部 Koin 模块（Now in Android 风格：每个 feature 一个模块）。 * All Koin modules of the app (Now in Android-style "one module per feature").
 */
internal val starModules: List<Module> = listOf(
    coreModule,
    libraryModule,
    playlistFeatureModule,
    browseFeatureModule,
    mediaLibraryFeatureModule,
    searchFeatureModule,
)

private var started: Boolean = false
private var koinApp: KoinApplication? = null

/** 幂等的 Koin 启动；每个平台入口只调用一次。/ Idempotent Koin start; called once per platform entry. */
fun initStarKoin(extraModules: List<Module> = emptyList()) {
    if (started) return
    started = true
    koinApp = startKoin {
        modules(*starModules.toTypedArray(), *extraModules.toTypedArray())
    }
}

/** 全局 Koin 实例。/ The global Koin instance. */
fun starKoin(): Koin = checkNotNull(koinApp) { "initStarKoin() 还没被调用" }.koin

/** 解析依赖；只在组合或入口点使用。/ Resolve a dependency; use only in composition/entry points. */
inline fun <reified T : Any> starInject(noinline parameters: ParametersDefinition? = null): T =
    starKoin().get(parameters = parameters)
