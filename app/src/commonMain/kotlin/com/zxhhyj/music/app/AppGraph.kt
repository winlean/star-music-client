package com.zxhhyj.music.app

import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.data.library.LibraryDataRepository
import com.zxhhyj.music.data.library.LibraryStore
import com.zxhhyj.music.data.library.PlayListRepository
import com.zxhhyj.music.data.library.libraryData as processLibraryData
import com.zxhhyj.music.data.library.libraryStore as processLibraryStore
import com.zxhhyj.music.data.local.database.AppDatabase
import com.zxhhyj.sae.data.media.MediaEngine
import com.zxhhyj.sae.data.media.index.MediaIndex
import com.zxhhyj.music.data.media.index.mediaIndex as processMediaIndex
import com.zxhhyj.music.data.media.mediaEngine as processMediaEngine
import com.zxhhyj.music.data.settings.SettingRepository
import com.zxhhyj.music.data.settings.settingsStore
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.KeyValueStore

/**
 * 进程级装配容器（Phase 3 第 1 步）。
 *
 * 现状：以「唯一构造入口 + 类型化访问器」把散落的 `object` 收拢到一处，平台入口只调用
 * [install]；业务代码通过 [current] 拿依赖，为后续「把单例改成构造注入」留出替换点。
 * 本轮不改变各单例的生命周期与实现，只建立访问边界。
 * Process-wide assembly container (step 1 of Phase 3). It centralizes the scattered `object`
 * singletons behind typed accessors: platform entries only call [install], while business code reads
 * dependencies from [current]. This creates the seam for a later "singletons -> constructor injection"
 * migration without changing lifetimes or implementations yet.
 */
class AppGraph private constructor() {

    val database get() = AppDatabase

    /** 设置键值存储（Storm `kv_store`）。 / Settings key-value store. */
    val settings: KeyValueStore get() = settingsStore

    /** 统一库 store。 / Unified library store. */
    val libraryStore: LibraryStore get() = processLibraryStore

    /** 业务快照的内存缓存 + 异步落盘。 / In-memory app-data snapshot with async persistence. */
    val library: LibraryDataRepository get() = processLibraryData

    /** 媒体索引。 / Media index. */
    val mediaIndex: MediaIndex get() = processMediaIndex

    /** 媒体引擎（数据来源与状态）。 / Media engine (sources and state). */
    val mediaEngine: MediaEngine get() = processMediaEngine

    /** 播放器门面。 / Player facade. */
    val player: PlayerManager get() = PlayerManager

    val auth: AuthController get() = AuthController

    /** 播放列表仓库。 / Playlist repository. */
    val playlists: PlayListRepository get() = PlayListRepository

    /** 设置读写。 / Settings read/write. */
    val settingsRepository: SettingRepository get() = SettingRepository

    companion object {

        // 只在平台入口（主线程）安装一次；commonMain 不能用 @Volatile/synchronized（HarmonyOS 不支持）。
        // Installed once from the platform entry (main thread); @Volatile/synchronized are unavailable on HarmonyOS.
        private var installed: AppGraph? = null

        /** 已安装的容器；入口未调用 [install] 时抛错，避免隐式依赖。 / Installed graph; throws if not installed. */
        val current: AppGraph
            get() = installed ?: error("AppGraph.install() must be called before accessing dependencies")

        /** 安装容器（幂等，可在任意平台入口重复调用）。 / Installs the graph (idempotent). */
        fun install(): AppGraph = installed ?: AppGraph().also { installed = it }
    }
}
