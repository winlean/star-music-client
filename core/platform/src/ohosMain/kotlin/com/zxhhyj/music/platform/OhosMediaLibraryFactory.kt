package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.cache.createOhosMediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.http.createOhosKtorHttpClient
import com.zxhhyj.sae.data.media.http.createOhosMediaHttpTransport
import com.zxhhyj.sae.data.media.metadata.TagLibMetadataAdapter
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.platform.LocalMediaLibrary
import com.zxhhyj.sae.platform.LocalStoreProfiles
import com.zxhhyj.sae.platform.MediaLibrary
import io.ktor.client.HttpClient

/** 本地库已选的根（文件或文件夹 URI），一行一个；只存引用，不存媒体本身。 */
internal const val localRootsPath: String = "/data/storage/el2/base/files/local_roots.txt"

actual fun createMediaLibrary(): MediaLibrary = LocalMediaLibrary(
    metadataReader = TagLibMetadataAdapter,
    access = OhosLocalMedia,
    rootsFile = localRootsPath,
    coverCacheDirectory = coverFilesDirPath,
)

actual val platformLocalStoreCapabilities: Set<LocalStoreCapability> get() = LocalStoreProfiles.harmony

actual fun createPlatformHttpClient(): HttpClient = createOhosKtorHttpClient()

/** 统一使用 Ktor Curl 引擎；请求体、并发与流式响应不再经由 ArkTS 或单通道 C API 分流。 */
actual fun createMediaHttpTransport(): MediaHttpTransport =
    createOhosMediaHttpTransport(platformHttpClient)

actual fun createMediaDataSource(http: MediaHttpTransport): MediaDataSource =
    createOhosMediaDataSource(
        "/data/storage/el2/base/files/$PLAYBACK_CACHE_DIR_NAME",
        http,
        reopenLocal = { uri -> mediaLibrary.resolvePlaybackUri(uri) },
    )
