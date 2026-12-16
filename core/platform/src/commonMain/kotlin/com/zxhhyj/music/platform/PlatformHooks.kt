package com.zxhhyj.music.platform

import androidx.compose.ui.text.font.FontFamily

/**
 * 平台层需要、但由 app/domain 层装配的回调。
 *
 * 平台实现（播放器、媒体库扫描、服务启动）不直接依赖 `app` / `data` / `ui`，
 * 只调用这里绑定好的 lambda；绑定发生在 [com.zxhhyj.music.AppInitializer] 与各平台入口。
 * Platform-facing hooks that are wired by the app/domain layer. Platform implementations (players,
 * media scanning, service start) never import `app` / `data` / `ui`; they only invoke the lambdas bound
 * here. Bindings happen in AppInitializer and the platform entries.
 */
object PlatformHooks {

    /** 等媒体索引就绪后返回已索引的本地音频 itemKey（媒体库扫描去重）。 / Indexed local audio keys once the index is ready. */
    var indexedLocalItemKeys: suspend () -> List<String> = { emptyList() }

    /** 远程文件缓存完成后的标签回填；由领域层绑定。 / Backfill hook for cached remote files, bound by the domain layer. */
    /** 云端文件下载进度（来源 ID、条目 key、0..1；大小未知时 null）。 / Cloud download progress. */
    /**
     * 应用字体；由 app 层用 Compose 字体资源绑定（资源属表现层，platform 不 import resources）。
     * App font bound by the app layer from Compose font resources; platform code never imports resources.
     */
    var appFontFamilyProvider: (() -> FontFamily?)? = null
}
