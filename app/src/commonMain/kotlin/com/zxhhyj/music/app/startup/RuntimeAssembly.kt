package com.zxhhyj.music.app.startup

import com.zxhhyj.music.app.AppGraph
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.platform.MusicPlayer
import kotlinx.coroutines.CoroutineScope

/** 安装顺序之外的启动依赖边界。 / Startup dependency boundaries independent of plugin installation order. */
internal enum class StartupOrder { Settings, Library, MediaIndex, Auth, PlaybackListeners, Playback, PostPlayback }

internal class RuntimeContext(
    val graph: AppGraph,
    val scope: CoroutineScope,
    val awaitMediaIndex: suspend () -> Unit,
)

internal class RuntimeStartup(
    val id: String,
    val order: StartupOrder,
    val run: suspend RuntimeContext.() -> Unit,
)

/** 只保留工厂与启动声明，不创建后端或读取设置。 / Holds factories and startup declarations without opening a backend or reading settings. */
internal class RuntimePlan(
    val playerFactory: () -> MusicPlayer,
    val mediaSources: List<MediaSourceProviderFactory>,
    val prepare: List<RuntimeContext.() -> Unit>,
    val startup: List<RuntimeStartup>,
)
